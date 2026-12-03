import { useEffect, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { BookOpen, Minus, Pencil, Plus, Search, Trash2 } from 'lucide-react'
import { booksApi, categoriesApi } from '../../api'
import { useAsync } from '../../hooks/useAsync'
import { useDebounce } from '../../hooks/useDebounce'
import { useToast } from '../../context/ToastContext'
import Button from '../../components/ui/Button'
import BookCover from '../../components/ui/BookCover'
import { PageHeader } from '../../components/ui/Card'
import { FileInput, Input, Select } from '../../components/ui/Field'
import Modal, { ConfirmDialog } from '../../components/ui/Modal'
import Pagination from '../../components/ui/Pagination'
import { EmptyState, ErrorState, Loader } from '../../components/ui/States'
import { Table, Td, Th } from '../../components/ui/Table'

const emptyBook = { title: '', authorName: '', isbn: '', quantity: 1, categoryId: '' }

function BookFormModal({ book, categories, onClose, onSaved }) {
  const toast = useToast()
  const editing = Boolean(book?.id)
  const [form, setForm] = useState(() =>
    editing
      ? { title: book.title, authorName: book.authorName ?? '', isbn: book.isbn ?? '', quantity: book.quantity, categoryId: book.categoryId ?? '' }
      : { ...emptyBook, categoryId: categories[0]?.id ?? '' },
  )
  const [cover, setCover] = useState(null)
  const [saving, setSaving] = useState(false)

  const set = (key) => (e) => setForm({ ...form, [key]: e.target.value })

  async function handleSubmit(e) {
    e.preventDefault()
    setSaving(true)
    const payload = {
      ...form,
      title: form.title.trim(),
      authorName: form.authorName.trim(),
      isbn: form.isbn.trim(),
      quantity: Number(form.quantity),
      categoryId: Number(form.categoryId),
    }
    try {
      const res = editing ? await booksApi.update(book.id, payload, cover) : await booksApi.create(payload, cover)
      toast.success(editing ? 'Book updated.' : res?.message || 'Book added.')
      onSaved()
    } catch (err) {
      toast.error(err.message)
      setSaving(false)
    }
  }

  return (
    <Modal
      open
      title={editing ? 'Edit book' : 'Add a book'}
      onClose={onClose}
      footer={
        <>
          <Button variant="secondary" onClick={onClose} disabled={saving}>
            Cancel
          </Button>
          <Button type="submit" form="book-form" loading={saving}>
            {editing ? 'Save changes' : 'Add book'}
          </Button>
        </>
      }
    >
      {categories.length === 0 ? (
        <p className="text-sm text-stone-600">Create a category first. Every book belongs to one.</p>
      ) : (
        <form id="book-form" onSubmit={handleSubmit} className="grid gap-4 sm:grid-cols-2">
          <Input label="Title" value={form.title} onChange={set('title')} required className="sm:col-span-2" autoFocus />
          <Input label="Author" value={form.authorName} onChange={set('authorName')} required />
          <Input label="ISBN" value={form.isbn} onChange={set('isbn')} placeholder="978…" />
          <Select label="Category" value={form.categoryId} onChange={set('categoryId')} required>
            {categories.map((c) => (
              <option key={c.id} value={c.id}>
                {c.name}
              </option>
            ))}
          </Select>
          <Input
            label="Copies on the shelf"
            type="number"
            min={0}
            value={form.quantity}
            onChange={set('quantity')}
            required
          />
          <FileInput
            label="Cover image"
            hint={editing && book.bookCoverPhoto ? 'Leave empty to keep the current cover.' : 'Optional. JPG or PNG, up to 10 MB.'}
            onChange={setCover}
            className="sm:col-span-2"
          />
        </form>
      )}
    </Modal>
  )
}

function StockModal({ book, onClose, onSaved }) {
  const toast = useToast()
  const [change, setChange] = useState(1)
  const [saving, setSaving] = useState(false)
  const result = book.quantity + Number(change || 0)

  async function save() {
    setSaving(true)
    try {
      await booksApi.adjustStock(book.id, Number(change))
      toast.success(`Stock updated. ${result} copies on the shelf.`)
      onSaved()
    } catch (err) {
      toast.error(err.message)
      setSaving(false)
    }
  }

  return (
    <Modal
      open
      title="Adjust stock"
      description={book.title}
      width="max-w-sm"
      onClose={onClose}
      footer={
        <>
          <Button variant="secondary" onClick={onClose} disabled={saving}>
            Cancel
          </Button>
          <Button onClick={save} loading={saving} disabled={!Number(change) || result < 0}>
            Update
          </Button>
        </>
      }
    >
      <p className="mb-3 text-sm text-stone-600">
        Add new copies or remove lost and damaged ones. Currently <span className="font-medium">{book.quantity}</span> on the
        shelf.
      </p>
      <div className="flex items-center gap-2">
        <Button variant="secondary" onClick={() => setChange((c) => Number(c) - 1)} aria-label="Remove one">
          <Minus className="size-4" />
        </Button>
        <input
          type="number"
          value={change}
          onChange={(e) => setChange(e.target.value)}
          className="tabular h-9 w-20 rounded-md border border-stone-300 text-center text-sm focus:border-stone-500 focus:outline-none"
        />
        <Button variant="secondary" onClick={() => setChange((c) => Number(c) + 1)} aria-label="Add one">
          <Plus className="size-4" />
        </Button>
        <span className="ml-2 text-sm text-stone-500">
          → <span className={`tabular font-medium ${result < 0 ? 'text-red-600' : 'text-stone-900'}`}>{result}</span> copies
        </span>
      </div>
    </Modal>
  )
}

export default function ManageBooks() {
  const toast = useToast()
  const [params, setParams] = useSearchParams()
  const [query, setQuery] = useState('')
  const [categoryId, setCategoryId] = useState('')
  const [page, setPage] = useState(0)
  const q = useDebounce(query)

  // book being edited, {} for a new one; the dashboard's "Add book" links here with ?new=1
  const [editing, setEditing] = useState(() => (params.get('new') ? {} : null))
  const [stockFor, setStockFor] = useState(null)
  const [deleting, setDeleting] = useState(null)
  const [busy, setBusy] = useState(false)

  const categories = useAsync(() => categoriesApi.list(), [])
  const books = useAsync(
    () => booksApi.search({ q, categoryId, page, size: 15, sortBy: 'title', sortDir: 'asc' }),
    [q, categoryId, page],
  )

  // drop ?new=1 so a refresh doesn't open the form again
  useEffect(() => {
    if (params.get('new')) setParams({}, { replace: true })
  }, [params, setParams])

  function saved() {
    setEditing(null)
    setStockFor(null)
    books.reload()
  }

  async function remove() {
    setBusy(true)
    try {
      await booksApi.remove(deleting.id)
      toast.success(`"${deleting.title}" deleted.`)
      setDeleting(null)
      books.reload()
    } catch (err) {
      toast.error(err.message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <PageHeader
        title="Books"
        description="The catalogue. Edit details, cover images and copies on the shelf."
        actions={
          <Button onClick={() => setEditing({})}>
            <Plus className="size-4" /> Add book
          </Button>
        }
      />

      <div className="mb-4 flex flex-col gap-3 sm:flex-row">
        <div className="relative flex-1">
          <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-stone-400" />
          <input
            value={query}
            onChange={(e) => {
              setQuery(e.target.value)
              setPage(0)
            }}
            placeholder="Search title or author"
            className="h-9 w-full rounded-md border border-stone-300 bg-white pr-3 pl-9 text-sm placeholder:text-stone-400 focus:border-stone-500 focus:ring-2 focus:ring-stone-200 focus:outline-none"
          />
        </div>
        <select
          value={categoryId}
          onChange={(e) => {
            setCategoryId(e.target.value)
            setPage(0)
          }}
          className="h-9 rounded-md border border-stone-300 bg-white px-3 text-sm focus:border-stone-500 focus:outline-none"
        >
          <option value="">All categories</option>
          {categories.data?.map((c) => (
            <option key={c.id} value={c.id}>
              {c.name}
            </option>
          ))}
        </select>
      </div>

      <div className="rounded-lg border border-stone-200 bg-white">
        {books.loading && !books.data ? (
          <Loader />
        ) : books.error ? (
          <ErrorState error={books.error} onRetry={books.reload} />
        ) : books.data.content.length === 0 ? (
          <EmptyState
            icon={BookOpen}
            title={q || categoryId ? 'No books match' : 'The catalogue is empty'}
            action={!q && !categoryId && <Button onClick={() => setEditing({})}>Add the first book</Button>}
          />
        ) : (
          <Table>
            <thead>
              <tr>
                <Th>Title</Th>
                <Th>ISBN</Th>
                <Th>Category</Th>
                <Th className="text-right">On shelf</Th>
                <Th />
              </tr>
            </thead>
            <tbody className={books.loading ? 'opacity-60' : ''}>
              {books.data.content.map((b) => (
                <tr key={b.id}>
                  <Td>
                    <div className="flex items-center gap-3">
                      <BookCover book={b} compact className="aspect-[2/3] w-8 shrink-0" />
                      <div className="min-w-0">
                        <p className="font-medium">{b.title}</p>
                        <p className="text-xs text-stone-500">{b.authorName}</p>
                      </div>
                    </div>
                  </Td>
                  <Td className="tabular text-stone-600">{b.isbn || '—'}</Td>
                  <Td className="text-stone-600">{b.category}</Td>
                  <Td className={`tabular text-right font-medium ${b.quantity === 0 ? 'text-amber-800' : ''}`}>{b.quantity}</Td>
                  <Td className="text-right whitespace-nowrap">
                    <div className="flex justify-end gap-1">
                      <Button variant="secondary" size="sm" onClick={() => setStockFor(b)}>
                        Stock
                      </Button>
                      <Button variant="ghost" size="sm" onClick={() => setEditing(b)} aria-label={`Edit ${b.title}`}>
                        <Pencil className="size-3.5" />
                      </Button>
                      <Button variant="ghost" size="sm" onClick={() => setDeleting(b)} aria-label={`Delete ${b.title}`}>
                        <Trash2 className="size-3.5" />
                      </Button>
                    </div>
                  </Td>
                </tr>
              ))}
            </tbody>
          </Table>
        )}
        <Pagination page={books.data} onChange={setPage} />
      </div>

      {editing && (
        <BookFormModal book={editing} categories={categories.data ?? []} onClose={() => setEditing(null)} onSaved={saved} />
      )}
      {stockFor && <StockModal book={stockFor} onClose={() => setStockFor(null)} onSaved={saved} />}
      <ConfirmDialog
        open={Boolean(deleting)}
        title="Delete this book?"
        message={`"${deleting?.title}" will be removed from the catalogue. Books that have been issued before can't be deleted; set their stock to 0 instead.`}
        confirmLabel="Delete"
        danger
        loading={busy}
        onConfirm={remove}
        onClose={() => setDeleting(null)}
      />
    </>
  )
}
