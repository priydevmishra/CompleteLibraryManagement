import { Link } from 'react-router-dom'
import { ArrowRight, BookOpen } from 'lucide-react'
import { booksApi, issuesApi, meApi } from '../../api'
import { useAuth } from '../../context/AuthContext'
import { useAsync } from '../../hooks/useAsync'
import Card, { StatCard } from '../../components/ui/Card'
import BookCover from '../../components/ui/BookCover'
import { EmptyState, ErrorState, Loader } from '../../components/ui/States'
import { daysUntil, dueLabel, firstName, formatDate, greeting, rupees } from '../../utils/format'

const today = new Date().toLocaleDateString('en-IN', { weekday: 'long', day: 'numeric', month: 'long' })

export default function StudentDashboard() {
  const { profile } = useAuth()
  const stats = useAsync(() => meApi.dashboard(), [])
  const loans = useAsync(() => issuesApi.mine({ status: 'active', size: 5, sortBy: 'dueDate', sortDir: 'asc' }), [])
  const fines = useAsync(() => meApi.fines(), [])
  const membership = useAsync(() => meApi.membership(), [])
  const recent = useAsync(() => booksApi.recent(6), [])

  const s = stats.data
  const blocked = fines.data && !fines.data.canBorrow

  return (
    <>
      <div className="mb-6">
        <h1 className="text-xl font-semibold tracking-tight">
          {greeting()}
          {profile?.name ? `, ${firstName(profile.name)}` : ''}
        </h1>
        <p className="mt-1 text-sm text-stone-500">{today}</p>
      </div>

      {blocked && (
        <div className="mb-6 rounded-lg border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900">
          Borrowing is paused: you owe {rupees(fines.data.fine)} in fines, and the limit is {rupees(fines.data.limit)}. Pay at
          the library counter to borrow again.
        </div>
      )}

      <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
        <StatCard label="On loan now" value={loans.data?.totalElements ?? '—'} />
        <StatCard label="Overdue" value={s?.booksOverdue ?? '—'} warn={s?.booksOverdue > 0} />
        <StatCard label="Fines due" value={s ? rupees(s.totalFine) : '—'} warn={s?.totalFine > 0} />
        <StatCard label="Books read" value={s?.totalReturnedBooks ?? '—'} note={s ? `${s.totalBooks} borrowed in total` : null} />
      </div>

      <div className="mt-6 grid gap-6 lg:grid-cols-3">
        <Card
          title="On loan"
          className="lg:col-span-2"
          bodyClassName=""
          action={
            <Link to="/my-books" className="text-xs text-stone-500 hover:text-stone-900">
              View all
            </Link>
          }
        >
          {loans.loading ? (
            <Loader className="py-10" />
          ) : loans.error ? (
            <ErrorState error={loans.error} onRetry={loans.reload} />
          ) : loans.data.content.length === 0 ? (
            <EmptyState icon={BookOpen} title="No books with you right now" action={<Link to="/books" className="text-sm font-medium underline-offset-4 hover:underline">Browse the catalogue</Link>} />
          ) : (
            <ul className="divide-y divide-stone-100">
              {loans.data.content.map((loan) => {
                const late = daysUntil(loan.dueDate) < 0
                return (
                  <li key={loan.issueRecordId} className="flex items-center justify-between gap-4 px-5 py-3">
                    <div className="min-w-0">
                      <p className="truncate text-sm font-medium">{loan.title}</p>
                      <p className="truncate text-xs text-stone-500">{loan.authorName}</p>
                    </div>
                    <span className={`shrink-0 text-xs ${late ? 'font-medium text-amber-800' : 'text-stone-500'}`}>
                      {dueLabel(loan.dueDate)}
                    </span>
                  </li>
                )
              })}
            </ul>
          )}
        </Card>

        <Card
          title="Payments"
          action={
            <Link to="/dues" className="text-xs text-stone-500 hover:text-stone-900">
              Details
            </Link>
          }
        >
          <dl className="space-y-3 text-sm">
            <div className="flex justify-between">
              <dt className="text-stone-500">Fines</dt>
              <dd className="tabular font-medium">{fines.data ? rupees(fines.data.fine) : '—'}</dd>
            </div>
            {membership.data?.paysMembership && (
              <div className="flex justify-between gap-3">
                <dt className="text-stone-500">
                  Membership
                  <span className={`block text-xs ${membership.data.amountDue > 0 ? 'text-amber-800' : 'text-stone-400'}`}>
                    {membership.data.amountDue > 0
                      ? `unpaid since ${formatDate(membership.data.dueSince)}`
                      : `next fee due ${formatDate(membership.data.nextDueDate)}`}
                  </span>
                </dt>
                <dd className="tabular font-medium">{rupees(membership.data.amountDue)}</dd>
              </div>
            )}
            <div className="flex justify-between border-t border-stone-100 pt-3">
              <dt className="font-medium">Total to pay</dt>
              <dd className="tabular font-semibold">
                {fines.data ? rupees((fines.data.fine ?? 0) + (membership.data?.amountDue ?? 0)) : '—'}
              </dd>
            </div>
          </dl>
          <p className="mt-4 text-xs leading-relaxed text-stone-500">
            Fines are ₹5 for every day a book is late. Payments are made in cash at the counter.
          </p>
        </Card>
      </div>

      <section className="mt-8">
        <div className="mb-3 flex items-center justify-between">
          <h2 className="text-sm font-semibold">New in the library</h2>
          <Link to="/books" className="inline-flex items-center gap-1 text-xs text-stone-500 hover:text-stone-900">
            All books <ArrowRight className="size-3" />
          </Link>
        </div>
        {recent.loading ? (
          <Loader className="py-10" />
        ) : recent.error ? (
          <ErrorState error={recent.error} onRetry={recent.reload} />
        ) : (
          <div className="grid grid-cols-3 gap-4 sm:grid-cols-4 lg:grid-cols-6">
            {recent.data.content.map((book) => (
              <Link key={book.id} to={`/books/${book.id}`} className="group">
                <BookCover book={book} />
                <p className="mt-2 line-clamp-2 text-xs font-medium group-hover:underline">{book.title}</p>
              </Link>
            ))}
          </div>
        )}
      </section>
    </>
  )
}
