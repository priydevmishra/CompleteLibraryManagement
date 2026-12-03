import { useState } from 'react'
import { Link } from 'react-router-dom'
import { BookOpen } from 'lucide-react'
import { issuesApi } from '../../api'
import { useAsync } from '../../hooks/useAsync'
import { useToast } from '../../context/ToastContext'
import Button from '../../components/ui/Button'
import { PageHeader, Tabs } from '../../components/ui/Card'
import { LoanBadge } from '../../components/ui/Badge'
import { ConfirmDialog } from '../../components/ui/Modal'
import Pagination from '../../components/ui/Pagination'
import { EmptyState, ErrorState, Loader } from '../../components/ui/States'
import { Table, Td, Th } from '../../components/ui/Table'
import { FINE_PER_DAY } from '../../utils/config'
import { dueLabel, formatDate, loanStatus, rupees, runningFine } from '../../utils/format'

const tabs = [
  { value: 'active', label: 'On loan' },
  { value: 'overdue', label: 'Overdue' },
  { value: 'returned', label: 'Returned' },
  { value: 'all', label: 'All' },
]

export default function MyBooks() {
  const toast = useToast()
  const [status, setStatus] = useState('active')
  const [page, setPage] = useState(0)
  const [returning, setReturning] = useState(null)
  const [busy, setBusy] = useState(false)

  const loans = useAsync(() => issuesApi.mine({ status, page, size: 10 }), [status, page])

  async function confirmReturn() {
    setBusy(true)
    try {
      const res = await issuesApi.returnBook(returning.issueRecordId)
      toast.success(
        res.fine > 0
          ? `Returned ${res.lateDays} days late. A fine of ${rupees(res.fine)} was added.`
          : 'Returned on time. Thank you!',
      )
      setReturning(null)
      loans.reload()
    } catch (err) {
      toast.error(err.message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <PageHeader title="My books" description="Books you have borrowed, and when they are due." />

      <div className="mb-4">
        <Tabs
          tabs={tabs}
          value={status}
          onChange={(v) => {
            setStatus(v)
            setPage(0)
          }}
        />
      </div>

      <div className="rounded-lg border border-stone-200 bg-white">
        {loans.loading && !loans.data ? (
          <Loader />
        ) : loans.error ? (
          <ErrorState error={loans.error} onRetry={loans.reload} />
        ) : loans.data.content.length === 0 ? (
          <EmptyState
            icon={BookOpen}
            title={status === 'overdue' ? 'Nothing overdue' : 'No books here'}
            action={status === 'active' && <Link to="/books" className="text-sm font-medium hover:underline">Find a book</Link>}
          />
        ) : (
          <Table>
            <thead>
              <tr>
                <Th>Book</Th>
                <Th>Borrowed</Th>
                <Th>Due</Th>
                <Th>Status</Th>
                <Th className="text-right">Fine</Th>
                <Th />
              </tr>
            </thead>
            <tbody>
              {loans.data.content.map((loan) => {
                const st = loanStatus(loan)
                return (
                  <tr key={loan.issueRecordId}>
                    <Td>
                      <p className="font-medium">{loan.title}</p>
                      <p className="text-xs text-stone-500">{loan.authorName}</p>
                    </Td>
                    <Td className="whitespace-nowrap text-stone-600">{formatDate(loan.issueDate)}</Td>
                    <Td className="whitespace-nowrap">
                      <p className="text-stone-600">{formatDate(loan.dueDate)}</p>
                      {st !== 'returned' && (
                        <p className={`text-xs ${st === 'overdue' ? 'text-amber-800' : 'text-stone-500'}`}>{dueLabel(loan.dueDate)}</p>
                      )}
                      {st === 'returned' && <p className="text-xs text-stone-500">Returned {formatDate(loan.returnDate)}</p>}
                    </Td>
                    <Td>
                      <LoanBadge status={st} />
                    </Td>
                    <Td className="tabular text-right whitespace-nowrap">
                      {loan.fine > 0 ? (
                        <>
                          {rupees(loan.fine)}
                          <p className="text-xs text-stone-500">{loan.paidFine ? 'Paid' : 'Unpaid'}</p>
                        </>
                      ) : st === 'overdue' ? (
                        <>
                          {rupees(runningFine(loan, FINE_PER_DAY))}
                          <p className="text-xs text-amber-800">so far</p>
                        </>
                      ) : (
                        <span className="text-stone-400">—</span>
                      )}
                    </Td>
                    <Td className="text-right">
                      {st !== 'returned' && (
                        <Button variant="secondary" size="sm" onClick={() => setReturning(loan)}>
                          Return
                        </Button>
                      )}
                    </Td>
                  </tr>
                )
              })}
            </tbody>
          </Table>
        )}
        <Pagination page={loans.data} onChange={setPage} />
      </div>

      <ConfirmDialog
        open={Boolean(returning)}
        title="Return this book?"
        message={`Hand "${returning?.title}" over at the counter after confirming. Late days are charged at ₹5 per day.`}
        confirmLabel="Confirm return"
        loading={busy}
        onConfirm={confirmReturn}
        onClose={() => setReturning(null)}
      />
    </>
  )
}
