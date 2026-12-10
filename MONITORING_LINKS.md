# Links: app, API, monitoring and DevOps tools

Every URL you need while running Friends Business Network on your Mac, plus **why each DevOps tool is in the project**.
How to start things: [RUN_MAC.md](RUN_MAC.md). Online deployment: [DEPLOY_PROJECT.md](DEPLOY_PROJECT.md).

> **Port 8080 note for this Mac:** Homebrew **Jenkins** listens on `127.0.0.1:8080`, which is the same port as the API.
> When the backend runs directly with `java -jar`, open the API as **`http://[::1]:8080`** (IPv6 localhost) or move Jenkins to 8082 (see RUN_MAC.md).
> In the full Docker stack, the API is published on `BACKEND_PORT` from `.env`.

---

## 1. The application

| What | URL | Login |
|---|---|---|
| Website (landing page) | http://localhost:3000 | — |
| Services (public catalogue with photos) | http://localhost:3000/services | — |
| Sign in | http://localhost:3000/login | demo accounts below |
| Dashboard (after login) | http://localhost:3000/app | — |
| Mobile app (Expo dev server) | `cd mobile && npx expo start` → scan the QR code with Expo Go | same accounts |

**Demo accounts** (fictional, created only when `SEED_DEMO_DATA=true` / dev profile). Password for all: `Demo@1234`
- `superadmin@fbn-demo.local`
- `admin@fbn-demo.local`
- `accountant@fbn-demo.local`
- `f1@fbn-demo.local` … `f4@fbn-demo.local` (shareholders; `f3` is also a worker)
- `worker1@fbn-demo.local`
- `customer1@fbn-demo.local`

---

## 2. Backend API

| What | URL | Notes |
|---|---|---|
| API base | http://[::1]:8080/api | Use `localhost:8080` if Jenkins is not on 8080 |
| **Swagger UI** (try every endpoint) | http://[::1]:8080/swagger-ui.html | Click **Authorize**, paste the `accessToken` from `POST /api/auth/login` |
| OpenAPI JSON | http://[::1]:8080/v3/api-docs | Import it into Postman / Insomnia |
| Public services (with photos) | http://[::1]:8080/api/public/services | No login needed |
| Public businesses | http://[::1]:8080/api/public/businesses | No login needed |
| Health (dev profile) | http://localhost:9095/actuator/health | Dev serves actuator on **9095** |
| Prometheus metrics (dev) | http://localhost:9095/actuator/prometheus | Raw metrics text |
| Health (Docker stack) | http://localhost:8080/actuator/health | In Docker, actuator stays on 8080 |
| Metrics (Docker stack) | http://localhost:8080/actuator/prometheus | |

Quick checks from the terminal:
```bash
curl -s http://localhost:9095/actuator/health                 # {"status":"UP"}
curl -s "http://[::1]:8080/api/public/services" | head -c 300
python3 scripts/smoke_test.py                                 # end-to-end API smoke test
```

---

## 3. Monitoring and storage

| Tool | URL | Login (local dev defaults: change for real use) |
|---|---|---|
| **Grafana** → Dashboards → FBN → *FBN Backend* | http://localhost:3001 | `admin` / `fbn-dev-grafana` (dev) or `GRAFANA_ADMIN_PASSWORD` from `.env` |
| **Prometheus** | http://localhost:9090 | — |
| Prometheus targets (is the API being scraped?) | http://localhost:9090/targets | target `fbn-backend` should be **UP** |
| Prometheus alerts | http://localhost:9090/alerts | rules in `infra/prometheus/alerts.yml` |
| **MinIO console** (stored documents) | http://localhost:9001 | `fbn-dev-minio` / `fbn-dev-minio-secret` (dev) or `.env` values |
| MinIO S3 API (used by the backend) | http://localhost:9000 | — |
| PostgreSQL | `localhost:5432`, database `fbn` | `psql -h localhost -U fbn fbn` |
| Redis | `localhost:6379` | password `fbn-dev-redis` (dev) |

Start the monitoring and storage helpers (dev):
```bash
docker compose -f docker-compose.dev.yml up -d
```

Useful Prometheus queries (paste them into http://localhost:9090/graph):
- Requests per second: `sum(rate(http_server_requests_seconds_count{application="fbn-backend"}[1m]))`
- 95th percentile latency: `histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket[5m])))`
- Error rate (5xx): `sum(rate(http_server_requests_seconds_count{status=~"5.."}[5m]))`
- JVM heap used: `jvm_memory_used_bytes{area="heap"}`

---

## 4. CI/CD and code-quality tools

| Tool | Where | How to open / run |
|---|---|---|
| **Jenkins** | http://localhost:8080 (Homebrew; http://localhost:8082 if you moved it) | Create a *Pipeline* job pointing at this repo; it uses `Jenkinsfile` |
| **GitHub Actions** | `https://github.com/<you>/<repo>/actions` | Runs `.github/workflows/ci.yml` on every push (after you push to GitHub) |
| **SonarQube** | http://localhost:9002 if you start it as shown below (its default 9000 is taken by MinIO) | `docker run -d --name sonarqube -p 9002:9000 sonarqube:lts-community`, then `cd backend && ./mvnw verify sonar:sonar -Dsonar.host.url=http://localhost:9002 -Dsonar.token=$SONAR_TOKEN` |
| **Trivy** | command line | `trivy fs --config trivy.yaml .` (code + dependencies), `trivy image fbn-backend:latest` (Docker image) |
| **JaCoCo** test coverage | `backend/target/site/jacoco/index.html` | Created by `./mvnw verify` |
| **Playwright** report | `web/playwright-report/index.html` | `cd web && npx playwright test && npx playwright show-report` |

---

## 5. Why each DevOps tool is used (simple English)

| Tool | Problem it solves | In this project |
|---|---|---|
| **Docker** | "It works on my machine" problems. Every service runs in the same packaged environment everywhere. | `backend/Dockerfile`, `web/Dockerfile`, `infra/minio/Dockerfile` |
| **Docker Compose** | Starting 8 services by hand is slow and error-prone. One command starts them all in the right order with health checks. | `docker-compose.yml` (full stack), `docker-compose.dev.yml` (helpers only) |
| **Jenkins** | Manual builds get forgotten. Jenkins automatically builds, tests, scans and packages the code on your own server. | `Jenkinsfile`: build → unit/integration tests → SonarQube → Trivy → Docker images |
| **GitHub Actions** | The same automation in the cloud, with no server to maintain. It blocks broken code from being merged. | `.github/workflows/ci.yml`: backend, web, mobile, chaincode, Playwright e2e, Docker + Trivy |
| **SonarQube** | Hidden bugs, duplicated code and untested code. It gives a quality score and a "quality gate". | `sonar-project.properties`, step in Jenkins / GitHub Actions |
| **Trivy** | Known security holes (CVEs) in libraries and Docker images, and accidentally committed secrets. | `trivy.yaml`, CI step that fails on HIGH/CRITICAL issues |
| **Spring Boot Actuator** | You need a standard way to ask the app "are you healthy?" and "how busy are you?" | `/actuator/health`, `/actuator/prometheus` |
| **Prometheus** | Stores numbers over time (requests, errors, latency, memory) and raises alerts when something is wrong. | `infra/prometheus/prometheus*.yml`, `alerts.yml` (API down, high error rate, high heap memory) |
| **Grafana** | Raw metrics are hard to read. Grafana turns them into dashboards anyone can understand. | Auto-provisioned datasource + "FBN Backend" dashboard in `infra/grafana/` |
| **MinIO** | Files should not be stored inside the database or on one server's disk. MinIO is S3-compatible object storage you can self-host. Online, Supabase Storage takes its place (free, `STORAGE_PROVIDER=supabase`). | Documents and invoices |
| **Flyway** | Database changes must be versioned and repeatable on every machine. | `backend/src/main/resources/db/migration/V1…V9` |
| **Testcontainers** | Tests against a fake database miss real bugs. It starts a real PostgreSQL in Docker for the tests. | Backend integration tests |
| **Playwright** | Checks the website the way a user does: clicking, typing, booking. | `web/e2e/` |
| **Hyperledger Fabric** (optional) | Proves audit records were never changed, by storing their hashes on a permissioned blockchain. | `blockchain/`, `BLOCKCHAIN_MODE=fabric` |

---

## 6. Where to look when something is wrong

| Problem | Look here first |
|---|---|
| Website shows "unavailable" | Is the API up? http://localhost:9095/actuator/health. Is `NEXT_PUBLIC_API_URL` right? |
| API slow or failing | Grafana *FBN Backend* dashboard → latency and 5xx panels; Prometheus → Alerts |
| Prometheus target DOWN | Is the backend running with the dev profile (port 9095)? Check `docker compose -f docker-compose.dev.yml ps` |
| Upload problems | MinIO console http://localhost:9001: does the `fbn-documents` bucket exist? |
| Build failed | Jenkins console output / GitHub Actions run log |
| Security warning | Trivy report (`trivy-fs.sarif` artifact in GitHub Actions) |
