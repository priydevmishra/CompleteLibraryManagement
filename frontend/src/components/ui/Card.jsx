export default function Card({ title, action, children, className = '', bodyClassName = 'p-5' }) {
  return (
    <section className={`rounded-lg border border-stone-200 bg-white ${className}`}>
      {(title || action) && (
        <header className="flex items-center justify-between gap-3 border-b border-stone-200 px-5 py-3">
          <h2 className="text-sm font-semibold text-stone-900">{title}</h2>
          {action}
        </header>
      )}
      <div className={bodyClassName}>{children}</div>
    </section>
  )
}

export function StatCard({ label, value, note, warn }) {
  return (
    <div className="rounded-lg border border-stone-200 bg-white px-5 py-4">
      <p className="text-sm text-stone-500">{label}</p>
      <p className={`tabular mt-1 text-2xl font-semibold tracking-tight ${warn ? 'text-amber-800' : 'text-stone-900'}`}>
        {value}
      </p>
      {note && <p className="mt-1 text-xs text-stone-500">{note}</p>}
    </div>
  )
}

export function PageHeader({ title, description, actions, back }) {
  return (
    <div className="mb-6 flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
      <div>
        {back}
        <h1 className="text-xl font-semibold tracking-tight text-stone-900">{title}</h1>
        {description && <p className="mt-1 text-sm text-stone-500">{description}</p>}
      </div>
      {actions && <div className="flex flex-wrap gap-2">{actions}</div>}
    </div>
  )
}

export function Tabs({ tabs, value, onChange }) {
  return (
    <div className="inline-flex rounded-md border border-stone-200 bg-stone-100 p-0.5">
      {tabs.map((tab) => (
        <button
          key={tab.value}
          onClick={() => onChange(tab.value)}
          className={`rounded px-3 py-1 text-sm transition-colors ${
            value === tab.value ? 'bg-white font-medium text-stone-900 shadow-sm' : 'text-stone-500 hover:text-stone-800'
          }`}
        >
          {tab.label}
        </button>
      ))}
    </div>
  )
}

// key/value rows used on detail pages
export function DetailList({ items }) {
  return (
    <dl className="divide-y divide-stone-100 text-sm">
      {items.map(([label, value]) => (
        <div key={label} className="flex justify-between gap-4 py-2.5">
          <dt className="text-stone-500">{label}</dt>
          <dd className="text-right font-medium text-stone-800">{value}</dd>
        </div>
      ))}
    </dl>
  )
}
