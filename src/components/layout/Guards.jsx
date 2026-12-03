import { Navigate, useLocation } from 'react-router-dom'
import { useAuth } from '../../context/AuthContext'

export function homeFor(session) {
  if (!session) return '/login'
  if (session.mustChangePassword) return '/change-password'
  return session.roles?.includes('ROLE_ADMIN') ? '/admin' : '/'
}

// role: 'admin' | 'student' | undefined (any logged-in user)
export function RequireAuth({ role, allowPendingPassword = false, children }) {
  const { session, isAdmin } = useAuth()
  const location = useLocation()

  if (!session) return <Navigate to="/login" replace state={{ from: location.pathname }} />
  if (session.mustChangePassword && !allowPendingPassword) return <Navigate to="/change-password" replace />
  if (role === 'admin' && !isAdmin) return <Navigate to="/" replace />
  if (role === 'student' && isAdmin) return <Navigate to="/admin" replace />
  return children
}

export function GuestOnly({ children }) {
  const { session } = useAuth()
  if (session) return <Navigate to={homeFor(session)} replace />
  return children
}
