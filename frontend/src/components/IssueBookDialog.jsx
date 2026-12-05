import { useEffect, useRef, useState } from 'react'
import { Search, X } from 'lucide-react'
import { booksApi, issuesApi, usersApi } from '../api'
import { useAsync } from '../hooks/useAsync'
import { useDebounce } from '../hooks/useDebounce'
import { useToast } from '../context/ToastContext'
import Avatar from './ui/Avatar'
import Badge from './ui/Badge'
import BookCover from './ui/BookCover'
import Button from './ui/Button'
import Modal from './ui/Modal'
import { LOAN_DAYS } from '../utils/config'
import { formatDate, rupees } from '../utils/format'

function dueDateIfIssuedToday() {
  const d = new Date()
  d.setDate(d.getDate() + LOAN_DAYS)
  return formatDate(d)
}

const isLibrarian = (u) => u.roles?.includes('ROLE_ADMIN')

/**
 * The librarian hands a book to a student at the counter.
 * Mount it only while it is open, so every issue starts from a clean form.
 * Pass `student` to issue to someone already chosen (the student's own page).
 */
export default function IssueBookDialog({ student: fixedStudent, onClose, onIssued }) {
  const toast = useToast()
  const [student, setStudent] = useState(fixedStudent ?? null)
  const [book, setBook] = useState(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState(null)

  // fine limit: the backend refuses anyway, but the librarian should see it before trying
  const fines = useAsync(() => (student ? usersApi.fines(student.id) : Promise.resolve(null)), [student?.id])
  const finesBlock = fines.data && !fines.data.canBorrow

  async function issue() {
    setBusy(true)
    setError(null)
    try {
      await issuesApi.issue(student.id, book.id)
      toast.success(`"${book.title}" issued to ${student.name}. Due back ${dueDateIfIssuedToday()}.`)
      onIssued?.()
      onClose()
    } catch (err) {
      setError(err.message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <Modal
      open
      title="Issue a book"
      description={`Hand the book over at the counter. It is due back in ${LOAN_DAYS} days.`}
      onClose={onClose}
      footer={
        <>
          <Button variant="secondary" onClick={onClose} disabled={busy}>
            Cancel
          </Button>
          <Button onClick={issue} loading={busy} disabled={!student || !book || finesBlock}>
            Issue book
          </Button>
        </>
      }
    >
      <div className="space-y-5">
        <section>
          <h3 className="mb-1.5 text-sm font-medium text-stone-700">Student</h3>
          {student ? (
            <Chosen onClear={fixedStudent ? null : () => setStudent(null)}>
              <Avatar name={student.name} src={student.avatar} size="size-8" />
              <div className="min-w-0">
                <p className="truncate text-sm font-medium">{student.name}</p>
                <p className="truncate text-xs text-stone-500">{student.mobileNumber || student.email}</p>
              </div>
            </Chosen>
          ) : (
            <Picker
              autoFocus
              placeholder="Name, email or mobile number"
              search={(q) => usersApi.search({ q, size: 6 }).then((p) => p.content.filter((u) => !isLibrarian(u)))}
              disabledReason={(u) => (u.locked ? 'Blocked' : null)}
              onPick={setStudent}
              renderItem={(u) => (
                <>
                  <Avatar name={u.name} src={u.avatar} size="size-8" />
                  <div className="min-w-0">
                    <p className="truncate text-sm font-medium">{u.name}</p>
                    <p className="truncate text-xs text-stone-500">{u.mobileNumber || u.email}</p>
                  </div>
                </>
              )}
              empty="No student matches."
            />
          )}
          {finesBlock && (
            <p className="mt-2 rounded-md bg-amber-50 px-3 py-2 text-xs text-amber-900">
              {student.name} owes {rupees(fines.data.fine)} in fines, more than the {rupees(fines.data.limit)} limit. Collect the
              fine before issuing a book.
            </p>
          )}
        </section>

        <section>
          <h3 className="mb-1.5 text-sm font-medium text-stone-700">Book</h3>
          {book ? (
            <Chosen onClear={() => setBook(null)}>
              <BookCover book={book} className="aspect-[2/3] w-8" compact />
              <div className="min-w-0">
                <p className="truncate text-sm font-medium">{book.title}</p>
                <p className="truncate text-xs text-stone-500">
                  {book.authorName} · {book.quantity} on the shelf
                </p>
              </div>
            </Chosen>
          ) : (
            <Picker
              autoFocus={Boolean(student)}
              placeholder="Title, author or ISBN (or scan the barcode)"
              search={(q) => booksApi.search({ q, size: 6 }).then((p) => p.content)}
              disabledReason={(b) => (!b.available || b.quantity < 1 ? 'All out' : null)}
              onPick={setBook}
              renderItem={(b) => (
                <>
                  <BookCover book={b} className="aspect-[2/3] w-8" compact />
                  <div className="min-w-0">
                    <p className="truncate text-sm font-medium">{b.title}</p>
                    <p className="truncate text-xs text-stone-500">
                      {b.authorName} · {b.quantity} on the shelf
                    </p>
                  </div>
                </>
              )}
              empty="No book matches."
            />
          )}
        </section>

        {error && <p className="rounded-md bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
      </div>
    </Modal>
  )
}

function Chosen({ children, onClear }) {
  return (
    <div className="flex items-center gap-3 rounded-md border border-stone-300 bg-stone-50 px-3 py-2">
      <div className="flex min-w-0 flex-1 items-center gap-3">{children}</div>
      {onClear && (
        <button onClick={onClear} className="rounded p-1 text-stone-400 hover:bg-stone-200 hover:text-stone-700" aria-label="Change">
          <X className="size-4" />
        </button>
      )}
    </div>
  )
}

// Search box with a short result list. Items with a disabled reason are shown but can't be picked.
// autoFocus may turn on later (the book box once a student is picked), so it is applied in an effect.
function Picker({ placeholder, search, renderItem, disabledReason, onPick, empty, autoFocus = false }) {
  const input = useRef(null)
  useEffect(() => {
    if (autoFocus) input.current?.focus()
  }, [autoFocus])
  const [query, setQuery] = useState('')
  const q = useDebounce(query.trim(), 250)
  const results = useAsync(() => (q.length >= 2 ? search(q) : Promise.resolve(null)), [q])

  // Enter picks the only match. A barcode scanner types the ISBN and presses Enter faster than the
  // search returns, so the pick waits until the results for exactly what was typed have arrived.
  const [enterPressed, setEnterPressed] = useState(false)
  const settled = q === query.trim() && !results.loading && results.data
  useEffect(() => {
    if (!enterPressed || !settled) return
    const pickable = results.data.filter((item) => !disabledReason(item))
    setEnterPressed(false) // eslint-disable-line react-hooks/set-state-in-effect
    if (pickable.length === 1) onPick(pickable[0])
  }, [enterPressed, settled, results.data, disabledReason, onPick])

  return (
    <div>
      <div className="relative">
        <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-stone-400" />
        <input
          ref={input}
          value={query}
          onChange={(e) => {
            setQuery(e.target.value)
            setEnterPressed(false)
          }}
          onKeyDown={(e) => {
            if (e.key === 'Enter') {
              e.preventDefault()
              setEnterPressed(true)
            }
          }}
          placeholder={placeholder}
          className="h-9 w-full rounded-md border border-stone-300 bg-white pr-3 pl-9 text-sm placeholder:text-stone-400 focus:border-stone-500 focus:ring-2 focus:ring-stone-200 focus:outline-none"
        />
      </div>
      {q.length >= 2 && (
        <div className="mt-1.5 max-h-60 overflow-y-auto rounded-md border border-stone-200">
          {results.loading && !results.data ? (
            <p className="px-3 py-2.5 text-sm text-stone-500">Searching…</p>
          ) : results.error ? (
            <p className="px-3 py-2.5 text-sm text-red-700">{results.error.message}</p>
          ) : !results.data?.length ? (
            <p className="px-3 py-2.5 text-sm text-stone-500">{empty}</p>
          ) : (
            <ul className="divide-y divide-stone-100">
              {results.data.map((item) => {
                const reason = disabledReason(item)
                return (
                  <li key={item.id}>
                    <button
                      type="button"
                      disabled={Boolean(reason)}
                      onClick={() => onPick(item)}
                      className="flex w-full items-center gap-3 px-3 py-2 text-left hover:bg-stone-50 disabled:opacity-60 disabled:hover:bg-transparent"
                    >
                      <div className="flex min-w-0 flex-1 items-center gap-3">{renderItem(item)}</div>
                      {reason && <Badge tone="amber">{reason}</Badge>}
                    </button>
                  </li>
                )
              })}
            </ul>
          )}
        </div>
      )}
    </div>
  )
}
