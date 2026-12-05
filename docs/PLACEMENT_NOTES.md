# Placement notes: quick recap

A 15-minute revision sheet for interviews. Read it top to bottom the night before. Details are in
[ARCHITECTURE.md](ARCHITECTURE.md) and [FLOWS.md](FLOWS.md).

---

## 1. Elevator pitch (30 seconds)

> "I built the backend of a library management system for small libraries, in Spring Boot. The librarian onboards
> students after verifying their mobile number with an OTP and issues and takes back books at the counter, and fines are
> calculated automatically and collected in cash with an audit trail. It uses JWT security with a Redis
> blacklist for logout, MySQL with row-level locking so two people can't take the last copy, Redis caching,
> and AWS: S3 for images, and SQS with SES for emails sent asynchronously after the transaction commits.
> Each student's monthly fee falls due on their own joining date, and unpaid students get an email and SMS
> on that day and every 3 days after. They can
> reset a forgotten password with an SMS code. It has about 280 automated tests."

## 2. Resume bullets (pick 3–4)

- Built a **Spring Boot 3 / Java 17** REST backend (55+ endpoints) for library operations: catalogue,
  circulation, fines, notifications, and librarian-driven onboarding with **mobile OTP verification**.
- Secured the APIs with **stateless JWT + Spring Security** (role-based access, `@PreAuthorize`), a **Redis
  token blacklist** for logout, a strict password policy, and a **forced first-login password change** enforced
  by a custom security filter.
- Prevented race conditions on stock and fines with **pessimistic row locks** (`SELECT … FOR UPDATE`), and made
  OTP verification idempotent using an atomic Redis delete as the claim.
- Moved email off the request path with **AWS SQS + SES workers**, publishing events only **after the DB
  commit** (no emails for rolled-back transactions) and deleting messages only after a successful send
  (at-least-once delivery).
- Cut read latency with **Redis caching** and targeted cache eviction. Images are stored on **S3**.
- Integrated **SMSGate** (an Android phone as an SMS gateway) through Spring `RestClient` for OTP-verified
  student onboarding, with no per-SMS fees or DLT registration.
- Built **per-student billing cycles** (a month runs from the joining date; month-end dates handled) with a
  **daily dues reminder** that texts on the due date and every 3rd day after, computed from dates (no extra state)
  and an **SMS-OTP forgot-password** flow that does not reveal which emails have accounts.
- Wrote **~260 tests**: JUnit 5 and Mockito for business rules, `@WebMvcTest` for the security matrix,
  `@DataJpaTest` for queries, `MockRestServiceServer` for the HTTP client.

## 3. Architecture in one picture

```
Client ──JWT──► [JWT filter] ► [Password-change filter] ► Controller ► Service ► Repository ► MySQL
                                                             │  │
                                     Redis (cache, OTP, ◄────┘  └──► SQS ──► Worker ──► SES (email)
                                     blacklist, pending regs)    S3 (images)   SMS (SMSGate)
```

It is a **layered monolith**. Say *why*: small domain, one team, simple to deploy for a library. The slow and
unreliable parts (email, SMS, images) are already behind queues and interfaces, so they could be split out
later.

## 4. Numbers to remember

| Thing | Value |
|---|---|
| Loan period | 14 days |
| Fine | ₹5 per late day |
| Borrowing blocked when outstanding fine is | **> ₹500** (unpaid + running) |
| Copies of the same book per student | 1 |
| Registration OTP | 6 digits, valid 10 min, resend after 30 s, max 5 sends, max 5 wrong tries |
| JWT | HS256, 24 h, secret ≥ 32 bytes |
| Password | 8–64 characters, upper, lower, digit, symbol, no common words |
| Cache TTL | 5 min |
| Password-reset OTP | 6 digits, valid 10 min, resend after 30 s, max 5 sends, max 5 wrong tries |
| Reminder jobs | due-date: 09:00 IST daily · fees: 10:00 IST daily (due date, then every 3 days) |
| Membership fee | `LIBRARY_MONTHLY_FEE` (0 = off), month counted from each student's joining date, oldest month paid first, up to 12 months in advance |
| Tests | ~282 |

## 5. Deep dives you should be able to explain

### a) How does JWT authentication work here?
Login → `AuthenticationManager` checks the BCrypt hash → a token is signed with HS256, `sub = email`. Each
request: `JWTAuthenticationFilter` verifies the signature and expiry, checks the Redis blacklist, loads the
user, and sets the `SecurityContext`. Authorization then runs: URL rules, then `@PreAuthorize`.
**Logout:** JWTs can't be "deleted", so I store `BL:<token>` in Redis with TTL = the token's remaining life.

### b) Why is the forced password change a filter and not just a frontend popup?
The frontend can be bypassed with Postman. `PasswordChangeRequiredFilter` runs after the JWT filter and blocks
**every** API except "who am I", "change password" and "logout" until the flag is cleared. The frontend reacts
to `mustChangePassword` in the login response and to the `PASSWORD_CHANGE_REQUIRED` error code.

### c) Two librarians issue the last copy at the same time. What happens?
`findByIdForUpdate` runs `SELECT … FOR UPDATE` on the book row. The second transaction **waits** until the first
commits, then sees `quantity = 0` → 409. I chose **pessimistic** over optimistic locking because conflicts are
expected, and waiting a few ms is better than failing and retrying.

### d) How do you avoid sending "Book issued" emails for failed transactions?
The SQS message is published in `TransactionSynchronization.afterCommit()`. If the transaction rolls back, the
callback never runs. The worker deletes the SQS message only after SES succeeds. Otherwise SQS redelivers it
after the visibility timeout (**at-least-once**). A dead-letter queue catches poison messages.

### e) Why Redis for OTPs and pending registrations?
They are short-lived. Redis TTL deletes them automatically, so there is no cleanup job and the users table never
holds unverified accounts. It is also fast and atomic: `DELETE` returns whether *this* request removed the key,
so a double-clicked "Verify" can't create two accounts.

### f) How is the fine limit calculated, and why include running fines?
Outstanding = unpaid fines on returned books + `lateDays × ₹5` for overdue books still out. Without running
fines, a student could hold an overdue book forever and keep borrowing.

### g) Why does the librarian create accounts instead of open sign-up?
A library already knows its members. Open sign-up invites fake accounts. The phone OTP at the counter proves
the number is the student's. The temporary password is shown to the librarian, so the student must replace it
at first login.

### g2) How does forgot-password avoid leaking which emails exist?
`/forgot` returns the same `202` for every email, and only sends an SMS to a real, active account with a
verified mobile. The code lives in Redis (`PWD_RESET:<userId>`, 10 min), is compared in constant time, and is
deleted after 5 wrong tries. The password policy runs *before* the code is used up, so a weak password does not
waste the code.

### h) Why UUIDs for users but Long for books?
User IDs appear in admin URLs and must not be guessable or enumerable. Books are public catalogue data where
short IDs are fine. UUIDs are stored as `BINARY(16)`, not `VARCHAR(36)`, so indexes stay small.

### i) How does caching stay correct?
`@Cacheable` on reads, `@CacheEvict` on every write that affects them (issuing a book evicts `bookById` because
quantity changed). Paged search results are deliberately **not** cached: too many key combinations and a high
risk of staleness.

### j) How did you test security?
`SecurityWebTest` (`@WebMvcTest`) checks a matrix of URL × role → expected status: anonymous gets 401, a
student on an admin URL gets 403, an admin gets 200, and a locked account gets 403 `PASSWORD_CHANGE_REQUIRED`.
These tests now guard a real bug found in review: `@PreAuthorize` was silently ignored until I added `@EnableMethodSecurity`.

## 6. Likely interview questions with short answers

| Question | Answer |
|---|---|
| `@Transactional` on a private method? | Doesn't work: Spring's proxy only intercepts public calls from *outside* the bean |
| What does `@Transactional` roll back on? | Unchecked exceptions by default. Use `rollbackFor` for checked ones |
| JPA N+1 problem? | Loading a list, then lazily loading each child = N extra queries. Fix with `JOIN FETCH` or `@EntityGraph` |
| `open-in-view`? | Keeps the session open during view rendering. Convenient, but hides lazy-loading queries. I plan to disable it |
| Stateless vs stateful auth? | No server session. Every request carries the JWT, so it scales horizontally. Revocation needs a blacklist |
| Why BCrypt? | Slow, salted, adaptive cost, so brute-forcing stolen hashes is expensive |
| CSRF disabled, is that safe? | Yes, here: auth is a header token, not cookies, so the browser doesn't attach it automatically |
| SQS standard vs FIFO? | Standard has at-least-once delivery with no strict order, which is fine for emails. FIFO when order or exactly-once processing matters |
| How to make email processing idempotent? | Store processed message IDs (Redis set with TTL) and skip duplicates |
| How would you scale this? | Stateless app → several instances behind a load balancer; Redis is shared; add ShedLock for the cron job; DB read replicas for search |
| What would you change? | Flyway migrations, Testcontainers, a `book_copy` table with barcodes, outbox pattern instead of afterCommit |
| afterCommit vs outbox pattern? | afterCommit can lose the event if the app crashes between commit and send. An outbox table written in the same transaction plus a relay guarantees delivery |
| Pessimistic lock deadlock risk? | Always lock in the same order (issue record, then book). Keep transactions short |
| Why call SMSGate through `RestClient`? | It is a plain REST API. `RestClient` is Spring 6's synchronous client with timeouts, and `MockRestServiceServer` tests it without a network |
| Why DTOs? | They decouple the API from the DB schema, prevent leaking fields such as the password hash, and allow validation per use case |

## 7. Challenges I faced (good "tell me about a problem" stories)

1. **Admin endpoints were open to students.** `@PreAuthorize` was ignored without `@EnableMethodSecurity`.
   I found it during a code review, added the annotation and a URL-level rule as a second safety net, and wrote
   `SecurityWebTest` so it can't come back.
2. **Race on the last copy.** Read-modify-write on `quantity` could let two requests take the last copy and
   push stock negative. I fixed it with `SELECT … FOR UPDATE`.
3. **Migrating user IDs from Long to UUID.** I backed up the DB, recreated the user-related tables, and
   restored book stock for loans that were still open.
4. **Emails for failed issues.** I moved SQS publishing to `afterCommit`.
5. **SMS costs and India's DLT rules.** Commercial SMS APIs need DLT templates and charge per message, so I
   used SMSGate: the library's own Android phone sends the OTP.

## 8. Honest limitations (say these before they ask)

- The schema is managed by Hibernate `ddl-auto=update`, not Flyway yet.
- The scheduler is not cluster-safe (ShedLock pending).
- Due-date reminders are in-app only (the fee reminder does send email and SMS).
- A password reset does not log out sessions that are already open.
- The frontend has not adopted the new APIs yet.
