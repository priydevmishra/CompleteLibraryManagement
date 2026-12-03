import { ChevronLeft, ChevronRight } from 'lucide-react'

// works with Spring's Page JSON: {number, size, totalElements, totalPages}
export default function Pagination({ page, onChange }) {
  if (!page || page.totalElements === 0) return null
  const from = page.number * page.size + 1
  const to = Math.min(from + page.size - 1, page.totalElements)
  const last = page.totalPages - 1

  return (
    <div className="flex items-center justify-between border-t border-stone-200 px-4 py-3 text-sm text-stone-500">
      <span className="tabular">
        {from}–{to} of {page.totalElements}
      </span>
      <div className="flex items-center gap-1">
        <button
          onClick={() => onChange(page.number - 1)}
          disabled={page.number === 0}
          className="rounded-md p-1.5 hover:bg-stone-100 disabled:opacity-40 disabled:hover:bg-transparent"
          aria-label="Previous page"
        >
          <ChevronLeft className="size-4" />
        </button>
        <span className="tabular px-2 text-stone-700">
          {page.number + 1} / {Math.max(page.totalPages, 1)}
        </span>
        <button
          onClick={() => onChange(page.number + 1)}
          disabled={page.number >= last}
          className="rounded-md p-1.5 hover:bg-stone-100 disabled:opacity-40 disabled:hover:bg-transparent"
          aria-label="Next page"
        >
          <ChevronRight className="size-4" />
        </button>
      </div>
    </div>
  )
}
