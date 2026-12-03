import Badge from './ui/Badge'
import { Table, Td, Th } from './ui/Table'
import { formatDate, formatDateTime, overdueLabel, periodLabel, rupees } from '../utils/format'

// used on the student's "Fines & fees" page and on the librarian's student page
export function FineItemsTable({ items }) {
  if (!items?.length) return <p className="px-5 py-6 text-sm text-stone-500">No fines. Nice.</p>
  return (
    <Table>
      <thead>
        <tr>
          <Th>Book</Th>
          <Th>Due date</Th>
          <Th>Returned</Th>
          <Th>Type</Th>
          <Th className="text-right">Amount</Th>
        </tr>
      </thead>
      <tbody>
        {items.map((item) => (
          <tr key={item.issueRecordId}>
            <Td className="font-medium">{item.bookTitle}</Td>
            <Td className="whitespace-nowrap text-stone-600">{formatDate(item.dueDate)}</Td>
            <Td className="whitespace-nowrap text-stone-600">{item.returnDate ? formatDate(item.returnDate) : 'Not yet'}</Td>
            <Td>{item.type === 'RUNNING' ? <Badge tone="amber">Still growing</Badge> : <Badge>Unpaid</Badge>}</Td>
            <Td className="tabular text-right font-medium">{rupees(item.amount)}</Td>
          </tr>
        ))}
      </tbody>
    </Table>
  )
}

// "Due now" block shared by the student's Dues page and the librarian's student page
export function MembershipStatus({ membership: m }) {
  const owes = m.amountDue > 0
  return (
    <div className="text-sm">
      <p className="text-xs text-stone-500">Due now</p>
      <p className="tabular mt-1 text-2xl font-semibold">{rupees(m.amountDue)}</p>
      <p className="mt-1 text-xs text-stone-500">
        {rupees(m.monthlyFee)} per month · joined {formatDate(m.joinedOn)}
      </p>
      <p className={`mt-2 text-xs ${owes ? 'font-medium text-amber-800' : 'text-stone-600'}`}>
        {owes
          ? `Unpaid since ${formatDate(m.dueSince)} · ${overdueLabel(m.daysOverdue).toLowerCase()}`
          : m.paidUntil
            ? `Paid until ${formatDate(m.paidUntil)} · next fee due ${formatDate(m.nextDueDate)}`
            : `First fee due ${formatDate(m.nextDueDate)}`}
      </p>
      {m.duePeriods.length > 0 && (
        <div className="mt-3 flex flex-wrap gap-1.5">
          {m.duePeriods.map((p) => (
            <Badge key={p.start} tone="amber">
              {periodLabel(p.start, p.end)}
            </Badge>
          ))}
        </div>
      )}
    </div>
  )
}

export function MembershipPayments({ payments }) {
  if (!payments?.length) return <p className="border-t border-stone-200 px-5 py-6 text-sm text-stone-500">No payments yet.</p>
  return (
    <div className="border-t border-stone-200">
      <Table>
        <thead>
          <tr>
            <Th>Period</Th>
            <Th>Paid on</Th>
            <Th>Collected by</Th>
            <Th className="text-right">Amount</Th>
          </tr>
        </thead>
        <tbody>
          {[...payments].reverse().map((p) => (
            <tr key={p.periodStart}>
              <Td className="whitespace-nowrap font-medium">{periodLabel(p.periodStart, p.periodEnd)}</Td>
              <Td className="whitespace-nowrap text-stone-600">{formatDateTime(p.paidAt)}</Td>
              <Td className="text-stone-600">{p.collectedBy}</Td>
              <Td className="tabular text-right">{rupees(p.amount)}</Td>
            </tr>
          ))}
        </tbody>
      </Table>
    </div>
  )
}
