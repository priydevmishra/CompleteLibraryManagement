// Small fetch wrapper used by every API module.
// - adds the Bearer token
// - turns the backend's error body {status, message, ...} into an ApiError
// - tells the auth context about expired sessions and the forced password change

// empty in development (Vite proxies /api); a trailing slash in the setting is ignored
const BASE_URL = (import.meta.env.VITE_API_URL ?? '').replace(/\/+$/, '')
const TOKEN_KEY = 'lms.token'

export const tokenStore = {
  get: () => localStorage.getItem(TOKEN_KEY),
  set: (token) => localStorage.setItem(TOKEN_KEY, token),
  clear: () => localStorage.removeItem(TOKEN_KEY),
}

export class ApiError extends Error {
  constructor(status, message, body) {
    super(message)
    this.status = status
    this.body = body
    this.code = body?.code
  }
}

// set by AuthProvider (avoids a circular import between the context and this file)
const handlers = {
  onUnauthorized: () => {},
  onPasswordChangeRequired: () => {},
}

export function setAuthHandlers(next) {
  Object.assign(handlers, next)
}

function fallbackMessage(status) {
  if (status === 403) return "You don't have permission to do that."
  if (status === 404) return 'Not found.'
  if (status === 429) return 'Too many attempts. Please wait a little and try again.'
  if (status >= 500) return 'Something went wrong on the server. Please try again.'
  return 'Request failed.'
}

function buildUrl(path, params) {
  if (!params) return BASE_URL + path
  const query = new URLSearchParams()
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== '') query.append(key, value)
  }
  const qs = query.toString()
  return BASE_URL + path + (qs ? `?${qs}` : '')
}

export async function request(path, { method = 'GET', body, params, form } = {}) {
  const headers = {}
  const token = tokenStore.get()
  if (token) headers.Authorization = `Bearer ${token}`

  let payload
  if (form) {
    payload = form // browser sets the multipart boundary itself
  } else if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
    payload = JSON.stringify(body)
  }

  let res
  try {
    res = await fetch(buildUrl(path, params), { method, headers, body: payload })
  } catch {
    throw new ApiError(0, 'Cannot reach the server. Check that the backend is running.')
  }

  const text = await res.text()
  let data = null
  if (text) {
    try {
      data = JSON.parse(text)
    } catch {
      data = text
    }
  }

  if (!res.ok) {
    if (res.status === 401 && token) handlers.onUnauthorized()
    if (res.status === 403 && data?.code === 'PASSWORD_CHANGE_REQUIRED') handlers.onPasswordChangeRequired()
    const message = (data && typeof data === 'object' && data.message) || fallbackMessage(res.status)
    throw new ApiError(res.status, message, data)
  }
  return data
}

// Spring's @RequestPart("book") BookDTO needs the JSON part sent as application/json
export function jsonPart(value) {
  return new Blob([JSON.stringify(value)], { type: 'application/json' })
}
