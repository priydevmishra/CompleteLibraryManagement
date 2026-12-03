import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import AuthLayout from '../../components/layout/AuthLayout'
import PasswordChecklist from '../../components/PasswordChecklist'
import Button from '../../components/ui/Button'
import { Input } from '../../components/ui/Field'
import { authApi } from '../../api'
import { useCountdown } from '../../hooks/useCountdown'
import { isStrongEnough } from '../../utils/password'

export default function ForgotPassword() {
  const navigate = useNavigate()
  const [step, setStep] = useState('who') // who -> reset
  const [loginId, setLoginId] = useState('') // email or mobile number
  const [otp, setOtp] = useState('')
  const [password, setPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const [error, setError] = useState('')
  const [info, setInfo] = useState('')
  const [loading, setLoading] = useState(false)
  const [resendIn, setResendIn] = useCountdown()

  async function sendCode(e) {
    e?.preventDefault()
    setError('')
    setLoading(true)
    try {
      const res = await authApi.forgotPassword(loginId.trim())
      setInfo(res.message)
      setResendIn(res.resendAfterSeconds ?? 30)
      setStep('reset')
    } catch (err) {
      setError(err.message)
    } finally {
      setLoading(false)
    }
  }

  async function resetPassword(e) {
    e.preventDefault()
    setError('')
    if (password !== confirm) {
      setError("The two passwords don't match.")
      return
    }
    setLoading(true)
    try {
      await authApi.resetPassword(loginId.trim(), otp.trim(), password)
      navigate('/login', { replace: true, state: { passwordReset: true } })
    } catch (err) {
      setError(err.message)
      // too many wrong codes: the backend cancelled this reset, start again
      if (err.status === 429) {
        setStep('who')
        setOtp('')
      }
      setLoading(false)
    }
  }

  if (step === 'who') {
    return (
      <AuthLayout
        title="Reset your password"
        subtitle="We'll text a 6-digit code to the mobile number registered with your account."
        footer={<Link to="/login" className="hover:text-stone-900 hover:underline">Back to log in</Link>}
      >
        <form onSubmit={sendCode} className="space-y-4">
          <Input
            label="Email or mobile number"
            autoComplete="username"
            autoCapitalize="none"
            spellCheck={false}
            value={loginId}
            onChange={(e) => setLoginId(e.target.value)}
            required
            autoFocus
          />
          {error && <p className="text-sm text-red-600">{error}</p>}
          <Button type="submit" className="w-full" loading={loading}>
            Send code
          </Button>
        </form>
      </AuthLayout>
    )
  }

  return (
    <AuthLayout
      title="Enter the code"
      subtitle={info}
      footer={
        <button onClick={() => setStep('who')} className="hover:text-stone-900 hover:underline">
          Use a different email or number
        </button>
      }
    >
      <form onSubmit={resetPassword} className="space-y-4">
        <Input
          label="Code from SMS"
          inputMode="numeric"
          autoComplete="one-time-code"
          maxLength={6}
          value={otp}
          onChange={(e) => setOtp(e.target.value.replace(/\D/g, ''))}
          placeholder="6 digits"
          required
          autoFocus
        />
        <Input
          label="New password"
          type="password"
          autoComplete="new-password"
          value={password}
          onChange={(e) => setPassword(e.target.value)}
          required
        />
        <PasswordChecklist password={password} />
        <Input
          label="Confirm new password"
          type="password"
          autoComplete="new-password"
          value={confirm}
          onChange={(e) => setConfirm(e.target.value)}
          required
        />

        {error && <p className="text-sm text-red-600">{error}</p>}

        <Button type="submit" className="w-full" loading={loading} disabled={otp.length !== 6 || !isStrongEnough(password)}>
          Set new password
        </Button>
        <p className="text-center text-xs text-stone-500">
          Didn't get it?{' '}
          {resendIn > 0 ? (
            <span className="tabular">Resend in {resendIn}s</span>
          ) : (
            <button type="button" onClick={sendCode} className="font-medium text-stone-800 hover:underline">
              Send again
            </button>
          )}
        </p>
      </form>
    </AuthLayout>
  )
}
