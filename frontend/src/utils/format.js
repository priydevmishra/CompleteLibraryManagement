const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec']

// Backend sends LocalDate as "2026-12-03" and LocalDateTime as "2026-12-03T10:15:30".
// Parse the date part ourselves so the browser's time zone can't shift the day.
function toDate(value) {
  if (!value) return null
  if (value instanceof Date) return value
  if (Array.isArray(value)) {
    const [y, m, d, h = 0, min = 0] = value
    return new Date(y, m - 1, d, h, min)
  }
  const [datePart, timePart] = String(value).split('T')
  const [y, m, d] = datePart.split('-').map(Number)
  if (!timePart) return new Date(y, m - 1, d)
  const [h, min] = timePart.split(':').map(Number)
  return new Date(y, m - 1, d, h, min)
}

export function formatDate(value) {
  const date = toDate(value)
  if (!date) return '—'
  return `${date.getDate()} ${MONTHS[date.getMonth()]} ${date.getFullYear()}`
}

export function formatDateTime(value) {
  const date = toDate(value)
  if (!date) return '—'
  const time = date.toLocaleTimeString('en-IN', { hour: 'numeric', minute: '2-digit' })
  return `${formatDate(value)}, ${time}`
}

export function timeAgo(value) {
  const date = toDate(value)
  if (!date) return ''
  const seconds = Math.round((Date.now() - date.getTime()) / 1000)
  if (seconds < 60) return 'just now'
  const minutes = Math.round(seconds / 60)
  if (minutes < 60) return `${minutes} min ago`
  const hours = Math.round(minutes / 60)
  if (hours < 24) return `${hours} h ago`
  const days = Math.round(hours / 24)
  if (days < 7) return `${days} d ago`
  return formatDate(value)
}

export function rupees(amount) {
  return '₹' + Number(amount ?? 0).toLocaleString('en-IN')
}

// one fee period: "17 Jul – 16 Aug 2026", or "17 Dec 2026 – 16 Jan 2027" across a new year
export function periodLabel(start, end) {
  const from = toDate(start)
  const to = toDate(end)
  if (!from || !to) return '—'
  const head = `${from.getDate()} ${MONTHS[from.getMonth()]}`
  return from.getFullYear() === to.getFullYear()
    ? `${head} – ${formatDate(to)}`
    : `${formatDate(from)} – ${formatDate(to)}`
}

// fee waiting since `days` days (0 = it fell due today)
export function overdueLabel(days) {
  if (!days) return 'Due today'
  return `${days} ${days === 1 ? 'day' : 'days'} overdue`
}

// yyyy-mm-dd in the browser's local time, for <input type="date">
export function isoDate(date = new Date()) {
  const pad = (n) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}

export function isoDaysAgo(days) {
  const d = new Date()
  d.setDate(d.getDate() - days)
  return isoDate(d)
}

export function daysUntil(value) {
  const date = toDate(value)
  if (!date) return null
  const today = new Date()
  today.setHours(0, 0, 0, 0)
  return Math.round((date - today) / 86_400_000)
}

export function dueLabel(dueDate) {
  const days = daysUntil(dueDate)
  if (days === null) return ''
  if (days > 1) return `Due in ${days} days`
  if (days === 1) return 'Due tomorrow'
  if (days === 0) return 'Due today'
  return `${-days} ${days === -1 ? 'day' : 'days'} overdue`
}

export function initials(name = '') {
  const parts = name.trim().split(/\s+/).filter(Boolean)
  if (parts.length === 0) return '?'
  return (parts[0][0] + (parts.length > 1 ? parts[parts.length - 1][0] : '')).toUpperCase()
}

export function firstName(name = '') {
  return name.trim().split(/\s+/)[0] || ''
}

export function greeting() {
  const hour = new Date().getHours()
  if (hour < 12) return 'Good morning'
  if (hour < 17) return 'Good afternoon'
  return 'Good evening'
}

// fine so far on a book that is overdue and still out (the backend fixes the real fine at return)
export function runningFine(record, finePerDay) {
  if (record.isReturn) return 0
  const late = -daysUntil(record.dueDate)
  return late > 0 ? late * finePerDay : 0
}

// status of one issue record, shared by the student and librarian tables
export function loanStatus(record) {
  if (record.isReturn) return 'returned'
  return daysUntil(record.dueDate) < 0 ? 'overdue' : 'active'
}
