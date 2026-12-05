import { useState } from 'react'
import { FolderOpen, Pencil, Plus, Trash2 } from 'lucide-react'
import { categoriesApi } from '../../api'
import { useAsync } from '../../hooks/useAsync'
import { useToast } from '../../context/ToastContext'
import Button from '../../components/ui/Button'
import { PageHeader } from '../../components/ui/Card'
import { FileInput, Input, Textarea } from '../../components/ui/Field'
import Modal, { ConfirmDialog } from '../../components/ui/Modal'
import { EmptyState, ErrorState, Loader } from '../../components/ui/States'

function CategoryModal({ category, onClose, onSaved }) {
  const toast = useToast()
  const editing = Boolean(category?.id)
  const [name, setName] = useState(category?.name ?? '')
  const [description, setDescription] = useState(category?.description ?? '')
  const [cover, setCover] = useState(null)
  const [saving, setSaving] = useState(false)

  async function handleSubmit(e) {
    e.preventDefault()
    setSaving(true)
    const payload = { name: name.trim(), description: description.trim() }
    try {
      if (editing) await categoriesApi.update(category.id, payload, cover)
      else await categoriesApi.create(payload, cover)
      toast.success(editing ? 'Category updated.' : 'Category created.')
      onSaved()
    } catch (err) {
      toast.error(err.message)
      setSaving(false)
    }
  }

  return (
    <Modal
      open
      title={editing ? 'Edit category' : 'New category'}
      onClose={onClose}
      footer={
        <>
          <Button variant="secondary" onClick={onClose} disabled={saving}>
            Cancel
          </Button>
          <Button type="submit" form="category-form" loading={saving}>
            Save
          </Button>
        </>
      }
    >
      <form id="category-form" onSubmit={handleSubmit} className="space-y-4">
        <Input label="Name" value={name} onChange={(e) => setName(e.target.value)} required autoFocus maxLength={60} />
        <Textarea label="Description" value={description} onChange={(e) => setDescription(e.target.value)} rows={3} />
        <FileInput label="Photo" hint="Optional." onChange={setCover} />
      </form>
    </Modal>
  )
}

export default function Categories() {
  const toast = useToast()
  const categories = useAsync(() => categoriesApi.list(), [])
  const [editing, setEditing] = useState(null)
  const [deleting, setDeleting] = useState(null)
  const [busy, setBusy] = useState(false)

  async function remove() {
    setBusy(true)
    try {
      const res = await categoriesApi.remove(deleting.id)
      if (res && res.success === false) throw new Error(res.message)
      toast.success(`"${deleting.name}" deleted.`)
      setDeleting(null)
      categories.reload()
    } catch (err) {
      toast.error(err.message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <PageHeader
        title="Categories"
        description="Shelves the catalogue is grouped into."
        actions={
          <Button onClick={() => setEditing({})}>
            <Plus className="size-4" /> New category
          </Button>
        }
      />

      {categories.loading ? (
        <Loader />
      ) : categories.error ? (
        <ErrorState error={categories.error} onRetry={categories.reload} />
      ) : categories.data.length === 0 ? (
        <div className="rounded-lg border border-stone-200 bg-white">
          <EmptyState icon={FolderOpen} title="No categories yet" action={<Button onClick={() => setEditing({})}>Create one</Button>}>
            Add categories such as Fiction, Engineering or Competitive Exams before adding books.
          </EmptyState>
        </div>
      ) : (
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          {categories.data.map((c) => (
            <div key={c.id} className="group flex gap-4 rounded-lg border border-stone-200 bg-white p-4">
              {c.categoryPhoto ? (
                <img src={c.categoryPhoto} alt="" className="size-12 shrink-0 rounded-md object-cover" />
              ) : (
                <span className="flex size-12 shrink-0 items-center justify-center rounded-md bg-stone-100 text-stone-400">
                  <FolderOpen className="size-5" strokeWidth={1.5} />
                </span>
              )}
              <div className="min-w-0 flex-1">
                <p className="font-medium">{c.name}</p>
                <p className="mt-0.5 line-clamp-2 text-sm text-stone-500">{c.description || 'No description'}</p>
              </div>
              <div className="flex shrink-0 flex-col gap-1 opacity-60 group-hover:opacity-100">
                <button onClick={() => setEditing(c)} className="rounded p-1.5 text-stone-500 hover:bg-stone-100 hover:text-stone-900" aria-label={`Edit ${c.name}`}>
                  <Pencil className="size-3.5" />
                </button>
                <button onClick={() => setDeleting(c)} className="rounded p-1.5 text-stone-500 hover:bg-stone-100 hover:text-stone-900" aria-label={`Delete ${c.name}`}>
                  <Trash2 className="size-3.5" />
                </button>
              </div>
            </div>
          ))}
        </div>
      )}

      {editing && (
        <CategoryModal
          category={editing}
          onClose={() => setEditing(null)}
          onSaved={() => {
            setEditing(null)
            categories.reload()
          }}
        />
      )}
      <ConfirmDialog
        open={Boolean(deleting)}
        title="Delete this category?"
        message={`"${deleting?.name}" can only be deleted when no books are in it.`}
        confirmLabel="Delete"
        danger
        loading={busy}
        onConfirm={remove}
        onClose={() => setDeleting(null)}
      />
    </>
  )
}
