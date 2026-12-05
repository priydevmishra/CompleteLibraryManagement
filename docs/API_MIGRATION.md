# API migration: old URLs → `/api/v1`

Every endpoint now lives under `/api/v1`. **Old URLs no longer work.** Without a token they return 401; with a token they return 404.

## 0. Frontend setup change (do this first)

The Vite proxy currently strips `/api`. The backend now expects `/api/v1/...`, so the proxy must pass the path through unchanged:

```js
// vite.config.js
proxy: {
  "/api": { target: "http://localhost:8080", changeOrigin: true }   // remove the `rewrite` line
}
```

Then call `"/api/v1/books"` and so on from the frontend.

## 1. Paging and sorting (same everywhere)

| Param | Default | Notes |
|---|---|---|
| `page` | `0` | zero-based |
| `size` | `10` | **was `pageSize`**; capped at 100 |
| `sortBy` | `id` | unknown field → 400 |
| `sortDir` | `asc` (`desc` for issues) | `asc` / `desc` |

The response is still the same Spring `Page` JSON (`content`, `totalElements`, `totalPages`, …).

## 2. URL map

### Auth (public)
| Old | New |
|---|---|
| `POST /auth/register-user` | **Removed.** Students no longer sign up themselves; the librarian creates them (see §6) |
| `POST /auth/login` | `POST /api/v1/auth/login` |
| `POST /auth/logout` | `POST /api/v1/auth/logout` |
| `POST /otp/generate-otp` | **Removed** (email OTP is no longer part of the app) |
| `POST /otp/verify-otp` | **Removed** |

### Admins (ADMIN)
| Old | New |
|---|---|
| `POST /admin/register-admin` | `POST /api/v1/admins`: multipart `data` (JSON string) + `avatar`. Returns 201; **the avatar is now actually saved** (it was ignored before). The new admin must change the password at first login |

### Books
| Old | New |
|---|---|
| `GET /books` (all) | `GET /api/v1/books` |
| `GET /books/search?keyword=` | `GET /api/v1/books?q=` (matches title **or** author). Returns a **page** now, not a plain list |
| `GET /books/available` | `GET /api/v1/books?available=true` |
| `GET /books/category/{catId}` and `GET /categories/{id}/books` | `GET /api/v1/books?categoryId={id}` |
| `GET /books/author/{authorName}` | `GET /api/v1/books?author=` (exact name, any case) |
| `GET /books/{id}` | `GET /api/v1/books/{id}` |
| `GET /books/{id}/similar` | `GET /api/v1/books/{id}/similar` |
| `GET /books/trending` *(public)* | `GET /api/v1/books/trending?page&size` |
| `GET /books/recent` *(public)* | `GET /api/v1/books/recent?page&size` |
| `GET /books/count` | `GET /api/v1/books/count` |
| `GET /books/low-stock` (ADMIN) | `GET /api/v1/books/low-stock?threshold=2` |
| `POST /books` (ADMIN) | `POST /api/v1/books`: multipart **`book`** (was `bookDTO`; JSON part sent as `application/json`) + **`cover`** (was `bookCoverPhoto`). Returns 201 |
| `PUT /books/{id}` (ADMIN) | `PUT /api/v1/books/{id}`: multipart `book` + `cover` |
| `DELETE /books/{id}` (ADMIN) | `DELETE /api/v1/books/{id}` |
| delete cover (ADMIN) | `DELETE /api/v1/books/{id}/cover` |
| update stock (ADMIN) | `PATCH /api/v1/books/{id}/stock`, body `{quantity}` |

The filters combine, e.g. `GET /api/v1/books?q=potter&categoryId=3&available=true&sortBy=title`.

### Categories
| Old | New |
|---|---|
| `GET /categories` | `GET /api/v1/categories` |
| `GET /categories/{id}` | `GET /api/v1/categories/{id}` |
| `GET /categories/top` *(public)* | `GET /api/v1/categories/top` |
| `GET /categories/count` | `GET /api/v1/categories/count` |
| `POST /categories` (ADMIN) | `POST /api/v1/categories`: multipart **`category`** (was `dto`; JSON part sent as `application/json`) + **`cover`** (was `coverPhoto`). Returns 201 |
| `PUT /categories/{id}` (ADMIN) | `PUT /api/v1/categories/{id}`: multipart `category` + `cover` |
| `DELETE /categories/{id}` (ADMIN) | `DELETE /api/v1/categories/{id}` (409 if it still has books) |
| `DELETE /categories/{categoryId}/coverPhoto` (ADMIN) | `DELETE /api/v1/categories/{id}/cover` |

### Users
| Old | New |
|---|---|
| `GET /users/profile` | `GET /api/v1/users/me` |
| `PUT /users/profile` | `PUT /api/v1/users/me`: multipart `data` (JSON string, `{name}`) + `avatar`. The mobile number can no longer be changed here (it is OTP-verified) |
| `PUT /users/change-password` | `PUT /api/v1/users/me/password`, body `{oldPassword, newPassword}`. **Response changed**, see §3 |
| `GET /users/dashboard` | `GET /api/v1/users/me/dashboard` |
| `GET /users/fine` | `GET /api/v1/users/me/fine` returns `{fine, unpaidFine, runningFine, limit, canBorrow, items[]}` (`fine` is still the total) |
| `GET /users/issued` | `GET /api/v1/issues/me?status=active` |
| `GET /users/history` | `GET /api/v1/issues/me?status=returned` |
| `GET /users` + `GET /users/search?keyword=` (ADMIN) | `GET /api/v1/users?q=` |
| `GET /users/{id}` (ADMIN) | `GET /api/v1/users/{id}` |
| `DELETE /users/{id}` (ADMIN) | `DELETE /api/v1/users/{id}` |
| block / unblock (ADMIN) | `PUT /api/v1/users/{id}/block`, `PUT /api/v1/users/{id}/unblock` |
| `PUT /users/{id}/avatar` (ADMIN) | `PUT /api/v1/users/{id}/avatar` (multipart `avatar`). **Response changed**, see §3 |
| `DELETE /users/{id}/avatar` (ADMIN) | `DELETE /api/v1/users/{id}/avatar`. **Response changed**, see §3 |

### Issues (borrowing)
`status` = `all` (default) | `active` (still out) | `overdue` (still out, past due) | `returned`. It is case-insensitive; any other value → 400.

| Old | New |
|---|---|
| `POST /issuerecord/issuethebook/{bookId}` | `POST /api/v1/issues`, body `{ "userId": "<student id>", "bookId": 12 }`. Returns 201. **Librarian only** (students get 403) |
| `POST /issuerecord/returnthebook/{id}` | `POST /api/v1/issues/{id}/return`. **Librarian only** |
| `GET /issuerecord/active-user` | `GET /api/v1/issues/me?status=active` |
| `GET /issuerecord/history?keyword=` | `GET /api/v1/issues/me?q=` (own records only) |
| `GET /issuerecord/active` (ADMIN) | `GET /api/v1/issues?status=active` |
| `GET /issuerecord/overdue` (ADMIN) | `GET /api/v1/issues?status=overdue` |
| `GET /issuerecord/book/{bookId}` (ADMIN) | `GET /api/v1/issues?bookId={bookId}` |
| *(new)* all records of one user (ADMIN) | `GET /api/v1/issues?userId={id}` |
| `GET /issuerecord/{id}` (ADMIN) | `GET /api/v1/issues/{id}` |
| `POST /notifications/reminders/{issueRecordId}` (ADMIN) | `POST /api/v1/issues/{id}/reminder` |
| `POST /notifications/reminders/bulk` (ADMIN) | `POST /api/v1/issues/reminders` |

### Notifications
| Old | New |
|---|---|
| `GET /notifications` | `GET /api/v1/notifications` |
| `GET /notifications/unread-count` | `GET /api/v1/notifications/unread-count` |
| `PATCH /notifications/{id}/read` | `PATCH /api/v1/notifications/{id}/read` |
| `PATCH /notifications/read-all` | `PATCH /api/v1/notifications/read-all` |
| `DELETE /notifications/{id}` | `DELETE /api/v1/notifications/{id}` |
| `DELETE /notifications` | `DELETE /api/v1/notifications` |
| `POST /notifications/send?email=&...` (ADMIN) | `POST /api/v1/notifications`, **JSON body** `{email, title, message, type}`. Returns 201 |
| `POST /notifications/sqs` (ADMIN) | **Removed.** It let anyone with admin rights push raw messages into the OTP email queue |

## 3. Responses that changed shape

Only the odd responses changed. DTO and page responses are the same as before.

| Endpoint | Before | Now |
|---|---|---|
| `PUT /api/v1/users/me/password` | plain text | `{success:true, message:"Password changed successfully"}` |
| `PUT /api/v1/users/{id}/avatar` | plain text / empty | `{success:true, message:"Avatar updated successfully"}` |
| `DELETE /api/v1/users/{id}/avatar` | plain text / empty | `{success:true, message:"Avatar removed successfully"}` |
| Create endpoints (admin, student, book, category, issue, notification) | 200 | **201** |

Errors keep the same shape everywhere: `{timestamp, status, error, message, path}`.

## 4. Frontend calls that never existed on the backend

The frontend calls these, but the backend has never had them:

- `/issuerecord/send-reminder` → use `POST /api/v1/issues/{id}/reminder`
- `/issuerecord/resend-receipt/{id}` → not implemented
- `/recommendations/mood` → not implemented
- The admin "all issue records" page called the user-only `/issuerecord/history`. Use `GET /api/v1/issues` instead.

Frontend files to update: `src/services/api.js`, `src/api/authApi.js`, `src/api/bookApi.js`, `src/pages/auth/LoginPage.jsx`, `src/pages/auth/RegisterAdminPage.jsx`, `vite.config.js`.

## 5. Borrowing rules, fines and passwords (added later)

### Issuing rules (`POST /api/v1/issues`, librarian only)
- **Only the librarian issues and takes back books**, at the counter. Students can only list their own issues (`GET /api/v1/issues/me`).
- **One copy per book.** A student who still has a book can't be issued the same book again until it is returned. → **409** `"Asha already has '<title>'. Take it back before issuing it again."`
- **Blocked accounts** can't be issued books → **409**. Librarian accounts can't be issued books → **400**.
- **Fine limit.** If the student's total fine is **more than ₹500**, nothing can be issued to them. → **409** `"Asha cannot borrow books: the unpaid fine is ₹620, which is more than the ₹500 limit. ..."`
  - The total is unpaid fines on returned books **plus** the fine still growing on overdue books that haven't been returned.
  - Exactly ₹500 is still allowed.
  - The limit is set by `library.fine.max-unpaid` in `application.properties`.

### Cash fine collection (ADMIN)
| Endpoint | What it does |
|---|---|
| `GET /api/v1/users/{id}/fines` | What the user owes: `{fine, unpaidFine, runningFine, limit, canBorrow, items[]}`. In `items`, `type` is `UNPAID` (book returned, cash can be taken now) or `RUNNING` (book still out, fine still growing) |
| `POST /api/v1/users/{id}/fines/collect` | Admin took the cash for **all** unpaid fines → marks them paid. Returns `{amountCollected, recordsCleared, collectedBy, collectedAt, remainingRunningFine}` |
| `POST /api/v1/issues/{id}/fine/collect` | Same, for the fine of **one** returned book |

- Every payment saves **which admin** took the cash and **when** (`fineCollectedBy`, `finePaidAt` on the issue record).
- Collecting twice, or collecting before the book is returned, gives **409** with the reason.
- Issue responses now also include `paidFine` and `finePaidAt`.

### Passwords
Register, create-admin and change-password now reject weak passwords with **400** `"Password is too weak: <every rule broken>."`. A strong password:
- is 8–64 characters with no spaces
- has at least one uppercase letter, one lowercase letter, one digit and one special character
- does not contain the part of the email before `@`
- does not contain a common word such as `password`, `qwerty`, `admin` or `123456`

A wrong *old* password in change-password now returns **400** "Old password is incorrect" (it used to be 401, which looked like being logged out).

## 6. Accounts: librarian creates students, UUID user IDs

### User IDs are UUIDs now
- Every `{id}` of a **user** is a UUID string, e.g. `GET /api/v1/users/517a0d5f-24fe-47c8-b54c-842fcc40b622`. This covers `/users/{id}`, `/users/{id}/fines`, `/users/{id}/block`, `?userId=` on `/issues`, `userId` in responses, and `UserDTO.id`.
- A malformed UUID gives **400**.
- Books, categories, issues and notifications still use numeric IDs.
- Email and mobile number are **unique**. The mobile is stored as `+91XXXXXXXXXX`; any common format is accepted on input (`98765 43210`, `09876543210`, `+91-98765-43210`).

### There is no self-sign-up
`POST /api/v1/auth/register` is gone (404). Only the librarian (ADMIN) creates student accounts, at the counter, in two steps:

| Step | Endpoint | Body | Result |
|---|---|---|---|
| 1 | `POST /api/v1/users/registrations` | `{name, email, mobileNumber}` | **202** `{registrationId, mobileNumber:"+91******3210", expiresInSeconds:600, resendAfterSeconds:30}`. A 6-digit OTP goes by SMS to the student's phone. **Nothing is saved yet** |
| (opt.) | `POST /api/v1/users/registrations/{registrationId}/resend-otp` | – | New OTP. Allowed after 30 s, at most 5 sends |
| 2 | `POST /api/v1/users/registrations/{registrationId}/verify` | `{otp}` | **201** `{userId, name, email, mobileNumber, temporaryPassword, smsSent}`. The account is created and the temporary password is SMSed to the student |

- The librarian screen should show `temporaryPassword` **once**, in case the SMS is late. If `smsSent` is false, hand it over in person.
- Errors:
  - Email or mobile already used → **409**.
  - Invalid mobile or email → **400**.
  - Wrong OTP → **400** "Wrong OTP. N attempt(s) left". After 5 wrong codes → **429** and the librarian must start again.
  - Expired, or already completed → **404**.
  - SMS provider down → **503**.

### First login: forced password change
- `POST /api/v1/auth/login` now also returns `mustChangePassword`. When it is `true`, **show the "set your password" popup**.
- Until the password is changed, the backend answers **every other call** with **403** `{ "code": "PASSWORD_CHANGE_REQUIRED", ... }`. The only calls allowed are:
  - `GET /api/v1/users/me`
  - `PUT /api/v1/users/me/password` with `{oldPassword: <temporary>, newPassword}`
  - `POST /api/v1/auth/logout`
- After a successful change the student can use everything, including editing the profile with `PUT /api/v1/users/me`.
- This applies to students created by the librarian, admins created by another admin, and the bootstrap admin.

### First admin (bootstrap)
On startup, if the database has **no admin**, the app creates one from these values in `local-secrets.properties` (or environment variables):
- `BOOTSTRAP_ADMIN_EMAIL`
- `BOOTSTRAP_ADMIN_PASSWORD`
- `BOOTSTRAP_ADMIN_NAME`
- `BOOTSTRAP_ADMIN_MOBILE`

That admin must change the password at first login. Once any admin exists, these values are ignored.

### SMS
All SMS (student OTP and temporary password) go through SMSGate, see §7.

## 7. SMS through the Android SMS Gateway (SMSGate)

**Setup**
1. Install the SMSGate app on an Android phone that has a SIM with SMS balance.
2. In the app, turn on **Cloud server** and copy the username and password it shows.
3. Put them in `local-secrets.properties` as `SMSGATE_USERNAME` and `SMSGATE_PASSWORD`.
4. Optional: set `SMSGATE_URL`. The default is `https://api.sms-gate.app/3rdparty/v1/message`.

**Test it (ADMIN only, sends a real SMS)**
```
POST /api/sms/test
{ "phoneNumber": "9876543210", "message": "Hello from the library" }
```
- **200** `{success:true, id, state:"Pending", phoneNumber:"+91******3210"}`: SMSGate accepted the message. The phone sends it a moment later.
- **502**: the gateway refused it or couldn't be reached. Check the server log for wrong credentials, or the phone being offline.
- **400**: the phone number or message is invalid.

Student OTPs and temporary passwords always use SMSGate.

`SmsService.sendSms(phone, message)` can be reused for any alert:
- It adds `+91` to 10-digit numbers.
- It never throws.
- It returns the gateway's `{id, state}`, or empty if the message wasn't accepted.


## 8. New screens: forgot password and membership fee (December 2026)

These endpoints are new, so the frontend has no old URL to replace. Full details are in [API.md](API.md).

**Forgot password (login page, no token)**
1. `POST /api/v1/auth/password/forgot` `{login}` (email or mobile number) → always `202` with the same message. Show "If the account
   exists, a code was sent by SMS" and a 30-second resend timer (`resendAfterSeconds`).
2. `POST /api/v1/auth/password/reset` `{login, otp, newPassword}`:
   - `200`: go to the login page;
   - `400`: show `message` (wrong or expired code, or weak password);
   - `429`: too many wrong codes, start again from step 1.

**Membership (only when the library sets a monthly fee)**
- Each student's month runs from their joining date (joined 17 Jul → 17 Jul–16 Aug, next fee due 17 Aug).
- Student: `GET /api/v1/users/me/membership`. Hide the card when `paysMembership` is false. Show `amountDue`,
  `duePeriods`, `dueSince` and `nextDueDate`.
- Librarian, on the student's page: `GET /api/v1/users/{id}/membership`, and a "Collect" button that calls
  `POST /api/v1/users/{id}/membership/collect` with no body (everything due) or `{months: N}` (N months,
  oldest first, the rest in advance). While `canChangeJoinedOn` is true, the joining date can be corrected with
  `PUT /api/v1/users/{id}/membership/joined-on`.
- Librarian dashboard: `GET /api/v1/users/membership/pending` lists everyone whose fee is unpaid.
- Registration form: send `joinedOn` (`yyyy-MM-dd`) with the student's details; it defaults to today.
- Librarian, optional: a "Remind everyone now" button → `POST /api/v1/users/payment-reminders`. Show
  the counts it returns. A daily job also reminds each student on their fee date and every 3 days after it.
- Notifications of type `PAYMENT_REMINDER` can appear in the notification list.
