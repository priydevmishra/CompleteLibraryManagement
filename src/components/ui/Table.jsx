// Thin wrappers so every table in the app looks the same.
export function Table({ children }) {
  return (
    <div className="overflow-x-auto">
      <table className="w-full text-left text-sm">{children}</table>
    </div>
  )
}

export function Th({ children, className = '' }) {
  return (
    <th className={`border-b border-stone-200 bg-stone-50 px-4 py-2.5 text-xs font-medium text-stone-500 ${className}`}>
      {children}
    </th>
  )
}

export function Td({ children, className = '' }) {
  return <td className={`border-b border-stone-100 px-4 py-3 align-middle ${className}`}>{children}</td>
}
