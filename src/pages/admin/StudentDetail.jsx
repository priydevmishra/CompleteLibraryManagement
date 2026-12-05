import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { ArrowLeft, BookUp, MessageSquare } from 'lucide-react'
import { issuesApi, notificationsApi, usersApi } from '../../api'
import { useAsync } from '../../hooks/useAsync'
import { useToast } from '../../context/ToastContext'
import { FineItemsTable, MembershipPayments, MembershipStatus } from '../../components/DuesTables'
import IssueBookDialog from '../../components/IssueBookDialog'
import Avatar from '../../components/ui/Avatar'
import Badge, { LoanBadge } from '../../components/ui/Badge'
import Button from '../../components/ui/Button'
import Card from '../../components/ui/Card'
import { Input, Textarea } from '../../components/ui/Field'
import Modal, { ConfirmDialog } from '../../components/ui/Modal'
import Pagination from '../../components/ui/Pagination'
import { ErrorState, Loader } from '../../components/ui/States'
import { Table, Td, Th } from '../../components/ui/Table'
import { formatDate, isoDate, isoDaysAgo, loanStatus, rupees } from '../../utils/format'

function MessageModal({ user, onClose }) {
  const toast = useToast()
  const [title, setTitle] = useState('')
  const [message, setMessage] = useState('')
  const [sending, setSending] = useState(false)

  async function send(e) {
    e.preventDefault()
    setSending(true)
    try {
      const res = await notificationsApi.send({ email: user.email, title: title.trim(), message: message.trim(), type: 'LIBRARY_MESSAGE' })
      if (res && res.success === false) throw new Error(res.message)
      toast.success(`Message sent to ${user.name}.`)
      onClose()
    } catch (err) {
      toast.error(err.message)
      setSending(false)
    }
  }

  return (
    <Modal
      open
      title={`Message ${user.name}`}
      description="Shows up in the student's notifications."
      onClose={onClose}
      footer={
        <>
          <Button variant="secondary" onClick={onClose} disabled={sending}>
            Cancel
          </Button>
          <Button type="submit" form="message-form" loading={sending}>
            Send
          </Button>
        </>
      }
    >
      <form id="message-form" onSubmit={send} className="space-y-4">
        <Input label="Subject" value={title} onChange={(e) => setTitle(e.target.value)} required maxLength={100} autoFocus />
        <Textarea label="Message" value={message} onChange={(e) => setMessage(e.target.value)} required maxLength={500} />
      </form>
    </Modal>
  )
}

function FinesCard({ userId }) {
  const toast = useToast()
  const fines = useAsync(() => usersApi.fines(userId), [userId])
  const [confirming, setConfirming] = useState(false)
  const [busy, setBusy] = useState(false)

  async function collect() {
    setBusy(true)
    try {
      const res = await usersApi.collectFines(userId)
      toast.success(res.message)
      setConfirming(false)
      fines.reload()
    } catch (err) {
      toast.error(err.message)
    } finally {
      setBusy(false)
    }
  }

  const f = fines.data
  return (
    <Card
      title="Fines"
      bodyClassName=""
      action={
        f?.unpaidFine > 0 && (
          <Button size="sm" onClick={() => setConfirming(true)}>
            Collect {rupees(f.unpaidFine)}
          </Button>
        )
      }
    >
      {fines.loading ? (
        <Loader className="py-8" />
      ) : fines.error ? (
        <ErrorState error={fines.error} onRetry={fines.reload} />
      ) : (
        <>
          <div className="flex flex-wrap gap-x-8 gap-y-2 border-b border-stone-200 px-5 py-3 text-sm">
            <span>
              Total <span className="tabular font-semibold">{rupees(f.fine)}</span>
            </span>
            <span className="text-stone-500">
              Collectable <span className="tabular text-stone-800">{rupees(f.unpaidFine)}</span>
            </span>
            <span className="text-stone-500">
              Still growing <span className="tabular text-stone-800">{rupees(f.runningFine)}</span>
            </span>
            {!f.canBorrow && <Badge tone="amber">Borrowing paused</Badge>}
          </div>
          <FineItemsTable items={f.items} />
        </>
      )}
      <ConfirmDialog
        open={confirming}
        title="Collect fines in cash?"
        message={`Record ${rupees(f?.unpaidFine)} from returned books as paid. Fines on books still out are collected after they come back.`}
        confirmLabel="Cash received"
        loading={busy}
        onConfirm={collect}
        onClose={() => setConfirming(false)}
      />
    </Card>
  )
}

// the day the fee cycle starts can be corrected until the first fee is collected
function JoinedOnEditor({ userId, joinedOn, onSaved }) {
  const toast = useToast()
  const [editing, setEditing] = useState(false)
  const [value, setValue] = useState(joinedOn)
  const [saving, setSaving] = useState(false)

  async function save(e) {
    e.preventDefault()
    setSaving(true)
    try {
      await usersApi.changeJoinedOn(userId, value)
      toast.success(`Joining date set to ${formatDate(value)}.`)
      setEditing(false)
      onSaved()
    } catch (err) {
      toast.error(err.message)
    } finally {
      setSaving(false)
    }
  }

  if (!editing) {
    return (
      <button type="button" onClick={() => setEditing(true)} className="mt-3 text-xs text-stone-500 underline-offset-2 hover:text-stone-900 hover:underline">
        Wrong joining date? Change it
      </button>
    )
  }
  return (
    <form onSubmit={save} className="mt-3 flex flex-wrap items-end gap-2">
      <Input
        label="Joined on"
        type="date"
        value={value}
        min={isoDaysAgo(365)}
        max={isoDate()}
        onChange={(e) => setValue(e.target.value)}
        required
      />
      <Button type="submit" size="sm" loading={saving}>Save</Button>
      <Button type="button" size="sm" variant="ghost" onClick={() => { setEditing(false); setValue(joinedOn) }}>
        Cancel
      </Button>
    </form>
  )
}

function MembershipCard({ userId }) {
  const toast = useToast()
  const membership = useAsync(() => usersApi.membership(userId), [userId])
  const [months, setMonths] = useState('')
  const [confirming, setConfirming] = useState(false)
  const [busy, setBusy] = useState(false)

  const m = membership.data
  if (membership.loading) return <Card title="Membership"><Loader className="py-6" /></Card>
  if (membership.error) return <Card title="Membership"><ErrorState error={membership.error} onRetry={membership.reload} /></Card>
  if (!m.paysMembership) return null

  const count = Number(months) || m.duePeriods.length
  const amount = count * m.monthlyFee

  async function collect() {
    setBusy(true)
    try {
      const res = await usersApi.collectMembership(userId, months ? Number(months) : undefined)
      toast.success(res.message)
      setMonths('')
      membership.reload()
    } catch (err) {
      toast.error(err.message)
    } finally {
      setBusy(false)
      setConfirming(false)
    }
  }

  return (
    <Card title="Membership" bodyClassName="">
      <div className="grid gap-5 px-5 py-4 sm:grid-cols-2">
        <div>
          <MembershipStatus membership={m} />
          {m.canChangeJoinedOn && (
            <JoinedOnEditor key={m.joinedOn} userId={userId} joinedOn={m.joinedOn} onSaved={membership.reload} />
          )}
        </div>
        <form
          onSubmit={(e) => {
            e.preventDefault()
            setConfirming(true)
          }}
          className="space-y-3 sm:border-l sm:border-stone-100 sm:pl-5"
        >
          <Input
            label="Months to collect"
            type="number"
            min={1}
            max={m.duePeriods.length + 12}
            value={months}
            onChange={(e) => setMonths(e.target.value)}
            placeholder={m.duePeriods.length ? `${m.duePeriods.length} (everything due)` : '1'}
            hint="Oldest unpaid month first, then months in advance."
          />
          <Button type="submit" size="sm" disabled={count === 0}>
            {count > 0 ? `Collect ${rupees(amount)}` : 'Nothing due'}
          </Button>
        </form>
      </div>
      <MembershipPayments payments={m.payments} />
      <ConfirmDialog
        open={confirming}
        title="Collect membership in cash?"
        message={`Record ${rupees(amount)} for ${count} ${count === 1 ? 'month' : 'months'}, oldest unpaid month first.`}
        confirmLabel="Cash received"
        loading={busy}
        onConfirm={collect}
        onClose={() => setConfirming(false)}
      />
    </Card>
  )
}

function LoansCard({ userId, onReturned }) {
  const toast = useToast()
  const [page, setPage] = useState(0)
  const [returning, setReturning] = useState(null)
  const [busy, setBusy] = useState(false)
  const loans = useAsync(() => issuesApi.search({ userId, status: 'all', page, size: 8 }), [userId, page])

  async function confirmReturn() {
    setBusy(true)
    try {
      const res = await issuesApi.returnBook(returning.issueRecordId)
      toast.success(res.fine > 0 ? `Returned ${res.lateDays} days late. Fine: ${rupees(res.fine)}.` : 'Returned on time.')
      setReturning(null)
      onReturned?.()
    } catch (err) {
      toast.error(err.message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <Card title="Borrowing history" bodyClassName="">
      {loans.loading && !loans.data ? (
        <Loader className="py-8" />
      ) : loans.error ? (
        <ErrorState error={loans.error} onRetry={loans.reload} />
      ) : loans.data.content.length === 0 ? (
        <p className="px-5 py-6 text-sm text-stone-500">No book has been issued to them yet.</p>
      ) : (
        <Table>
          <thead>
            <tr>
              <Th>Book</Th>
              <Th>Issued</Th>
              <Th>Due</Th>
              <Th>Status</Th>
              <Th className="text-right">Fine</Th>
              <Th />
            </tr>
          </thead>
          <tbody>
            {loans.data.content.map((r) => (
              <tr key={r.issueRecordId}>
                <Td className="font-medium">{r.title}</Td>
                <Td className="whitespace-nowrap text-stone-600">{formatDate(r.issueDate)}</Td>
                <Td className="whitespace-nowrap text-stone-600">{formatDate(r.dueDate)}</Td>
                <Td>
                  <LoanBadge status={loanStatus(r)} />
                </Td>
                <Td className="tabular text-right">
                  {r.fine > 0 ? `${rupees(r.fine)}${r.paidFine ? ' · paid' : ''}` : <span className="text-stone-400">—</span>}
                </Td>
                <Td className="text-right">
                  {!r.isReturn && (
                    <Button variant="secondary" size="sm" onClick={() => setReturning(r)}>
                      Book back
                    </Button>
                  )}
                </Td>
              </tr>
            ))}
          </tbody>
        </Table>
      )}
      <Pagination page={loans.data} onChange={setPage} />
      <ConfirmDialog
        open={Boolean(returning)}
        title="Book handed back?"
        message={`Confirm you have "${returning?.title}" back. It goes back on the shelf, and any late fine is calculated automatically.`}
        confirmLabel="Mark returned"
        loading={busy}
        onConfirm={confirmReturn}
        onClose={() => setReturning(null)}
      />
    </Card>
  )
}

export default function StudentDetail() {
  const { id } = useParams()
  const navigate = useNavigate()
  const toast = useToast()
  const user = useAsync(() => usersApi.get(id), [id])
  const [messaging, setMessaging] = useState(false)
  const [confirm, setConfirm] = useState(null) // 'block' | 'unblock' | 'delete'
  const [busy, setBusy] = useState(false)
  const [issuing, setIssuing] = useState(false)
  const [version, setVersion] = useState(0) // bump to reload fines and loans after an issue or return
  const refresh = () => setVersion((v) => v + 1)

  const back = (
    <Link to="/admin/students" className="mb-4 inline-flex items-center gap-1.5 text-sm text-stone-500 hover:text-stone-900">
      <ArrowLeft className="size-4" /> Students
    </Link>
  )

  if (user.loading && !user.data) return <Loader />
  if (user.error) return (<>{back}<ErrorState error={user.error} onRetry={user.reload} /></>)

  const u = user.data
  const isLibrarian = u.roles?.includes('ROLE_ADMIN')

  async function runConfirmed() {
    setBusy(true)
    try {
      if (confirm === 'delete') {
        await usersApi.remove(u.id)
        toast.success(`${u.name}'s account was deleted.`)
        navigate('/admin/students', { replace: true })
        return
      }
      await (confirm === 'block' ? usersApi.block(u.id) : usersApi.unblock(u.id))
      toast.success(confirm === 'block' ? `${u.name} is blocked.` : `${u.name} can log in again.`)
      user.setData({ ...u, locked: confirm === 'block' })
      setConfirm(null)
    } catch (err) {
      toast.error(err.message)
    } finally {
      setBusy(false)
    }
  }

  const confirmText = {
    block: ['Block this account?', `${u.name} won't be able to log in or borrow until you unblock them.`, 'Block'],
    unblock: ['Unblock this account?', `${u.name} will be able to log in again.`, 'Unblock'],
    delete: ['Delete this account?', `This permanently deletes ${u.name}'s account. Accounts with borrowing history usually can't be deleted; block them instead.`, 'Delete'],
  }

  return (
    <>
      {back}
      <div className="mb-6 flex flex-col gap-4 rounded-lg border border-stone-200 bg-white p-5 sm:flex-row sm:items-center sm:justify-between">
        <div className="flex items-center gap-4">
          <Avatar name={u.name} src={u.avatar} size="size-14" text="text-base" />
          <div>
            <div className="flex flex-wrap items-center gap-2">
              <h1 className="text-lg font-semibold">{u.name}</h1>
              {isLibrarian && <Badge tone="dark">Librarian</Badge>}
              {u.locked && <Badge tone="red">Blocked</Badge>}
            </div>
            <p className="text-sm text-stone-500">
              {u.email}
              {u.mobileNumber && <span className="tabular"> · {u.mobileNumber}</span>}
            </p>
          </div>
        </div>
        <div className="flex flex-wrap gap-2">
          <Button variant="secondary" size="sm" onClick={() => setMessaging(true)}>
            <MessageSquare className="size-3.5" /> Message
          </Button>
          {!isLibrarian && (
            <>
              <Button
                size="sm"
                onClick={() => setIssuing(true)}
                disabled={u.locked}
                title={u.locked ? 'Unblock the account to issue books' : undefined}
              >
                <BookUp className="size-3.5" /> Issue a book
              </Button>
              <Button variant="secondary" size="sm" onClick={() => setConfirm(u.locked ? 'unblock' : 'block')}>
                {u.locked ? 'Unblock' : 'Block'}
              </Button>
              <Button variant="danger" size="sm" onClick={() => setConfirm('delete')}>
                Delete
              </Button>
            </>
          )}
        </div>
      </div>

      <div className="grid gap-6">
        <FinesCard key={`fines-${version}`} userId={u.id} />
        <MembershipCard userId={u.id} />
        <LoansCard key={`loans-${version}`} userId={u.id} onReturned={refresh} />
      </div>

      {messaging && <MessageModal user={u} onClose={() => setMessaging(false)} />}
      {issuing && <IssueBookDialog student={u} onClose={() => setIssuing(false)} onIssued={refresh} />}
      {confirm && (
        <ConfirmDialog
          open
          title={confirmText[confirm][0]}
          message={confirmText[confirm][1]}
          confirmLabel={confirmText[confirm][2]}
          danger={confirm !== 'unblock'}
          loading={busy}
          onConfirm={runConfirmed}
          onClose={() => setConfirm(null)}
        />
      )}
    </>
  )
}
