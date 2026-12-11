# Friends Business Network (FBN)

**Live demo:** https://business-network-three.vercel.app (website) · https://fbn-backend.onrender.com/actuator/health (API)
All demo data is fictional. Demo logins are available on request. The free backend sleeps when idle, so the first visit can take about a minute.

**Overview in pictures:** [How the system works](docs/images/1-system-design.png) · [The real problem it solves](docs/images/2-real-world-problem.png) · [Tech stack, ACID and deployment](docs/images/3-tech-stack.png)

A platform for a group of friends who pool capital into one company and run several small businesses through it,
such as tent and chair rental, water tankers, catering and generators. It covers:

- shareholding and weighted voting
- bookings with live availability
- workers and salary
- double-entry accounting
- monthly closing and profit distribution
- documents, complaints and refunds
- an append-only audit trail anchored to Hyperledger Fabric

> **Not legal or tax advice.** Approval thresholds are internal policy. Statutory steps such as Board and general meeting
> resolutions, ROC filings and stamp duty still apply. The app records them as evidence; it does not replace them.

| Part | Stack | Folder |
|---|---|---|
| API | Java 21, Spring Boot 3.5, Spring Security + JWT, JPA, Flyway, PostgreSQL, Redis, MinIO | [backend/](backend/) |
| Web | Next.js 16, React 19, TypeScript, Tailwind 4, shadcn/ui (Base UI), Recharts, FullCalendar 7, Axios | [web/](web/) |
| Mobile | Expo SDK 58 (React Native 0.88), TypeScript, React Navigation 7, SecureStore | [mobile/](mobile/) |
| Blockchain | Hyperledger Fabric 2.5, Go chaincode `fbnaudit`, transactional outbox + SHA-256 hash chain | [blockchain/](blockchain/) |
| Ops | Docker Compose, Prometheus, Grafana, Jenkins, GitHub Actions, SonarQube, Trivy | [docker-compose.yml](docker-compose.yml), [infra/](infra/) |
| Tests | JUnit 5, Mockito, Testcontainers, Playwright, Go tests, API smoke script | see [Testing](#testing) |

**Design:** warm two-colour theme with coral for primary actions and sage for secondary ones, on warm paper (light) or
warm stone (dark). It uses the Outfit and Reenie Beanie fonts, self-hosted. Web and mobile share the palette.

**Running on a Mac:** see [RUN_MAC.md](RUN_MAC.md) for step-by-step Apple Silicon instructions.
**Build status and known gaps:** see [DEVELOPMENT_PROGRESS.md](DEVELOPMENT_PROGRESS.md).

| Document | What it is for |
|---|---|
| [START_STOP.md](START_STOP.md) | Step-by-step commands to start and stop everything (light mode ~1 GB, or full mode with monitoring) |
| [PROJECT_INFO.md](PROJECT_INFO.md) | Plain-English project explanation, tech stack by function, secret names (no values) |
| [DEPLOY_PROJECT.md](DEPLOY_PROJECT.md) | Step-by-step free deployment: Vercel, Render, Neon, Upstash, Supabase Storage, Expo EAS (all free, no card) |
| [MANUAL_TEST_CASES.md](MANUAL_TEST_CASES.md) | Hand-run test cases for every module |
| [MONITORING_LINKS.md](MONITORING_LINKS.md) | Every local URL (app, Swagger, actuator, Prometheus, Grafana, MinIO, Jenkins…) and why each DevOps tool is used |

**Languages:** the website has an **English / मराठी** switch in every navbar (saved per browser).
**Photos:** services and businesses have photo galleries. Demo photos come from Wikimedia Commons (CC / public domain), with credit and source links; admins can edit galleries (https links only).

## Quick start (Docker, everything)

```bash
scripts/generate-env.sh --demo     # writes .env with random secrets; --demo = fictional seed data + demo logins
docker compose up -d --build
```

| What | URL |
|---|---|
| Web app | http://localhost:3000 |
| API | http://localhost:8080 |
| Swagger UI | http://localhost:8080/swagger-ui/index.html |
| Health / metrics | http://localhost:8080/actuator/health, `/actuator/prometheus` (port 9095 when the backend runs locally with the `dev` profile) |
| Grafana (dashboard "FBN Backend") | http://localhost:3001 (admin password is `GRAFANA_ADMIN_PASSWORD` in `.env`) |
| Prometheus | http://localhost:9090 |
| MinIO console | http://localhost:9001 (user `MINIO_ACCESS_KEY` / password `MINIO_SECRET_KEY` from `.env`) |
| PostgreSQL | localhost:5432 (5433 if `generate-env.sh` found 5432 busy) |

MinIO no longer publishes Docker images, so Compose builds the MinIO server from its official source
([infra/minio/Dockerfile](infra/minio/Dockerfile)); the first `up --build` takes a few extra minutes.

For a real install, run `scripts/generate-env.sh` without `--demo`. Then set `BOOTSTRAP_ADMIN_EMAIL` and
`BOOTSTRAP_ADMIN_PASSWORD` in `.env`. That creates the first Super Admin once; remove the password from `.env` after
the first login.

## Demo data and accounts (fictional)

With `SEED_DEMO_DATA=true`, or the backend's `dev` profile, an empty database is seeded with clearly labelled
fictional records. Names end in "(Demo)" and emails use the reserved `@fbn-demo.local` domain.

When you run it on your own machine, every demo account uses the local password **`Demo@1234`**. On a public deployment, set a private `DEMO_PASSWORD` (see [DEPLOY_PROJECT.md](DEPLOY_PROJECT.md)); the local password then no longer works there.

| Email | Roles |
|---|---|
| `superadmin@fbn-demo.local` | Super Admin |
| `admin@fbn-demo.local` | Admin |
| `accountant@fbn-demo.local`, `accountant2@fbn-demo.local` | Accountant (two of them, for maker-checker) |
| `f1@fbn-demo.local`, `f2@fbn-demo.local`, `f3@fbn-demo.local`, `f4@fbn-demo.local` | Shareholders F1–F4 (₹2L / ₹3L / ₹1L / ₹4L, giving 20 / 30 / 10 / 40 %). F3 is also a worker. |
| `worker1@fbn-demo.local` … `worker9@fbn-demo.local` | Workers |
| `customer1@fbn-demo.local` … `customer10@fbn-demo.local` | Customers |

Seeded records:

- 5 businesses, each approved by a weighted vote
- 10 assets
- 15 services
- 10 workers
- 10 customers
- 20 bookings
- expenses, attendance and salaries
- approvals and votes
- complaints
- one monthly closing

Never enable demo data in production. The demo-account buttons on the login screens are hidden unless you set `NEXT_PUBLIC_SHOW_DEMO_LOGINS=true` / `EXPO_PUBLIC_SHOW_DEMO_LOGINS=true` for local development.

## Modules

| # | Module | Backend package (`com.fbn.*`) |
|---|---|---|
| 1 | Auth: JWT access + rotating refresh tokens, BCrypt, lockout, sessions, activation, reset, rate limits | `security`, `auth` |
| 2 | Users and RBAC: six roles, multi-role users with a role switcher | `user` |
| 3 | Company profile | `company` |
| 4 | Shareholders, investments, share allotment, transfers, exits, effective-dated cap table | `shareholder` |
| 5 | Business proposals, discussion, weighted voting, configurable approval policies | `approval`, `business` |
| 6 | Services with 7 pricing models | `catalog` |
| 7 | Assets, maintenance, capacity | `asset` |
| 8 | Availability calendar (green / yellow / red / grey) | `catalog` (web page `/services/[id]`) |
| 9 | Bookings with row locking against overbooking; quotes and the full lifecycle | `booking` |
| 10 | Payments: offline, online (sandbox or Razorpay with signature check and webhook), idempotency keys | `booking` (PaymentService) |
| 11 | Workers, attendance, assignments, leave | `worker` |
| 12 | Salary with 6 models and maker-checker approval and payment | `salary` |
| 13 | Double-entry ledger: immutable posted journals, corrections by reversal, DB-level balance triggers | `finance` |
| 14 | Expenses with approval | `finance` (ExpenseService) |
| 15 | Financial statements: P&L, balance sheet, trial balance, cash flow | `finance` |
| 16 | Bank / UPI reconciliation | `finance` |
| 17 | Monthly closing: scheduled 1st of month at 18:00 IST, idempotent | `closing` |
| 18 | Profit distribution: verification, legal check, vote, payout | `distribution` |
| 19 | Documents: MinIO or local storage, versions, SHA-256 verification, e-signature records | `document` |
| 20 | Complaints | `support` |
| 21 | Refunds | `support` |
| 22 | Notifications: in-app, live via SSE, email and SMS hooks, reminders | `notification` |
| 23 | Audit log | `audit` |
| 24 | Blockchain audit trail: outbox, hash chain, Fabric publisher, verification | `blockchain` |
| 25 | Reports (CSV / PDF) and role dashboards | `report` |

## Security model

- **Secrets** come from the environment only. `.env.example` holds placeholders. The `dev` profile carries
  development-only keys and must not be used in production.
- **Personal data:** PAN and bank account numbers are encrypted at rest with AES-GCM using `DATA_ENCRYPTION_KEY`,
  and the APIs show them masked.
- **Financial data** is served only to authenticated users with the right role:
  - Shareholders see company-level figures and their own holdings.
  - Workers see only their own pay.
  - Customers see only their own bookings.
- **Public endpoints** (`/api/public/**`) return only the service catalogue and availability.
- **On-chain data** is limited to hashes and minimal non-sensitive metadata. No names, contact or bank details,
  passwords or documents go on-chain.
- **Blockchain status:** a record shows as *confirmed* only after a VALID Fabric commit. With `BLOCKCHAIN_MODE=disabled`
  (the default), the UI says so plainly.
- **Accounting integrity:** posted journals are immutable (a DB trigger enforces it), and every change is audited.

## Testing

| Suite | Command | Needs |
|---|---|---|
| Backend unit + integration (Testcontainers PostgreSQL) | `cd backend && ./mvnw test` | Docker running |
| API smoke test (45 checks against a seeded backend) | `python3 scripts/smoke_test.py` | backend on :8080 with demo data |
| Web lint / types / build | `cd web && npm run lint && npm run typecheck && npm run build` | — |
| Web end-to-end (Playwright, 19 tests) | `cd web && npx playwright install chromium && npm run test:e2e` | web on :3000 and backend with demo data (`E2E_BASE_URL` to override) |
| Mobile lint / types | `cd mobile && npm run lint && npm run typecheck` | — |
| Chaincode | `docker run --rm -v "$PWD/blockchain/chaincode/fbnaudit":/src -w /src golang:1.24-alpine go test ./...` | Docker |

CI runs all of these:

- **GitHub Actions:** [.github/workflows/ci.yml](.github/workflows/ci.yml), including the e2e job, Docker builds and
  Trivy scans.
- **Jenkins:** [Jenkinsfile](Jenkinsfile).
- **SonarQube** runs when `SONAR_TOKEN` and `SONAR_HOST_URL` (GitHub) or `SONAR_ENABLED=true` (Jenkins) are configured.

## External configuration (not needed for the demo)

| Feature | Configure |
|---|---|
| Real online payments | `PAYMENT_GATEWAY=razorpay`, `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET`. Point the Razorpay webhook to `/api/payments/webhook/razorpay`. Mobile live checkout additionally needs the Razorpay React Native SDK in a development build; until then the app sends users to the web for live payments (sandbox works in the app). |
| Email | `EMAIL_ENABLED=true` plus the `SMTP_*` variables |
| SMS | `SMS_ENABLED=true` and `SMS_WEBHOOK_URL` (your SMS provider's HTTP endpoint) |
| Hyperledger Fabric | `blockchain/network/start-fabric.sh`, then `BLOCKCHAIN_MODE=fabric` with the variables it writes to `blockchain/network/fabric.env` (see [blockchain/README.md](blockchain/README.md)) |
| SonarQube / Trivy in CI | Repository secrets `SONAR_TOKEN` and `SONAR_HOST_URL`, or a Jenkins SonarQube server named `SonarQube` |
| HTTPS / domain | Put a TLS-terminating reverse proxy in front of web and API. Set `FRONTEND_URL`, `CORS_ALLOWED_ORIGINS` and `PUBLIC_API_URL` to the public URLs. Restrict `/actuator/prometheus` to the monitoring network. |
