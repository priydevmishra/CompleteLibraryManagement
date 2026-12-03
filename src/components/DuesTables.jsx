import Badge from './ui/Badge'
import { Table, Td, Th } from './ui/Table'
import { formatDate, formatDateTime, monthLabel, rupees } from '../utils/format'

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

export function MembershipPayments({ payments }) {
  if (!payments?.length) return <p className="border-t border-stone-200 px-5 py-6 text-sm text-stone-500">No payments yet.</p>
  return (
    <div className="border-t border-stone-200">
      <Table>
        <thead>
          <tr>
            <Th>Month</Th>
            <Th>Paid on</Th>
            <Th>Collected by</Th>
            <Th className="text-right">Amount</Th>
          </tr>
        </thead>
        <tbody>
          {[...payments].reverse().map((p) => (
            <tr key={p.month}>
              <Td className="font-medium">{monthLabel(p.month)}</Td>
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
