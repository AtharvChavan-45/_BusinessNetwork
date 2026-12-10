# Start and stop Friends Business Network (step by step)

There are two ways to run the project. Pick one.

| Mode | What runs | Approx. memory | Use it when |
|---|---|---|---|
| **🟢 Light mode (recommended)** | PostgreSQL + backend + website | **~1 GB** | Normal use, demos, testing features |
| **🔵 Full mode** | Light mode + Docker (Redis, MinIO, Prometheus, Grafana) | **~2.5–3 GB** | Only when you want to see monitoring dashboards or MinIO |

Your Mac has 16 GB of RAM. Light mode is gentle on it. **Docker is the heaviest part**, so only start it when you need it, and **quit Docker Desktop completely** when you're done.

> In light mode, the backend works without Redis: it switches to in-memory rate limiting automatically. Uploaded documents are saved in `backend/data/uploads` instead of MinIO.

Use one Terminal window with **separate tabs** (Cmd + T): one for the backend, one for the website.

---

## 🟢 LIGHT MODE: start

### Step 1: Start the database (Tab 1)
```bash
brew services start postgresql@17
```
Check that it's running (the reply should be `accepting connections`):
```bash
pg_isready
```

### Step 2: Start the backend API (Tab 1)
```bash
cd ~/Desktop/Friend_Project/backend
SPRING_PROFILES_ACTIVE=dev java -Xmx512m -jar target/fbn-backend-1.0.0.jar
```
- Wait until you see **`Started FbnApplication`** (about 10 seconds).
- `-Xmx512m` caps the backend at 512 MB of memory so it can't grow bigger.
- Leave this tab open. Its log shows what the backend is doing.

### Step 3: Start the website (Tab 2: press Cmd + T)
```bash
cd ~/Desktop/Friend_Project/web
PORT=3000 HOSTNAME=127.0.0.1 node .next/standalone/server.js
```
Wait until you see **`Ready`**.

### Step 4: Open the app
- Website: **http://localhost:3000**
- Login: `customer1@fbn-demo.local`, password `Demo@1234` (or click a demo button on the login page)

### Step 5: Check it works (optional, Tab 3)
```bash
curl http://localhost:9095/actuator/health
```
It should print `{"status":"UP"}`.

---

## 🟢 LIGHT MODE: stop

1. **Website tab:** press **Ctrl + C**
2. **Backend tab:** press **Ctrl + C**
3. Stop the database:
   ```bash
   brew services stop postgresql@17
   ```

That's it. Nothing keeps running in the background.

---

## 🔵 FULL MODE (with monitoring): start

### Step 1: Start Docker Desktop
Open the **Docker** app from Applications and wait until it says **"Engine running"**.

To limit how much memory Docker can use (recommended, one-time): Docker Desktop → **Settings → Resources** → set **Memory to 2 GB** → **Apply & restart**.

### Step 2: Start the database (Tab 1)
```bash
brew services start postgresql@17
```

### Step 3: Start Redis, MinIO, Prometheus and Grafana (Tab 1)
```bash
cd ~/Desktop/Friend_Project
docker compose -f docker-compose.dev.yml up -d
```
Check that all 4 show **Up**:
```bash
docker compose -f docker-compose.dev.yml ps
```

### Step 4: Start the backend, connected to Redis and MinIO (Tab 1)
```bash
cd ~/Desktop/Friend_Project/backend
SPRING_PROFILES_ACTIVE=dev \
REDIS_PASSWORD=fbn-dev-redis \
STORAGE_PROVIDER=minio \
MINIO_ACCESS_KEY=fbn-dev-minio \
MINIO_SECRET_KEY=fbn-dev-minio-secret \
java -Xmx512m -jar target/fbn-backend-1.0.0.jar
```
Wait for **`Started FbnApplication`**.

### Step 5: Start the website (Tab 2)
```bash
cd ~/Desktop/Friend_Project/web
PORT=3000 HOSTNAME=127.0.0.1 node .next/standalone/server.js
```

### Step 6: Open the tools

| Tool | Link | Login |
|---|---|---|
| Website | http://localhost:3000 | `customer1@fbn-demo.local` / `Demo@1234` |
| API docs (Swagger) | http://[::1]:8080/swagger-ui.html | — |
| Grafana | http://localhost:3001 | `admin` / `fbn-dev-grafana` |
| Prometheus | http://localhost:9090 | — |
| MinIO | http://localhost:9001 | `fbn-dev-minio` / `fbn-dev-minio-secret` |

More links: [MONITORING_LINKS.md](MONITORING_LINKS.md)

---

## 🔵 FULL MODE: stop

1. **Website tab:** **Ctrl + C**
2. **Backend tab:** **Ctrl + C**
3. Stop the Docker services. Your data is kept:
   ```bash
   cd ~/Desktop/Friend_Project
   docker compose -f docker-compose.dev.yml stop
   ```
4. Stop the database:
   ```bash
   brew services stop postgresql@17
   ```
5. **Quit Docker Desktop** (Docker whale icon in the menu bar → **Quit Docker Desktop**). Docker uses about 1–2 GB even when idle, so this frees the most memory.

---

## Only after you change code: rebuild

For a normal start you don't need this. Run it only if you or Claude changed the code.

**Backend** (about 1 minute):
```bash
cd ~/Desktop/Friend_Project/backend
./mvnw -q -DskipTests package
```

**Website** (about 1 minute):
```bash
cd ~/Desktop/Friend_Project/web
NEXT_PUBLIC_API_URL="http://[::1]:8080" npm run build
cp -r public .next/standalone/ && cp -r .next/static .next/standalone/.next/
```
Then start them again as above, and press **Cmd + Shift + R** in the browser.

---

## Mobile app (optional)

```bash
cd ~/Desktop/Friend_Project/mobile
npx expo start
```
- Scan the QR code with **Expo Go** on your phone.
- The phone must be on the same Wi-Fi as the Mac.
- In `mobile/.env`, set `EXPO_PUBLIC_API_URL=http://<your-mac-wifi-ip>:8080`. Find the IP with `ipconfig getifaddr en0`.
- Stop it with **Ctrl + C**.

---

## Check what is running / using memory

```bash
# Which project services are running
lsof -nP -iTCP:3000 -iTCP:8080 -iTCP:9095 -iTCP:5432 -sTCP:LISTEN

# Memory used by the backend, website and database (MB)
ps -Ao rss,comm | grep -E "java|node|postgres" | awk '{s+=$1} END {print s/1024 " MB"}'

# Docker containers (full mode only)
docker ps
```

You can also open **Activity Monitor → Memory** and look for `java`, `node`, `postgres` and `Docker`.

---

## Something went wrong?

| Problem | Fix |
|---|---|
| Website: `address already in use` (port 3000) | An old website is still running. Find it with `lsof -nP -iTCP:3000 -sTCP:LISTEN` and stop it with `kill <PID>` (the number in the PID column). |
| Backend: port 8080 already in use | Run `lsof -nP -iTCP:8080 -sTCP:LISTEN`. A `java` entry on `127.0.0.1:8080` is **Jenkins**, which is normal: the app still works through `http://[::1]:8080`. A java entry on `*:8080` is an old backend: `kill <PID>`. |
| Backend: `Port 9095 was already in use` | The previous backend is still shutting down. Wait 5–10 seconds after Ctrl + C, then start again. If it persists: `lsof -nP -iTCP:9095 -sTCP:LISTEN`, then `kill <PID>`. |
| Backend: `Connection refused` to the database | Run `brew services restart postgresql@17`, then `pg_isready`. Still failing? See "PostgreSQL won't start" in [RUN_MAC.md](RUN_MAC.md). |
| Website shows "Services are unavailable" | The backend isn't running or hasn't finished starting. Check the backend tab. |
| Page looks plain / unstyled | Run the website rebuild commands above, restart the website, then press Cmd + Shift + R. |
| `docker: command not found` / cannot connect | Docker Desktop isn't open yet. Open it and wait for "Engine running". |
| Mac feels slow | Use **light mode**, quit Docker Desktop, and close unused browser tabs. Your disk is almost full (about 12 GB free), and freeing space also helps speed. |
| Want fresh demo data | `cd ~/Desktop/Friend_Project && scripts/reset-db.sh`, then restart the backend. ⚠️ **This erases all data** and re-creates the demo records. |

---

### Quick copy: light mode in two tabs

**Tab 1**
```bash
brew services start postgresql@17
cd ~/Desktop/Friend_Project/backend && SPRING_PROFILES_ACTIVE=dev java -Xmx512m -jar target/fbn-backend-1.0.0.jar
```

**Tab 2**
```bash
cd ~/Desktop/Friend_Project/web && PORT=3000 HOSTNAME=127.0.0.1 node .next/standalone/server.js
```

**Stop:** Ctrl + C in both tabs, then `brew services stop postgresql@17`
