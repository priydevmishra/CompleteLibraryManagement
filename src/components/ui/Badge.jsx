const tones = {
  neutral: 'bg-stone-100 text-stone-700',
  dark: 'bg-stone-900 text-white',
  green: 'bg-emerald-50 text-emerald-700',
  amber: 'bg-amber-50 text-amber-800',
  red: 'bg-red-50 text-red-700',
}

export default function Badge({ tone = 'neutral', children }) {
  return (
    <span className={`inline-flex items-center rounded px-1.5 py-0.5 text-xs font-medium whitespace-nowrap ${tones[tone]}`}>
      {children}
    </span>
  )
}

export function LoanBadge({ status }) {
  if (status === 'returned') return <Badge>Returned</Badge>
  if (status === 'overdue') return <Badge tone="amber">Overdue</Badge>
  return <Badge tone="dark">On loan</Badge>
}
