import { createContext, useContext, useCallback, useEffect, useRef, useState, type ReactNode } from 'react'
import { useLogin, useLogout } from '../hooks/useAuth'
import { authApi } from '../services/api'
import { hasPermission as hasPerm, normalizePermissions } from '../shared/utils/permissions'
import { clearTokens, parseToken, persistTokens, readBootState, type User } from './AuthContextSession'

interface AuthContextType {
  user: User | null
  loading: boolean
  login: (username: string, password: string, options?: { reload?: boolean }) => Promise<string | null>
  logout: () => Promise<void>
  hasPermission: (required: string | string[]) => boolean
  refreshPermissions: () => Promise<void>
  updateProfileContext: (profile: Partial<User>) => void
  /** Drop stored tokens and in-memory user so guards settle on login. */
  clearSession: () => void
  /** Re-mint the session after first-login rotation so the new claims take effect. */
  refreshSession: () => Promise<boolean>
}

const AuthContext = createContext<AuthContextType | null>(null)

export function AuthProvider({ children }: { children: ReactNode }) {
  const loginMut = useLogin()
  const logoutMut = useLogout()

  const [boot] = useState(() => readBootState())
  const [user, setUser] = useState<User | null>(boot.user)
  const [loading, setLoading] = useState(boot.loading)
  /** One-shot latch so StrictMode's double effect cannot refresh twice. */
  const bootRefreshStarted = useRef(false)
  /** Set when refresh hits a rate limit: tokens stay, sign-out is skipped. */
  const rateLimitedRef = useRef(false)
  /** Single source of truth for the sign-out redirect: logout + session-expiry share it. */
  const signOutRedirectRef = useRef(false)
  /** Guards concurrent logout() calls so only one sign-out runs at a time. */
  const logoutInFlightRef = useRef<Promise<void> | null>(null)

  /** Navigate to /login at most once per provider lifetime (no double-navigation race). */
  const redirectToLoginOnce = useCallback(() => {
    if (signOutRedirectRef.current) return
    signOutRedirectRef.current = true
    window.location.href = '/login'
  }, [])

  const refreshPermissions = useCallback(async () => {
    try {
      const res = await authApi.getMyPermissions()
      if (res.data) {
        const body = res.data as { permissions?: string[]; roles?: string[]; userId?: string | number } | string[]
        const rawPermissions = Array.isArray(body)
          ? body
          : (Array.isArray(body.permissions) ? body.permissions : [])
        const p = normalizePermissions(rawPermissions)
        const roles = !Array.isArray(body) && Array.isArray(body.roles) ? body.roles : undefined
        const userId = !Array.isArray(body) && body.userId != null ? Number(body.userId) : undefined
        setUser((prev) => prev ? {
          ...prev,
          permissions: p,
          ...(roles ? { roles } : {}),
          ...(userId !== undefined && Number.isFinite(userId) ? { userId } : {}),
        } : prev)
      }
    } catch {
      // keep JWT-derived permissions and roles
    }
  }, [])

  /** Idempotent local sign-out; empty storage stays safe. */
  const clearSession = useCallback(() => {
    clearTokens()
    setUser(null)
  }, [])

  useEffect(() => {
    const handler = () => {
      clearSession()
      redirectToLoginOnce()
    }
    window.addEventListener('auth:unauthorized', handler)
    return () => window.removeEventListener('auth:unauthorized', handler)
  }, [clearSession, redirectToLoginOnce])

  useEffect(() => {
    if (user) void refreshPermissions()
  }, [])

  const login = useCallback(async (
    username: string,
    password: string,
    options?: { reload?: boolean },
  ): Promise<string | null> => {
    try {
      const data = await loginMut.mutateAsync({ username, password })
      persistTokens(data)
      const parsed = parseToken(localStorage.getItem('accessToken') || '')
      if (parsed) {
        setUser(parsed)
        if (options?.reload !== false) window.location.reload()
      }
      return null
    } catch (err) {
      return err instanceof Error ? err.message : 'Login failed'
    }
  }, [loginMut])

  /**
   * Rotate the stored refresh token and hydrate the user from the new access token.
   * Returns the parsed user, or null when no refresh is possible/failed.
   */
  const performRefresh = useCallback(async (): Promise<User | null> => {
    const refreshToken = localStorage.getItem('refreshToken')
    if (!refreshToken) return null
    try {
      const res = await authApi.refreshToken({ refreshToken })
      if (res.errorMeta?.status === 429) {
        // Rate limit is not an auth failure: keep stored tokens, skip sign-out.
        rateLimitedRef.current = true
        return null
      }
      if (res.error || !res.data) return null
      persistTokens(res.data)
      const parsed = parseToken(localStorage.getItem('accessToken') || '')
      if (!parsed) return null
      setUser(parsed)
      return parsed
    } catch {
      return null
    }
  }, [])

  const refreshSession = useCallback(async (): Promise<boolean> => {
    const parsed = await performRefresh()
    return parsed !== null && parsed.mustChangePassword !== true
  }, [performRefresh])

  useEffect(() => {
    if (!boot.loading || bootRefreshStarted.current) return
    bootRefreshStarted.current = true
    void (async () => {
      const refreshed = await performRefresh()
      if (refreshed) {
        void refreshPermissions()
      } else if (!rateLimitedRef.current) {
        // Fail closed: the untrusted access token and its refresh token are discarded,
        // leaving `user` null so the route guards send the browser to /login.
        clearTokens()
        setUser(null)
      }
      rateLimitedRef.current = false
      setLoading(false)
    })()
  }, [boot.loading, performRefresh, refreshPermissions])

  const logout = useCallback(async () => {
    // Join the in-flight sign-out so concurrent calls share one redirect + one request.
    if (logoutInFlightRef.current) {
      await logoutInFlightRef.current
      return
    }
    const accessToken = localStorage.getItem('accessToken') || ''
    const refreshToken = localStorage.getItem('refreshToken') || ''
    // Mark in-flight synchronously so a second call in the same tick joins instead of racing.
    let release!: () => void
    const gate = new Promise<void>((resolve) => { release = resolve })
    logoutInFlightRef.current = gate
    try {
      // Clear local state first so redirect never waits on the network.
      clearSession()
      redirectToLoginOnce()
      try {
        await logoutMut.mutateAsync({ accessToken, refreshToken })
      } catch {
        // Best-effort server logout: local tokens are already cleared.
      }
    } finally {
      logoutInFlightRef.current = null
      release()
    }
  }, [logoutMut, clearSession, redirectToLoginOnce])

  const hasPermission = useCallback((required: string | string[]) => hasPerm(user?.permissions, required), [user])
  const updateProfileContext = useCallback((profile: Partial<User>) => {
    setUser((prev) => prev ? { ...prev, ...profile } : prev)
  }, [])

  return (
    <AuthContext.Provider value={{ user, loading, login, logout, hasPermission, refreshPermissions, updateProfileContext, refreshSession, clearSession }}>
      {children}
    </AuthContext.Provider>
  )
}

export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used within AuthProvider')
  return ctx
}
