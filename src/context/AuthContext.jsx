import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { authApi, meApi } from '../api'
import { setAuthHandlers, tokenStore } from '../api/client'

const SESSION_KEY = 'lms.session'
const AuthContext = createContext(null)

function readSession() {
  if (!tokenStore.get()) return null
  try {
    return JSON.parse(localStorage.getItem(SESSION_KEY))
  } catch {
    return null
  }
}

function writeSession(session) {
  if (session) localStorage.setItem(SESSION_KEY, JSON.stringify(session))
  else localStorage.removeItem(SESSION_KEY)
}

export function AuthProvider({ children }) {
  const navigate = useNavigate()
  const [session, setSession] = useState(readSession)
  const [profile, setProfile] = useState(null)

  const updateSession = useCallback((next) => {
    setSession(next)
    writeSession(next)
  }, [])

  const clear = useCallback(() => {
    tokenStore.clear()
    updateSession(null)
    setProfile(null)
  }, [updateSession])

  const refreshProfile = useCallback(async () => {
    try {
      setProfile(await meApi.profile())
    } catch {
      // the client already handles 401; anything else just leaves the old profile
    }
  }, [])

  useEffect(() => {
    if (session) refreshProfile()
    // only when the logged-in account changes
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [session?.email])

  useEffect(() => {
    setAuthHandlers({
      onUnauthorized: () => {
        clear()
        navigate('/login', { replace: true, state: { expired: true } })
      },
      onPasswordChangeRequired: () => {
        setSession((s) => {
          const next = s ? { ...s, mustChangePassword: true } : s
          writeSession(next)
          return next
        })
        navigate('/change-password', { replace: true })
      },
    })
  }, [clear, navigate])

  const login = useCallback(
    async (loginId, password) => {
      const res = await authApi.login(loginId, password)
      tokenStore.set(res.jwtToken)
      const next = {
        email: res.email,
        roles: res.roles ?? [],
        mustChangePassword: Boolean(res.mustChangePassword),
      }
      updateSession(next)
      return next
    },
    [updateSession],
  )

  const logout = useCallback(async () => {
    try {
      await authApi.logout()
    } catch {
      // token may already be expired, we log out locally anyway
    }
    clear()
    navigate('/login', { replace: true })
  }, [clear, navigate])

  const passwordChanged = useCallback(() => {
    if (session) updateSession({ ...session, mustChangePassword: false })
  }, [session, updateSession])

  const value = useMemo(
    () => ({
      session,
      profile,
      isAdmin: Boolean(session?.roles?.includes('ROLE_ADMIN')),
      login,
      logout,
      passwordChanged,
      refreshProfile,
      setProfile,
    }),
    [session, profile, login, logout, passwordChanged, refreshProfile],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used inside <AuthProvider>')
  return ctx
}
