import { request, jsonPart } from './client'

export const authApi = {
  // `login` is an email or a mobile number; the backend works out which
  login: (login, password) => request('/api/v1/auth/login', { method: 'POST', body: { login, password } }),
  logout: () => request('/api/v1/auth/logout', { method: 'POST' }),
  forgotPassword: (login) => request('/api/v1/auth/password/forgot', { method: 'POST', body: { login } }),
  resetPassword: (login, otp, newPassword) =>
    request('/api/v1/auth/password/reset', { method: 'POST', body: { login, otp, newPassword } }),
}

export const meApi = {
  profile: () => request('/api/v1/users/me'),
  updateProfile: (name, avatarFile) => {
    const form = new FormData()
    form.append('data', jsonPart({ name }))
    if (avatarFile) form.append('avatar', avatarFile)
    return request('/api/v1/users/me', { method: 'PUT', form })
  },
  changePassword: (oldPassword, newPassword) =>
    request('/api/v1/users/me/password', { method: 'PUT', body: { oldPassword, newPassword } }),
  dashboard: () => request('/api/v1/users/me/dashboard'),
  fines: () => request('/api/v1/users/me/fine'),
  membership: () => request('/api/v1/users/me/membership'),
}

export const booksApi = {
  search: (params) => request('/api/v1/books', { params }),
  get: (id) => request(`/api/v1/books/${id}`),
  similar: (id) => request(`/api/v1/books/${id}/similar`),
  count: () => request('/api/v1/books/count'),
  trending: (size = 6) => request('/api/v1/books/trending', { params: { size } }),
  recent: (size = 6) => request('/api/v1/books/recent', { params: { size } }),
  lowStock: (params) => request('/api/v1/books/low-stock', { params }),
  create: (book, cover) => request('/api/v1/books', { method: 'POST', form: bookForm(book, cover) }),
  update: (id, book, cover) => request(`/api/v1/books/${id}`, { method: 'PUT', form: bookForm(book, cover) }),
  remove: (id) => request(`/api/v1/books/${id}`, { method: 'DELETE' }),
  removeCover: (id) => request(`/api/v1/books/${id}/cover`, { method: 'DELETE' }),
  adjustStock: (id, change) => request(`/api/v1/books/${id}/stock`, { method: 'PATCH', body: { quantity: change } }),
}

function bookForm(book, cover) {
  const form = new FormData()
  form.append('book', jsonPart(book))
  if (cover) form.append('cover', cover)
  return form
}

export const categoriesApi = {
  list: () => request('/api/v1/categories'),
  count: () => request('/api/v1/categories/count'),
  create: (category, cover) => request('/api/v1/categories', { method: 'POST', form: categoryForm(category, cover) }),
  update: (id, category, cover) =>
    request(`/api/v1/categories/${id}`, { method: 'PUT', form: categoryForm(category, cover) }),
  remove: (id) => request(`/api/v1/categories/${id}`, { method: 'DELETE' }),
}

function categoryForm(category, cover) {
  const form = new FormData()
  form.append('category', jsonPart(category))
  if (cover) form.append('cover', cover)
  return form
}

export const issuesApi = {
  // librarian only: hand a book to a student at the counter
  issue: (userId, bookId) => request('/api/v1/issues', { method: 'POST', body: { userId, bookId } }),
  returnBook: (id) => request(`/api/v1/issues/${id}/return`, { method: 'POST' }),
  mine: (params) => request('/api/v1/issues/me', { params }),
  search: (params) => request('/api/v1/issues', { params }),
  collectFine: (id) => request(`/api/v1/issues/${id}/fine/collect`, { method: 'POST' }),
  remind: (id) => request(`/api/v1/issues/${id}/reminder`, { method: 'POST' }),
  remindDueTomorrow: () => request('/api/v1/issues/reminders', { method: 'POST' }),
}

export const usersApi = {
  search: (params) => request('/api/v1/users', { params }),
  get: (id) => request(`/api/v1/users/${id}`),
  fines: (id) => request(`/api/v1/users/${id}/fines`),
  collectFines: (id) => request(`/api/v1/users/${id}/fines/collect`, { method: 'POST' }),
  block: (id) => request(`/api/v1/users/${id}/block`, { method: 'PUT' }),
  unblock: (id) => request(`/api/v1/users/${id}/unblock`, { method: 'PUT' }),
  remove: (id) => request(`/api/v1/users/${id}`, { method: 'DELETE' }),
  membership: (id) => request(`/api/v1/users/${id}/membership`),
  changeJoinedOn: (id, joinedOn) =>
    request(`/api/v1/users/${id}/membership/joined-on`, { method: 'PUT', body: { joinedOn } }),
  pendingFees: () => request('/api/v1/users/membership/pending'),
  collectMembership: (id, months) =>
    request(`/api/v1/users/${id}/membership/collect`, { method: 'POST', body: months ? { months } : undefined }),
  sendPaymentReminders: () => request('/api/v1/users/payment-reminders', { method: 'POST' }),
}

export const registrationApi = {
  start: (student) => request('/api/v1/users/registrations', { method: 'POST', body: student }),
  resend: (id) => request(`/api/v1/users/registrations/${id}/resend-otp`, { method: 'POST' }),
  verify: (id, otp) => request(`/api/v1/users/registrations/${id}/verify`, { method: 'POST', body: { otp } }),
}

export const adminsApi = {
  create: (admin) => {
    const form = new FormData()
    form.append('data', jsonPart(admin))
    return request('/api/v1/admins', { method: 'POST', form })
  },
}

export const notificationsApi = {
  list: () => request('/api/v1/notifications'),
  unreadCount: () => request('/api/v1/notifications/unread-count'),
  markRead: (id) => request(`/api/v1/notifications/${id}/read`, { method: 'PATCH' }),
  markAllRead: () => request('/api/v1/notifications/read-all', { method: 'PATCH' }),
  remove: (id) => request(`/api/v1/notifications/${id}`, { method: 'DELETE' }),
  clearRead: () => request('/api/v1/notifications', { method: 'DELETE' }),
  send: (payload) => request('/api/v1/notifications', { method: 'POST', body: payload }),
}
