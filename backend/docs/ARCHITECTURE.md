# Architecture

This document explains **how the backend is built and why**. Read the [README](../README.md) first for the
feature list. Step-by-step use cases are in [FLOWS.md](FLOWS.md).

## Contents
1. [Big picture](#1-big-picture)
2. [Layers and packages](#2-layers-and-packages)
3. [Request lifecycle](#3-request-lifecycle)
4. [Security](#4-security)
5. [Data model](#5-data-model)
6. [Redis: three jobs in one store](#6-redis-three-jobs-in-one-store)
7. [Asynchronous email with SQS + SES](#7-asynchronous-email-with-sqs--ses)
8. [SMS with SMSGate](#8-sms-with-smsgate)
9. [File storage on S3](#9-file-storage-on-s3)
10. [Concurrency and consistency](#10-concurrency-and-consistency)
11. [Business rules](#11-business-rules)
12. [Error handling](#12-error-handling)
13. [Scheduling](#13-scheduling)
14. [Testing strategy](#14-testing-strategy)
15. [Design decisions and trade-offs](#15-design-decisions-and-trade-offs)

---

## 1. Big picture

```mermaid
flowchart TB
    subgraph Client
        FE["Web frontend (separate repo, Vite dev server :5173)"]
    end

    subgraph App["Spring Boot app (single deployable JAR)"]
        direction TB
        SEC["Security filter chain"]
        CTRL["Controllers"]
        SVC["Services"]
        REPO["Repositories"]
        JOBS["@Scheduled jobs<br/>• LibraryEventsQueueWorker (every 5 s)<br/>• daily reminders 09:00 IST<br/>• dues reminder (daily, 10:00 IST)"]
        SEC --> CTRL --> SVC --> REPO
    end

    FE -- "REST + Bearer JWT" --> SEC
    REPO --> MYSQL[("MySQL 8<br/>source of truth")]
    SVC <--> REDIS[("Redis<br/>cache · blacklist · OTPs")]
    SVC -- "PutObject / DeleteObject / presign GET" --> S3[("S3 bucket<br/>avatars · covers · category photos")]
    SVC -- "SendMessage (after commit)" --> SQS2[["SQS: issue/return queue"]]
    SQS2 --> JOBS
    JOBS -- "SendEmail" --> SES["SES"]
    SVC -- "SmsService (REST)" --> SMS["SMSGate (Android phone)"]
```

**Style:** a *layered monolith*. One codebase and one JAR, organised in strict layers. For a small library this
is the right size. Microservices would add network calls, deployments and distributed transactions with no real
benefit. The parts that are slow or unreliable (email, SMS, images) are already isolated behind interfaces and
queues, so they could become separate services later if needed.

---

## 2. Layers and packages

| Package | Responsibility | Rules it follows |
|---|---|---|
| `Controller` | HTTP mapping, path and query parameters, status codes | No business logic. Never touches repositories directly |
| `Service` | Business rules, transactions, caching, publishing events | Owns `@Transactional`. Throws domain exceptions |
| `Repository` | Data access (Spring Data JPA, JPQL, locking queries) | No business logic |
| `Entity` | JPA mapping of tables | Never returned to the client: always mapped to DTOs |
| `DTO` | API contracts (`RequestDTO`, `ResponseDTO`) | Stop entity fields such as the password hash from leaking |
| `JWT` | Authentication filters | Runs before any controller |
| `config` | Beans: security, Redis, AWS clients, CORS, SMSGate, bootstrap admin | |
| `worker` | SQS consumer for emails | Deletes a message only after successful processing |
| `exception` | Custom exceptions + `GlobalExceptionHandler` | One JSON error shape |
| `util` | Pure helpers: `PasswordPolicy`, `MobileNumber`, `TemporaryPassword`, `OtpCode`, `Paging` | Static, easy to unit test |

Main services:

| Service | What it owns |
|---|---|
| `AuthenticationService` | Login (returns JWT + `mustChangePassword`), creating admins |
| `PasswordResetService` | Forgot password: SMS OTP to the verified mobile, then a new password |
| `JWTService` | Signing and validating tokens, Redis blacklist |
| `StudentRegistrationService` | Librarian-driven student onboarding with mobile OTP |
| `UserService` | Profile, password change, dashboard, admin user management |
| `BookService` / `CategoryService` | Catalogue CRUD, search, trending, similar books, caching |
| `IssueRecordService` | Issue, return, history, reminders, publishing email events |
| `FineService` | Fine calculation, ₹500 borrowing limit, cash collection |
| `MembershipService` | Monthly membership fee counted from each student's joining date: what is due, the pending list, cash collection |
| `MonthlyDuesReminderService` | Daily email + SMS + in-app reminder of an unpaid fee (on the fee date, then every 3 days) and unpaid fines |
| `NotificationService` | In-app notifications, admin messages, daily reminder job |
| `StorageService` | S3 uploads and deletes with image validation; signs short-lived image links for the private bucket |
| `EmailQueuePublisher` | Puts an email event on the SQS queue (used by the dues reminder) |
| `EmailSendingService` | SES wrapper used by the workers |
| `SmsService` | SMSGate HTTP client (`RestClient`), the only way SMS is sent |

---

## 3. Request lifecycle

What happens when the librarian sends `POST /api/v1/issues {"userId": "…", "bookId": 7}`:

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant J as JWTAuthenticationFilter
    participant P as PasswordChangeRequiredFilter
    participant A as Authorization (URL rules + @PreAuthorize)
    participant Ctl as IssueRecordController
    participant S as IssueRecordService (@Transactional)
    participant DB as MySQL
    participant Q as SQS

    C->>J: Authorization: Bearer <jwt>
    J->>J: verify signature + expiry, check Redis blacklist
    J->>DB: load user by email (UserDetailsService)
    J->>P: SecurityContext populated
    P->>P: mustChangePassword? → 403 unless allowed URL
    P->>A: continue
    A->>Ctl: @PreAuthorize hasRole('ADMIN') (a student gets 403 here)
    Ctl->>S: issueTheBook(userId, 7)
    S->>DB: load the student (not blocked, not a librarian)
    S->>DB: SELECT book FOR UPDATE (row lock)
    S->>S: availability, duplicate-copy and fine-limit checks
    S->>DB: INSERT issue_record, UPDATE book
    S-->>S: register afterCommit(publish event)
    S->>DB: COMMIT
    S->>Q: SendMessage(ISSUE_BOOK email)  (only after commit)
    Ctl-->>C: 201 {id, message, ...}
```

Any exception thrown on the way is turned into the standard error JSON by `GlobalExceptionHandler`. Security
failures, which happen before the controller is reached, are handled by the entry point and access-denied
handler in `SecurityConfig`.

---

## 4. Security

### 4.1 Authentication: stateless JWT
- `POST /api/v1/auth/login` takes an email or a mobile number. `LoginId` turns a mobile number into the account's
  email first; an id that matches nobody is passed on as it is, so it fails inside Spring Security exactly like a wrong
  password (same 401, same hashing time).
- `AuthenticationManager` checks the email and BCrypt password → `JWTService` signs an
  **HS256** token with `sub = email` and `exp = now + JWT_EXPIRATION_SECONDS`.
- The secret (`JWT_SECRET`) must be **at least 32 bytes**. The app refuses to start otherwise (see `JWTService`).
- Every request goes through `JWTAuthenticationFilter`, which validates the token, rejects blacklisted tokens and
  sets the `SecurityContext`.
- **Logout** stores `BL:<token>` in Redis with a TTL equal to the token's remaining life. This gives real logout
  for stateless tokens without a session table, and Redis cleans the keys up by itself.
- Sessions are `STATELESS`. CSRF is disabled because there are no cookies: the token travels in a header.

### 4.2 Authorization: two layers
1. **URL rules** in `SecurityConfig`:
   - `/api/v1/auth/**`, Swagger, and `GET` on `books/trending`, `books/recent` and `categories/top` are public;
   - `/api/v1/admins/**` and `/api/sms/**` require `ADMIN`;
   - everything else requires login.
2. **Method rules:** `@PreAuthorize("hasRole('ADMIN')")` on admin endpoints, enabled by `@EnableMethodSecurity`.
   Without that annotation, `@PreAuthorize` is silently ignored. That was a real bug found during review.
3. **Ownership checks in services.** Example: `/api/v1/issues/me` reads the email from the JWT, so a student only
   ever sees their own records. Issuing and returning are admin-only: a student can't issue or return a book.

Roles are stored in the `user_roles` table. An admin has both `ROLE_ADMIN` and `ROLE_USER`.

### 4.3 Forced password change
Accounts created by someone else (students, extra admins, the bootstrap admin) start with
`mustChangePassword = true`. `PasswordChangeRequiredFilter` runs right after the JWT filter. While the flag is set,
it allows only:

| Method | Path |
|---|---|
| `GET` | `/api/v1/users/me` |
| `PUT` | `/api/v1/users/me/password` |
| `POST` | `/api/v1/auth/logout` |
| `OPTIONS` | any (CORS preflight) |

Every other call returns `403` with `"code": "PASSWORD_CHANGE_REQUIRED"`, which the frontend uses to show the
"set your password" popup. The login response also carries `mustChangePassword`, so the popup can open straight
away.

### 4.4 Passwords
- Stored with **BCrypt**.
- `PasswordPolicy`: 8–64 characters; at least one upper-case letter, lower-case letter, digit and symbol; no
  spaces; must not contain the email's local part or common words (`password`, `qwerty`, `123456`, `admin`,
  `library`, ...).
- Temporary passwords come from `TemporaryPassword` (`SecureRandom`) and satisfy the same policy.

### 4.5 Other protections
- User IDs are **UUIDs**, so `/users/{id}` cannot be enumerated.
- OTPs (`OtpCode`): 6 digits from `SecureRandom`, compared in **constant time** (`MessageDigest.isEqual`), with attempt limits
  and resend cooldowns (see [Redis](#6-redis-three-jobs-in-one-store)).
- Uploaded images are validated (content type, max 10 MB) before they go to S3.
- Forgot password gives **the same answer** whether or not the email exists, so it cannot be used to find out
  which emails have accounts.
- Logs mask phone numbers and never contain OTPs, passwords or SMS text.

---

## 5. Data model

```mermaid
erDiagram
    USERS ||--o{ USER_ROLES : has
    USERS ||--o{ ISSUE_RECORD : borrows
    USERS ||--o{ NOTIFICATIONS : receives
    USERS ||--o{ MEMBERSHIP_PAYMENT : pays
    CATEGORIES ||--o{ BOOK : groups
    BOOK ||--o{ ISSUE_RECORD : "is issued in"

    USERS {
        binary16 id PK "UUID"
        string name
        string email UK
        string mobile_number UK "E.164, e.g. +91XXXXXXXXXX"
        boolean mobile_verified
        boolean must_change_password
        string password "BCrypt hash"
        string avatar "S3 URL"
        boolean locked "blocked by admin"
        datetime created_at
        date joined_on "fee cycle starts on this day each month"
    }
    USER_ROLES {
        binary16 user_id FK
        string roles "ROLE_USER / ROLE_ADMIN"
    }
    CATEGORIES {
        bigint id PK
        string name
        string description
        string category_photo
    }
    BOOK {
        bigint id PK
        string title
        string author_name
        string isbn
        int quantity "copies on the shelf"
        boolean available
        int borrow_count "for trending"
        datetime created_at
        bigint category_id FK
    }
    ISSUE_RECORD {
        bigint id PK
        date issue_date
        date due_date
        date return_date
        boolean is_return
        bigint late_days
        bigint fine "₹, fixed at return"
        boolean paid_fine
        datetime fine_paid_at
        string fine_collected_by "admin email"
        binary16 user_id FK
        bigint book_id FK
    }
    NOTIFICATIONS {
        bigint id PK
        string type
        string title
        string message
        boolean is_read
        datetime created_at
        bigint issue_record_id
        bigint book_id
        binary16 user_id FK
    }
    MEMBERSHIP_PAYMENT {
        bigint id PK
        binary16 user_id FK
        date period_start "unique per user"
        date period_end
        bigint amount "₹ paid for that period"
        datetime paid_at
        string collected_by "admin email"
    }
```

Notes:
- **`ISSUE_RECORD` is the heart of the system.** Loans, history, overdue lists, fines and fine-collection
  audits all come from this one table.
- `book.quantity` counts the copies **currently on the shelf**. Issuing decrements it and returning increments it.
- **UUID for users, `BIGINT` for everything else.** User IDs appear in admin URLs and must not be guessable.
  Books and categories are public catalogue data where short numeric IDs are friendlier.
- UUIDs are stored as `BINARY(16)` (16 bytes, index-friendly), not as 36-character strings. To read them in
  MySQL use `BIN_TO_UUID(id)`.
- **`MEMBERSHIP_PAYMENT` (table `membership_fee_payment`) has one row per paid month of a student.** A month
  runs from the student's joining date (`users.joined_on`): joined 17 Jul → 17 Jul–16 Aug. The unique
  `(user_id, period_start)` key makes it impossible to record the same month twice, even if two admins click at once.
- The schema is currently generated by Hibernate (`ddl-auto: update`). Moving to Flyway is on the
  [roadmap](ROADMAP.md).

---

## 6. Redis: three jobs in one store

| Use | Key pattern | TTL | Written by |
|---|---|---|---|
| **Cache** (Spring Cache) | `bookById::7`, `allCategories::…`, `notifications::<email>` … | 5 min | `@Cacheable` / `@CacheEvict` in services |
| **JWT blacklist** | `BL:<token>` | remaining token life | `JWTService.blacklistToken` |
| **Pending student registration** (includes the SMS OTP) | `STUDENT_REG:<uuid>` (JSON) | 10 min | `StudentRegistrationService` |
| **Password reset** (OTP, wrong tries, sends) | `PWD_RESET:<userId>` (JSON) | 10 min | `PasswordResetService` |

Why Redis for OTPs, pending registrations and password resets instead of MySQL? They are **short-lived**, and Redis **expires
them automatically**, so no cleanup job is needed. Nothing is written to the users table until the student's
phone is verified, so abandoned registrations never pollute the database.

Caching rules:
- Single objects and small lists are cached. **Paged search results are not cached** on purpose: there are
  too many key combinations and a high risk of serving stale pages.
- Every write evicts the related caches. For example, issuing a book evicts `bookById` and `similarBooks`,
  because quantity and availability changed.

---

## 7. Asynchronous email with SQS + SES

Sending an email takes hundreds of milliseconds and can fail. It must not slow down or break issuing a book.

```mermaid
flowchart LR
    S["IssueRecordService"] -- "1. DB commit" --> DB[(MySQL)]
    S -- "2. afterCommit → SendMessage" --> Q[[SQS queue]]
    Q -- "3. long poll (20 s)" --> W["Worker (@Scheduled)"]
    W -- "4. SendEmail" --> SES[SES]
    W -- "5. DeleteMessage<br/>(only if 4 succeeded)" --> Q
```

- **Publish after commit.** `TransactionSynchronization.afterCommit` makes sure we never email "Book issued"
  for a transaction that was rolled back.
- **At-least-once delivery.** A message is deleted only after SES accepts the email. If SES fails, SQS delivers
  the message again after the visibility timeout. Configure a **dead-letter queue** in AWS so a broken message
  cannot retry forever.
- One queue, the **issue/return queue**, carries issue confirmations, return receipts and the dues reminder email
  (`MONTHLY_DUES`, published by `EmailQueuePublisher`). The worker can also handle a `DUE_REMINDER` event, but
  no code publishes it yet, so due-date reminders are in-app only for now.
- The worker runs on the scheduler thread pool (`spring.task.scheduling.pool.size=4`), so its long-poll does not
  block the daily reminder job.

---

## 8. SMS with SMSGate

SMS is used for:
- **student onboarding**: the OTP to the student's phone, then the temporary password;
- **forgot password**: the reset OTP, then a "password was just changed" notice;
- the **dues reminder**, in plain ASCII (`Rs`, not `₹`) so one SMS holds 160 characters.

```mermaid
flowchart LR
    R["StudentRegistrationService"] -- "sendOrThrow(phone, text)" --> S["SmsService"]
    S -- "POST /3rdparty/v1/message<br/>Basic auth, JSON" --> API["SMSGate cloud API"]
    API --> P["Android phone<br/>with the SMSGate app"]
    P -- "real SMS from the library's SIM" --> St["Student's phone"]
```

- **Why SMSGate:** an Android phone with the [SMSGate](https://sms-gate.app) app sends SMS from the library's own
  SIM. There are no per-message fees and no DLT template registration, which suits a small library.
- `SmsService.sendSms` **never throws**. It returns `Optional.empty()` on any HTTP or network error and logs a
  masked number (never the text). `sendOrThrow` turns an empty result into an exception for flows that cannot
  continue without the SMS, so the registration flow can tell the librarian "SMS failed, try again".
- Numbers are normalised to `+91XXXXXXXXXX` by `SmsService.formatPhoneNumber`.
- Credentials come from `SMSGATE_USERNAME` / `SMSGATE_PASSWORD`. `POST /api/sms/test` (admin) checks the gateway.
- Every request carries `simNumber` (default `1`, env `SMSGATE_SIM_NUMBER`), so SMS always leave from the same
  SIM instead of whatever the phone's own setting (OS default, round robin, random) would pick.

---

## 9. File storage on S3

- Avatars, book covers and category photos go to S3 under `avatars/`, `books/` and `categories/`, named
  `<ownerId>_<timestamp>.<ext>`.
- The DB stores only the URL. When an image is replaced or deleted, the old S3 object is deleted too. A failed
  delete is logged but does not fail the request.
- The bucket stays **private**. Before a book, user or category goes out in a response, `StorageService.signedUrl()`
  swaps the stored URL for a **pre-signed GET link** (`S3Presigner`). The link lasts `aws.s3.signed-url-duration`
  (12 hours by default, at most 7 days because of SigV4). Links to other sites or other buckets are passed through
  unchanged. If signing fails, the stored URL is returned, so an image problem never breaks a response.
- Cached DTOs (5-minute TTL) hold signed links, but those links outlive the cache entry, so a cached link is never served after it expires.
- Validation: image content types only, max 10 MB. Spring's multipart limit is 20 MB.

---

## 10. Concurrency and consistency

| Problem | Example | Solution |
|---|---|---|
| Two librarians issue the last copy at the same time | quantity goes to -1 | `BookRepository.findByIdForUpdate` → `SELECT … FOR UPDATE`. Concurrent issues of one book run one after another |
| Double-click on "Issue book" | the same student gets two copies | Same book row lock, plus the check `existsByUser_IdAndBook_IdAndIsReturnFalse` |
| Two admins return or collect the same record | double stock increment, fine collected twice | `IssueRecordRepository.findByIdForUpdate` and `findUnpaidFinesForUpdate` |
| Two admins collect the same student's membership | months recorded twice | `UserRepository.findByIdForUpdate` locks the student row, and the unique `(user_id, period_start)` key is the safety net |
| Two reset requests use the same code | password changed twice | The Redis `DELETE` of `PWD_RESET:<userId>` is the claim |
| Double-click on "Verify OTP" | two student accounts | The Redis `DELETE` of the pending key is the claim: only the request that deletes it creates the user. Unique constraints on email and mobile are the final safety net (→ 409) |
| Email sent for a rolled-back transaction | ghost emails | Publish to SQS in `afterCommit` |

Pessimistic locking was chosen over optimistic locking (`@Version`) because conflicts on the same book are
*expected* (popular books, double clicks). Making a request wait a few milliseconds is better UX than failing it
and asking the client to retry.

---

## 11. Business rules

| Rule | Where | Config |
|---|---|---|
| Loan period 14 days | `IssueRecordService` | `issueRecord.book.returnedDays` |
| Fine ₹5 per late day, fixed at return time | `IssueRecordService.returnTheBook` | `library.late.finePerDay` |
| Borrowing blocked when **outstanding > ₹500** | `FineService.checkCanBorrow` | `library.fine.max-unpaid` |
| Outstanding = unpaid fines of returned books **+ running fines of overdue books still out** | `FineService.outstandingFine` | |
| Fines are paid **in cash** and marked collected by an admin (audited) | `FineService.collectAll / collectOne` | |
| A fine can be collected only **after** the book is returned, and only once | `FineService` | |
| One copy of the same book per student at a time | `IssueRecordService.issueTheBook` | |
| No public sign-up: only the librarian creates students, after mobile OTP | `StudentRegistrationService` | |
| Monthly membership fee (₹, `0` = off). Admins never pay | `MembershipService` | `library.membership.monthly-fee` (`LIBRARY_MONTHLY_FEE`) |
| Each student's month runs from their joining date (joined 17 Jul → pays 17 Jul–16 Aug, next fee due 17 Aug). Joined on the 31st → due on the last day of shorter months | `MembershipService.period` | `users.joined_on`, set at registration (default today, at most a year back) |
| The joining date can be corrected only until the first fee is collected | `MembershipService.changeJoinedOn` | |
| A payment clears the **oldest** unpaid month first; at most 12 months can be paid in advance | `MembershipService.collect` | |
| An unpaid fee is reminded on the day it falls due, then every 3 days until paid. Fines only: on the 1st. Admins and blocked users are skipped | `MonthlyDuesReminderService` | `library.dues-reminder.cron`, `library.dues-reminder.every-days` |
| A category with books cannot be deleted (409). A book with issue history cannot be deleted (409) | services | |

Why count *running* fines in the limit? Without them, a student could keep an overdue book for months, keep
getting new books issued, and only face the limit at return time.

---

## 12. Error handling

Every error, whether it comes from a controller, a service or the security layer, has the same shape:

```json
{
  "timestamp": "2026-12-03T10:15:30",
  "status": 409,
  "error": "Conflict",
  "message": "Asha already has 'Clean Code'. Take it back before issuing it again.",
  "path": "/api/v1/issues"
}
```

| Exception | Status |
|---|---|
| `BadRequestException`, validation errors, bad JSON | 400 |
| no or invalid token | 401 |
| `AccessDeniedException`, wrong role, password change pending (`code: PASSWORD_CHANGE_REQUIRED`) | 403 |
| `ResourceNotFoundException` | 404 |
| `ConflictException`, `DataIntegrityViolationException` | 409 |
| `RateLimitExceedException` | 429 |
| upstream SMS failure (`/api/sms/test`) | 502 |
| `ServiceUnavailableException` | 503 |
| anything else | 500 (generic message; details only in the log) |

---

## 13. Scheduling

| Job | Schedule | What it does |
|---|---|---|
| `LibraryEventsQueueWorker.pollQueue` | every 5 s + 20 s long poll | Sends issue and return emails (it also understands `DUE_REMINDER`, but nothing publishes that event yet) |
| `NotificationService.sendBulkReminders` | `0 0 9 * * *` Asia/Kolkata | Creates a "due tomorrow" in-app notification for every book still out that is due tomorrow |
| `MonthlyDuesReminderService.scheduledRun` | `0 0 10 * * *` Asia/Kolkata (`library.dues-reminder.cron`) | Emails (SES), texts (SMSGate) and notifies students whose fee fell due today or 3, 6, 9… days ago, and fine-only students on the 1st |

If you run **more than one instance**, the daily jobs run on every instance. Add ShedLock before scaling out
(see the [roadmap](ROADMAP.md)).

---

## 14. Testing strategy

| Kind | Tool | Examples |
|---|---|---|
| Unit (business rules) | JUnit 5 + Mockito | `FineServiceTest`, `IssueRecordServiceTest`, `StudentRegistrationServiceTest`, `PasswordPolicyTest` |
| Web / security slice | `@WebMvcTest` + `spring-security-test` | `SecurityWebTest`: which role can call which URL, and the password-change lock |
| Repository | `@DataJpaTest` on H2 | `SearchQueriesTest`: JPQL search and filter queries |
| HTTP client | `MockRestServiceServer` | `SmsServiceTest`: auth header, JSON body, error handling |

The suite has 303 tests and runs in seconds with no external infrastructure.

---

## 15. Design decisions and trade-offs

| Decision | Alternatives | Why this one |
|---|---|---|
| Layered monolith | microservices | Small domain and small team. One deployable is easy to run in a library |
| JWT (stateless) + Redis blacklist | server sessions | Scales horizontally, suits SPAs and mobile, and still supports real logout |
| Librarian creates accounts | public sign-up | A library knows its members. It prevents fake accounts, and the phone OTP proves the number belongs to the student |
| Forced password change | sending a permanent password | The librarian has seen the temporary password, so only the student should know the final one |
| Fines paid in cash at the counter | online payments | Matches how small Indian libraries work. No payment-gateway fees or KYC |
| Block borrowing above ₹500 | block at any fine | Small fines should not stop reading. A cap still stops abuse |
| SQS + workers for email | `@Async` | Survives restarts (messages are durable), retries automatically, can scale separately |
| Redis for OTPs | DB table | Auto-expiry, very fast, no cleanup jobs |
| Pessimistic locks | optimistic `@Version` | Conflicts are expected. Waiting beats failing |
| SMSGate (Android phone) for SMS | AWS SNS, paid SMS APIs | No DLT registration or per-SMS fees: the library's own SIM sends the OTP |
| UUID user IDs | auto-increment | Not enumerable in URLs |
