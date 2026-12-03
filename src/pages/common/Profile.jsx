import { useState } from 'react'
import { meApi } from '../../api'
import { useAuth } from '../../context/AuthContext'
import { useToast } from '../../context/ToastContext'
import PasswordChecklist from '../../components/PasswordChecklist'
import Avatar from '../../components/ui/Avatar'
import Button from '../../components/ui/Button'
import Card, { DetailList, PageHeader } from '../../components/ui/Card'
import { FileInput, Input } from '../../components/ui/Field'
import { Loader } from '../../components/ui/States'
import { isStrongEnough } from '../../utils/password'

export default function Profile() {
  const { profile } = useAuth()
  if (!profile) return <Loader />
  return <ProfileForms key={profile.id} profile={profile} />
}

function ProfileForms({ profile }) {
  const { setProfile, isAdmin } = useAuth()
  const toast = useToast()

  const [name, setName] = useState(profile.name ?? '')
  const [avatar, setAvatar] = useState(null)
  const [saving, setSaving] = useState(false)

  const [pw, setPw] = useState({ oldPassword: '', newPassword: '', confirm: '' })
  const [pwError, setPwError] = useState('')
  const [changing, setChanging] = useState(false)

  async function saveProfile(e) {
    e.preventDefault()
    setSaving(true)
    try {
      const updated = await meApi.updateProfile(name.trim(), avatar)
      setProfile(updated)
      setAvatar(null)
      e.target.reset()
      toast.success('Profile updated.')
    } catch (err) {
      toast.error(err.message)
    } finally {
      setSaving(false)
    }
  }

  async function changePassword(e) {
    e.preventDefault()
    setPwError('')
    if (pw.newPassword !== pw.confirm) {
      setPwError("The two passwords don't match.")
      return
    }
    setChanging(true)
    try {
      await meApi.changePassword(pw.oldPassword, pw.newPassword)
      setPw({ oldPassword: '', newPassword: '', confirm: '' })
      toast.success('Password changed.')
    } catch (err) {
      setPwError(err.message)
    } finally {
      setChanging(false)
    }
  }

  return (
    <>
      <PageHeader title="Profile" />

      <div className="grid gap-6 lg:grid-cols-[1fr_1fr]">
        <Card title="Your details">
          <div className="mb-5 flex items-center gap-4">
            <Avatar name={profile.name} src={profile.avatar} size="size-14" text="text-base" />
            <div>
              <p className="font-medium">{profile.name}</p>
              <p className="text-sm text-stone-500">{isAdmin ? 'Librarian' : 'Student'}</p>
            </div>
          </div>
          <DetailList
            items={[
              ['Email', profile.email],
              ['Mobile', profile.mobileNumber || '—'],
            ]}
          />
          <p className="mt-2 text-xs text-stone-500">To change your email or mobile number, please ask the librarian.</p>

          <form onSubmit={saveProfile} className="mt-6 space-y-4 border-t border-stone-100 pt-5">
            <Input label="Name" value={name} onChange={(e) => setName(e.target.value)} required maxLength={80} />
            <FileInput label="Photo" hint="JPG or PNG, up to 10 MB." onChange={setAvatar} />
            <Button type="submit" loading={saving} disabled={!name.trim()}>
              Save changes
            </Button>
          </form>
        </Card>

        <Card title="Change password">
          <form onSubmit={changePassword} className="space-y-4">
            <Input
              label="Current password"
              type="password"
              autoComplete="current-password"
              value={pw.oldPassword}
              onChange={(e) => setPw({ ...pw, oldPassword: e.target.value })}
              required
            />
            <Input
              label="New password"
              type="password"
              autoComplete="new-password"
              value={pw.newPassword}
              onChange={(e) => setPw({ ...pw, newPassword: e.target.value })}
              required
            />
            <PasswordChecklist password={pw.newPassword} />
            <Input
              label="Confirm new password"
              type="password"
              autoComplete="new-password"
              value={pw.confirm}
              onChange={(e) => setPw({ ...pw, confirm: e.target.value })}
              required
            />
            {pwError && <p className="text-sm text-red-600">{pwError}</p>}
            <Button type="submit" variant="secondary" loading={changing} disabled={!isStrongEnough(pw.newPassword)}>
              Update password
            </Button>
          </form>
        </Card>
      </div>
    </>
  )
}
