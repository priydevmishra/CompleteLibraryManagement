import { useState } from 'react'
import { Link } from 'react-router-dom'
import { BookPlus, Send, UserPlus } from 'lucide-react'
import { booksApi, categoriesApi, issuesApi, usersApi } from '../../api'
import { useAsync } from '../../hooks/useAsync'
import { useToast } from '../../context/ToastContext'
import Button, { buttonStyles } from '../../components/ui/Button'
import Card, { StatCard } from '../../components/ui/Card'
import { ConfirmDialog } from '../../components/ui/Modal'
import { ErrorState, Loader } from '../../components/ui/States'
import { dueLabel, formatDate, rupees } from '../../utils/format'

const today = new Date().toLocaleDateString('en-IN', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' })

async function loadCounts() {
  const [books, categories, members, out, overdue] = await Promise.all([
    booksApi.count(),
    categoriesApi.count(),
    usersApi.search({ size: 1 }),
    issuesApi.search({ status: 'active', size: 1 }),
    issuesApi.search({ status: 'overdue', size: 1 }),
  ])
  return {
    books: books.count,
    categories: categories.count,
    members: members.totalElements,
    out: out.totalElements,
    overdue: overdue.totalElements,
  }
}

export default function AdminDashboard() {
  const toast = useToast()
  const counts = useAsync(loadCounts, [])
  const overdue = useAsync(() => issuesApi.search({ status: 'overdue', size: 6, sortBy: 'dueDate', sortDir: 'asc' }), [])
  const latest = useAsync(() => issuesApi.search({ status: 'all', size: 6 }), [])
  const lowStock = useAsync(() => booksApi.lowStock({ threshold: 1, size: 6 }), [])

  const [sending, setSending] = useState(null)
  const [confirmDues, setConfirmDues] = useState(false)

  async function sendDueReminders() {
    setSending('due')
    try {
      const res = await issuesApi.remindDueTomorrow()
      toast.success(res.message)
    } catch (err) {
      toast.error(err.message)
    } finally {
      setSending(null)
    }
  }

  async function sendPaymentReminders() {
    setSending('payment')
    try {
      const r = await usersApi.sendPaymentReminders()
      toast.success(
        r.studentsReminded === 0
          ? 'Nobody owes anything right now. No reminders sent.'
          : `Reminded ${r.studentsReminded} students (${rupees(r.totalDue)} due). ${r.smsSent} SMS sent, ${r.smsFailed} failed.`,
      )
    } catch (err) {
      toast.error(err.message)
    } finally {
      setSending(null)
      setConfirmDues(false)
    }
  }

  const c = counts.data

  return (
    <>
      <div className="mb-6 flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <h1 className="text-xl font-semibold tracking-tight">Overview</h1>
          <p className="mt-1 text-sm text-stone-500">{today}</p>
        </div>
        <div className="flex flex-wrap gap-2">
          <Link to="/admin/students/new" className={buttonStyles('secondary')}>
            <UserPlus className="size-4" /> Register student
          </Link>
          <Link to="/admin/books?new=1" className={buttonStyles()}>
            <BookPlus className="size-4" /> Add book
          </Link>
        </div>
      </div>

      {counts.error ? (
        <ErrorState error={counts.error} onRetry={counts.reload} />
      ) : (
        <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
          <StatCard label="Titles" value={c?.books ?? '—'} note={c ? `in ${c.categories} categories` : null} />
          <StatCard label="Members" value={c?.members ?? '—'} />
          <StatCard label="Books out" value={c?.out ?? '—'} />
          <StatCard label="Overdue" value={c?.overdue ?? '—'} warn={c?.overdue > 0} />
        </div>
      )}

      <div className="mt-6 grid gap-6 lg:grid-cols-3">
        <Card
          title="Overdue"
          className="lg:col-span-2"
          bodyClassName=""
          action={
            <Link to="/admin/circulation?status=overdue" className="text-xs text-stone-500 hover:text-stone-900">
              View all
            </Link>
          }
        >
          {overdue.loading ? (
            <Loader className="py-10" />
          ) : overdue.error ? (
            <ErrorState error={overdue.error} onRetry={overdue.reload} />
          ) : overdue.data.content.length === 0 ? (
            <p className="px-5 py-8 text-center text-sm text-stone-500">No overdue books. Everyone is on time.</p>
          ) : (
            <ul className="divide-y divide-stone-100">
              {overdue.data.content.map((r) => (
                <li key={r.issueRecordId} className="flex items-center justify-between gap-4 px-5 py-3">
                  <div className="min-w-0">
                    <p className="truncate text-sm font-medium">{r.title}</p>
                    <p className="truncate text-xs text-stone-500">{r.studentName}</p>
                  </div>
                  <div className="shrink-0 text-right">
                    <p className="text-xs font-medium text-amber-800">{dueLabel(r.dueDate)}</p>
                    <p className="text-xs text-stone-500">due {formatDate(r.dueDate)}</p>
                  </div>
                </li>
              ))}
            </ul>
          )}
        </Card>

        <Card title="Reminders">
          <div className="space-y-5 text-sm">
            <div>
              <p className="font-medium">Books due tomorrow</p>
              <p className="mt-0.5 text-stone-500">In-app reminder to every student whose book is due tomorrow. Runs daily at 9 AM.</p>
              <Button variant="secondary" size="sm" className="mt-2.5" onClick={sendDueReminders} loading={sending === 'due'}>
                <Send className="size-3.5" /> Send now
              </Button>
            </div>
            <div className="border-t border-stone-100 pt-5">
              <p className="font-medium">Monthly dues</p>
              <p className="mt-0.5 text-stone-500">
                Email and SMS to students who owe fees or fines. Runs on the 1st of every month.
              </p>
              <Button variant="secondary" size="sm" className="mt-2.5" onClick={() => setConfirmDues(true)}>
                <Send className="size-3.5" /> Send now
              </Button>
            </div>
          </div>
        </Card>

        <Card title="Latest loans" className="lg:col-span-2" bodyClassName="">
          {latest.loading ? (
            <Loader className="py-10" />
          ) : latest.error ? (
            <ErrorState error={latest.error} onRetry={latest.reload} />
          ) : latest.data.content.length === 0 ? (
            <p className="px-5 py-8 text-center text-sm text-stone-500">No books have been issued yet.</p>
          ) : (
            <ul className="divide-y divide-stone-100">
              {latest.data.content.map((r) => (
                <li key={r.issueRecordId} className="flex items-center justify-between gap-4 px-5 py-3 text-sm">
                  <div className="min-w-0">
                    <p className="truncate">
                      <span className="font-medium">{r.studentName}</span>
                      <span className="text-stone-500"> {r.isReturn ? 'returned' : 'borrowed'} </span>
                      <span className="font-medium">{r.title}</span>
                    </p>
                  </div>
                  <span className="shrink-0 text-xs text-stone-500">
                    {formatDate(r.isReturn ? r.returnDate : r.issueDate)}
                  </span>
                </li>
              ))}
            </ul>
          )}
        </Card>

        <Card
          title="Running low"
          bodyClassName=""
          action={
            <Link to="/admin/books" className="text-xs text-stone-500 hover:text-stone-900">
              Manage
            </Link>
          }
        >
          {lowStock.loading ? (
            <Loader className="py-10" />
          ) : lowStock.error ? (
            <ErrorState error={lowStock.error} onRetry={lowStock.reload} />
          ) : lowStock.data.content.length === 0 ? (
            <p className="px-5 py-8 text-center text-sm text-stone-500">Every title has at least two copies on the shelf.</p>
          ) : (
            <ul className="divide-y divide-stone-100">
              {lowStock.data.content.map((b) => (
                <li key={b.id} className="flex items-center justify-between gap-3 px-5 py-2.5 text-sm">
                  <span className="truncate">{b.title}</span>
                  <span className={`tabular shrink-0 text-xs ${b.quantity === 0 ? 'font-medium text-amber-800' : 'text-stone-500'}`}>
                    {b.quantity === 0 ? 'None left' : `${b.quantity} left`}
                  </span>
                </li>
              ))}
            </ul>
          )}
        </Card>
      </div>

      <ConfirmDialog
        open={confirmDues}
        title="Send monthly dues reminders?"
        message="Every student who owes a membership fee or fines will get an email, an SMS and an in-app notification right now."
        confirmLabel="Send reminders"
        loading={sending === 'payment'}
        onConfirm={sendPaymentReminders}
        onClose={() => setConfirmDues(false)}
      />
    </>
  )
}
