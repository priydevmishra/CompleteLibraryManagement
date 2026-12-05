# Flows

Step-by-step sequence diagrams of the important use cases. For the "why" behind each choice, see
[ARCHITECTURE.md](ARCHITECTURE.md). For request and response details, see [API.md](API.md).

1. [First run: bootstrap admin](#1-first-run-bootstrap-admin)
2. [Student onboarding with mobile OTP](#2-student-onboarding-with-mobile-otp)
3. [First login and forced password change](#3-first-login-and-forced-password-change)
4. [Issuing a book](#4-issuing-a-book)
5. [Returning a book](#5-returning-a-book)
6. [Fine collection at the counter](#6-fine-collection-at-the-counter)
7. [Due-date reminders](#7-due-date-reminders)
8. [Logout](#8-logout)
9. [Forgot password](#9-forgot-password)
10. [Membership fee at the counter](#10-membership-fee-at-the-counter)
11. [Dues reminder](#11-dues-reminder)

---

## 1. First run: bootstrap admin

A fresh database has no users and there is no public sign-up, so someone has to be the first librarian.

```mermaid
sequenceDiagram
    participant App as BootstrapAdmin (ApplicationRunner)
    participant DB as MySQL
    App->>DB: anyAdminExists()?
    alt an admin exists
        App->>App: do nothing
    else no admin and BOOTSTRAP_ADMIN_EMAIL / PASSWORD set
        App->>App: PasswordPolicy.check(password)
        App->>DB: INSERT user (ROLE_ADMIN + ROLE_USER, mustChangePassword = true)
    end
```

After that, the librarian logs in, changes the password ([flow 3](#3-first-login-and-forced-password-change))
and can create more admins with `POST /api/v1/admins`.

---

## 2. Student onboarding with mobile OTP

The student stands at the counter. The librarian types in the student's details and the student reads out the
code that arrives on their phone. This proves the number really belongs to the student.

```mermaid
sequenceDiagram
    autonumber
    actor L as Librarian (ADMIN)
    participant API as StudentRegistrationController
    participant S as StudentRegistrationService
    participant R as Redis
    participant DB as MySQL
    participant SMS as SmsService (SMSGate)
    actor St as Student's phone

    L->>API: POST /users/registrations {name, email, mobileNumber}
    API->>S: start()
    S->>S: normalise mobile to +91XXXXXXXXXX
    S->>DB: email or mobile already used? → 409
    S->>S: 6-digit OTP (SecureRandom)
    S->>R: SET STUDENT_REG:<id> {name,email,mobile,otp,attempts=0,sends=1} EX 600
    S->>SMS: sendOrThrow(mobile, "OTP is 123456")
    SMS-->>St: SMS
    API-->>L: 202 {registrationId, mobile: "+91******3210", expiresInSeconds: 600, resendAfterSeconds: 30}

    opt code did not arrive
        L->>API: POST /users/registrations/{id}/resend-otp
        Note over S: 30 s cooldown, max 5 sends → 429
    end

    St-->>L: student reads out the code
    L->>API: POST /users/registrations/{id}/verify {otp}
    S->>R: GET STUDENT_REG:<id>  (missing or expired → 404)
    alt wrong code
        S->>R: attempts + 1
        API-->>L: 400 "Wrong OTP. N attempt(s) left." (after 5 wrong codes → key deleted, 429)
    else correct (constant-time compare)
        S->>R: DELETE STUDENT_REG:<id>  ← the "claim": only one request wins (loser → 409)
        S->>S: TemporaryPassword.generate()
        S->>DB: INSERT user (ROLE_USER, mobileVerified, mustChangePassword = true)
        S->>SMS: sendOrThrow(mobile, "temporary password ...")
        API-->>L: 201 {userId, name, email, mobileNumber, temporaryPassword, smsSent}
    end
```

Key points:
- **Nothing touches the users table before verification**, so abandoned registrations simply expire in Redis.
- The temporary password is **sent by SMS and also shown to the librarian** (`smsSent: false` tells the screen
  to read it out if the SMS failed).
- Unique constraints on `email` and `mobile_number` are the last line of defence (→ 409).

---

## 3. First login and forced password change

```mermaid
sequenceDiagram
    autonumber
    actor U as Student
    participant Auth as AuthController
    participant F as PasswordChangeRequiredFilter
    participant Usr as UserController

    U->>Auth: POST /auth/login {email, temporaryPassword}
    Auth-->>U: 200 {jwtToken, roles, mustChangePassword: true}
    Note over U: frontend opens the "set your password" popup

    U->>F: GET /books (any other API)
    F-->>U: 403 {code: "PASSWORD_CHANGE_REQUIRED"}

    U->>F: PUT /users/me/password {oldPassword, newPassword}
    F->>Usr: allowed while locked
    Usr->>Usr: old password matches? (else 400)
    Usr->>Usr: PasswordPolicy.check(new) (else 400 with the reason)
    Usr-->>U: 200, mustChangePassword = false

    U->>F: GET /books
    F-->>U: 200 (unlocked, the same token keeps working)
```

Then the student can edit the profile (`PUT /users/me`: name and avatar). The mobile number cannot be changed
by the student because it was verified at the counter.

---

## 4. Issuing a book

```mermaid
flowchart TD
    A["Librarian: POST /api/v1/issues {userId, bookId}<br/>(ADMIN only, student → 403)"] --> S{"student exists,<br/>not blocked,<br/>not a librarian?"}
    S -- no --> X0["404 / 409 blocked / 400"]
    S -- yes --> B["Lock book row<br/>SELECT … FOR UPDATE"]
    B --> C{"available and<br/>quantity > 0?"}
    C -- no --> X1["409 No copy of '…' is available"]
    C -- yes --> D{"student already has<br/>an unreturned copy?"}
    D -- yes --> X2["409 Asha already has '…'"]
    D -- no --> E{"outstanding fine<br/>(unpaid + running) > ₹500?"}
    E -- yes --> X3["409 the unpaid fine is ₹N, more than the ₹500 limit"]
    E -- no --> F["INSERT issue_record<br/>due = today + 14 days"]
    F --> G["book.quantity − 1<br/>available = quantity > 0<br/>borrowCount + 1"]
    G --> H["COMMIT"]
    H --> I["afterCommit → SQS ISSUE_BOOK"]
    I --> J["Worker → SES confirmation email"]
    H --> K["201 {id, message}"]
```

---

## 5. Returning a book

```mermaid
sequenceDiagram
    autonumber
    actor U as Librarian
    participant S as IssueRecordService
    participant DB as MySQL
    participant Q as SQS

    U->>S: POST /issues/{id}/return (ADMIN only, the book is back at the counter)
    S->>DB: SELECT issue_record FOR UPDATE
    S->>S: already returned? → 409
    S->>DB: SELECT book FOR UPDATE
    S->>S: lateDays = max(0, today − dueDate)<br/>fine = lateDays × ₹5
    S->>DB: UPDATE issue_record (returned, fine) and book (quantity + 1)
    S->>DB: COMMIT
    S->>Q: afterCommit → RETURN_BOOK (receipt email with fine)
    S-->>U: 200 {issueRecordId, lateDays, fine, html (receipt), success}
```

The fine is **fixed at return time** and stays unpaid until it is collected ([flow 6](#6-fine-collection-at-the-counter)).

---

## 6. Fine collection at the counter

```mermaid
sequenceDiagram
    autonumber
    actor St as Student
    actor L as Librarian
    participant API as UserController / IssueRecordController
    participant F as FineService
    participant DB as MySQL

    L->>L: "Issue a book" is refused: fine above the ₹500 limit
    L->>API: GET /users/{id}/fines
    API->>F: finesOfUser(id)
    F-->>L: {fine: 620, unpaidFine: 600, runningFine: 20, limit: 500, canBorrow: false, items: [...]}
    St->>L: pays ₹600 cash
    alt collect everything
        L->>API: POST /users/{id}/fines/collect
        F->>DB: SELECT unpaid returned records FOR UPDATE
    else collect one record
        L->>API: POST /issues/{id}/fine/collect
        F->>DB: SELECT record FOR UPDATE (must be returned and unpaid)
    end
    F->>DB: paidFine = true, finePaidAt = now, fineCollectedBy = admin email
    F-->>L: {amountCollected: 600, recordsCleared: N, collectedBy}
```

- The running fine (₹20 here) is **not collectable yet** because the book is still out. It becomes a normal
  fine when the book is returned.
- `finePaidAt` and `fineCollectedBy` form a cash audit trail: who took the money, and when.

---

## 7. Due-date reminders

```mermaid
flowchart LR
    CRON["@Scheduled 09:00 IST daily"] --> Q1["issue records due tomorrow<br/>and not returned"]
    Q1 --> N["INSERT notification<br/>BOOK_RETURN_REMINDER"]
    ADM["Librarian:<br/>POST /issues/{id}/reminder<br/>POST /issues/reminders"] --> N
    N --> UI["Student sees it in<br/>GET /notifications (unread count badge)"]
```

Reminders are **in-app notifications** today. The email worker already understands a `DUE_REMINDER` event, so
adding email reminders only needs a publish call (see [ROADMAP.md](ROADMAP.md)).

---

## 8. Logout

```mermaid
sequenceDiagram
    actor U as User
    participant A as AuthController
    participant R as Redis
    participant J as JWTAuthenticationFilter
    U->>A: POST /auth/logout (Bearer token)
    A->>R: SET BL:<token> true EX <remaining lifetime>
    A-->>U: 200
    U->>J: any request with the same token
    J->>R: EXISTS BL:<token> → yes
    J-->>U: 401
```

---

## 9. Forgot password

```mermaid
sequenceDiagram
    autonumber
    actor St as Student
    participant A as AuthController
    participant P as PasswordResetService
    participant R as Redis
    participant DB as MySQL
    participant S as SmsService (SMSGate)

    St->>A: POST /auth/password/forgot {login}
    A->>P: requestReset(login)
    P->>DB: find user by email (ignore case) or by mobile number
    alt unknown, blocked or no mobile
        P-->>St: 202 generic answer (nothing is sent)
    else normal account
        P->>R: SET PWD_RESET:<userId> {otp, tries, sends} EX 600
        P->>S: "<otp> is your password reset code"
        P-->>St: 202 the same generic answer
    end
    St->>A: POST /auth/password/reset {login, otp, newPassword}
    A->>P: resetPassword(...)
    P->>R: GET PWD_RESET:<userId>
    alt wrong code
        P->>R: tries + 1 (5 wrong codes delete the key → 429)
        P-->>St: 400 Invalid or expired OTP
    else right code
        P->>P: PasswordPolicy.check(newPassword) (weak → 400, code still usable)
        P->>R: DELETE PWD_RESET:<userId> (the claim)
        P->>DB: new BCrypt hash, mustChangePassword = false
        P->>S: "your password was just changed"
        P-->>St: 200
    end
```

- The answer to `/forgot` is the same for every email, so nobody can find out which emails have accounts.
- A new request within 30 seconds, or after 5 sends, sends nothing new.
- Tokens that were issued before the reset stay valid until they expire (see the [roadmap](ROADMAP.md)).

---

## 10. Membership fee at the counter

Only when `LIBRARY_MONTHLY_FEE` is above 0. Admins never pay.

Each student's month runs from the day they joined (`joinedOn`, entered at registration):
joined **17 Jul** → pays for 17 Jul–16 Aug, the next fee is due on **17 Aug**, then 17 Sep, and so on.

```mermaid
sequenceDiagram
    autonumber
    actor St as Student
    actor L as Librarian
    participant API as MembershipController
    participant M as MembershipService
    participant DB as MySQL

    L->>API: GET /users/membership/pending
    API->>M: pendingFees()
    M-->>L: [{name: Asha, dueSince: 2026-08-17, daysOverdue: 34, amountDue: 200}, ...]
    L->>API: GET /users/{id}/membership
    M-->>L: {joinedOn: 2026-07-17, duePeriods: [17 Aug–16 Sep, 17 Sep–16 Oct], amountDue: 200}
    St->>L: pays ₹300 cash (two due months + one in advance)
    L->>API: POST /users/{id}/membership/collect {months: 3}
    API->>M: collect(id, 3)
    M->>DB: SELECT user FOR UPDATE
    M->>DB: INSERT membership_fee_payment for 17 Aug, 17 Sep, 17 Oct
    M-->>L: {amountCollected: 300, paidUntil: 2026-11-16, nextDueDate: 2026-11-17}
```

- The oldest unpaid month is paid first. At most 12 months can be paid in advance.
- Without a body, `collect` takes exactly what is due now.
- Joined on the 31st: the fee falls due on the last day of shorter months (28 Feb, 30 Apr), then on the 31st again.
- The joining date can be corrected (`PUT /users/{id}/membership/joined-on`) until the first fee is collected.

---

## 11. Dues reminder

```mermaid
flowchart LR
    CRON["@Scheduled every day<br/>10:00 IST"] --> DAY["MonthlyDuesReminderService.remindDueToday"]
    DAY --> PICK["fee unpaid and due today,<br/>or 3, 6, 9... days ago<br/>(fines only: on the 1st)"]
    ADM["Librarian: Remind everyone now<br/>POST /users/payment-reminders"] --> ALL["remindAll: everyone who owes"]
    PICK --> EACH["active students<br/>(not admins, not blocked)"]
    ALL --> EACH
    EACH --> N["in-app notification<br/>PAYMENT_REMINDER"]
    EACH --> E["SQS event MONTHLY_DUES"] --> W["LibraryEventsQueueWorker"] --> SES["SES email"]
    EACH --> SMS["SMSGate SMS<br/>Rs 545 (fee Rs 500 for 17 Aug - 16 Sep 2026, fines Rs 45)"]
```

- Example: Asha's fee fell due on 17 Aug. She gets a reminder on 17, 20, 23 and 26 Aug... until the librarian
  records the payment. The cadence comes from the dates, so nothing extra is stored.
- One failed SMS or email does not stop the others. The result counts them:
  `{studentsChecked, studentsReminded, totalDue, emailsQueued, smsSent, smsFailed}`.
- The SMS uses `Rs` instead of `₹` so it stays plain text (160 characters per SMS).
- The schedule is `library.dues-reminder.cron` (default `0 0 10 * * *`) and the gap is
  `library.dues-reminder.every-days` (default 3).
