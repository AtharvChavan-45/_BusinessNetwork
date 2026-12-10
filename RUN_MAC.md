# Running FBN on a Mac (Apple Silicon / ARM64)

There are two ways to run FBN:

- **Option A — Docker:** everything in containers. Simplest.
- **Option B — Local processes:** each part runs directly on the Mac. Best while developing.

Every image and tool used here has a native arm64 build.

## 0. Prerequisites

```bash
# Apple Silicon Homebrew lives in /opt/homebrew
brew install openjdk@21 node postgresql@17 openssl
brew install --cask docker            # Docker Desktop: start it once and let it finish setting up
sudo ln -sfn /opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk /Library/Java/JavaVirtualMachines/openjdk-21.jdk
```

Any JDK from 21 upward works; the build targets Java 21. Maven is optional, because `backend/mvnw` downloads the right
version itself.

### Port 8080 is taken by Jenkins

A Homebrew Jenkins (`brew services start jenkins` or `jenkins-lts`) listens on `127.0.0.1:8080`, the API's port.
Then `http://localhost:8080` may reach Jenkins instead of FBN, and containers that call `host.docker.internal:8080` reach
Jenkins too. Fix it once by moving Jenkins to a free port, for example 8082 (8081 is often used by other local apps and by Expo):

```bash
J=jenkins-lts                      # or: J=jenkins  (check with: brew services list | grep jenkins)
lsof -nP -iTCP:8082 -sTCP:LISTEN   # make sure 8082 is free first
sed -i '' 's/--httpPort=8080/--httpPort=8082/' "$(brew --prefix)/opt/$J/homebrew.mxcl.$J.plist"
brew services restart $J           # Jenkins is now at http://localhost:8082
```

`brew upgrade` restores the original plist, so repeat this after upgrading Jenkins.

Alternatively, keep Jenkins and run the API on another port:

- Docker: set `BACKEND_PORT=8090` and `PUBLIC_API_URL=http://localhost:8090` in `.env`.
- Local: `SERVER_PORT=8090`.

Point the web and mobile apps at the new port in either case. `lsof -nP -iTCP:8080 -sTCP:LISTEN` shows who holds the port.

---

## Option A — Docker (full stack)

```bash
cd Friend_Project
scripts/generate-env.sh --demo        # .env with random secrets + fictional demo data
docker compose up -d --build          # first build takes a few minutes
docker compose ps                     # wait until postgres/redis/minio are "healthy"
docker compose logs -f backend        # "Demo data seeded in … ms" means it's ready
```

Open:

- Web: http://localhost:3000
- Swagger UI: http://localhost:8080/swagger-ui/index.html
- Grafana: http://localhost:3001 (user `admin`, password in `.env`)
- Prometheus: http://localhost:9090
- MinIO console: http://localhost:9001

Sign in with any demo account, for example `admin@fbn-demo.local` with password `Demo@1234`
(full list in [README.md](README.md#demo-data-and-accounts-fictional)).

If Homebrew PostgreSQL already uses 5432, `generate-env.sh` publishes the container's database on **5433** instead.

```bash
docker compose stop                   # stop, keep data
docker compose start                  # start again
docker compose down                   # remove containers, keep data volumes
docker compose down -v                # remove containers AND all data (database, uploads, metrics)
```

To re-seed from scratch, run `docker compose down -v`, then `docker compose up -d`.

---

## Option B — Local processes (development)

### 1. Database (once)

```bash
brew services start postgresql@17
psql -d postgres -c "CREATE ROLE fbn LOGIN PASSWORD 'fbn_dev_password'"   # dev-only password, matches the dev defaults
psql -d postgres -c "CREATE DATABASE fbn OWNER fbn"
```

Redis is optional locally. Without it, rate limiting falls back to an in-memory limiter. To use it, run
`brew install redis && brew services start redis`.

### 2. Backend (http://localhost:8080)

```bash
cd backend
SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run
```

The `dev` profile:

- applies the Flyway migrations
- seeds the fictional demo data into an empty database (about 10 s)
- uses development-only secrets
- stores uploads in `backend/data/uploads`

Check that it's up: `curl -s http://localhost:9095/actuator/health` should print `{"status":"UP"}` (the dev profile
serves actuator on port 9095). Use `http://[::1]:8080` for the API if Jenkins still holds `127.0.0.1:8080`.

To package and run the jar instead:

```bash
./mvnw -DskipTests package
SPRING_PROFILES_ACTIVE=dev java -jar target/fbn-backend-1.0.0.jar
```

Stop with `Ctrl+C`, or `pkill -f fbn-backend` for the jar.

**Reset the database** (deletes everything; demo data is re-seeded on the next start):

```bash
# stop the backend first
scripts/reset-db.sh
```

### 2b. MinIO, Redis, Prometheus and Grafana for local development (optional)

Grafana, Prometheus and MinIO run only in Docker. When the backend and web run directly on the Mac, start them
with the dev compose file:

```bash
docker compose -f docker-compose.dev.yml up -d
# then start the backend connected to them:
cd backend
SPRING_PROFILES_ACTIVE=dev REDIS_PASSWORD=fbn-dev-redis STORAGE_PROVIDER=minio \
  MINIO_ACCESS_KEY=fbn-dev-minio MINIO_SECRET_KEY=fbn-dev-minio-secret ./mvnw spring-boot:run
```

| What | URL | Login (development only) |
|---|---|---|
| Grafana, dashboard FBN → "FBN Backend" | http://localhost:3001 | `admin` / `fbn-dev-grafana` |
| Prometheus | http://localhost:9090 | — |
| MinIO console | http://localhost:9001 | `fbn-dev-minio` / `fbn-dev-minio-secret` |

In the `dev` profile, health and metrics are served on a separate port, **9095**
(`http://localhost:9095/actuator/health`), so Prometheus in Docker can scrape the backend even while Jenkins holds
`127.0.0.1:8080`. To stop the services, run `docker compose -f docker-compose.dev.yml down`.

### 3. Web (http://localhost:3000)

```bash
cd web
cp .env.example .env.local            # NEXT_PUBLIC_API_URL=http://localhost:8080
npm install
npm run dev
```

For a production-style run:

```bash
npm run build
cp -r public .next/standalone/ && cp -r .next/static .next/standalone/.next/
node .next/standalone/server.js
```

`NEXT_PUBLIC_API_URL` is read at build time; rebuild after changing it.

### 4. Mobile (Expo)

```bash
cd mobile
cp .env.example .env                  # set EXPO_PUBLIC_API_URL, see below
npm install
npx expo start                        # press i for the iOS simulator, a for Android, or scan the QR code with Expo Go
```

`EXPO_PUBLIC_API_URL` must be the backend address as the device sees it:

| Device | Value |
|---|---|
| iOS simulator | `http://localhost:8080` |
| Android emulator | `http://10.0.2.2:8080` |
| Physical phone (same Wi-Fi) | `http://<your Mac's LAN IP>:8080` (find the IP with `ipconfig getifaddr en0`), and add `http://<that IP>:8081` to the backend's `CORS_ALLOWED_ORIGINS` if you use Expo web |

The mobile app covers:

- sign-in
- role dashboards with a role switcher
- services with an availability calendar, quote, booking and sandbox payment
- bookings, including staff actions
- worker check-in/out, jobs, work submission, pay and leave
- shareholder votes and holdings
- notifications and profile

Full administration and accounting are in the web app.

### 5. Hyperledger Fabric (optional)

```bash
cd blockchain
./network/start-fabric.sh             # downloads Fabric 2.5 arm64 images on first run (~3 GB)
set -a; source network/fabric.env; set +a
cd ../backend && SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run   # now with BLOCKCHAIN_MODE=fabric
../blockchain/network/stop-fabric.sh  # when done
```

Without Fabric the app runs in **disabled** mode:

- Events wait in the outbox.
- The UI shows a "Blockchain disabled" banner.
- The local hash chain can still be verified.
- Nothing is ever shown as confirmed on-chain.

---

## Tests

```bash
cd backend && ./mvnw test                          # needs Docker running (Testcontainers)
python3 scripts/smoke_test.py                      # against a running, freshly seeded dev backend
cd web && npx playwright install chromium && npm run test:e2e    # web on :3000 + seeded backend
cd mobile && npm run lint && npm run typecheck
```

The Playwright tests create bookings and votes, so re-seed (`scripts/reset-db.sh`, then restart the backend) before
re-running them on the same data. Set `E2E_BASE_URL` if the web app runs elsewhere.

## Troubleshooting

| Symptom | Fix |
|---|---|
| `localhost:8080` shows a Jenkins page or returns 403 | See [Port 8080 is taken by Jenkins](#port-8080-is-taken-by-jenkins) |
| Web shows "Network Error" | `NEXT_PUBLIC_API_URL` is wrong, or the backend is down. Check `curl $NEXT_PUBLIC_API_URL/actuator/health`. |
| Mobile: "Cannot reach the server" | `EXPO_PUBLIC_API_URL` uses `localhost` on a phone or Android emulator (see the table above) |
| Backend: "DATA_ENCRYPTION_KEY must decode to exactly 32 bytes" | Generate it with `openssl rand -base64 32` |
| Backend log: "Demo seed failed part-way" | Stop the backend, run `scripts/reset-db.sh`, start again |
| `docker compose up`: "port is already allocated" for 5432 | Set `POSTGRES_PORT=5433` in `.env` |
| Grafana, Prometheus or MinIO: "connection refused" | They run only in Docker. Start the full stack (Option A) or `docker compose -f docker-compose.dev.yml up -d` (section 2b). |
| HTTP 429 on login | Too many sign-in attempts per minute from one IP (20 by default, 200 in `dev`). Wait a minute. |
