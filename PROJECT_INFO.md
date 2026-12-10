# Friends Business Network: Project Information

This file explains the project in simple English, so you can describe it in a job interview.

---

## 1. "Tell me about this project?" (short answer)

> **Friends Business Network** is a full-stack web and mobile application for a small rural services company owned by a group of friends in Maharashtra.
>
> Customers can **book local services** online: tractor hire, tents, catering, generators, water tankers and chairs. They see a **colour-coded availability calendar** and pay online or in cash.
>
> Behind the scenes, the app runs the **whole company**:
> - **Shareholders** vote on big decisions, with votes weighted by their shares.
> - **Workers** mark attendance and get their salaries calculated.
> - **Accountants** get double-entry bookkeeping with monthly closing.
> - Every important action is written to a **tamper-evident audit log**, which can optionally be anchored on **Hyperledger Fabric** blockchain.
>
> I built it with **Next.js** (web), **React Native / Expo** (mobile), **Spring Boot + Java 21** (backend API), **PostgreSQL**, **Redis** and **MinIO**. It is packaged with **Docker** and has **CI/CD** with Jenkins and GitHub Actions, plus **Prometheus and Grafana** for monitoring. The UI is available in **English and Marathi**, because the users are Marathi-speaking people.

### Even shorter (30-second version)

> It is a booking + company-management platform for a friends-owned rural services business. Customers book tractors, tents and catering with a live calendar. Owners vote on decisions, workers get fair salaries, and every rupee is recorded in a proper ledger with an audit trail. The stack is Spring Boot, PostgreSQL, Next.js and React Native, with Docker, CI/CD and monitoring. It supports English and Marathi.

### Problems it solves

| Problem in a small friends-owned business | What the app does |
|---|---|
| Double booking of the same tractor or tent | The calendar checks stock and blocks overbooking |
| "Who decided this?" fights between partners | Weighted shareholder voting with full history |
| Hand-written accounts that nobody trusts | Balanced journal entries that cannot be edited (only reversed) |
| Unfair or unclear worker pay | Six salary models based on verified attendance and work |
| Someone secretly changing records | Hash-chained audit log, optional blockchain anchoring |
| Users who are more comfortable in Marathi | One-click English / मराठी switch |

---

## 2. Main features (25 modules, grouped)

1. **Login and roles**: one account can hold several roles, such as Super Admin, Admin, Accountant, Shareholder, Worker and Customer. It uses JWT login, refresh tokens, password reset and session list.
2. **Company and shareholders**: share capital, share allotments, certificates, ownership percentages.
3. **Approvals and voting**: proposals need an 80% weighted vote (configurable). Votes are final and recorded.
4. **Businesses**: a new business line starts as a proposal. After the vote passes, an admin establishes it.
5. **Services and pricing**: 7 pricing models (hourly, half-day, full-day, per trip, per event, per quantity, custom quote).
6. **Assets**: tractors, tents and generators, with quantity tracking.
7. **Bookings**: availability calendar (green / yellow / red / grey), quotes, booking, confirm, start, complete.
8. **Payments**: Razorpay (sandbox in this project), plus cash, UPI and bank records. Every payment posts to the ledger.
9. **Refunds**: one person requests and a different person approves (maker-checker).
10. **Workers, attendance and work logs**: check-in / check-out, admin verification.
11. **Salaries**: 6 models (monthly, daily, hourly, per trip, per event, commission). Nobody approves their own salary.
12. **Accounting**: chart of accounts, double-entry journal, expenses, reconciliation.
13. **Financial statements**: profit & loss, balance sheet, trial balance.
14. **Monthly closing**: runs automatically on the 1st of each month.
15. **Profit distribution**: dividends split by shareholding, after a vote.
16. **Documents**: upload and store files in MinIO (S3-compatible storage).
17. **Complaints**: open → in progress → resolved, with history.
18. **Notifications**: live in-app updates (Server-Sent Events), plus optional email and SMS.
19. **Reports and dashboards**: charts for each role.
20. **Audit log**: who changed what, when, and from which IP address.
21. **Blockchain audit**: only hashes go on Hyperledger Fabric, never personal data.
22. **Service photos**: each service and business has a photo gallery with credits. Admins can edit it.
23. **English / Marathi language switch.**
24. **Mobile app** for customers, workers and shareholders.
25. **DevOps**: Docker, CI/CD, code quality, security scanning and monitoring.

---

## 3. Technology stack: what is used for which job

### Frontend (website)

| Technology | Used for |
|---|---|
| **Next.js 16** (React, TypeScript) | The website and dashboards. Pages live in `web/src/app`. |
| **Tailwind CSS** | Styling: colours, spacing, light and dark mode. |
| **shadcn/ui** (Base UI) | Ready-made accessible components: buttons, dialogs, tables. |
| **Recharts** | Charts on dashboards (revenue vs expenses, and so on). |
| **FullCalendar** | The booking availability calendar. |
| **Axios** | Calling the backend API, with automatic token refresh. |
| **next-themes** | Light / dark / system theme switch. |
| **Custom i18n** (`web/src/lib/i18n.tsx`, `i18n-mr.ts`) | English ↔ Marathi switch, saved in the browser. |
| **Playwright** | End-to-end browser tests. |

### Mobile app

| Technology | Used for |
|---|---|
| **Expo (React Native)** | Android/iOS app from one TypeScript codebase. |
| **React Navigation** | Screens and bottom tabs per role. |
| **expo-secure-store** | Storing login tokens safely on the phone. |

### Backend (API server)

| Technology | Used for |
|---|---|
| **Java 21 + Spring Boot 3.5** | The REST API and all business rules. |
| **Spring Security + JWT** | Login, roles and permission checks (`@PreAuthorize`). |
| **Spring Data JPA / Hibernate** | Reading and writing the database. |
| **Flyway** | Database version control (migrations `V1` … `V9`). |
| **Bean Validation** | Checking request data (required fields, sizes, formats). |
| **springdoc / Swagger UI** | Interactive API documentation. |
| **Maven** | Build tool and dependency management. |
| **JUnit 5, Mockito, Testcontainers** | Unit tests and integration tests against a real PostgreSQL in Docker. |

### Data and storage

| Technology | Used for |
|---|---|
| **PostgreSQL** | Main database: users, bookings, ledger and everything else. |
| **Redis** | Rate limiting, such as limiting login attempts per minute. |
| **MinIO** / **Supabase Storage** | File storage for documents and invoices: MinIO on the Mac, Supabase Storage when deployed online. |
| **AES-256-GCM encryption** (`DATA_ENCRYPTION_KEY`) | Encrypts sensitive fields such as bank account numbers in the database. |

### Blockchain

| Technology | Used for |
|---|---|
| **Hyperledger Fabric** (optional, `BLOCKCHAIN_MODE=fabric`) | Stores **only hashes** of important events, which proves records were not changed. Personal data, passwords, bank details and documents are **never** put on the blockchain. Turned off by default (`disabled`). |

### DevOps and monitoring

| Tool | Why it is used |
|---|---|
| **Docker / Docker Compose** | Runs the whole system (database, API, web, monitoring) with one command. |
| **Jenkins** (`Jenkinsfile`) | CI/CD pipeline: build, test, scan, then build images. |
| **GitHub Actions** (`.github/workflows/ci.yml`) | The same CI checks on every push / pull request. |
| **SonarQube** (`sonar-project.properties`) | Code quality: bugs, code smells, test coverage. |
| **Trivy** (`trivy.yaml`) | Security scan of dependencies and Docker images. |
| **Prometheus** | Collects metrics from the API: requests, errors, response time, JVM memory. |
| **Grafana** | Dashboards and charts of those metrics. |
| **Spring Boot Actuator** | Exposes health and metrics endpoints for Prometheus. |

More detail: [MONITORING_LINKS.md](MONITORING_LINKS.md).

---

## 4. Secrets and API keys used in this project

> **Important:** this list gives **names only**. No real secret value is written in this file or committed to the code.
> Real values go in a local `.env` file (git-ignored) or in the hosting platform's "Environment Variables" screen. Template: [.env.example](.env.example).

| Secret / key name | What it is for | Where you get it |
|---|---|---|
| `JWT_SECRET` | Signs login tokens. If it leaks, someone could fake logins. | Generate it: `openssl rand -base64 48` |
| `DATA_ENCRYPTION_KEY` | AES key that encrypts sensitive database fields. | Generate it: `openssl rand -base64 32` |
| `DB_USERNAME`, `DB_PASSWORD` (+ `DB_URL`) | PostgreSQL login. | Your database (local or Neon / Supabase) |
| `REDIS_PASSWORD` (+ `REDIS_HOST`, `REDIS_PORT`) | Redis login. | Local Redis or Upstash |
| `MINIO_ACCESS_KEY`, `MINIO_SECRET_KEY` (+ `MINIO_ENDPOINT`, `MINIO_BUCKET`) | File storage login when running locally with MinIO. | Local MinIO (dev defaults in `docker-compose.dev.yml`) |
| `SUPABASE_URL`, `SUPABASE_SERVICE_KEY` (+ `STORAGE_PROVIDER=supabase`, `STORAGE_BUCKET`) | File storage online (free, no card). The service key is **server-only**. | Supabase → Project Settings → API Keys |
| `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET` | Online payments. | Razorpay dashboard (test mode first) |
| `SMTP_HOST`, `SMTP_USERNAME`, `SMTP_PASSWORD` | Sending emails (password reset, notifications). | Any SMTP provider (optional) |
| `SMS_WEBHOOK_URL` | Sending SMS through a provider's webhook. | SMS provider (optional) |
| `BOOTSTRAP_ADMIN_EMAIL`, `BOOTSTRAP_ADMIN_PASSWORD` | Creates the first Super Admin on a fresh real install. | You choose them, and remove them after first login |
| `GRAFANA_ADMIN_USER`, `GRAFANA_ADMIN_PASSWORD` | Grafana login. | You choose them |
| `SONAR_TOKEN` | Lets CI upload results to SonarQube. | SonarQube → My Account → Security |
| `FABRIC_*` (cert / key paths) | Hyperledger Fabric identity, only if the blockchain is enabled. | Your Fabric network |
| `NEXT_PUBLIC_API_URL` | Backend URL used by the website. **This is not a secret.** It is public by design. | Your backend URL |
| `EXPO_PUBLIC_API_URL` | Backend URL used by the mobile app. **This is not a secret.** | Your backend URL |

**Current status of external keys:**
- **No paid or third-party API keys are in use.** Payments run in **sandbox mode** (`PAYMENT_GATEWAY=sandbox`), which simulates Razorpay without real money. Email and SMS are off by default.
- **Service photos** are public images from **Wikimedia Commons** (CC / public-domain licences). Each one is credited with the photographer and licence, plus a link to the source page. No API key is needed to show them.
- The **dev-only** passwords in `docker-compose.dev.yml` and `RUN_MAC.md` are local development defaults. They are not production secrets and must be replaced for any real deployment.

---

## 5. Security decisions (good interview talking points)

- Passwords are hashed with **BCrypt** and never stored in plain text.
- Login has **rate limiting** through Redis, plus account lockout after repeated failures.
- **Role-based access**: every API checks the user's role on the server, not only in the UI.
- **Maker-checker**: the person who requests a refund or salary cannot approve it.
- The **ledger cannot be edited**: a database trigger blocks updates. Mistakes are fixed with a reversing entry.
- **Audit log** with a hash chain: changing an old record breaks the chain and is detected.
- **Blockchain stores only hashes**: no personal or financial data is stored there.
- Public APIs (`/api/public/...`) return **no private financial data**.
- Secrets come only from environment variables. `.env` is git-ignored and `.env.example` holds placeholders.
- Demo data is **fictional** and every record is labelled "(Demo)".

---

## 6. Project folders

| Folder | Contents |
|---|---|
| `backend/` | Spring Boot API (Java). `src/main/resources/db/migration` holds the database migrations. |
| `web/` | Next.js website. |
| `mobile/` | Expo React Native app. |
| `blockchain/` | Hyperledger Fabric chaincode and notes. |
| `infra/` | Prometheus, Grafana and MinIO configuration. |
| `scripts/` | Helper scripts: reset DB, generate `.env`, smoke test. |
| `docker-compose.yml` | Full stack. `docker-compose.dev.yml` runs only dev helpers. |
| `Jenkinsfile`, `.github/workflows/` | CI/CD pipelines. |

Related documents:
- [README.md](README.md)
- [RUN_MAC.md](RUN_MAC.md) (run locally)
- [DEPLOY_PROJECT.md](DEPLOY_PROJECT.md) (put it online)
- [MANUAL_TEST_CASES.md](MANUAL_TEST_CASES.md) (try every feature)
- [MONITORING_LINKS.md](MONITORING_LINKS.md) (all URLs and tools)
- [DEVELOPMENT_PROGRESS.md](DEVELOPMENT_PROGRESS.md)
