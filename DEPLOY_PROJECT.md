# Deploy Friends Business Network online (free platforms)

This guide puts the project on the internet using **free tiers only**, step by step. It is written for a student budget of **₹0**: every service below has a free plan that needs **no credit card**, and nothing here costs money. Where a provider *might* still ask for a card, the step says so and tells you what to do.

No server administration is needed.

| Part | Runs locally on | Free platform used online | Why this one |
|---|---|---|---|
| Website (Next.js) | `web/`, port 3000 | **Vercel** (Hobby) | Made by the Next.js team, zero config |
| Backend API (Spring Boot) | `backend/`, port 8080 | **Render** (Free web service, Docker) | Runs our existing `backend/Dockerfile` |
| Database (PostgreSQL) | Homebrew / Docker | **Neon** (Free) | Serverless Postgres, no credit card |
| Redis (rate limiting) | Docker | **Upstash Redis** (Free) | Serverless Redis with TLS |
| File storage (MinIO) | Docker | **Supabase Storage** (Free) | No credit card; the backend has a built-in `supabase` storage mode |
| Blockchain (Fabric) | optional | **Keep disabled** | No free managed Fabric exists |
| Monitoring | Prometheus + Grafana | Render logs/metrics (free, built in) | See step 9 |
| Mobile app | Expo | **Expo EAS** (Free plan) | Builds an Android APK in the cloud |

> **Free-tier limits change often.** The numbers below were checked in December 2026 from the providers' own pages. Check each pricing page before relying on them.
> - **Render Free:** spins down after **15 minutes without traffic**, and the next request takes about **1 minute** to wake it. 750 free instance hours per month per workspace.
> - **Neon Free:** 1 GB storage per project, 100 CU-hours per month. Scales to zero after 5 minutes idle.
> - **Upstash Free:** 500K commands per month, about 256 MB.
> - **Supabase Free:** 1 GB file storage, 5 GB egress, 2 active projects. **A free project is paused after 7 days without activity**; restore it with one click in the Supabase dashboard (your files are kept).
> - **Vercel Hobby:** free for personal / non-commercial projects, which is what a student portfolio is.
>
> **How to make sure you never pay:**
> - Never click **Upgrade**, **Pro** or **Add payment method** on any of these sites. The free plans work without them.
> - Free plans here **stop or pause** when a limit is reached; they don't charge you automatically (as of December 2026).
> - Keep `PAYMENT_GATEWAY=sandbox`: payments are simulated, no real money moves.
>
> Free tiers are fine for a **portfolio demo**. A real company with real customer data would later need paid plans and backups. That is not needed for your project.

---

## Step 0: Before you start

1. **Put the code on GitHub (private repo).** This folder is not a Git repository yet.
   ```bash
   cd ~/Desktop/Friend_Project
   git init
   git add .
   git status            # CHECK: no .env file, no secrets, no node_modules / target in the list
   git commit -m "Friends Business Network"
   # create an empty PRIVATE repo on github.com, then:
   git remote add origin https://github.com/<you>/friends-business-network.git
   git push -u origin main
   ```
   `.gitignore` already excludes `.env`, `node_modules`, `target`, `.next` and uploads.

2. **Generate the two required secrets** and keep them in a password manager:
   ```bash
   openssl rand -base64 48   # → JWT_SECRET
   openssl rand -base64 32   # → DATA_ENCRYPTION_KEY (must stay the same forever, or encrypted data can't be read)
   ```

3. Create free accounts on **Neon**, **Upstash**, **Supabase**, **Render**, **Vercel** (and **Expo** for mobile). Signing in with GitHub is easiest, and none of them needs a card for the free plan.
4. **Student tip:** the free **GitHub Student Developer Pack** (education.github.com/pack, verify with your college ID or college email) gives extra free tools and credits. It's not required for this guide.

---

## Step 1: Database on Neon (PostgreSQL)

1. In Neon, click **New Project**. Pick region **AWS Asia Pacific (Singapore)**, which is closest to Maharashtra, and Postgres 17.
2. Open **Connection details** and choose **Java (JDBC)**. You get something like:
   ```
   jdbc:postgresql://ep-xxxx.ap-southeast-1.aws.neon.tech/neondb?sslmode=require
   ```
3. Note three values:
   - `DB_URL`: the JDBC URL above, with `?sslmode=require`
   - `DB_USERNAME`: for example `neondb_owner`
   - `DB_PASSWORD`: shown once; copy it

You don't need to create tables. **Flyway creates them automatically** (`V1` … `V9`) the first time the backend starts.

---

## Step 2: Redis on Upstash

1. In Upstash, click **Create Database** → Redis. Pick region **ap-southeast-1 (Singapore)** and turn **TLS on** (default).
2. Note:
   - `REDIS_HOST`: for example `apt-xxx-12345.upstash.io`
   - `REDIS_PORT`: `6379`
   - `REDIS_PASSWORD`: the token / password
3. Upstash requires TLS, so you will also set `SPRING_DATA_REDIS_SSL_ENABLED=true` on Render. Spring Boot reads it automatically.

---

## Step 3: File storage on Supabase Storage (replaces MinIO, no card)

Uploaded documents and invoices need a safe place, because Render's free disk is wiped on every restart.

1. Go to **supabase.com** → **Start your project** → sign in with GitHub. **No card is asked for the Free plan.**
2. Click **New project**:
   - **Name:** `fbn-storage`
   - **Database password:** click **Generate** (you won't use this database; we use Neon. Just save it.)
   - **Region:** **Southeast Asia (Singapore)**
   - Plan: **Free** → **Create new project** (takes about 1–2 minutes)
3. Create the bucket: left menu **Storage** → **New bucket**
   - **Name:** `fbn-documents`
   - **Public bucket:** leave **OFF** (documents must stay private)
   - **Create**
4. Get the two values the backend needs: left menu **Project Settings** (gear icon)
   - **Data API** (or **API**) → copy the **Project URL**, e.g. `https://abcdefghijkl.supabase.co`
   - **API Keys** → copy the **secret** key (starts with `sb_secret_…`). On older screens it's called **service_role** (under "Legacy API keys", a long `eyJ…` value). Either one works.
5. You will paste them on Render in Step 4:

   | Render variable | Value |
   |---|---|
   | `STORAGE_PROVIDER` | `supabase` |
   | `SUPABASE_URL` | the Project URL (with `https://`, no `/` at the end) |
   | `SUPABASE_SERVICE_KEY` | the **secret** / **service_role** key |
   | `STORAGE_BUCKET` | `fbn-documents` |

> ⚠️ The **secret / service_role key** gives full access to your Supabase project. Put it **only on Render**, never in Vercel, never in the website or mobile app, and never in GitHub. (The "publishable" / "anon" key is not needed at all.)
>
> **Paused project?** If nobody uses the app for 7 days, Supabase pauses the free project and document uploads/downloads stop working. Open the Supabase dashboard → your project → **Restore project**. Files are not deleted.

> Service **photos** are external `https://` links (Wikimedia Commons), so they don't use Supabase Storage at all.

---

## Step 4: Backend API on Render (Docker)

1. In Render, click **New** → **Web Service** → connect your GitHub repo.
2. Settings:
   - **Language / Runtime:** Docker
   - **Root Directory:** `backend`
   - **Dockerfile Path:** `./Dockerfile`
   - **Region:** Singapore
   - **Instance type:** Free
   - **Health Check Path:** `/actuator/health`
3. **Environment variables.** Add these under **Environment**. Never put them in code.

   | Name | Value |
   |---|---|
   | `SERVER_PORT` | `8080` |
   | `DB_URL` | from Neon (with `?sslmode=require`) |
   | `DB_USERNAME` / `DB_PASSWORD` | from Neon |
   | `DB_POOL_SIZE` | `5` (free databases allow few connections) |
   | `REDIS_HOST` / `REDIS_PORT` / `REDIS_PASSWORD` | from Upstash |
   | `SPRING_DATA_REDIS_SSL_ENABLED` | `true` |
   | `JWT_SECRET` | from step 0 |
   | `DATA_ENCRYPTION_KEY` | from step 0 |
   | `STORAGE_PROVIDER` | `supabase` |
   | `SUPABASE_URL` / `SUPABASE_SERVICE_KEY` | from Supabase (step 3) |
   | `STORAGE_BUCKET` | `fbn-documents` |
   | `FRONTEND_URL` | `https://<your-app>.vercel.app` (fill in after step 5) |
   | `CORS_ALLOWED_ORIGINS` | `https://<your-app>.vercel.app` |
   | `PAYMENT_GATEWAY` | `sandbox` (switch to `razorpay` only with real keys) |
   | `BLOCKCHAIN_MODE` | `disabled` |
   | `MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE` | `health,info` (hides `/actuator/prometheus` from the public internet) |
   | **Choose ONE:** | |
   | `SEED_DEMO_DATA` | `true` for a **portfolio demo** with fictional "(Demo)" data |
   | `DEMO_PASSWORD` | a **private** password for all demo accounts (8–72 characters, letters and numbers). Replaces the public local password `Demo@1234` on the live site. |
   | *or* `BOOTSTRAP_ADMIN_EMAIL`, `BOOTSTRAP_ADMIN_PASSWORD`, `BOOTSTRAP_ADMIN_NAME` | for a **real** install: creates your first Super Admin. Keep `SEED_DEMO_DATA=false`. |

4. Click **Create Web Service**. The first Docker build takes several minutes. In the **Logs** you should see:
   ```
   Successfully applied 9 migrations ... now at version v9
   Started FbnApplication
   ```
5. Test it in a browser:
   - `https://<backend>.onrender.com/actuator/health` → `{"status":"UP"}`
   - `https://<backend>.onrender.com/api/public/services` → list of services (with photos if demo data is on)
   - `https://<backend>.onrender.com/swagger-ui.html` → API docs

**Free plan things to know:**
- After 15 minutes with no visitors the backend **sleeps**. The first visit then takes about a minute.
- While it sleeps, **scheduled jobs don't run**: automatic monthly closing on the 1st, and daily reminders. Run monthly closing by hand from the *Monthly closing* page when you need it.
- The disk is temporary. That is why files go to Supabase Storage (step 3), not to local storage.
- **Card prompt:** Render's free web services are advertised as needing no card, but Render sometimes asks new accounts to verify a card as an anti-fraud check. If that happens and you don't want to add one, stop there and ask for an alternative. Don't upgrade to a paid instance.

---

## Step 5: Website on Vercel

1. In Vercel, click **Add New** → **Project** → import the same GitHub repo.
2. Settings:
   - **Root Directory:** `web`
   - **Framework preset:** Next.js (auto-detected)
   - **Environment Variables:**
     - `NEXT_PUBLIC_API_URL` = `https://<backend>.onrender.com` (no trailing slash)
     - `NEXT_PUBLIC_SHOW_DEMO_LOGINS` = `false` (keep the demo-account buttons hidden on the public site; leave this variable out, or set it to `false`)
3. Click **Deploy**. You get `https://<your-app>.vercel.app`.
4. Go back to **Render** → set `FRONTEND_URL` and `CORS_ALLOWED_ORIGINS` to that exact URL → **Save** (Render redeploys).
5. Open the site and confirm:
   - The landing page shows services with photos.
   - The **EN / मराठी** button switches the language.
   - Sign in works with a demo account and your private `DEMO_PASSWORD`.

> `NEXT_PUBLIC_*` values are built into the website and are visible to everyone. Never put a secret in a `NEXT_PUBLIC_` variable.
> If you change `NEXT_PUBLIC_API_URL`, **redeploy** on Vercel so the new value is built in.

---

## Step 6: Payments (optional, Razorpay test mode)

1. Create a Razorpay account and open the dashboard in **Test mode** → **API Keys** → generate keys.
2. Add the keys on Render:
   - `PAYMENT_GATEWAY=razorpay`
   - `RAZORPAY_KEY_ID`
   - `RAZORPAY_KEY_SECRET`
3. Create a webhook in Razorpay:
   - URL: `https://<backend>.onrender.com/api/payments/webhook/razorpay`
   - Copy its secret into `RAZORPAY_WEBHOOK_SECRET`.
4. Stay in **Test mode**. It is free and no real money moves. Live mode is only for a real registered business and is not needed for this project.

---

## Step 7: Email (optional)

Use any SMTP service with a free tier, such as Brevo, or Gmail with an App Password for testing. On Render set:
- `EMAIL_ENABLED=true`
- `SMTP_HOST`, `SMTP_PORT=587`, `SMTP_USERNAME`, `SMTP_PASSWORD`
- `EMAIL_FROM`

---

## Step 8: Blockchain (Hyperledger Fabric)

- **Recommended: keep `BLOCKCHAIN_MODE=disabled`.** The app still keeps a **hash-chained audit log in PostgreSQL**, so tampering is still detectable. Fabric only adds an external copy of the hashes.
- No free managed Hyperledger Fabric service exists. Fabric needs several long-running containers (peers, orderer, CA), which free web hosts can't run.
- Running Fabric online would need a virtual machine. Free VM offers (for example Oracle Cloud "Always Free") ask for a **credit card** at sign-up, so this guide skips it. To show Fabric in an interview, run it **on your Mac** with `blockchain/README.md` and explain that production would anchor hashes the same way.
- Whatever you choose: **never put personal data, passwords, bank details or documents on the blockchain.** The code sends only hashes.

---

## Step 9: Monitoring in the cloud

| Need | Free option |
|---|---|
| Is the API up? | Render's health check (step 4) restarts it if `/actuator/health` fails. No extra tool needed. (Avoid "keep-awake" pinging services: they use up Render's free hours.) |
| Logs | Render dashboard → **Logs** |
| CPU / memory | Render dashboard → **Metrics** |
| Prometheus + Grafana dashboards | Run them **on your Mac** (full mode in [START_STOP.md](START_STOP.md)). That's free and is enough to demonstrate monitoring. The online backend keeps `/actuator/prometheus` hidden. |

---

## Step 10: CI/CD

- **GitHub Actions** runs automatically from `.github/workflows/ci.yml` on every push: backend tests, web lint/build, mobile checks, and Trivy scans.
- Add the `SONAR_TOKEN` secret under GitHub → Settings → Secrets and variables → Actions, if you use SonarCloud / SonarQube.
- **Vercel and Render redeploy automatically** when you push to `main`.
- **Jenkins** (`Jenkinsfile`) is for running your own CI server. You don't need it when using GitHub Actions + Vercel + Render.

---

## Step 11: Mobile app (Android APK with Expo EAS)

```bash
cd mobile
npm install -g eas-cli
eas login
# point the app at your live backend
echo 'EXPO_PUBLIC_API_URL=https://<backend>.onrender.com' > .env
echo 'EXPO_PUBLIC_SHOW_DEMO_LOGINS=false' >> .env     # keep the demo buttons hidden in a shared APK
eas build:configure
eas build -p android --profile preview               # produces an installable .apk link
```
Install the APK on an Android phone from the link EAS gives you. That's free. (Publishing on the Google Play Store costs a one-time fee, so skip it; sharing the APK link is enough for a portfolio.)

---

## Step 12: Final checklist

- [ ] `https://<backend>.onrender.com/actuator/health` returns `UP`
- [ ] Website loads, shows services with photos, and the EN / मराठी switch works
- [ ] Sign up, sign in and book a service all work (see [MANUAL_TEST_CASES.md](MANUAL_TEST_CASES.md))
- [ ] No browser console CORS errors (if there are, recheck `CORS_ALLOWED_ORIGINS`)
- [ ] `.env` is **not** in GitHub
- [ ] `SEED_DEMO_DATA=false` and `NEXT_PUBLIC_SHOW_DEMO_LOGINS=false` for real use
- [ ] `BOOTSTRAP_ADMIN_PASSWORD` removed from Render after the first login, and the password changed in the app
- [ ] `/actuator/prometheus` is not public (`MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE=health,info`)

## Troubleshooting

| Symptom | Fix |
|---|---|
| Site says "Services are unavailable" | The backend is asleep (wait about 1 minute and refresh), or `NEXT_PUBLIC_API_URL` is wrong. Redeploy Vercel after fixing it. |
| CORS error in browser console | `CORS_ALLOWED_ORIGINS` on Render must exactly equal the Vercel URL (https, no trailing slash). |
| Backend crashes: "JWT secret" / "encryption key" | `JWT_SECRET` (32+ bytes) or `DATA_ENCRYPTION_KEY` (exactly 32 bytes, base64) is missing or wrong. |
| `Connection refused` to database | `DB_URL` must start with `jdbc:postgresql://` and end with `?sslmode=require`. |
| Redis errors | Set `SPRING_DATA_REDIS_SSL_ENABLED=true` and check host / password. |
| Document upload fails | Check that `STORAGE_PROVIDER=supabase`, `SUPABASE_URL` (https, no trailing `/`), `SUPABASE_SERVICE_KEY` is the **secret/service_role** key (not the publishable/anon one), the bucket `fbn-documents` exists, and the Supabase project is not **paused**. |
| Out of memory on Render Free (512 MB) | Set `JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=70 -XX:+ExitOnOutOfMemoryError` on Render. Don't upgrade. |

Sources for free-tier facts (checked December 2026):
- [Render free](https://render.com/docs/free)
- [Neon plans](https://neon.com/docs/introduction/free-plan)
- [Upstash Redis pricing](https://upstash.com/docs/redis/overall/pricing)
- [Supabase pricing](https://supabase.com/pricing)
- [Supabase Storage docs](https://supabase.com/docs/guides/storage)
