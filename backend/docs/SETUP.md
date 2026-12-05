# Setup guide

How to run the backend on your machine and on a server.

The repository is a monorepo: the backend is in `backend/` and the React app in `frontend/`. Unless a step
says otherwise, run every command below from the **`backend/`** folder (`cd backend`).

## 1. Prerequisites

| Tool | Version | Check |
|---|---|---|
| JDK | 17 or newer | `java -version` |
| MySQL | 8.x | `mysql --version` |
| Redis | 6 or newer | `redis-cli ping` → `PONG` |
| Git | any | |
| Docker (optional) | any | makes MySQL and Redis a one-liner |
| AWS account (optional) | | needed for images (S3) and emails (SQS + SES) |

Maven is **not** required: use the wrapper `./mvnw` (or `mvnw.cmd` on Windows).

## 2. Database and Redis

With Docker:

```bash
docker run -d --name library-mysql -e MYSQL_ROOT_PASSWORD=change-me -e MYSQL_DATABASE=librarymanagement -p 3306:3306 mysql:8
docker run -d --name library-redis -p 6379:6379 redis:7
```

Without Docker, install both, then run:

```sql
CREATE DATABASE librarymanagement;
```

Tables are created automatically on the first start (`spring.jpa.hibernate.ddl-auto=update`).

## 3. Secrets

```bash
cd backend
cp .env.example .env
```

`.env` is git-ignored and loaded from the **folder you start the app in**, so keep it in `backend/` and start the
app from there (in IntelliJ, open the repository and import `backend/pom.xml` as the Maven project; the run
configuration's working directory must be `backend`). Environment
variables win over it. (An older `local-secrets.properties` with the same `NAME=value` lines is still read, but
`.env` wins.) Fill in at least these:

| Key | Example / how to get it |
|---|---|
| `DB_PASSWORD` | your MySQL password |
| `JWT_SECRET` | `openssl rand -base64 48` (must be 32+ characters, or the app will not start) |
| `BOOTSTRAP_ADMIN_EMAIL` | the first librarian's email |
| `BOOTSTRAP_ADMIN_PASSWORD` | must pass the password policy (e.g. `Shelf#Keeper2026`) |
| `BOOTSTRAP_ADMIN_MOBILE` | optional, e.g. `9876543210` |
| `LIBRARY_MONTHLY_FEE` | optional monthly membership fee in ₹, e.g. `100`. Leave empty or `0` for no fee. Each student pays from their own joining date |

In production, set the same names as **environment variables** instead of using the file.

## 4. Run

```bash
./mvnw spring-boot:run
# or build a jar
./mvnw clean package
java -jar target/librarymanagement-0.0.1-SNAPSHOT.jar
```

Check:
- `http://localhost:8080/swagger-ui/index.html` opens;
- `POST /api/v1/auth/login` with the bootstrap admin returns `mustChangePassword: true`;
- `PUT /api/v1/users/me/password` with a strong password unlocks the account.

> The server binds to `0.0.0.0`, so other devices on your LAN (a phone, the librarian's PC) can reach it at
> `http://<your-ip>:8080`. If a browser frontend runs there, add its origin to `CORS_ALLOWED_ORIGINS`.

## 5. AWS (images and emails)

Without AWS the app still runs. Image uploads and emails fail with a logged error, and the email worker stays idle.

1. **S3**: create a bucket and set `AWS_S3_BUCKET` (there is no default). Keep **Block Public Access** on: the API
   returns pre-signed links, so the browser can show images from a private bucket. Each link lasts
   `AWS_S3_SIGNED_URL_DURATION` (ISO-8601 duration, default `PT12H`, at most `P7D`).
2. **SQS**: create one standard queue, for example `library-issue-return`, with a **dead-letter queue** (max
   receives 5). Set `AWS_SQS_ISSUE_RETURN_QUEUE_URL`.
3. **SES**: verify the sender email or domain and set it as `MAIL_FROM`. While the account is in the SES *sandbox*, also verify every
   recipient, or request production access.
4. **Credentials**:
   - locally: `AWS_ACCESS_KEY_ID` and `AWS_SECRET_ACCESS_KEY`, or `~/.aws/credentials`;
   - on EC2/ECS: leave both empty and attach an **IAM role**.
5. Minimum IAM permissions: `s3:PutObject`, `s3:GetObject` (needed for signed links), `s3:DeleteObject` on the bucket; `sqs:SendMessage`,
   `sqs:ReceiveMessage`, `sqs:DeleteMessage` on the queue; `ses:SendEmail`.
6. `AWS_REGION` defaults to `ap-south-1` (Mumbai).

## 6. SMS with SMSGate

1. Install **SMSGate** ([sms-gate.app](https://sms-gate.app)) on an Android phone that has a SIM with an SMS pack.
2. In the app, turn on *Cloud server* and copy its username and password into `SMSGATE_USERNAME` and
   `SMSGATE_PASSWORD`.
3. Every SMS goes out from **SIM 1** of that phone. For a dual-SIM phone where the SMS pack is on SIM 2, set
   `SMSGATE_SIM_NUMBER=2`.
4. Keep the phone charged and online. Start the app, log in as admin and call `POST /api/sms/test` with your
   own number to check it.

SMS is used for the onboarding OTP and temporary password, the forgot-password code and the dues
reminder. Without these credentials, student registration answers `503 Could not send the OTP SMS`, password
resets send nothing, and the dues reminder counts every SMS as failed (emails and in-app reminders still go
out).

## 7. Tests

```bash
./mvnw test
```

No MySQL, Redis or AWS is needed. Expect 312 tests: all pass and 1 is skipped (the full-context smoke test).

## 8. Production checklist

- [ ] All secrets in environment variables or a secrets manager. No `.env` or `local-secrets.properties` on the server
- [ ] `spring.jpa.show-sql=false`, and schema migrations with Flyway instead of `ddl-auto=update` (see the roadmap)
- [ ] HTTPS in front (Nginx, ALB or Caddy). JWTs must never travel over plain HTTP
- [ ] `CORS_ALLOWED_ORIGINS` set to the real frontend domain
- [ ] Redis with a password, not reachable from the internet
- [ ] SQS dead-letter queues configured
- [ ] Daily MySQL backups (`mysqldump`), stored outside the server
- [ ] One app instance, or add ShedLock before running several (the daily reminder jobs)

## 9. Troubleshooting

| Symptom | Cause / fix |
|---|---|
| `jwt.secretKey (JWT_SECRET) must be at least 32 characters` | Set a longer `JWT_SECRET` |
| `Communications link failure` | MySQL is not running, or `DB_URL` is wrong |
| `Unable to connect to Redis` | Start Redis, or check `REDIS_URL` (Upstash needs `rediss://`, with two s) |
| `The URL '...' is not valid for configuring Spring Data Redis` | `REDIS_URL` still contains a placeholder such as `<password>`, or a character in the password needs URL-encoding |
| `Missing user name prefix` (TiDB) | `DB_USERNAME` must be `<prefix>.root`. An old `DB_USERNAME` environment variable may be overriding `.env`: remove it and restart the IDE |
| Browser console: `blocked by CORS policy` | Add the frontend's exact URL (no trailing slash) to `CORS_ALLOWED_ORIGINS` and redeploy |
| SQS `403` / `InvalidClientTokenId` in the log | AWS keys missing, wrong or expired, or the queue URL belongs to another account |
| Every call returns `403 PASSWORD_CHANGE_REQUIRED` | Expected after the first login. Call `PUT /api/v1/users/me/password` |
| Login returns `403` | The account is blocked by an admin |
| No bootstrap admin was created | An admin already exists, `BOOTSTRAP_ADMIN_EMAIL` / `PASSWORD` is empty, or the email already belongs to a normal user (see the startup log) |
| Startup fails with a password-policy message | `BOOTSTRAP_ADMIN_PASSWORD` is too weak: use upper, lower, digit and symbol, 8+ characters |
| `MAIL_FROM is not set` in the log | Set `MAIL_FROM`. Queued emails are kept and sent once it is set |
| SES `MessageRejected` | The sender or recipient is not verified while SES is in the sandbox |
| `/api/sms/test` returns `502` | The SMSGate phone is offline or the credentials are wrong |
| Forgot password says the code was sent, but no SMS arrives | The account has no verified mobile, is blocked, or the email or number is wrong (the answer is the same on purpose). Also check the SMSGate phone |
| Images don't show, or S3 answers `403 AccessDenied` | The IAM user lacks `s3:GetObject`, or the stored link points to a bucket that no longer exists |
| Membership shows `paysMembership: false` | `LIBRARY_MONTHLY_FEE` is not set (0), or the user is an admin |

## 10. Deploy: Render + TiDB Cloud + Upstash + Vercel

A free setup: the backend runs as a Docker container on **Render**, MySQL is **TiDB Cloud Serverless**, Redis is
**Upstash**, and the React frontend is a static site on **Vercel**. Both apps deploy from this one repository:

| Folder | Host | Setting that points at it |
|---|---|---|
| `backend/` | Render | `render.yaml`: `rootDir: backend`, so `backend/Dockerfile` is built with `backend/` as the Docker context. `buildFilter` redeploys only when `backend/**` changes (Markdown files excluded) |
| `frontend/` | Vercel | Project setting **Root Directory** = `frontend` |

**1. TiDB Cloud (database)**
1. Create a Serverless cluster (pick the Singapore region, the same as the Render service below) and a database,
   e.g. `librarymanagement`.
2. *Connect* → *General* gives the host, port `4000`, the user (`<prefix>.root`) and a password. Set:
   - `DB_URL=jdbc:mysql://<host>:4000/librarymanagement?sslMode=VERIFY_IDENTITY&enabledTLSProtocols=TLSv1.2,TLSv1.3`
   - `DB_USERNAME=<prefix>.root` (without the prefix TiDB answers `Missing user name prefix`)
   - `DB_PASSWORD=...`
3. Tables are created on the first start (`ddl-auto=update`).

**2. Upstash (Redis)**
1. Create a Redis database (TLS on, which is the default).
2. Copy the `rediss://...` URL into `REDIS_URL`: `rediss://default:<password>@<name>.upstash.io:6379`.

**3. Render (backend)**
1. Push the repository to GitHub. In Render: *New* → *Blueprint* → pick the repository. Render reads
   `render.yaml`, builds `backend/Dockerfile` and asks once for every secret. Without the blueprint:
   *New* → *Web Service* → *Docker*, set **Root Directory** to `backend` (Dockerfile path `./Dockerfile`),
   add the build filter `backend/**` under *Settings → Build*, and add the same environment variables by hand.
   A service created before the move to `backend/` needs the same **Root Directory** change in
   *Settings → Build*, or its next build fails because `Dockerfile` is no longer at the repository root.
2. Fill in `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `REDIS_URL`, `BOOTSTRAP_ADMIN_EMAIL` and
   `BOOTSTRAP_ADMIN_PASSWORD`. `JWT_SECRET` is generated by Render. Leave `CORS_ALLOWED_ORIGINS` for step 5.
3. Deploy. The service gets a URL such as `https://library-backend.onrender.com`. Check
   `https://library-backend.onrender.com/swagger-ui/index.html`.

The container listens on Render's `PORT`, runs as a non-root user, uses Indian time (`Asia/Kolkata`) and keeps
the heap small enough for the free 512 MB instance. Change the JVM flags with a `JAVA_OPTS` variable.

**4. Vercel (frontend)**
1. In Vercel: *Add New* → *Project* → import this repository, then set **Root Directory** to `frontend`
   (framework preset *Vite*, build command `npm run build`, output directory `dist`). Vercel then only looks at
   `frontend/`, and its "skip unaffected projects" option keeps backend-only commits from redeploying it.
2. The backend URL comes from `frontend/.env.production` (`VITE_API_URL`). To point at another backend, set
   `VITE_API_URL` in the Vercel project settings (no trailing slash), and optionally `VITE_LIBRARY_NAME`.
   Deploy. `frontend/vercel.json` sends every route to `index.html`, so reloading `/admin/...` works.

**5. Connect the two**

In Render, set `CORS_ALLOWED_ORIGINS` to the Vercel URL, e.g. `https://my-library.vercel.app`, and save (Render
redeploys). Several URLs are comma-separated. Patterns such as `https://my-library-*.vercel.app` allow
Vercel preview deployments too. Never use `*`.

Emails and SMS to students end with a link to the web app (`/login`, `/my-books` or `/dues`). The address
comes from `FRONTEND_URL`, which defaults to `https://completelibrarymanagement.vercel.app`. Set it on Render if
the frontend moves to another domain.

**Good to know about the free plans**
- A free Render service **sleeps after 15 minutes without traffic**. The first request then takes about a
  minute, and the 09:00 / 10:00 reminder jobs don't run while it sleeps. Use a paid instance, or an uptime
  pinger (e.g. UptimeRobot every 10 minutes on `/api/v1/categories/top`; GET and HEAD both work).
- Images (S3), emails (SQS + SES) and SMS (SMSGate) work the same as locally once their variables are set.
  Without them the app still runs.
- Test the image locally with the same settings (from the repository root; `backend` is the build context, as on Render):
  ```bash
  docker build -t library-backend backend
  docker run -p 8080:8080 --env-file backend/.env library-backend
  ```
  `docker --env-file` takes values literally, so don't put quotes around them in `.env`.

