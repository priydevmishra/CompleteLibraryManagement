import { useState } from 'react'
import { Link } from 'react-router-dom'
import { BookOpen } from 'lucide-react'
import { issuesApi } from '../../api'
import { useAsync } from '../../hooks/useAsync'
import { PageHeader, Tabs } from '../../components/ui/Card'
import { LoanBadge } from '../../components/ui/Badge'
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
  const [status, setStatus] = useState('active')
  const [page, setPage] = useState(0)

  const loans = useAsync(() => issuesApi.mine({ status, page, size: 10 }), [status, page])

  return (
    <>
      <PageHeader
        title="My books"
        description="Books the librarian has issued to you, and when they are due. Hand them back at the counter."
      />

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
            action={status === 'active' && <Link to="/books" className="text-sm font-medium hover:underline">Browse books</Link>}
          />
        ) : (
          <Table>
            <thead>
              <tr>
                <Th>Book</Th>
                <Th>Issued</Th>
                <Th>Due</Th>
                <Th>Status</Th>
                <Th className="text-right">Fine</Th>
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
                  </tr>
                )
              })}
            </tbody>
          </Table>
        )}
        <Pagination page={loans.data} onChange={setPage} />
      </div>
    </>
  )
}
