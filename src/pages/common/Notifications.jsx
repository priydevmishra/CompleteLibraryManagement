import { useState } from 'react'
import { useOutletContext } from 'react-router-dom'
import { Bell, Trash2 } from 'lucide-react'
import { notificationsApi } from '../../api'
import { useAsync } from '../../hooks/useAsync'
import { useToast } from '../../context/ToastContext'
import Button from '../../components/ui/Button'
import { PageHeader } from '../../components/ui/Card'
import { EmptyState, ErrorState, Loader } from '../../components/ui/States'
import { formatDateTime, timeAgo } from '../../utils/format'

// Jackson writes the boolean field `isRead` as "read"
const isRead = (n) => n.read ?? n.isRead ?? false

const typeLabels = {
  BOOK_RETURN_REMINDER: 'Due date',
  PAYMENT_REMINDER: 'Payment',
  LIBRARY_MESSAGE: 'From the library',
}

export default function Notifications() {
  const toast = useToast()
  const { setUnread } = useOutletContext()
  const list = useAsync(() => notificationsApi.list(), [])
  const [busy, setBusy] = useState(false)

  const items = list.data ?? []
  const unread = items.filter((n) => !isRead(n)).length

  function sync(next) {
    list.setData(next)
    setUnread(next.filter((n) => !isRead(n)).length)
  }

  // the old notification endpoints answer 200 with {success:false} on failure
  async function run(action, after) {
    try {
      const res = await action()
      if (res && res.success === false) throw new Error(res.message || 'Could not update notifications.')
      after()
    } catch (err) {
      toast.error(err.message)
    }
  }

  const markRead = (n) => {
    if (isRead(n)) return
    run(
      () => notificationsApi.markRead(n.id),
      () => sync(items.map((x) => (x.id === n.id ? { ...x, read: true, isRead: true } : x))),
    )
  }

  const remove = (n) => run(() => notificationsApi.remove(n.id), () => sync(items.filter((x) => x.id !== n.id)))

  async function markAll() {
    setBusy(true)
    await run(
      () => notificationsApi.markAllRead(),
      () => sync(items.map((x) => ({ ...x, read: true, isRead: true }))),
    )
    setBusy(false)
  }

  async function clearRead() {
    setBusy(true)
    await run(
      () => notificationsApi.clearRead(),
      () => sync(items.filter((x) => !isRead(x))),
    )
    setBusy(false)
  }

  return (
    <>
      <PageHeader
        title="Notifications"
        description={unread > 0 ? `${unread} unread` : 'You are all caught up.'}
        actions={
          items.length > 0 && (
            <>
              <Button variant="secondary" size="sm" onClick={markAll} disabled={busy || unread === 0}>
                Mark all as read
              </Button>
              <Button variant="ghost" size="sm" onClick={clearRead} disabled={busy || unread === items.length}>
                Clear read
              </Button>
            </>
          )
        }
      />

      <div className="rounded-lg border border-stone-200 bg-white">
        {list.loading ? (
          <Loader />
        ) : list.error ? (
          <ErrorState error={list.error} onRetry={list.reload} />
        ) : items.length === 0 ? (
          <EmptyState icon={Bell} title="No notifications">
            Due-date reminders and messages from the library will show up here.
          </EmptyState>
        ) : (
          <ul className="divide-y divide-stone-100">
            {items.map((n) => (
              <li
                key={n.id}
                onClick={() => markRead(n)}
                className={`group flex gap-4 px-5 py-4 ${isRead(n) ? '' : 'cursor-pointer bg-stone-50/70'}`}
              >
                <span className={`mt-1.5 size-2 shrink-0 rounded-full ${isRead(n) ? 'bg-transparent' : 'bg-stone-900'}`} />
                <div className="min-w-0 flex-1">
                  <div className="flex flex-wrap items-baseline gap-x-2">
                    <p className={`text-sm ${isRead(n) ? 'text-stone-700' : 'font-semibold'}`}>{n.title}</p>
                    {typeLabels[n.type] && <span className="text-xs text-stone-400">{typeLabels[n.type]}</span>}
                  </div>
                  <p className="mt-0.5 text-sm text-stone-600">{n.message}</p>
                  <p className="mt-1 text-xs text-stone-400" title={formatDateTime(n.createdAt)}>
                    {timeAgo(n.createdAt)}
                  </p>
                </div>
                <button
                  onClick={(e) => {
                    e.stopPropagation()
                    remove(n)
                  }}
                  className="self-start rounded p-1.5 text-stone-400 opacity-0 group-hover:opacity-100 hover:bg-stone-100 hover:text-stone-700 focus:opacity-100"
                  aria-label="Delete notification"
                >
                  <Trash2 className="size-4" />
                </button>
              </li>
            ))}
          </ul>
        )}
      </div>
    </>
  )
}
