# Library Management System: Frontend

React frontend for the [Library Management backend](../backend) (Spring Boot). Both live in this monorepo:
this app in `frontend/`, the API in `backend/`.
One app, two dashboards: **students** see the books issued to them and track their dues, and
**librarians** run the counter (issuing and returns, catalogue, students, fines and membership fees).

Built with React 19, React Router 7, Tailwind CSS 4 and Vite. Plain JavaScript, no UI kit.

## What's in it

**Student**
- Dashboard: books on loan with due dates, overdue count, fines and membership due, new arrivals
- Browse books: search, filter by category and availability, sort, paging
- Book page: details, copies on the shelf, similar books. Students ask at the counter to get a book;
  they can't issue or return books themselves
- My books: on loan / overdue / returned, with the due date and the fine on each loan (view only)
- Fines & fees: fine breakdown (unpaid vs still growing), membership months due, payment history
- Notifications, profile (name and photo), change password

**Librarian**
- Overview: titles, members, books out, overdue list, latest loans, titles running low,
  and buttons to send due-date or monthly-dues reminders right away
- Issue a book: pick the student (name, email or mobile number) and the book (title, author or ISBN;
  a barcode scan plus Enter picks it), then confirm. Fine limits are shown before issuing
- Circulation: every loan with filters and search; issue, mark returned, remind, collect a fine
- Books: add, edit, cover upload, stock +/−, delete
- Categories
- Students: search by name, email or mobile, register a new student (3-step OTP wizard), student
  page with "Issue a book", fines, membership collection, loans with "Book back", message,
  block/unblock, delete
- Staff: list librarians and add a new one

**Accounts**
- Log in, forgot password (SMS code), and the forced "set your own password" screen after the
  first login with a temporary password
- Sessions that expire send you back to login; the backend's `PASSWORD_CHANGE_REQUIRED` answer
  opens the password screen automatically

## Run it

You need Node 20+ and the backend running on `http://localhost:8080`.

```bash
cd frontend
npm install
npm run dev
```

Open http://localhost:5173. In development Vite forwards every `/api` request to the backend
(see `vite.config.js`), so there is no CORS setup and nothing to configure.

Log in with the bootstrap admin from `backend/.env` (`BOOTSTRAP_ADMIN_*`). Students are
created from **Students → Register student**. Anyone can log in, or reset their password, with either their
email or their mobile number.

### Environment

Copy `.env.example` to `.env` if you need to change anything:

| Variable | Default | What it does |
|---|---|---|
| `VITE_API_URL` | empty in development, the Render backend in `.env.production` | Backend URL for a production build served from another domain. Leave empty in development (Vite proxies `/api`) |
| `VITE_LIBRARY_NAME` | `City Library` | Name in the sidebar, login page and tab title. Use the same value as the backend's `LIBRARY_NAME` |

### Build

```bash
npm run build     # output in dist/
npm run preview   # serve the build locally
npm run lint      # oxlint
```

`dist/` is a static site. Serve it from any web server with a fallback to `index.html`
(it uses client-side routing), and either put it behind the same domain as the API or set
`VITE_API_URL` and add the domain to the backend's `CORS_ALLOWED_ORIGINS`.

### Deploy on Vercel

1. Import the repository in Vercel and set **Root Directory** to `frontend` (framework preset *Vite*; build
   command `npm run build`, output `dist`).
2. Nothing to set: `.env.production` already points production builds at the backend on Render
   (`https://completelibrarymanagement.onrender.com`). To use another backend, change that file or set
   `VITE_API_URL` in the Vercel project settings (that wins over the file).
3. Deploy, then add the Vercel URL to the backend's `CORS_ALLOWED_ORIGINS`.

`vercel.json` rewrites every path to `index.html`, so deep links such as `/admin/students` survive a reload.

## Project structure

```
src/
├── api/
│   ├── client.js        fetch wrapper: token, JSON/multipart, error shape, 401 handling
│   └── index.js         one object per backend area (authApi, booksApi, issuesApi, ...)
├── context/
│   ├── AuthContext.jsx  session in localStorage, login/logout, profile
│   └── ToastContext.jsx small toast messages
├── hooks/               useAsync (load + reload + stale-response guard), useDebounce, useCountdown
├── components/
│   ├── layout/          AppLayout (sidebar + mobile drawer), AuthLayout, route guards
│   ├── ui/              Button, Field, Modal, Table, Badge, Pagination, Card, BookCover, ...
│   ├── DuesTables.jsx   fine items and membership payments (used by both roles)
│   ├── IssueBookDialog.jsx  the librarian's "Issue a book" dialog (student + book pickers)
│   └── PasswordChecklist.jsx
├── pages/
│   ├── auth/            Login, ForgotPassword, ChangePassword
│   ├── student/         StudentDashboard, Catalogue, BookDetails, MyBooks, Dues
│   ├── admin/           AdminDashboard, Circulation, ManageBooks, Categories,
│   │                    Students, RegisterStudent, StudentDetail, Staff
│   └── common/          Notifications, Profile
└── utils/               dates and ₹ formatting, password rules, config
```

## Notes on a few decisions

- **No Axios, no Redux.** One 100-line `fetch` wrapper and React context cover everything this
  app needs. `useAsync` keeps loading/error state per section, so one failing card doesn't
  blank the whole dashboard.
- **Roles are routes.** Students live under `/`, librarians under `/admin`. Guards in
  `components/layout/Guards.jsx` send each user to the right place, and to `/change-password`
  while the backend says the password must be changed.
- **Dates.** The backend sends `LocalDate` as `2026-12-03`. These are parsed by hand, not with
  `new Date(string)`, so a due date never shifts by a day because of the browser's time zone.
- **The backend decides.** Password rules, fine limits and issuing rules (and who may issue) are
  checked on the server. The UI shows hints (for example the password checklist), but always displays the
  server's error message when something is refused.
- **Money is cash at the counter.** Every "collect" button asks for confirmation and the result
  comes straight from the backend's audit (who collected, when).
