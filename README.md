# Library Management System: Backend

A production-style REST backend for **small libraries** (school, college, coaching-centre or community libraries).
The librarian manages books, categories and students, and issues and takes back every book at the counter.
Students see the books issued to them, their fines and fees, and get email receipts, in-app due-date reminders and
fee reminders by email and SMS.

Built with **Spring Boot 3, Spring Security (JWT), MySQL, Redis and AWS (S3, SQS, SES)**.

> **New here?** Read this page first, then [backend/docs/ARCHITECTURE.md](backend/docs/ARCHITECTURE.md).

---

## Table of contents

1. [Repository layout](#repository-layout)
2. [What it does](#what-it-does)
3. [Tech stack](#tech-stack)
4. [Architecture at a glance](#architecture-at-a-glance)
5. [Quick start](#quick-start)
6. [Configuration](#configuration)
7. [Project structure](#project-structure)
8. [Running the tests](#running-the-tests)
9. [Documentation map](#documentation-map)
10. [Project status](#project-status)
11. [License](#license)

---

## Repository layout

This is a monorepo with one folder per app:

```
.
├── backend/        Spring Boot API: src/, pom.xml, mvnw, Dockerfile, docs/
├── frontend/       React + Vite web app (student and librarian dashboards), see frontend/README.md
├── render.yaml     Render Blueprint for the backend (rootDir: backend)
└── README.md       this page
```

| App | Run locally | Deployed on |
|---|---|---|
| `backend/` | `cd backend && ./mvnw spring-boot:run` | **Render** (Docker). `render.yaml` sets `rootDir: backend` and only redeploys when `backend/**` changes |
| `frontend/` | `cd frontend && npm install && npm run dev` | **Vercel** with **Root Directory** set to `frontend` |

The full deployment walkthrough (TiDB Cloud, Upstash, Render, Vercel) is in
[backend/docs/SETUP.md, section 10](backend/docs/SETUP.md#10-deploy-render--tidb-cloud--upstash--vercel).

---

## What it does

### For the librarian (role `ADMIN`)
- **Student onboarding with mobile OTP.** The librarian enters a student's name, email and mobile number. The
  student reads out the 6-digit OTP sent to their phone. The account is created only after that, with a
  temporary password (sent by SMS and shown on screen).
- **Catalogue.** Create, update and delete books and categories, with cover images stored on S3. Adjust stock
  and see low-stock books.
- **Issue and return at the counter.** Only the librarian issues a book: find the student by name, email or
  mobile number, find the book by title, author or ISBN (a barcode scanner works), and confirm. The loan is 14
  days. When the student hands the book back, the librarian marks it returned and any late fine is calculated.
- **Rules when issuing:** only **one copy of the same book** per student, no issuing to blocked accounts, and
  issuing is **refused while the student's outstanding fines are above ₹500**.
- **Circulation.** See every issue record, filter by status (`active`, `overdue`, `returned`), and send due-date
  reminders (in-app notifications) to one student or to everyone.
- **Fines.** Students pay ₹5 per late day in **cash at the counter**. The librarian marks a fine as collected,
  and the system records **who** collected it and **when**.
- **Membership fee (optional).** Set a monthly fee and collect it in cash, month by month or in advance. Each
  student's month runs from their own joining date (joined 17 Jul → next fee due 17 Aug). The dashboard lists
  everyone who hasn't paid, and a daily job reminds them by email, SMS and in-app on the due date, then every
  3 days until they pay.
- **Users.** Search, block or unblock, delete and change avatars. Create other admins.

### For the student (role `USER`)
- At **first login** the student must set their own password. Every other API stays locked until they do.
- **Forgot password:** a reset code is sent by SMS to the student's verified mobile.
- Browse and search books (by title, author, category or availability), see trending and recent books, and get
  "similar books".
- See the books issued to them, when each is due, and their history. Students **cannot** issue or return
  books themselves; that happens at the counter.
- Dashboard, fine summary, membership status, in-app notifications, and profile and avatar editing.

### Engineering highlights
| Concern | How it is handled |
|---|---|
| Authentication | Stateless JWT (HS256). Logout puts the token on a Redis blacklist until it expires |
| Authorization | URL rules in `SecurityConfig`, plus `@PreAuthorize("hasRole('ADMIN')")` on methods |
| First-login lock | `PasswordChangeRequiredFilter` returns `403 PASSWORD_CHANGE_REQUIRED` |
| Password strength | `PasswordPolicy`: 8–64 characters, upper, lower, digit and symbol, no common words |
| Race conditions | Pessimistic row locks (`SELECT … FOR UPDATE`) when issuing, returning and collecting fines |
| Slow work off the request path | Emails go through **SQS**. Background workers send them with **SES** |
| No ghost emails | Events are published to SQS only **after the DB transaction commits** |
| Caching | Spring Cache on **Redis** (5-minute TTL) for books, categories, users, issue records and notifications |
| OTP storage | Redis with a TTL, attempt limits, resend cooldown and constant-time comparison |
| IDs | User IDs are **UUIDs** (not guessable). Catalogue IDs are numeric |
| Errors | One JSON error shape everywhere: `{timestamp, status, error, message, path}` |
| SMS | Onboarding OTP, temporary password, password-reset OTP and fee reminders sent through **SMSGate** (an Android phone acting as an SMS gateway) |
| Private images | The S3 bucket blocks public access. API responses carry **pre-signed links** that expire after 12 hours |

---

## Tech stack

| Layer | Technology |
|---|---|
| Language / runtime | Java 17 |
| Framework | Spring Boot 3.4.1 (Web, Data JPA, Security, Validation, Cache, Scheduling) |
| Auth | Spring Security 6 + JJWT 0.11.5 + BCrypt |
| Database | MySQL 8 (Hibernate 6) |
| Cache / fast storage | Redis |
| Cloud | AWS SDK v2: S3 (images), SQS (email queue), SES (email) |
| SMS | [SMSGate / Android SMS Gateway](https://sms-gate.app) via Spring `RestClient` |
| API docs | springdoc-openapi (Swagger UI) |
| Mapping / boilerplate | ModelMapper, Lombok |
| Tests | JUnit 5, Mockito, `@WebMvcTest`, `@DataJpaTest` with H2, `MockRestServiceServer` |

---

## Architecture at a glance

```mermaid
flowchart LR
    FE["Web frontend (frontend/)"] -->|"HTTPS + JWT"| API

    subgraph API["Spring Boot application"]
        direction TB
        F["Security filter chain<br/>JWT filter → password-change filter"] --> C["Controllers<br/>/api/v1/**"]
        C --> S["Services<br/>(business rules, transactions)"]
        S --> R["Repositories<br/>(Spring Data JPA)"]
        W["Background workers<br/>SQS poller + daily reminder jobs"]
    end

    R --> DB[("MySQL")]
    S <--> RD[("Redis<br/>cache · OTPs · JWT blacklist<br/>pending registrations")]
    S -->|images| S3[("AWS S3")]
    S -->|"events after commit"| Q[["AWS SQS"]]
    Q --> W
    W -->|HTML email| SES["AWS SES"]
    S -->|"OTPs / temp password / dues"| SMS["SMSGate<br/>(Android phone)"]
```

It is a **layered monolith**: controller → service → repository, with Redis, S3, SQS and SES as supporting
infrastructure. The full explanation, with an ER diagram and design decisions, is in
[backend/docs/ARCHITECTURE.md](backend/docs/ARCHITECTURE.md).

---

## Quick start

**Prerequisites:** JDK 17+, MySQL 8, Redis 6+. Maven is not needed because the wrapper `mvnw` is included.
An AWS account is needed only for images and emails; the app still starts without one.

```bash
# 1. Create the database
mysql -u root -p -e "CREATE DATABASE librarymanagement;"

# 2. Start Redis (Docker is the easiest way)
docker run -d --name redis -p 6379:6379 redis:7

# 3. Add your secrets (every backend command runs inside backend/)
cd backend
cp .env.example .env
#    then fill in at least: DB_PASSWORD, JWT_SECRET (32+ chars),
#    BOOTSTRAP_ADMIN_EMAIL and BOOTSTRAP_ADMIN_PASSWORD

# 4. Run
./mvnw spring-boot:run          # Windows: mvnw.cmd spring-boot:run
```

- API: `http://localhost:8080/api/v1/...`
- Swagger UI: `http://localhost:8080/swagger-ui/index.html`
- On the first start, the app creates the **bootstrap admin** from `BOOTSTRAP_ADMIN_*`. Log in with it, change
  the password (you will be asked to), and start adding books and students.

The step-by-step guide, including AWS, SMS and troubleshooting, is in [backend/docs/SETUP.md](backend/docs/SETUP.md).
To deploy with Docker on Render (TiDB Cloud + Upstash, frontend on Vercel), see
[SETUP.md section 10](backend/docs/SETUP.md#10-deploy-render--tidb-cloud--upstash--vercel).

---

## Configuration

Secrets are **never** stored in `application.properties`. They come from environment variables, or locally from
the git-ignored `backend/.env` file (copy `backend/.env.example`). Environment variables win over `.env`.

| Variable | Required | Purpose |
|---|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | password: yes | MySQL or TiDB Cloud connection |
| `JWT_SECRET` | yes | HMAC key, at least 32 characters |
| `JWT_EXPIRATION_SECONDS` | no (86400) | Token lifetime |
| `REDIS_URL` | no (`redis://localhost:6379`) | Redis address. Upstash: `rediss://default:<password>@<host>.upstash.io:6379` |
| `CORS_ALLOWED_ORIGINS` | in production | Comma-separated frontend URLs allowed to call the API, e.g. `https://my-library.vercel.app` |
| `PORT` | no (`8080`) | HTTP port (Render sets it) |
| `FRONTEND_URL` | no (the Vercel site) | Web app address. Emails and SMS to students end with a link to it (login, my books, dues). Empty = no link |
| `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY` | no | Leave empty to use the default AWS chain (IAM role, `~/.aws`) |
| `AWS_REGION`, `AWS_S3_BUCKET`, `AWS_SQS_ISSUE_RETURN_QUEUE_URL` | for AWS features | Your own bucket and email queue (no defaults; the email worker stays idle when unset) |
| `AWS_S3_SIGNED_URL_DURATION` | no (`PT12H`) | How long image links in API responses work (the bucket stays private; max 7 days) |
| `MAIL_FROM` | for emails | SES-verified sender address |
| `LIBRARY_NAME` | no (`City Library`) | Name used in emails and SMS |
| `BOOTSTRAP_ADMIN_EMAIL`, `BOOTSTRAP_ADMIN_PASSWORD`, `BOOTSTRAP_ADMIN_NAME`, `BOOTSTRAP_ADMIN_MOBILE` | first run | First librarian account |
| `SMSGATE_USERNAME`, `SMSGATE_PASSWORD` | for SMS | Credentials from the SMSGate app (onboarding, password reset, dues) |
| `SMSGATE_URL` | no | SMSGate API address; the default is the SMSGate cloud server |
| `SMSGATE_SIM_NUMBER` | no (`1`) | Which SIM of the gateway phone sends the SMS: `1` = SIM 1, `2` = SIM 2 |
| `LIBRARY_MONTHLY_FEE` | no (`0` = off) | Monthly membership fee in ₹ |

Business rules are plain properties, so a library can tune them without changing code:

```properties
library.late.finePerDay=5          # ₹ per late day
library.fine.max-unpaid=500        # no book is issued to a student whose fines are above this
issueRecord.book.returnedDays=14   # loan period
library.reminders.cron=0 0 9 * * * # daily due-date reminders
library.reminders.zone=Asia/Kolkata
library.name=${LIBRARY_NAME:City Library}  # used in emails and SMS
library.membership.monthly-fee=${LIBRARY_MONTHLY_FEE:0}  # 0 = no membership fee
library.dues-reminder.cron=0 0 10 * * *  # every day at 10:00: fees due today or 3, 6, 9... days ago
library.dues-reminder.every-days=3
```

---

## Project structure

```
backend/src/main/java/com/example/LibraryManagement/librarymanagement/
├── Controller/     REST endpoints (thin: validate input, call a service, shape the response)
├── Service/        Business logic and transactions (issue/return, fines, registration, SMS, email, S3, ...)
├── Repository/     Spring Data JPA interfaces (+ custom JPQL and locking queries)
├── Entity/         JPA entities: User, Book, Category, IssueRecord, MembershipPayment, Notification
├── DTO/            Request/response objects (RequestDTO/, ResponseDTO/)
├── JWT/            JWTAuthenticationFilter, PasswordChangeRequiredFilter
├── config/         Security, Redis, AWS, CORS, SMSGate, bootstrap admin
├── worker/         SQS consumer that sends issue/return emails through SES
├── exception/      Custom exceptions + GlobalExceptionHandler (one JSON error format)
└── util/           PasswordPolicy, MobileNumber, LoginId, TemporaryPassword, OtpCode, Paging
backend/src/test/java/...   Unit, web-slice and repository tests (312 tests)
backend/docs/               Architecture, flows, API, setup, roadmap
```

---

## Running the tests

```bash
cd backend
./mvnw test
```

The tests need **no MySQL, Redis or AWS**. Services are tested with Mockito, the security rules with
`@WebMvcTest`, the JPQL queries with `@DataJpaTest` on H2, and the SMSGate client with `MockRestServiceServer`.
One full-context integration test is skipped by default because it needs real infrastructure.

---

## Documentation map

| Document | Read it when you want to... |
|---|---|
| [backend/docs/ARCHITECTURE.md](backend/docs/ARCHITECTURE.md) | understand layers, security, Redis, async email, the data model and design decisions |
| [backend/docs/FLOWS.md](backend/docs/FLOWS.md) | see step-by-step sequence diagrams of every important use case |
| [backend/docs/API.md](backend/docs/API.md) | find an endpoint, its role, request and response |
| [backend/docs/SETUP.md](backend/docs/SETUP.md) | run it locally or on a server, and configure AWS and SMS |
| [backend/docs/ROADMAP.md](backend/docs/ROADMAP.md) | know what is done, what is missing and what to build next |
| [backend/CONTRIBUTING.md](backend/CONTRIBUTING.md) | contribute code |
| [backend/SECURITY.md](backend/SECURITY.md) | report a vulnerability |

---

## Project status

The backend features are complete and tested. Before calling it "production" you still need to finish the
hardening items: database migrations, CI, Docker and a few others. The full list is in
[backend/docs/ROADMAP.md](backend/docs/ROADMAP.md). The React frontend (`frontend/`) already uses the
`/api/v1` API, including onboarding, counter issuing and fee collection.

## License

No license has been chosen yet. Until a `LICENSE` file is added, the code is "all rights reserved". MIT or
Apache-2.0 are the usual choices for an open-source project like this.
