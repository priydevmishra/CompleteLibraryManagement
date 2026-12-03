# Roadmap and project status

Last reviewed: **December 2026**. Legend: ✅ done · 🟡 partly done · ⬜ not started.
Items marked **(good first issue)** are small and self-contained, good for new contributors.

## ✅ Done

| Area | What |
|---|---|
| Auth | JWT login, Redis-backed logout, BCrypt, strict password policy, forced password change at first login |
| Accounts | Librarian-only onboarding with mobile OTP, temporary password by SMS, bootstrap admin, admin creation, block/unblock, UUID user IDs, unique mobile |
| Catalogue | Books and categories CRUD with S3 images, search and filters, paging, trending, recent, similar, low stock, stock adjustment |
| Circulation | Issue and return with row locks, 14-day loans, one copy per book, history filters for students and admins |
| Fines | ₹5/day, ₹500 borrowing cap (counts running fines), cash collection per record or all at once, audit (who and when) |
| Membership | Optional monthly fee (`LIBRARY_MONTHLY_FEE`) counted from each student's joining date, "Fees pending" dashboard list, cash collection (oldest first, up to 12 months ahead), one row per paid month |
| Password reset | Forgot password with an SMS OTP to the verified mobile, 30 s cooldown, 5 sends, 5 wrong codes, security SMS afterwards |
| Notifications | In-app notifications, unread count, read and delete, admin messages, daily 09:00 reminders |
| Email | SQS + SES worker for issue, return and dues-reminder emails, published after commit |
| Dues reminder | Daily at 10:00: unpaid fee on its due date and every 3 days after (fines only: on the 1st), by email (SES), SMS (SMSGate) and in-app. Admins can also remind everyone now |
| SMS | SMSGate (Android phone) for the onboarding OTP, temporary password, password-reset OTP and fee reminders |
| Quality | Single error format, about 280 automated tests, `/api/v1` URL clean-up, Swagger |

---

## 🔴 Must do before publishing the repository

| # | Task | Why |
|---|---|---|
| 1 | ✅ Sender email is now `MAIL_FROM`. `SqsTester.java` is deleted. AWS queue URLs, the bucket and the library name have no personal defaults | Done |
| 2 | **Old commits still contain secrets and personal data**: a hard-coded MySQL password and JWT secret, a personal email and the AWS account ID. Publish a **fresh repository with squashed history**, or rewrite history with `git filter-repo` | Deleting a file does not remove it from history |
| 3 | **Change the MySQL password** that appeared in those old commits | Assume anything that was ever committed is public |
| 4 | Rotate the current AWS keys (the SQS calls already return 403) and use an IAM user or role with least privilege | |
| 5 | Add a `LICENSE` (MIT or Apache-2.0) | Without one, nobody may legally reuse the code |
| 6 | Commit the current work (nothing from the latest features is committed yet) | |

## 🟠 Production hardening

| Task | Notes |
|---|---|
| ⬜ **Flyway** migrations, `ddl-auto=validate` | Repeatable schema changes. The UUID migration was done by hand |
| ⬜ Turn off `show-sql`, set `spring.jpa.open-in-view=false`, remove the deprecated `MySQL8Dialect` | Noise, performance and warnings |
| ⬜ Configurable CORS origins (`CORS_ALLOWED_ORIGINS`) | Hard-coded LAN IPs today **(good first issue)** |
| ⬜ Spring Boot **Actuator** (`/actuator/health`) | For load balancers and uptime checks **(good first issue)** |
| ⬜ `Dockerfile` + `docker-compose.yml` (app + MySQL + Redis) | One-command start for contributors |
| ⬜ **GitHub Actions** CI: `./mvnw test` on every PR | |
| ⬜ Swagger "Authorize" button (JWT bearer scheme in the OpenAPI config) | **(good first issue)** |
| ⬜ `dev` / `prod` Spring profiles | |
| ⬜ **ShedLock** for `@Scheduled` jobs | Needed before running more than one instance |
| ⬜ Login brute-force protection (lock after N failures, Redis counter) | |
| ⬜ Rate limiting on public endpoints | |
| ⬜ Structured JSON logs + request ID | |

## 🟡 Features: partly done

| Task | State |
|---|---|
| 🟡 **Email due-date reminders** | `LibraryEventsQueueWorker` handles `DUE_REMINDER`, but nothing publishes it. Publish it from `NotificationService.createReturnReminder` **(good first issue)** |
| 🟡 Bean validation | Registration and passwords are validated by hand. Books, categories and notifications need `@Valid` + constraints **(good first issue)** |
| 🟡 SMSGate | Code and tests are done, but it has never been tried with real credentials and a real phone |
| 🟡 Password reset and old tokens | A reset does not log out sessions that are already open. Store a `passwordChangedAt` and reject older JWTs |
| 🟡 Membership fee history | Changing `LIBRARY_MONTHLY_FEE` changes what unpaid months cost. Paid months keep the amount that was paid |

## ⬜ Features: not started

| Feature | Idea |
|---|---|
| Admin edits a student's email or mobile | With OTP re-verification of the new number |
| CSV bulk student import | For the start of a school year |
| Renew / extend a loan | Once, only if not overdue and nobody is waiting |
| Reservations / wait-list | Notify the first student in the queue when a copy is returned |
| Fine receipts | PDF or printable receipt for cash collected |
| Reports | Daily collections, most-borrowed books, defaulters list (CSV export) |
| Book copies with barcodes | A `book_copy` table instead of a single `quantity`, for real shelf tracking |
| Audit log | Who changed which book or user, and when |
| Integration tests with **Testcontainers** (MySQL + Redis) | Replaces the skipped full-context test |

## 🧹 Clean-up

| Item | Action |
|---|---|
| ✅ Email OTP flow, SNS/log SMS senders, `Otp`/`Roles` entities, unused DTOs, `PageMixin`, the S3 CRT client | Removed in December 2026 |
| Some `NotificationService` responses return `200 {success: false}` and Hinglish messages | Throw proper exceptions (404/409) and use English messages |
| Return response contains the full receipt `html` | Return structured data, and let the frontend render the receipt |

## Frontend (separate repository)

A new React + Tailwind frontend (`library-frontend`, next to this folder) uses the `/api/v1` URLs and has every
screen: student and librarian dashboards, OTP registration, forced password change, forgot password, fines and
membership. The **old** frontend still calls the old URLs. If you keep using it, it is missing:
- `/api/v1` URLs;
- the student-registration (OTP) screen for the librarian;
- the forced password-change popup;
- the fine summary and collect buttons;
- the forgot-password screens and the membership-fee screen;
- UUID user IDs.

See [API_MIGRATION.md](API_MIGRATION.md).
