import { meApi } from '../../api'
import { useAsync } from '../../hooks/useAsync'
import Badge from '../../components/ui/Badge'
import Card, { PageHeader } from '../../components/ui/Card'
import { ErrorState, Loader } from '../../components/ui/States'
import { FineItemsTable, MembershipPayments } from '../../components/DuesTables'
import { monthLabel, rupees } from '../../utils/format'

export default function Dues() {
  const fines = useAsync(() => meApi.fines(), [])
  const membership = useAsync(() => meApi.membership(), [])

  const f = fines.data
  const m = membership.data

  return (
    <>
      <PageHeader title="Fines & fees" description="Everything you owe the library. Pay in cash at the counter." />

      <div className="grid gap-6">
        <Card title="Late fines" bodyClassName="">
          {fines.loading ? (
            <Loader className="py-10" />
          ) : fines.error ? (
            <ErrorState error={fines.error} onRetry={fines.reload} />
          ) : (
            <>
              <div className="grid grid-cols-2 gap-px border-b border-stone-200 bg-stone-200 sm:grid-cols-4">
                {[
                  ['Total due', rupees(f.fine)],
                  ['From returned books', rupees(f.unpaidFine)],
                  ['Still growing', rupees(f.runningFine)],
                  ['Borrowing limit', rupees(f.limit)],
                ].map(([label, value]) => (
                  <div key={label} className="bg-white px-5 py-4">
                    <p className="text-xs text-stone-500">{label}</p>
                    <p className="tabular mt-1 text-lg font-semibold">{value}</p>
                  </div>
                ))}
              </div>
              {!f.canBorrow && (
                <p className="border-b border-stone-200 bg-amber-50 px-5 py-2.5 text-sm text-amber-900">
                  You can't borrow books until your fines are {rupees(f.limit)} or less.
                </p>
              )}
              <FineItemsTable items={f.items} />
              {f.runningFine > 0 && (
                <p className="px-5 py-3 text-xs text-stone-500">
                  "Still growing" fines belong to overdue books you still have. They are fixed when you return the book.
                </p>
              )}
            </>
          )}
        </Card>

        {membership.loading ? (
          <Loader className="py-10" />
        ) : membership.error ? (
          <ErrorState error={membership.error} onRetry={membership.reload} />
        ) : (
          m.paysMembership && (
            <Card title="Membership" bodyClassName="">
              <div className="flex flex-wrap items-start justify-between gap-6 px-5 py-4">
                <div>
                  <p className="text-xs text-stone-500">Due now</p>
                  <p className="tabular mt-1 text-2xl font-semibold">{rupees(m.amountDue)}</p>
                  <p className="mt-1 text-xs text-stone-500">
                    {rupees(m.monthlyFee)} per month · {m.paidUntil ? `paid until ${monthLabel(m.paidUntil)}` : 'nothing paid yet'}
                  </p>
                </div>
                {m.dueMonths.length > 0 && (
                  <div className="max-w-md">
                    <p className="mb-2 text-xs text-stone-500">Unpaid months</p>
                    <div className="flex flex-wrap gap-1.5">
                      {m.dueMonths.map((month) => (
                        <Badge key={month} tone="amber">
                          {monthLabel(month)}
                        </Badge>
                      ))}
                    </div>
                  </div>
                )}
              </div>
              <MembershipPayments payments={m.payments} />
            </Card>
          )
        )}
      </div>
    </>
  )
}
