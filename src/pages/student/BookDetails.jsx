import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { ArrowLeft } from 'lucide-react'
import { booksApi, issuesApi } from '../../api'
import { useAsync } from '../../hooks/useAsync'
import { useToast } from '../../context/ToastContext'
import Button from '../../components/ui/Button'
import BookCover from '../../components/ui/BookCover'
import { DetailList } from '../../components/ui/Card'
import { ConfirmDialog } from '../../components/ui/Modal'
import { ErrorState, Loader } from '../../components/ui/States'
import { formatDate } from '../../utils/format'

const LOAN_DAYS = 14

function dueDateIfBorrowedToday() {
  const d = new Date()
  d.setDate(d.getDate() + LOAN_DAYS)
  return formatDate(d)
}

export default function BookDetails() {
  const { id } = useParams()
  const toast = useToast()
  const book = useAsync(() => booksApi.get(id), [id])
  const similar = useAsync(() => booksApi.similar(id), [id])
  const [confirming, setConfirming] = useState(false)
  const [borrowing, setBorrowing] = useState(false)

  async function borrow() {
    setBorrowing(true)
    try {
      const res = await issuesApi.borrow(Number(id))
      toast.success(res?.message || 'Book issued. Collect it from the counter.')
      book.reload()
    } catch (err) {
      toast.error(err.message)
    } finally {
      setBorrowing(false)
      setConfirming(false)
    }
  }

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

          <div className="mt-6 flex flex-wrap items-center gap-3">
            <Button onClick={() => setConfirming(true)} disabled={!b.available}>
              Borrow this book
            </Button>
            {!b.available && <span className="text-sm text-stone-500">All copies are out right now.</span>}
          </div>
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

      <ConfirmDialog
        open={confirming}
        title="Borrow this book?"
        message={`"${b.title}" will be issued to you. Please return it by ${dueDateIfBorrowedToday()} to avoid a fine of ₹5 per day.`}
        confirmLabel="Borrow"
        loading={borrowing}
        onConfirm={borrow}
        onClose={() => setConfirming(false)}
      />
    </>
  )
}
