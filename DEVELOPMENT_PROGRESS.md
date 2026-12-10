# Friends Business Network — Development Progress

Last updated: 2026-12-09

Status key: ✅ done & verified · 🟡 implemented, verification pending · ⏳ not started

## Environment (inspected 2026-12-08)
- Workspace was empty apart from `info.md` (empty) and the Eraser ER diagram (`docs/database.png`) — used as the schema basis.
- Machine: Apple Silicon (arm64), JDK 25 (compiling to Java 21 bytecode), Maven 3.10, Node 26, Homebrew PostgreSQL 17 (running), Docker 29 (arm64). No local Go (chaincode is built/tested in a `golang` container). No local Redis (backend falls back to in-memory rate limiting).
- **Port conflict:** Homebrew Jenkins listens on `127.0.0.1:8080`. The backend also uses 8080 (as required), so `http://127.0.0.1:8080` may reach Jenkins. See RUN_MAC.md for the fix (move Jenkins to 8081).

## Phases
| Phase | Scope | Status |
|---|---|---|
| 1 | Setup, Flyway schema, DB integrity triggers, auth (JWT + rotating refresh tokens, BCrypt, RBAC, lockout, login history, sessions, reset/activation), user admin, audit, SSE notifications, rate limiting | ✅ |
| 2 | Company, shareholders, investments (separate from shares), allotment/transfer workflow with evidence, effective-dated holdings, cap table | ✅ |
| 3 | Business proposals, discussions, weighted voting, configurable policies | ✅ |
| 4 | Services (7 pricing models), assets, availability calendar, bookings with locking | ✅ |
| 5 | Workers, attendance, assignments, leave, salary (6 models, maker-checker) | ✅ |
| 6 | Double-entry accounting, transactions, payments (sandbox + Razorpay + webhook), expenses, reconciliation, corrections | ✅ |
| 7 | Monthly closing (scheduled 1st 18:00 IST, idempotent), distribution workflow | ✅ closing verified · 🟡 distribution (no distributable profit in demo data) |
| 8 | Documents, complaints, refunds | ✅ |
| 9 | Fabric chaincode (Go) + outbox publisher + verification API | ✅ disabled mode + chaincode unit tests · 🟡 live Fabric network not started on this machine |
| — | Reports (CSV/PDF), role dashboards, reminders, demo seeder, admin bootstrap | ✅ |
| 10 | Next.js web app: public site, booking calendar, 45 routes, 6 role dashboards, every module's admin screens | ✅ |
| 11 | Expo mobile app (React Navigation): login, role dashboards, booking + sandbox pay, worker, shareholder votes/holdings, notifications | ✅ lint/types/bundle · 🟡 not run on a simulator/device here |
| 12 | Dockerfiles, docker-compose (Postgres, Redis, MinIO, API, web, Prometheus, Grafana), Jenkinsfile, GitHub Actions, SonarQube, Trivy, Playwright e2e, docs | ✅ see verification below |

## Verified so far
- All Flyway migrations apply cleanly to PostgreSQL 17 (66 tables).
- DB triggers: unbalanced journal rejected at commit; posted journal UPDATE rejected; asset capacity enforced.
- Demo seeder runs end-to-end through the real services on an empty DB (~8 s): 28 users, 4 shareholders (20/30/10/40 %), 5 businesses (each approved by weighted vote), 10 assets (bought via approved ASSET_PURCHASE expenses), 15 services, 10 workers (F3 is also a worker), 10 customers, 20 bookings (5 completed, 9 confirmed, 3 pending, 1 quote, 2 cancelled incl. 1 refunded), 8 operating expenses, 84 attendance rows, 10 salary records, 15 approvals/44 votes, 3 complaints, 1 monthly closing.
- Ledger: Σdebits = Σcredits; trial balance and balance sheet balanced.
- `scripts/smoke_test.py` — 45 HTTP checks pass (logins, multi-role user, 6 dashboards, 7 access-denied cases, cap table, pending votes, exports CSV/PDF, local hash-chain verification, disabled-mode honesty, closing idempotency, calendar RED/YELLOW/GREEN/GREY).
- Chaincode: `go vet` + `go test` pass (incl. cross-language chain-hash test vector).

## Verified in phases 10–12 (2026-12-09)
- Backend: `./mvnw test` → 49 tests, 0 failures (unit + Testcontainers integration: security, booking concurrency, business rules, blockchain publisher).
- Web: `npm run lint`, `npm run typecheck`, `npm run build` (45 routes) clean. Playwright: 19/19 passed against the standalone build + dev backend (public pages, all 6 role dashboards, role switch, dark theme, booking → sandbox payment, balanced statements, shareholder vote, blockchain-disabled honesty + local verify, worker pay, CSV export).
- `scripts/smoke_test.py`: all checks passed after reseed.
- Mobile: `npx expo lint` and `tsc --noEmit` clean; `npx expo export` bundles iOS + Android; every endpoint/field the app reads checked against the running backend (19/19).
- Docker stack (2026-12-09, arm64): `docker compose build` + `up` on a throwaway project with ports remapped (5433/8090/3010 — Homebrew PostgreSQL and Jenkins hold 5432/8080 on this Mac). All 7 services healthy; backend migrated + seeded in ~8 s using Redis and MinIO; `scripts/smoke_test.py` ALL CHECKS PASSED against it with production rate limits; document upload → MinIO → download byte-identical; Prometheus scraping backend (`up`), HTTP histograms present; Grafana provisioned datasource + "FBN Backend" dashboard; Playwright public + role suites 13/13 against the web container (one flaky failure on the first run — dark-mode test — passed on re-run and alone; likely the production 20 logins/min limit). Test stack removed afterwards (`down -v`).
- Not run here: GitHub Actions / Jenkins pipelines themselves (no remote/Jenkins job configured), SonarQube (no server), Trivy (pipeline files written, not executed locally).

## Bugs found in phases 10–12 and fixed
- `minio/minio` (Docker Hub) and `quay.io/minio/minio` are no longer pullable → `infra/minio/Dockerfile` builds MinIO from official source; health check uses `/minio/health/live`.
- Spring Data Redis scanned every JPA repository at startup (noisy log) → Redis repositories disabled (Redis only backs rate limiting).
- Auth rate limiter counted every `/api/auth/**` call (incl. `/me` on each page load) → only credential endpoints (login, signup, refresh, reset, activate, change-password) are strictly limited now; dev profile relaxes the limit for e2e runs.
- Demo seeder paid large expenses/salaries from Cash, driving Cash negative → payouts over ₹2,000 go through the bank account.
- Booking e2e initially used fewer chairs than the service minimum (50) — the app correctly refused; test fixed.

## Bugs found by the seeder and fixed
- `created_at` written as NULL when an entity was inserted and modified in the same flush → all 51 `@CreationTimestamp` columns made non-updatable.
- PER_TRIP bookings multiplied vehicle demand by the number of trips → introduced `PricingCalculator.assetSets` (trips use one set of assets).

## UI refresh (2026-12-09)
- **Theme:** the black/grey shadcn default was replaced by a warm two-colour system, used in web and mobile.
  - Coral `#FFB7B2` for primary actions, with dark text.
  - Sage `#E8EFE8` for secondary actions.
  - Lavender `#EFEDF4` for accents.
  - Light mode: paper `#FDFCF8`. Dark mode: warm stone `#1C1917`, not pure black.
- **Type and shape:** Outfit and Reenie Beanie fonts (self-hosted via @fontsource), pill buttons and inputs, 24 px card radius, soft shadows.
- **Effects:** grain overlay and floating blobs; reveal-on-scroll animations are turned off under prefers-reduced-motion.
- **Landing page rebuilt:**
  - floating pill nav and hero
  - horizontal scroll of live service cards
  - three-screen app illustration, labelled as an illustration
  - tilted "how it works" notes, which replace testimonials so no reviews are invented
  - live businesses, an FAQ accordion, and a call to action without an email form
- **Charts:** a new categorical palette (coral, blue, amber, violet) that passes `validate_palette.js` in light and dark.
- **Default theme** is now light; the toggle still cycles light, dark and system.
- **Verification:** web tsc and eslint clean, build OK, Playwright 19/19 passed. Mobile tsc and expo lint clean.
- **Local monitoring:** `docker-compose.dev.yml` runs MinIO, Redis, Prometheus and Grafana next to the locally run backend. The dev profile serves actuator on port 9095, because Docker containers reach Homebrew Jenkins at `host.docker.internal:8080`. Verified: Prometheus target `fbn-backend` is up, and Grafana, MinIO and Prometheus respond.

## Photos, Marathi and docs (2026-12-10)
- **Photos:**
  - Migration `V9__catalog_images` adds the `catalog_images` table. The backend lives in `com.fbn.media` (`ImageService`, https-only links, alt text required, max 8 per gallery, changes audited as `IMAGES_UPDATED`).
  - `PUT /api/services/{id}/images` and `PUT /api/businesses/{id}/images` (Admin / Super Admin).
  - `DemoImages` attaches credited Wikimedia Commons photos (CC / public domain) to the 15 demo services and 5 demo businesses, only for "(Demo)" rows without a gallery.
  - Photos show on the web landing page, Services list, service gallery and admin tables (photo editor), and on the mobile service list and detail screens.
- **English / मराठी:**
  - `web/src/lib/i18n.tsx` + `i18n-mr.ts`; the switch is in every navbar and saved in localStorage; it sets `<html lang>`.
  - Shared components translate titles, labels, table headers and status badges.
  - Not translated yet: FullCalendar month and weekday names, backend-generated text (price labels, error messages), stored data (service names), and the mobile app (English only).
- **Docs:** PROJECT_INFO.md, DEPLOY_PROJECT.md, MANUAL_TEST_CASES.md, MONITORING_LINKS.md.
- **Verification:**
  - Backend `./mvnw test`: **51/51** (2 new photo tests).
  - Web tsc and eslint clean, build OK, **Playwright 19/19**.
  - Mobile tsc and expo lint clean.
  - Screenshots checked in Marathi (landing page, services, service gallery; all photos load).
- **Environment note:** with the disk 93–94% full, macOS "Optimize Mac Storage" moved ~40,000 `node_modules` files to iCloud, which stalled builds. With the owner's approval, `web/node_modules` and `mobile/node_modules` were deleted and reinstalled with `npm ci` (same lockfile versions).

## Design decisions
- Mobile uses React Navigation (as specified) rather than Expo Router (the template's default). Live Razorpay checkout on mobile needs the native SDK in a development build; until then the app performs sandbox payments and directs live payments to the web.
- Docker Compose requires every secret from `.env` (`${VAR:?}`), never ships defaults; `scripts/generate-env.sh` creates random ones. Demo data and demo-login buttons are off unless explicitly enabled.
- Homebrew Jenkins occupies 127.0.0.1:8080 on this machine; it was left untouched — RUN_MAC.md documents moving it to 8081 or remapping the API port.
- Ownership = recorded, effective-dated `shareholdings` derived from `share_transactions`; investments only create liabilities (share application money / loans) until shares are allotted and recorded with a Board resolution document.
- First issue (no members yet) = subscriber shares; later issues require the SHARE_ALLOTMENT approval vote.
- Voting power snapshotted per approval at record date; tallies done in whole shares.
- Approval thresholds are internal policy; statutory notes shown on every approval; never presented as replacing Companies Act requirements.
- Blockchain: transactional outbox with local SHA-256 hash chain; a record is shown as CONFIRMED only after a VALID Fabric commit. Disabled mode never reports confirmation.
- Monthly closing never pays anyone; distributable profit is capped by accumulated profits; dividends need accounting verification by a different accountant, a legal check + Board resolution, and a weighted shareholder vote.
- Demo activity is dated on the day the seeder runs (bookings must be in the future), except where workflows legitimately accept past dates.
