import { useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { Eye, EyeOff } from 'lucide-react'
import AuthLayout from '../../components/layout/AuthLayout'
import { homeFor } from '../../components/layout/Guards'
import Button from '../../components/ui/Button'
import { Input } from '../../components/ui/Field'
import { useAuth } from '../../context/AuthContext'

export default function Login() {
  const { login } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()

  const [form, setForm] = useState({ login: '', password: '' })
  const [showPassword, setShowPassword] = useState(false)
  const [error, setError] = useState('')
  const [submitting, setSubmitting] = useState(false)

  const notice = location.state?.expired
    ? 'Your session has ended. Please log in again.'
    : location.state?.passwordReset
      ? 'Password updated. Log in with your new password.'
      : ''

  const handleChange = (e) => setForm({ ...form, [e.target.name]: e.target.value })

  async function handleSubmit(e) {
    e.preventDefault()
    setError('')
    setSubmitting(true)
    try {
      const session = await login(form.login.trim(), form.password)
      const from = location.state?.from
      // only send the user back to where they were if it belongs to their role
      const target = homeFor(session)
      const canReturn = from && !session.mustChangePassword && from.startsWith('/admin') === target.startsWith('/admin')
      navigate(canReturn ? from : target, { replace: true })
    } catch (err) {
      setError(err.message)
      setSubmitting(false)
    }
  }

  return (
    <AuthLayout
      title="Log in"
      subtitle="Use your email or the mobile number you gave at the library."
      footer={<>New here? Accounts are created at the library counter.</>}
    >
      {notice && <p className="mb-4 rounded-md border border-stone-200 bg-white px-3 py-2 text-sm text-stone-600">{notice}</p>}

      <form onSubmit={handleSubmit} className="space-y-4">
        <Input
          label="Email or mobile number"
          name="login"
          type="text"
          autoComplete="username"
          autoCapitalize="none"
          spellCheck={false}
          value={form.login}
          onChange={handleChange}
          required
          autoFocus
        />
        <div>
          <div className="mb-1.5 flex items-center justify-between">
            <label htmlFor="password" className="text-sm font-medium text-stone-700">
              Password
            </label>
            <Link to="/forgot-password" className="text-xs text-stone-500 hover:text-stone-900 hover:underline">
              Forgot password?
            </Link>
          </div>
          <div className="relative">
            <input
              id="password"
              name="password"
              type={showPassword ? 'text' : 'password'}
              autoComplete="current-password"
              value={form.password}
              onChange={handleChange}
              required
              className="block h-9 w-full rounded-md border border-stone-300 bg-white px-3 pr-10 text-sm focus:border-stone-500 focus:ring-2 focus:ring-stone-200 focus:outline-none"
            />
            <button
              type="button"
              onClick={() => setShowPassword((v) => !v)}
              className="absolute inset-y-0 right-0 px-3 text-stone-400 hover:text-stone-700"
              aria-label={showPassword ? 'Hide password' : 'Show password'}
            >
              {showPassword ? <EyeOff className="size-4" /> : <Eye className="size-4" />}
            </button>
          </div>
        </div>

        {error && <p className="text-sm text-red-600">{error}</p>}

        <Button type="submit" className="w-full" loading={submitting}>
          Log in
        </Button>
      </form>
    </AuthLayout>
  )
}
