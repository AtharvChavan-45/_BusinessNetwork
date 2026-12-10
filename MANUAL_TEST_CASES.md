# Manual test cases: try every feature yourself

Follow these tests by hand to understand **how the app works**. Each test lists who to log in as, the steps, and what you should see.

## Before you start

1. Start everything as in [RUN_MAC.md](RUN_MAC.md): PostgreSQL, `docker compose -f docker-compose.dev.yml up -d`, the backend with the `dev` profile, and the web app.
2. Open http://localhost:3000.
3. All demo accounts use password **`Demo@1234`**. All demo data is fictional and marked "(Demo)".

| Short name | Email | Roles |
|---|---|---|
| Super Admin | `superadmin@fbn-demo.local` | SUPER_ADMIN |
| Admin | `admin@fbn-demo.local` | ADMIN |
| Accountant | `accountant@fbn-demo.local` | ACCOUNTANT |
| F1 | `f1@fbn-demo.local` | SHAREHOLDER (20%) |
| F3 | `f3@fbn-demo.local` | SHAREHOLDER + WORKER |
| Worker | `worker1@fbn-demo.local` | WORKER |
| Customer | `customer1@fbn-demo.local` | CUSTOMER |

On the login page you can click a demo button to fill in the email and password.
To start again from clean demo data: `scripts/reset-db.sh`, then restart the backend.

Use the **Result** column to tick ✅ / ❌ and write notes.

---

## A. Public website (no login)

| ID | Steps | Expected result | Result |
|---|---|---|---|
| A1 | Open http://localhost:3000 | Landing page with pill navbar, hero text "Book local services, run a fair company together.", service cards **with photos**, "Our businesses" cards with photos, an "In pictures" photo grid with credits, FAQ | |
| A2 | Click each FAQ question | The answer slides open; click again to close it | |
| A3 | Click the moon / sun icon in the navbar | The theme switches between light, dark and system; colours stay readable | |
| A4 | Click **मराठी** in the navbar | Navbar, hero, headings, FAQ and buttons change to Marathi. `<html lang="mr">` (check in browser dev tools). Service names stay as stored (English) | |
| A5 | Reload the page | Marathi is still selected (saved in the browser). Click **EN** to switch back | |
| A6 | Click **Services** | Grid of services, each with a cover photo, business name, price and pricing badge | |
| A7 | Type "tractor" in search | Only the tractor services remain | |
| A8 | Choose a business in the dropdown | Only that business's services show | |
| A9 | Open any service | Title, price and description; **photo gallery** with thumbnails; caption with "Photo: Artist · License · Wikimedia Commons" and a **Source** link | |
| A10 | Click a thumbnail, then the **Source** link | The big photo changes; "Photo 2 of 3" updates. Source opens the Wikimedia Commons page in a new tab | |
| A11 | Look at the calendar on the service page | Days are coloured green (available), yellow (limited), red (fully booked) and grey (past / unavailable), with a legend | |
| A12 | Click a green date while logged out | "Sign in as a customer to see an exact quote and book" with a **Sign in to book** button | |
| A13 | Footer | Says demo records are fictional, and that photos are credited | |

## B. Sign up, login and security

| ID | Steps | Expected result | Result |
|---|---|---|---|
| B1 | **Create account** → fill in name, a new email, a 10-digit mobile, password `Test@1234` → submit | "Your account was created" message | |
| B2 | Sign up again with the same email | Error: email already registered | |
| B3 | Sign up with password `abc` | Validation error about password length / letters + numbers | |
| B4 | Sign in with the new account | You land on the **Customer dashboard** | |
| B5 | Sign out, then sign in with a wrong password 5 times | Error each time; after 5 tries the account is **locked for 15 minutes** | |
| B6 | Open http://localhost:3000/app while logged out | You are redirected to `/login?next=/app` | |
| B7 | **Forgot password?** → enter an email | Neutral message: "If an account exists… a reset link has been sent" (it does not reveal whether the email exists) | |
| B8 | Log in as **F3** → top bar "Dashboard as" dropdown → switch Shareholder ↔ Worker | The menu and dashboard change for each role | |
| B9 | Account menu → **Profile & security** → change name / mobile → save | Saved toast; the new name shows in the account menu | |
| B10 | Profile → **Change password** | Success; other sessions are signed out | |
| B11 | Profile → **Active sessions** → revoke another session | That session disappears from the list | |
| B12 | Log in as **Customer**, then open http://localhost:3000/app/users | No menu entry for it; the API refuses the data (403 / error box). Customers can't see admin pages | |
| B13 | Switch to **मराठी** in the app top bar (or in the mobile menu) | Sidebar groups, menu items, role names, page titles, table headers, status badges and form labels change to Marathi | |

## C. Booking a service (Customer)

| ID | Steps | Expected result | Result |
|---|---|---|---|
| C1 | Log in as **Customer** → **Book a service** → open "Chair rental (Demo)" | Service page with gallery and calendar | |
| C2 | Click a green date → set quantity 50 → **Check price & availability** | Quote: line price, explanation (for example "50 chairs × 1 day × ₹…"), "N of M available", **Total** | |
| C3 | Enter a quantity larger than stock (for example 10000) → check price | "Not available for the selected time" error; booking is blocked (**no overbooking**) | |
| C4 | Use a valid quantity → **Confirm booking** | "Booking created" with a booking number, status badges and a **Pay online** button | |
| C5 | Click **Pay … online** | Sandbox payment completes; the payment status becomes **Paid** | |
| C6 | **My bookings** | The new booking is listed with total, due amount and status | |
| C7 | Open the booking → **Invoice** | A PDF invoice downloads | |
| C8 | Make another booking for a future date → **Cancel** → enter a reason | Status becomes **Cancelled**; the calendar frees the stock again | |
| C9 | Book "Custom stage decoration (Demo)" (custom pricing) | Button says **Request quote**; status "Quote requested"; message that the team will send a quote | |
| C10 | My bookings → **Complain** on a booking → fill in the form | "Complaint submitted"; it appears under **Complaints** | |

## D. Bookings (Admin)

| ID | Steps | Expected result | Result |
|---|---|---|---|
| D1 | Log in as **Admin** → **Bookings** | All bookings, with search and status | |
| D2 | Open the quote-requested booking from C9 → **Set quote** → amount | Status changes to quoted; the customer gets a notification | |
| D3 | Open a pending booking → **Confirm** | Status **Confirmed** | |
| D4 | **Assign worker** → choose Worker 1 | The worker appears under "Assigned workers"; the worker sees the job | |
| D5 | **Record payment** → Cash, amount, reference | "Payment recorded"; the due amount goes down; a ledger entry is posted (check in F2) | |
| D6 | **Start**, then **Complete** the booking | Status changes Started → Completed | |
| D7 | Open a service page while logged in as Admin → book | "Book for customer" dropdown appears; staff can book on behalf of a customer | |

## E. Services, assets, businesses and photos (Admin)

| ID | Steps | Expected result | Result |
|---|---|---|---|
| E1 | **Services & pricing** | Table with a small photo per service, model, price and asset | |
| E2 | **Add service** → choose business, name, pricing type "Per event", rate → save | Shown in the table and on the public Services page (no photo yet: soft placeholder) | |
| E3 | On the new service click **Photos (0)** → **Add photo** → paste an `https://` image URL, a description, a credit → **Save photos** | "Photos saved"; the photo shows in the admin table, the public card and the service gallery | |
| E4 | In the photo editor, enter `http://…` (not https) → save | Error: must be a valid https:// link (also enforced by the server) | |
| E5 | Leave the photo description empty → save | Error: description is required (needed for screen readers) | |
| E6 | Reorder photos with ↑ → save | The first photo becomes the cover everywhere | |
| E7 | **Businesses** → **Photos** on a business → edit → save | The business card on the landing page uses the new first photo | |
| E8 | **Assets** → open a tractor → **Block** dates for maintenance | Those dates show grey / yellow in that service's calendar | |
| E9 | **Edit** a service → set status INACTIVE | It disappears from the public Services page | |
| E10 | Log in as **Customer**: there is no Photos button anywhere; `PUT /api/services/{id}/images` in Swagger with a customer token | 403 Forbidden: only Admin / Super Admin can change photos | |

## F. Accounting (Accountant)

| ID | Steps | Expected result | Result |
|---|---|---|---|
| F1 | Log in as **Accountant** → Dashboard | Revenue, expenses and profit tiles; bar and line charts | |
| F2 | **Journal entries** | Each payment from C5 / D5 has a balanced entry (debits = credits) | |
| F3 | Try to edit a posted journal | Not possible; only a **reverse** action exists (the ledger cannot be edited) | |
| F4 | **Expenses** → add an expense (fuel, ₹2,000, cash) | Expense saved and a journal entry posted | |
| F5 | **Financial statements** → Trial balance | Shows **Balanced** | |
| F6 | Balance sheet / Profit & loss tabs | Balance sheet shows **Balanced**; P&L shows revenue − expenses | |
| F7 | **Reconciliation** | Bank / gateway records matched against the ledger; mismatches highlighted | |
| F8 | **Transactions** | All money movements, searchable | |
| F9 | **Monthly closing** | The previous month is closed (demo); closing again is blocked; closed periods can't be posted into | |
| F10 | **Reports** → choose a report → **CSV** | A CSV file downloads | |

## G. Workers, attendance and salary

| ID | Steps | Expected result | Result |
|---|---|---|---|
| G1 | Log in as **Worker** → Dashboard | Today's jobs, attendance today, estimated earnings | |
| G2 | **Attendance & leave** → **Check in**, later **Check out** | Times recorded, status "Unverified" until an admin verifies | |
| G3 | **Request leave** → dates + reason | "Leave requested"; listed as Pending | |
| G4 | **My work** → **Start** an assigned job → **Submit completed work** (hours / trips) | "Submitted for verification" | |
| G5 | Log in as **Admin** → **Attendance & work** → verify the attendance and work from G2 / G4; approve the leave | Statuses change to Verified / Approved | |
| G6 | **Salaries** → generate salary for the month | Salary calculated from **verified** data only, with breakdown | |
| G7 | Log in as **F3** (shareholder + worker). Try to prepare or approve **F3's own** salary from the Salaries page (as Admin / Accountant this rule also applies to their own worker record) | Blocked: "You cannot prepare your own salary record" / "Workers cannot approve their own salary" | |
| G8 | Log in as **Worker** → **Earnings & salary** | The worker sees only their own pay; no Approve button | |

## H. Shareholders, approvals and voting

| ID | Steps | Expected result | Result |
|---|---|---|---|
| H1 | Log in as **F1** → Dashboard | Shares, ownership %, invested, dividends, company figures, open votes | |
| H2 | **My shareholding** | Certificates, distinctive numbers, investments, history | |
| H3 | **Approvals & votes** → open "Mobile Flour Mill (Demo)" | Progress bar "Needed 80%", list of voters with weight, discussion | |
| H4 | Vote **Approve** with a comment | Your vote is recorded; the approval % increases by your weight; you cannot vote again | |
| H5 | Log in as F2 and F3 and vote Approve until ≥ 80% | Status changes to **Approved** | |
| H6 | **Businesses** → (shareholder) **Propose** a new business | A proposal plus a new approval is created for voting | |
| H7 | After approval, log in as **Admin** → **Establish** the business | A new operating business appears | |
| H8 | **Profit distribution** | Distribution split by shareholding; requires approval before payout | |
| H9 | Log in as **Customer** → try http://localhost:3000/app/approvals | Not available to customers | |

## I. Complaints, refunds and notifications

| ID | Steps | Expected result | Result |
|---|---|---|---|
| I1 | **Admin** → **Complaints** → open the complaint from C10 → **Assign** → comment → mark resolved | History shows each step | |
| I2 | **Customer** → the complaint → **Accept & close** (or **Reopen**) | Status Closed (or Reopened) | |
| I3 | **Customer** → a paid booking → request a refund | Refund status **Requested** | |
| I4 | **Admin** → **Refunds** → **Approve** (a different person than the requester) → **Process** | Approved → Processed; a reversing journal entry is posted | |
| I5 | Bell icon in the top bar | New notifications appear live (no page reload) for bookings, votes and complaints | |
| I6 | **Notifications** → **Mark all read** | The unread count goes to 0 | |

## J. Audit, documents and blockchain

| ID | Steps | Expected result | Result |
|---|---|---|---|
| J1 | **Super Admin** → **Audit log** | Every change (for example `IMAGES_UPDATED` from E3) with user, time, IP, old / new values | |
| J2 | **Documents** → upload a PDF | Stored in MinIO; visible in the MinIO console http://localhost:9001, bucket `fbn-documents` | |
| J3 | **Blockchain audit** | With `BLOCKCHAIN_MODE=disabled` it honestly says the network is disabled | |
| J4 | **Verify local chain** | "Intact —…": the hash chain of audit records has not been changed | |
| J5 | (Optional, advanced) In `psql fbn`, run `UPDATE journal_entries SET description = 'x' WHERE id = (SELECT id FROM journal_entries LIMIT 1);` | Error `FBN_IMMUTABLE: UPDATE on journal_entries is not permitted` | |

## K. Super Admin and settings

| ID | Steps | Expected result | Result |
|---|---|---|---|
| K1 | **Users & roles** → create a user → give roles Worker + Shareholder | The user can log in and switch dashboards | |
| K2 | Suspend a user | That user can no longer log in | |
| K3 | **System settings** → Approval policies → **Edit** a decision type → Required approval % = 75 | Saved and audited; new approvals of that type need 75% | |
| K4 | **Company** | Company details, share capital | |

## L. Mobile app (Expo)

| ID | Steps | Expected result | Result |
|---|---|---|---|
| L1 | `cd mobile && npx expo start` → open in Expo Go (set `EXPO_PUBLIC_API_URL` to your Mac's LAN IP, for example `http://192.168.x.x:8080`) | Login screen with demo account buttons | |
| L2 | Log in as **Customer** → Services | Each service card shows a photo | |
| L3 | Open a service | Swipeable photo gallery with dots and credit ("Source ↗" opens Wikimedia); month calendar; book flow | |
| L4 | Log in as **Worker** → Work tab | Today's jobs, check in / out | |
| L5 | Log in as **F1** → Approvals → vote | Same result as on the web | |
| L6 | Turn phone dark mode on | The app follows the phone theme | |

Note: the mobile app is in **English only** for now. The Marathi switch is on the website.

## M. API and DevOps checks

| ID | Steps | Expected result | Result |
|---|---|---|---|
| M1 | http://[::1]:8080/swagger-ui.html → `POST /api/auth/login` → **Authorize** with the token → call `GET /api/bookings` | JSON response | |
| M2 | `GET /api/public/services` without a token | Works; contains `images` but **no private financial data** (no budgets, no ledger) | |
| M3 | `python3 scripts/smoke_test.py` | Ends with **ALL CHECKS PASSED** | |
| M4 | http://localhost:9090/targets | `fbn-backend` is **UP** | |
| M5 | Grafana http://localhost:3001 → FBN Backend dashboard → click around the app | Request-rate and latency graphs move | |
| M6 | Stop the backend for 2 minutes | Prometheus → Alerts shows **BackendDown** firing | |
| M7 | `cd backend && ./mvnw test` | All tests pass (needs Docker for Testcontainers) | |
| M8 | `cd web && npx playwright test` (with backend + web running) | All e2e tests pass | |
