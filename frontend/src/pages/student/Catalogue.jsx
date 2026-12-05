import { useState } from 'react'
import { Link } from 'react-router-dom'
import { Search, SearchX } from 'lucide-react'
import { booksApi, categoriesApi } from '../../api'
import { useAsync } from '../../hooks/useAsync'
import { useDebounce } from '../../hooks/useDebounce'
import { PageHeader } from '../../components/ui/Card'
import BookCover from '../../components/ui/BookCover'
import Pagination from '../../components/ui/Pagination'
import { EmptyState, ErrorState, Loader } from '../../components/ui/States'

const sortOptions = {
  newest: { sortBy: 'id', sortDir: 'desc' },
  title: { sortBy: 'title', sortDir: 'asc' },
  author: { sortBy: 'authorName', sortDir: 'asc' },
}

export default function Catalogue() {
  const [query, setQuery] = useState('')
  const [categoryId, setCategoryId] = useState('')
  const [availableOnly, setAvailableOnly] = useState(false)
  const [sort, setSort] = useState('newest')
  const [page, setPage] = useState(0)
  const q = useDebounce(query)

  const categories = useAsync(() => categoriesApi.list(), [])
  const books = useAsync(
    () =>
      booksApi.search({
        q,
        categoryId,
        available: availableOnly ? true : undefined,
        page,
        size: 12,
        ...sortOptions[sort],
      }),
    [q, categoryId, availableOnly, sort, page],
  )

  // any filter change starts again from page 1
  const filter = (setter) => (value) => {
    setter(value)
    setPage(0)
  }

  return (
    <>
      <PageHeader title="Browse books" description="See what the library has. Ask the librarian at the counter to issue a book to you." />

      <div className="mb-5 flex flex-col gap-3 lg:flex-row lg:items-center">
        <div className="relative flex-1">
          <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-stone-400" />
          <input
            value={query}
            onChange={(e) => filter(setQuery)(e.target.value)}
            placeholder="Search title or author"
            className="h-9 w-full rounded-md border border-stone-300 bg-white pr-3 pl-9 text-sm placeholder:text-stone-400 focus:border-stone-500 focus:ring-2 focus:ring-stone-200 focus:outline-none"
          />
        </div>
        <div className="flex flex-wrap items-center gap-3">
          <select
            value={categoryId}
            onChange={(e) => filter(setCategoryId)(e.target.value)}
            className="h-9 rounded-md border border-stone-300 bg-white px-3 text-sm focus:border-stone-500 focus:outline-none"
          >
            <option value="">All categories</option>
            {categories.data?.map((c) => (
              <option key={c.id} value={c.id}>
                {c.name}
              </option>
            ))}
          </select>
          <select
            value={sort}
            onChange={(e) => filter(setSort)(e.target.value)}
            className="h-9 rounded-md border border-stone-300 bg-white px-3 text-sm focus:border-stone-500 focus:outline-none"
          >
            <option value="newest">Newest first</option>
            <option value="title">Title A–Z</option>
            <option value="author">Author A–Z</option>
          </select>
          <label className="flex items-center gap-2 text-sm text-stone-600">
            <input
              type="checkbox"
              checked={availableOnly}
              onChange={(e) => filter(setAvailableOnly)(e.target.checked)}
              className="size-4 rounded border-stone-300 accent-stone-900"
            />
            Available now
          </label>
        </div>
      </div>

      <div className="rounded-lg border border-stone-200 bg-white">
        {books.loading && !books.data ? (
          <Loader />
        ) : books.error ? (
          <ErrorState error={books.error} onRetry={books.reload} />
        ) : books.data.content.length === 0 ? (
          <EmptyState icon={SearchX} title="No books found">
            Try another search or clear the filters.
          </EmptyState>
        ) : (
          <div className={`grid grid-cols-2 gap-x-5 gap-y-7 p-5 sm:grid-cols-3 md:grid-cols-4 xl:grid-cols-6 ${books.loading ? 'opacity-60' : ''}`}>
            {books.data.content.map((book) => (
              <Link key={book.id} to={`/books/${book.id}`} className="group">
                <BookCover book={book} />
                <p className="mt-2.5 line-clamp-2 text-sm leading-snug font-medium group-hover:underline">{book.title}</p>
                <p className="mt-0.5 line-clamp-1 text-xs text-stone-500">{book.authorName}</p>
                <p className={`mt-1 text-xs ${book.available ? 'text-emerald-700' : 'text-stone-400'}`}>
                  {book.available ? `${book.quantity} available` : 'All copies out'}
                </p>
              </Link>
            ))}
          </div>
        )}
        <Pagination page={books.data} onChange={setPage} />
      </div>
    </>
  )
}
