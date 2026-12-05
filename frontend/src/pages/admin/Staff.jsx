import { useState } from 'react'
import { ShieldCheck } from 'lucide-react'
import { adminsApi, usersApi } from '../../api'
import { useAsync } from '../../hooks/useAsync'
import { useToast } from '../../context/ToastContext'
import PasswordChecklist from '../../components/PasswordChecklist'
import Avatar from '../../components/ui/Avatar'
import Button from '../../components/ui/Button'
import Card, { PageHeader } from '../../components/ui/Card'
import { Input } from '../../components/ui/Field'
import { EmptyState, ErrorState, Loader } from '../../components/ui/States'
import { isStrongEnough } from '../../utils/password'

const emptyForm = { name: '', email: '', password: '' }

// there's no "list admins" endpoint, so read the first page of users and keep the librarians
async function loadLibrarians() {
  const page = await usersApi.search({ size: 100, sortBy: 'name', sortDir: 'asc' })
  return page.content.filter((u) => u.roles?.includes('ROLE_ADMIN'))
}

export default function Staff() {
  const toast = useToast()
  const staff = useAsync(loadLibrarians, [])
  const [form, setForm] = useState(emptyForm)
  const [saving, setSaving] = useState(false)

  const set = (key) => (e) => setForm({ ...form, [key]: e.target.value })

  async function create(e) {
    e.preventDefault()
    setSaving(true)
    try {
      await adminsApi.create({ name: form.name.trim(), email: form.email.trim(), password: form.password })
      toast.success(`${form.name.trim()} can now log in as a librarian.`)
      setForm(emptyForm)
      staff.reload()
    } catch (err) {
      toast.error(err.message)
    } finally {
      setSaving(false)
    }
  }

  return (
    <>
      <PageHeader title="Staff" description="People who can manage the library." />

      <div className="grid items-start gap-6 lg:grid-cols-[1fr_380px]">
        <Card title="Librarians" bodyClassName="">
          {staff.loading ? (
            <Loader className="py-10" />
          ) : staff.error ? (
            <ErrorState error={staff.error} onRetry={staff.reload} />
          ) : staff.data.length === 0 ? (
            <EmptyState icon={ShieldCheck} title="No librarians found" />
          ) : (
            <ul className="divide-y divide-stone-100">
              {staff.data.map((u) => (
                <li key={u.id} className="flex items-center gap-3 px-5 py-3">
                  <Avatar name={u.name} src={u.avatar} size="size-8" />
                  <div className="min-w-0">
                    <p className="truncate text-sm font-medium">{u.name}</p>
                    <p className="truncate text-xs text-stone-500">{u.email}</p>
                  </div>
                </li>
              ))}
            </ul>
          )}
        </Card>

        <Card title="Add a librarian">
          <form onSubmit={create} className="space-y-4">
            <Input label="Name" value={form.name} onChange={set('name')} required />
            <Input label="Email" type="email" value={form.email} onChange={set('email')} required />
            <Input
              label="Temporary password"
              type="password"
              autoComplete="new-password"
              value={form.password}
              onChange={set('password')}
              required
              hint="They will be asked to change it when they first log in."
            />
            <PasswordChecklist password={form.password} />
            <Button type="submit" loading={saving} disabled={!isStrongEnough(form.password)}>
              Create account
            </Button>
          </form>
        </Card>
      </div>
    </>
  )
}
