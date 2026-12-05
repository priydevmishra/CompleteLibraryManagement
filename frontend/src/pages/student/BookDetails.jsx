import { Link, useParams } from 'react-router-dom'
import { ArrowLeft, Info } from 'lucide-react'
import { booksApi } from '../../api'
import { useAsync } from '../../hooks/useAsync'
import BookCover from '../../components/ui/BookCover'
import { DetailList } from '../../components/ui/Card'
import { ErrorState, Loader } from '../../components/ui/States'
import { LOAN_DAYS } from '../../utils/config'

export default function BookDetails() {
  const { id } = useParams()
  const book = useAsync(() => booksApi.get(id), [id])
  const similar = useAsync(() => booksApi.similar(id), [id])
  const back = (
    <Link to="/books" className="mb-4 inline-flex items-center gap-1.5 text-sm text-stone-500 hover:text-stone-900">
      <ArrowLeft className="size-4" /> All books
    </Link>
  )

  if (book.loading && !book.data) return <Loader />
  if (book.error) return (<>{back}<ErrorState error={book.error} onRetry={book.reload} /></>)

  const b = book.data
  return (
    <>
      {back}
      <div className="grid gap-8 rounded-lg border border-stone-200 bg-white p-6 md:grid-cols-[200px_1fr]">
        <BookCover book={b} className="aspect-[2/3] w-40 md:w-full" />
        <div className="max-w-xl">
          <p className="text-xs font-medium tracking-wide text-stone-500 uppercase">{b.category || 'Uncategorised'}</p>
          <h1 className="mt-1 text-2xl font-semibold tracking-tight">{b.title}</h1>
          <p className="mt-1 text-stone-600">by {b.authorName}</p>

          <div className="mt-6">
            <DetailList
              items={[
                ['ISBN', b.isbn || '—'],
                ['Copies on the shelf', b.quantity],
                ['Loan period', `${LOAN_DAYS} days`],
              ]}
            />
          </div>

          <p className="mt-6 flex items-start gap-2 rounded-md bg-stone-50 px-3 py-2.5 text-sm text-stone-600">
            <Info className="mt-0.5 size-4 shrink-0 text-stone-400" />
            {b.available
              ? 'Want to read it? Ask the librarian at the counter to issue it to you.'
              : 'All copies are out right now. Ask the librarian when one is back.'}
          </p>
        </div>
      </div>

      {similar.data?.length > 0 && (
        <section className="mt-8">
          <h2 className="mb-3 text-sm font-semibold">You might also like</h2>
          <div className="grid grid-cols-3 gap-4 sm:grid-cols-4 lg:grid-cols-6">
            {similar.data.slice(0, 6).map((s) => (
              <Link key={s.id} to={`/books/${s.id}`} className="group">
                <BookCover book={s} />
                <p className="mt-2 line-clamp-2 text-xs font-medium group-hover:underline">{s.title}</p>
              </Link>
            ))}
          </div>
        </section>
      )}
    </>
  )
}
