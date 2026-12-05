# API reference

Base URL: `http://localhost:8080`. Live, try-it-out docs: **Swagger UI** at `/swagger-ui/index.html`.

**Conventions**
- Auth: send `Authorization: Bearer <jwt>` (from `POST /api/v1/auth/login`).
- Roles:
  - 🌐 public: no token needed;
  - 👤 any logged-in user;
  - 🛡️ `ADMIN` (librarian).
- **Paged lists** take `page` (0-based), `size` (default 10, max 100), `sortBy` and `sortDir` (`asc`/`desc`).
  They return Spring's page JSON: `{content: [...], totalElements, totalPages, number, size, ...}`.
- **Multipart endpoints** take a JSON part (`book`, `category` or `data`) plus an optional image part. Images
  must be image types, max 10 MB.
- **Image links** (`bookCoverPhoto`, `avatar`, `categoryPhoto`) are pre-signed S3 links that work for 12 hours
  (`AWS_S3_SIGNED_URL_DURATION`). The bucket stays private, so don't store these links; fetch the object again.
- Errors always look like `{timestamp, status, error, message, path}` (see
  [ARCHITECTURE.md §12](ARCHITECTURE.md#12-error-handling)).
- While `mustChangePassword` is true, every endpoint except `GET /users/me`, `PUT /users/me/password` and
  `POST /auth/logout` returns `403 {code: "PASSWORD_CHANGE_REQUIRED"}`.

---

## Auth: `/api/v1/auth`

| Method | Path | Role | Body | Response |
|---|---|---|---|---|
| POST | `/login` | 🌐 | `{login, password}` | `login` is an email or a mobile number (`9876543210`, `+91 98765 43210`, `09876543210` all work). The old `{email, password}` body still works. `200 {jwtToken, email, roles, mustChangePassword, message}` · `401` bad credentials (the same message for an unknown email or number) · `403` blocked |
| POST | `/logout` | 👤 | none | `200 {success, message}`. The token is blacklisted until it expires |
| POST | `/password/forgot` | 🌐 | `{login}` (email or mobile number; `{email}` still works) | `202 {success, message, expiresInSeconds: 600, resendAfterSeconds: 30}`. The same answer for unknown, blocked or no-mobile accounts (nothing is sent to them) · `400` nothing entered |
| POST | `/password/reset` | 🌐 | `{login, otp, newPassword}` (the same email or number used for `/forgot`) | `200 {success, message}` · `400` wrong or expired code, or weak password (the code stays usable) · `429` 5 wrong codes (the reset is cancelled) |

There is **no public sign-up** and no email OTP. Students are created by the librarian, with an SMS OTP (below).

**Forgot password:** the 6-digit code goes by SMS to the account's verified mobile. It is valid for 10 minutes and
works once. A new request within 30 seconds, or after 5 sends, sends nothing new. After the reset the student gets
a "password was just changed" SMS, and `mustChangePassword` is cleared. Tokens that were issued before the reset stay
valid until they expire.

---

## Student registration: `/api/v1/users/registrations` 🛡️

| Method | Path | Body | Response |
|---|---|---|---|
| POST | `` | `{name, email, mobileNumber, joinedOn?}` (`joinedOn` = `yyyy-MM-dd`, default today, at most a year back) | `202 {registrationId, mobileNumber (masked), expiresInSeconds: 600, resendAfterSeconds: 30}` · `409` email or mobile taken · `503` SMS failed |
| POST | `/{registrationId}/resend-otp` | none | `200` · `429` cooldown (30 s) or more than 5 sends |
| POST | `/{registrationId}/verify` | `{otp}` | `201 {userId, name, email, mobileNumber, temporaryPassword, smsSent}` · `400` wrong code (N left) · `404` expired · `409` already completed · `429` 5 wrong codes |

`mobileNumber` accepts `9876543210`, `+919876543210`, `09876543210` and similar. It is stored as `+91XXXXXXXXXX`.

---

## Admins: `/api/v1/admins` 🛡️

| Method | Path | Body | Response |
|---|---|---|---|
| POST | `` | multipart: `data` = JSON string `{name, email, password}`, `avatar` (optional) | `201 {message, id, email}`. The new admin must change the password at first login |

---

## Users: `/api/v1/users`

| Method | Path | Role | Body / params | Response |
|---|---|---|---|---|
| GET | `/me` | 👤 | none | `UserDTO {id, name, avatar, email, mobileNumber, roles, locked}` |
| PUT | `/me` | 👤 | multipart: `data` = JSON string `{name}`, `avatar` (optional) | updated user. Email and mobile cannot be changed here |
| PUT | `/me/password` | 👤 | `{oldPassword, newPassword}` | `200` · `400` wrong old password or weak new one. Clears `mustChangePassword` |
| GET | `/me/dashboard` | 👤 | none | `{totalBooks, booksOverdue, totalFine, totalReturnedBooks}` |
| GET | `/me/fine` | 👤 | none | `{fine, unpaidFine, runningFine, limit, canBorrow, items: [...]}` |
| GET | `` | 🛡️ | `q` (name or email contains, or digits of the mobile number: `98765 43210` works), paging | page of `UserDTO` |
| GET | `/{id}` | 🛡️ | UUID | `UserDTO` |
| GET | `/{id}/fines` | 🛡️ | UUID | same shape as `/me/fine` |
| POST | `/{id}/fines/collect` | 🛡️ | none | `{amountCollected, recordsCleared, collectedBy, ...}` · `409` nothing collectable (for example, the book is still out) |
| PUT | `/{id}/block` | 🛡️ | none | `{success, message}`. A blocked user cannot log in |
| PUT | `/{id}/unblock` | 🛡️ | none | `{success, message}` |
| DELETE | `/{id}` | 🛡️ | none | `{success, message}` |
| GET | `/me/membership` | 👤 | none | `{monthlyFee, paysMembership, joinedOn, currentPeriod: {start, end}, duePeriods: [{start, end}], amountDue, dueSince, daysOverdue, nextDueDate, paidUntil, canChangeJoinedOn, payments: [{periodStart, periodEnd, amount, paidAt, collectedBy}]}`. Each student's month runs from their joining date (joined 17 Jul → 17 Jul–16 Aug, next fee due 17 Aug) |
| GET | `/{id}/membership` | 🛡️ | UUID | same shape as `/me/membership` |
| GET | `/membership/pending` | 🛡️ | none | the "Fees pending" list for the dashboard: `{date, monthlyFee, count, totalDue, students: [{userId, name, email, mobileNumber, blocked, periodsDue, amountDue, dueSince, daysOverdue}]}`, longest-waiting first |
| PUT | `/{id}/membership/joined-on` | 🛡️ | `{joinedOn: "2026-07-17"}` | corrects the day the fee cycle starts, returns the new membership summary · `400` future date, more than a year ago, or an admin · `409` a fee was already collected |
| POST | `/{id}/membership/collect` | 🛡️ | optional `{months}` | `{success, message, amountCollected, periodsPaid: [{start, end}], collectedBy, collectedAt, paidUntil, nextDueDate}`. Without a body, every month due now is collected. With `months`, the oldest unpaid months are paid first and the rest in advance (at most 12 ahead) · `400` admin, `months < 1` or too many · `409` fee is off or nothing is due |
| POST | `/payment-reminders` | 🛡️ | none | sends the dues email + SMS + notification to **everyone** who owes, right now: `{date, studentsChecked, studentsReminded, totalDue, emailsQueued, smsSent, smsFailed}`. The daily job reminds each student on their fee date and every 3 days after it |
| PUT | `/{id}/avatar` | 🛡️ | multipart: `avatar` | updated user |
| DELETE | `/{id}/avatar` | 🛡️ | none | `{success, message}` |

---

## Books: `/api/v1/books`

| Method | Path | Role | Body / params | Response |
|---|---|---|---|---|
| GET | `` | 👤 | `q` (title, author or ISBN contains), `categoryId`, `author`, `available`, paging | page of `BookDTO` |
| GET | `/{id}` | 👤 | none | `BookDTO {id, title, authorName, isbn, quantity, available, bookCoverPhoto, categoryId, category}` |
| GET | `/{id}/similar` | 👤 | none | `BookDTO[]` (same author or same category) |
| GET | `/count` | 👤 | none | `{...}` with the total number of books |
| GET | `/trending` | 🌐 | `page`, `size` | page of books ordered by `borrowCount` |
| GET | `/recent` | 🌐 | `page`, `size` | page of the newest books |
| GET | `/low-stock` | 🛡️ | `threshold` (default 2), paging | page of books with `quantity ≤ threshold` |
| POST | `` | 🛡️ | multipart: `book` (JSON part, `application/json`), `cover` (optional) | `201` saved book |
| PUT | `/{id}` | 🛡️ | multipart: `book`, `cover` (optional) | updated book |
| PATCH | `/{id}/stock` | 🛡️ | `{quantity}`, a **change**: `+5` adds, `-2` removes | `200` · `400` if the result would be negative |
| DELETE | `/{id}` | 🛡️ | none | `200` · `409` if the book has issue history |
| DELETE | `/{id}/cover` | 🛡️ | none | `{success, message}` |

---

## Categories: `/api/v1/categories`

| Method | Path | Role | Body | Response |
|---|---|---|---|---|
| GET | `` | 👤 | none | `CategoryDTO[] {id, name, description, categoryPhoto}` |
| GET | `/{id}` | 👤 | none | `CategoryDTO` |
| GET | `/count` | 👤 | none | number |
| GET | `/top` | 🌐 | none | the 5 categories with the most books |
| POST | `` | 🛡️ | multipart: `category` (JSON part), `cover` (optional) | `201` |
| PUT | `/{id}` | 🛡️ | multipart: `category`, `cover` (optional) | updated category |
| DELETE | `/{id}` | 🛡️ | none | `200` · `409` if it still has books |
| DELETE | `/{id}/cover` | 🛡️ | none | `{success, message}` |

---

## Issues (loans): `/api/v1/issues`

| Method | Path | Role | Body / params | Response |
|---|---|---|---|---|
| POST | `` | 🛡️ | `{userId, bookId}` | `201 {issueRecordId, message, ...}` · `400` missing field or a librarian account · `404` unknown student or book · `409` no copy available, student blocked, already has a copy, or fine above the limit |
| POST | `/{id}/return` | 🛡️ | none | `200 {issueRecordId, lateDays, fine, html, success}` · `409` already returned |
| GET | `/me` | 👤 | `status` = `all`\|`active`\|`overdue`\|`returned`, `q`, paging (default sort `id desc`) | page of `IssueRecordResponseDTO` |
| GET | `` | 🛡️ | `status`, `userId` (UUID), `bookId`, `q`, paging | page of `IssueRecordResponseDTO` |
| GET | `/{id}` | 🛡️ | none | `IssueRecordResponseDTO` |
| POST | `/{id}/fine/collect` | 🛡️ | none | marks one fine as paid · `409` not returned, no fine, or already collected |
| POST | `/{id}/reminder` | 🛡️ | none | in-app reminder to that borrower |
| POST | `/reminders` | 🛡️ | none | in-app reminders for every book due tomorrow |

`IssueRecordResponseDTO`: `{issueRecordId, title, authorName, isbn, issueDate, dueDate, returnDate, isReturn,
fine, paidFine, finePaidAt, studentName}`.

---

## Notifications: `/api/v1/notifications`

| Method | Path | Role | Body | Response |
|---|---|---|---|---|
| GET | `` | 👤 | none | `NotificationDTO[] {id, type, title, message, isRead, createdAt, issueRecordId, bookId}` |
| GET | `/unread-count` | 👤 | none | number |
| PATCH | `/{id}/read` | 👤 | none | `{success, message}` |
| PATCH | `/read-all` | 👤 | none | `{success, message}` |
| DELETE | `/{id}` | 👤 | none | `{success, message}` |
| DELETE | `` | 👤 | none | deletes the caller's **read** notifications |
| POST | `` | 🛡️ | `{email, title, message, type}` | `201`. Sends an in-app message to one user |

---

## SMS test: `/api/sms` 🛡️

| Method | Path | Body | Response |
|---|---|---|---|
| POST | `/test` | `{phoneNumber, message}` | `200 {success, id, state, phoneNumber (masked)}` · `400` invalid input · `502` gateway error |

This sends a **real SMS** through SMSGate. Use it to check the gateway phone before onboarding students.

---

## Example session (curl)

```bash
# login
TOKEN=$(curl -s localhost:8080/api/v1/auth/login -H 'Content-Type: application/json' \
  -d '{"login":"librarian@example.com","password":"<password>"}' | jq -r .jwtToken)

# create a book
curl -X POST localhost:8080/api/v1/books -H "Authorization: Bearer $TOKEN" \
  -F 'book={"title":"Clean Code","authorName":"Robert C. Martin","isbn":"9780132350884","quantity":3,"categoryId":1};type=application/json' \
  -F 'cover=@clean-code.jpg'

# start registering a student
curl -X POST localhost:8080/api/v1/users/registrations -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"name":"Asha","email":"asha@example.com","mobileNumber":"9876543210"}'

# issue book 1 to a student at the counter (userId from GET /api/v1/users?q=9876543210)
curl -X POST localhost:8080/api/v1/issues -H "Authorization: Bearer $TOKEN"   -H 'Content-Type: application/json'   -d '{"userId":"<student uuid>","bookId":1}'
```
