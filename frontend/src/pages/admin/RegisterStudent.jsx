import { useState } from 'react'
import { Link } from 'react-router-dom'
import { ArrowLeft, Check, Copy } from 'lucide-react'
import { registrationApi } from '../../api'
import { useToast } from '../../context/ToastContext'
import { useCountdown } from '../../hooks/useCountdown'
import Button, { buttonStyles } from '../../components/ui/Button'
import Card, { DetailList, PageHeader } from '../../components/ui/Card'
import { Input } from '../../components/ui/Field'
import { isoDate, isoDaysAgo } from '../../utils/format'

const steps = ['Student details', 'Verify mobile', 'Done']

function Stepper({ current }) {
  return (
    <ol className="mb-6 flex items-center gap-3 text-sm">
      {steps.map((label, i) => (
        <li key={label} className="flex items-center gap-3">
          <span
            className={`flex size-6 items-center justify-center rounded-full text-xs font-medium ${
              i < current ? 'bg-stone-900 text-white' : i === current ? 'border-2 border-stone-900 text-stone-900' : 'border border-stone-300 text-stone-400'
            }`}
          >
            {i < current ? <Check className="size-3.5" /> : i + 1}
          </span>
          <span className={i === current ? 'font-medium' : 'text-stone-500'}>{label}</span>
          {i < steps.length - 1 && <span className="hidden h-px w-8 bg-stone-300 sm:block" />}
        </li>
      ))}
    </ol>
  )
}

export default function RegisterStudent() {
  const toast = useToast()
  const [step, setStep] = useState(0)
  const [form, setForm] = useState({ name: '', email: '', mobileNumber: '', joinedOn: isoDate() })
  const [registration, setRegistration] = useState(null)
  const [otp, setOtp] = useState('')
  const [result, setResult] = useState(null)
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(false)
  const [resendIn, setResendIn] = useCountdown()
  const [copied, setCopied] = useState(false)

  const set = (key) => (e) => setForm({ ...form, [key]: e.target.value })

  async function start(e) {
    e.preventDefault()
    setError('')
    setLoading(true)
    try {
      const res = await registrationApi.start({
        name: form.name.trim(),
        email: form.email.trim(),
        mobileNumber: form.mobileNumber.trim(),
        joinedOn: form.joinedOn || undefined,
      })
      setRegistration(res)
      setResendIn(res.resendAfterSeconds ?? 30)
      setStep(1)
    } catch (err) {
      setError(err.message)
    } finally {
      setLoading(false)
    }
  }

  async function resend() {
    try {
      const res = await registrationApi.resend(registration.registrationId)
      toast.success(res.message || 'A new code was sent.')
      setResendIn(registration.resendAfterSeconds ?? 30)
    } catch (err) {
      toast.error(err.message)
    }
  }

  async function verify(e) {
    e.preventDefault()
    setError('')
    setLoading(true)
    try {
      const res = await registrationApi.verify(registration.registrationId, otp.trim())
      setResult(res)
      setStep(2)
    } catch (err) {
      setError(err.message)
      // expired, or too many wrong codes: this registration is gone
      if (err.status === 404 || err.status === 429) {
        setStep(0)
        setOtp('')
        setRegistration(null)
      }
    } finally {
      setLoading(false)
    }
  }

  async function copyPassword() {
    await navigator.clipboard.writeText(result.temporaryPassword)
    setCopied(true)
    setTimeout(() => setCopied(false), 2000)
  }

  function reset() {
    setForm({ name: '', email: '', mobileNumber: '', joinedOn: isoDate() })
    setRegistration(null)
    setOtp('')
    setResult(null)
    setError('')
    setStep(0)
  }

  return (
    <>
      <PageHeader
        back={
          <Link to="/admin/students" className="mb-4 inline-flex items-center gap-1.5 text-sm text-stone-500 hover:text-stone-900">
            <ArrowLeft className="size-4" /> Students
          </Link>
        }
        title="Register a student"
        description="The account is created only after the student confirms the code sent to their phone."
      />
      <Stepper current={step} />

      <Card className="max-w-xl">
        {step === 0 && (
          <form onSubmit={start} className="space-y-4">
            <Input label="Full name" value={form.name} onChange={set('name')} required autoFocus />
            <Input label="Email" type="email" value={form.email} onChange={set('email')} required hint="The student can log in with this or their mobile number." />
            <Input
              label="Mobile number"
              type="tel"
              value={form.mobileNumber}
              onChange={set('mobileNumber')}
              required
              placeholder="98765 43210"
              hint="Indian number. The OTP and the temporary password are sent here."
            />
            <Input
              label="Joined on"
              type="date"
              value={form.joinedOn}
              min={isoDaysAgo(365)}
              max={isoDate()}
              onChange={set('joinedOn')}
              required
              hint="The monthly fee falls due on this date every month. Change it if the student joined earlier."
            />
            {error && <p className="text-sm text-red-600">{error}</p>}
            <Button type="submit" loading={loading}>
              Send OTP
            </Button>
          </form>
        )}

        {step === 1 && (
          <form onSubmit={verify} className="space-y-4">
            <p className="text-sm text-stone-600">
              A 6-digit code was sent to <span className="font-medium text-stone-900">{registration.mobileNumber}</span>. Ask{' '}
              {form.name.split(' ')[0]} to read it out.
            </p>
            <Input
              label="OTP"
              inputMode="numeric"
              maxLength={6}
              value={otp}
              onChange={(e) => setOtp(e.target.value.replace(/\D/g, ''))}
              placeholder="6 digits"
              required
              autoFocus
            />
            {error && <p className="text-sm text-red-600">{error}</p>}
            <div className="flex flex-wrap items-center gap-3">
              <Button type="submit" loading={loading} disabled={otp.length !== 6}>
                Verify and create account
              </Button>
              {resendIn > 0 ? (
                <span className="tabular text-sm text-stone-500">Resend in {resendIn}s</span>
              ) : (
                <Button variant="ghost" onClick={resend}>
                  Resend code
                </Button>
              )}
            </div>
            <button type="button" onClick={reset} className="text-xs text-stone-500 hover:text-stone-900 hover:underline">
              Start over
            </button>
          </form>
        )}

        {step === 2 && result && (
          <div>
            <p className="font-medium">Account created for {result.name}</p>
            <div className="mt-4">
              <DetailList
                items={[
                  ['Email', result.email],
                  ['Mobile', result.mobileNumber],
                ]}
              />
            </div>
            <div className="mt-5 rounded-md border border-stone-200 bg-stone-50 p-4">
              <p className="text-xs text-stone-500">Temporary password</p>
              <div className="mt-1 flex items-center justify-between gap-3">
                <code className="text-lg font-semibold tracking-wide">{result.temporaryPassword}</code>
                <Button variant="secondary" size="sm" onClick={copyPassword}>
                  {copied ? <Check className="size-3.5" /> : <Copy className="size-3.5" />}
                  {copied ? 'Copied' : 'Copy'}
                </Button>
              </div>
              <p className="mt-2 text-xs text-stone-500">
                {result.smsSent
                  ? 'Also sent to the student by SMS. '
                  : "The SMS didn't go through, so give this to the student yourself. "}
                It is shown only once. The student must change it at first login.
              </p>
            </div>
            <div className="mt-5 flex gap-2">
              <Link to={`/admin/students/${result.userId}`} className={buttonStyles()}>
                Open student
              </Link>
              <Button variant="secondary" onClick={reset}>
                Register another
              </Button>
            </div>
          </div>
        )}
      </Card>
    </>
  )
}
