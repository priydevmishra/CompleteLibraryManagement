import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import AuthLayout from '../../components/layout/AuthLayout'
import PasswordChecklist from '../../components/PasswordChecklist'
import { homeFor } from '../../components/layout/Guards'
import Button from '../../components/ui/Button'
import { Input } from '../../components/ui/Field'
import { meApi } from '../../api'
import { useAuth } from '../../context/AuthContext'
import { isStrongEnough } from '../../utils/password'

// Shown right after the first login with a temporary password.
// The backend blocks every other API until this succeeds.
export default function ChangePassword() {
  const { session, passwordChanged, logout } = useAuth()
  const navigate = useNavigate()
  const [form, setForm] = useState({ oldPassword: '', newPassword: '', confirm: '' })
  const [error, setError] = useState('')
  const [saving, setSaving] = useState(false)

  const set = (key) => (e) => setForm({ ...form, [key]: e.target.value })

  async function handleSubmit(e) {
    e.preventDefault()
    setError('')
    if (form.newPassword !== form.confirm) {
      setError("The two passwords don't match.")
      return
    }
    setSaving(true)
    try {
      await meApi.changePassword(form.oldPassword, form.newPassword)
      passwordChanged()
      navigate(homeFor({ ...session, mustChangePassword: false }), { replace: true })
    } catch (err) {
      setError(err.message)
      setSaving(false)
    }
  }

  return (
    <AuthLayout
      title="Set your own password"
      subtitle="You're using a temporary password. Choose a new one to continue."
      footer={
        <button onClick={logout} className="hover:text-stone-900 hover:underline">
          Log out
        </button>
      }
    >
      <form onSubmit={handleSubmit} className="space-y-4">
        <Input
          label="Temporary password"
          type="password"
          autoComplete="current-password"
          value={form.oldPassword}
          onChange={set('oldPassword')}
          required
          autoFocus
        />
        <Input
          label="New password"
          type="password"
          autoComplete="new-password"
          value={form.newPassword}
          onChange={set('newPassword')}
          required
        />
        <PasswordChecklist password={form.newPassword} />
        <Input
          label="Confirm new password"
          type="password"
          autoComplete="new-password"
          value={form.confirm}
          onChange={set('confirm')}
          required
        />
        {error && <p className="text-sm text-red-600">{error}</p>}
        <Button type="submit" className="w-full" loading={saving} disabled={!isStrongEnough(form.newPassword)}>
          Save and continue
        </Button>
      </form>
    </AuthLayout>
  )
}
