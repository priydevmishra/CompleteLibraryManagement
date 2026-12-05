import { useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { ArrowLeftRight, BookUp, Search } from 'lucide-react'
import { issuesApi } from '../../api'
import { useAsync } from '../../hooks/useAsync'
import { useDebounce } from '../../hooks/useDebounce'
import { useToast } from '../../context/ToastContext'
import Button from '../../components/ui/Button'
import { PageHeader, Tabs } from '../../components/ui/Card'
import { LoanBadge } from '../../components/ui/Badge'
import { ConfirmDialog } from '../../components/ui/Modal'
import IssueBookDialog from '../../components/IssueBookDialog'
import Pagination from '../../components/ui/Pagination'
import { EmptyState, ErrorState, Loader } from '../../components/ui/States'
import { Table, Td, Th } from '../../components/ui/Table'
import { FINE_PER_DAY } from '../../utils/config'
import { dueLabel, formatDate, loanStatus, rupees, runningFine } from '../../utils/format'

const tabs = [
  { value: 'active', label: 'Out' },
  { value: 'overdue', label: 'Overdue' },
  { value: 'returned', label: 'Returned' },
  { value: 'all', label: 'All' },
]

// what each confirm dialog says and does
const actions = {
  return: {
    title: 'Book handed back?',
    message: (r) =>
      `Confirm you have "${r.title}" back from ${r.studentName}. It goes back on the shelf, and any late fine is calculated automatically.`,
    label: 'Mark returned',
    run: (r) => issuesApi.returnBook(r.issueRecordId),
    done: (res) => (res.fine > 0 ? `Returned ${res.lateDays} days late. Fine: ${rupees(res.fine)}.` : 'Returned on time.'),
  },
  fine: {
    title: 'Collect fine in cash?',
    message: (r) => `Record ${rupees(r.fine)} from ${r.studentName} for "${r.title}" as paid. This can't be undone.`,
    label: 'Fine collected',
    run: (r) => issuesApi.collectFine(r.issueRecordId),
    done: (res) => res.message || 'Fine recorded as paid.',
  },
}

export default function Circulation() {
  const toast = useToast()
  const [params, setParams] = useSearchParams()
  const status = params.get('status') || 'active'
  const [query, setQuery] = useState('')
  const [page, setPage] = useState(0)
  const q = useDebounce(query)

  const [pending, setPending] = useState(null) // {type, record}
  const [issuing, setIssuing] = useState(false)
  const [busy, setBusy] = useState(false)

  const records = useAsync(() => issuesApi.search({ status, q, page, size: 15 }), [status, q, page])

  async function confirm() {
    const action = actions[pending.type]
    setBusy(true)
    try {
      const res = await action.run(pending.record)
      toast.success(action.done(res))
      setPending(null)
      records.reload()
    } catch (err) {
      toast.error(err.message)
    } finally {
      setBusy(false)
    }
  }

  async function remind(record) {
    try {
      await issuesApi.remind(record.issueRecordId)
      toast.success(`Reminder sent to ${record.studentName}.`)
    } catch (err) {
      toast.error(err.message)
    }
  }

  return (
    <>
      <PageHeader
        title="Circulation"
        description="Issue books at the counter, take them back, and collect fines."
        actions={
          <Button onClick={() => setIssuing(true)}>
            <BookUp className="size-4" /> Issue a book
          </Button>
        }
      />

      <div className="mb-4 flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <Tabs
          tabs={tabs}
          value={status}
          onChange={(v) => {
            setParams({ status: v })
            setPage(0)
          }}
        />
        <div className="relative sm:w-72">
          <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-stone-400" />
          <input
            value={query}
            onChange={(e) => {
              setQuery(e.target.value)
              setPage(0)
            }}
            placeholder="Search book or student"
            className="h-9 w-full rounded-md border border-stone-300 bg-white pr-3 pl-9 text-sm placeholder:text-stone-400 focus:border-stone-500 focus:ring-2 focus:ring-stone-200 focus:outline-none"
          />
        </div>
      </div>

      <div className="rounded-lg border border-stone-200 bg-white">
        {records.loading && !records.data ? (
          <Loader />
        ) : records.error ? (
          <ErrorState error={records.error} onRetry={records.reload} />
        ) : records.data.content.length === 0 ? (
          <EmptyState icon={ArrowLeftRight} title="Nothing to show">
            {q ? 'No records match your search.' : 'No records in this list yet.'}
          </EmptyState>
        ) : (
          <Table>
            <thead>
              <tr>
                <Th>Book</Th>
                <Th>Student</Th>
                <Th>Issued</Th>
                <Th>Due</Th>
                <Th>Status</Th>
                <Th className="text-right">Fine</Th>
                <Th />
              </tr>
            </thead>
            <tbody className={records.loading ? 'opacity-60' : ''}>
              {records.data.content.map((r) => {
                const st = loanStatus(r)
                const canCollect = st === 'returned' && r.fine > 0 && !r.paidFine
                return (
                  <tr key={r.issueRecordId}>
                    <Td>
                      <p className="font-medium">{r.title}</p>
                      <p className="text-xs text-stone-500">{r.authorName}</p>
                    </Td>
                    <Td className="text-stone-700">{r.studentName}</Td>
                    <Td className="whitespace-nowrap text-stone-600">{formatDate(r.issueDate)}</Td>
                    <Td className="whitespace-nowrap">
                      <p className="text-stone-600">{formatDate(r.dueDate)}</p>
                      {st === 'overdue' && <p className="text-xs text-amber-800">{dueLabel(r.dueDate)}</p>}
                    </Td>
                    <Td>
                      <LoanBadge status={st} />
                    </Td>
                    <Td className="tabular text-right whitespace-nowrap">
                      {r.fine > 0 ? (
                        <>
                          {rupees(r.fine)}
                          <p className="text-xs text-stone-500">{r.paidFine ? 'Paid' : 'Unpaid'}</p>
                        </>
                      ) : st === 'overdue' ? (
                        <>
                          {rupees(runningFine(r, FINE_PER_DAY))}
                          <p className="text-xs text-amber-800">so far</p>
                        </>
                      ) : (
                        <span className="text-stone-400">—</span>
                      )}
                    </Td>
                    <Td className="text-right whitespace-nowrap">
                      <div className="flex justify-end gap-1.5">
                        {st !== 'returned' && (
                          <>
                            <Button variant="ghost" size="sm" onClick={() => remind(r)}>
                              Remind
                            </Button>
                            <Button variant="secondary" size="sm" onClick={() => setPending({ type: 'return', record: r })}>
                              Return
                            </Button>
                          </>
                        )}
                        {canCollect && (
                          <Button variant="secondary" size="sm" onClick={() => setPending({ type: 'fine', record: r })}>
                            Collect {rupees(r.fine)}
                          </Button>
                        )}
                      </div>
                    </Td>
                  </tr>
                )
              })}
            </tbody>
          </Table>
        )}
        <Pagination page={records.data} onChange={setPage} />
      </div>

      <p className="mt-3 text-xs text-stone-500">
        Only you can issue and take back books; students see their books on their own dashboard. To see one student's
        full history, open them from{' '}
        <Link to="/admin/students" className="underline underline-offset-2">
          Students
        </Link>
        .
      </p>

      {issuing && <IssueBookDialog onClose={() => setIssuing(false)} onIssued={records.reload} />}

      {pending && (
        <ConfirmDialog
          open
          title={actions[pending.type].title}
          message={actions[pending.type].message(pending.record)}
          confirmLabel={actions[pending.type].label}
          loading={busy}
          onConfirm={confirm}
          onClose={() => setPending(null)}
        />
      )}
    </>
  )
}
