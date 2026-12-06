import { createContext, useContext, useCallback, useEffect, useRef, useState, type ReactNode } from 'react'
import { useLogin, useLogout } from '../hooks/useAuth'
import { authApi } from '../services/api'
import { hasPermission as hasPerm, normalizePermissions } from '../shared/utils/permissions'
import {
  parseAccessTokenSecurityState,
  type ParsedSecurityState,
  type SecurityState,
} from '../shared/utils/securityState'

interface User {
  username: string
  /** Numeric identity claim (`uid`) used only for the self-action UX guard. */
  userId?: number
  fullName?: string
  churchId?: string
  phoneNumber?: string
  email?: string
  firstName?: string
  lastName?: string
  middleName?: string
  permissions?: string[]
  roles?: string[]
  securityState?: SecurityState
  mustChangePassword?: boolean
  onboardingRequired?: boolean
  securityStateGated?: boolean
  securityStateIssue?: ParsedSecurityState['issue']
}

interface AuthContextType {
  user: User | null
  loading: boolean
  login: (username: string, password: string, options?: { reload?: boolean }) => Promise<string | null>
  logout: () => Promise<void>
  hasPermission: (required: string | string[]) => boolean
  refreshPermissions: () => Promise<void>
  updateProfileContext: (profile: Partial<User>) => void
  /** Re-mint the session after first-login rotation so the new claims take effect. */
  refreshSession: () => Promise<boolean>
}

const AuthContext = createContext<AuthContextType | null>(null)

function parseToken(token: string): User | null {
  try {
    const payload = JSON.parse(atob(token.split('.')[1]))
    if (typeof payload.exp === 'number' && payload.exp * 1000 < Date.now()) return null
    const security = parseAccessTokenSecurityState(token)
    const permissions = Array.isArray(payload.permissions)
      ? payload.permissions
      : Array.isArray(payload.authorities) ? payload.authorities : []
    // The access token carries role names as ROLE_* authorities, not as a `roles` claim.
    // Derive them so role-gated UI (for example the Admins governance state) works before
    // `/me/permissions` resolves.
    const explicitRoles = Array.isArray(payload.roles)
      ? payload.roles
      : payload.role ? [payload.role] : []
    const roles = explicitRoles.length > 0
      ? explicitRoles
      : permissions
        .filter((value: unknown): value is string => typeof value === 'string' && /^ROLE_/i.test(value))
        .map((value: string) => value.replace(/^ROLE_/i, ''))
    return {
      username: payload.sub || payload.username || '',
      userId: typeof payload.uid === 'number' ? payload.uid : undefined,
      fullName: payload.fullName || payload.name,
      churchId: payload.churchId,
      phoneNumber: payload.phoneNumber,
      permissions,
      roles,
      securityState: security.state ?? undefined,
      mustChangePassword: security.state?.mustChangePassword === true,
      onboardingRequired: security.state?.onboardingRequired === true,
      securityStateGated: security.gated,
      securityStateIssue: security.issue,
    }
  } catch {
    return null
  }
}

function readUser(): User | null {
  const token = localStorage.getItem('accessToken')
  return token ? parseToken(token) : null
}

interface BootState {
  user: User | null
  /**
   * Boot is only "loading" when a refresh token exists but the access token cannot be
   * trusted (missing, expired, or unparsable). The mount effect then performs exactly
   * one refresh before the route guards are allowed to decide the session is gone.
   */
  loading: boolean
}

function readBootState(): BootState {
  const user = readUser()
  if (user) return { user, loading: false }
  const refreshToken = localStorage.getItem('refreshToken')
  return { user: null, loading: Boolean(refreshToken) }
}


function persistTokens(raw: unknown) {
  const d = raw as Record<string, string> | undefined
  const accessToken = d?.accessToken ?? d?.token ?? ''
  const refreshToken = d?.refreshToken ?? ''
  if (accessToken) localStorage.setItem('accessToken', accessToken)
  if (refreshToken) localStorage.setItem('refreshToken', refreshToken)
}

function clearTokens() {
  localStorage.removeItem('accessToken')
  localStorage.removeItem('refreshToken')
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const loginMut = useLogin()
  const logoutMut = useLogout()

  const [boot] = useState<BootState>(() => readBootState())
  const [user, setUser] = useState<User | null>(boot.user)
  const [loading, setLoading] = useState(boot.loading)
  /** One-shot latch so StrictMode's double effect cannot refresh twice. */
  const bootRefreshStarted = useRef(false)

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

  useEffect(() => {
    const handler = () => {
      clearTokens()
      setUser(null)
      window.location.href = '/login'
    }
    window.addEventListener('auth:unauthorized', handler)
    return () => window.removeEventListener('auth:unauthorized', handler)
  }, [])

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
   * Returns the parsed user, or null when no refresh is possible/failed. Shared by the
   * public `refreshSession` contract and the boot-time recovery effect.
   */
  const performRefresh = useCallback(async (): Promise<User | null> => {
    const refreshToken = localStorage.getItem('refreshToken')
    if (!refreshToken) return null
    try {
      const res = await authApi.refreshToken({ refreshToken })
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
        // A synchronously hydrated session fetches effective permissions on mount; the
        // refreshed session must do the same so server-side grants win over stale claims.
        void refreshPermissions()
      } else {
        // Fail closed: the untrusted access token and its refresh token are discarded,
        // leaving `user` null so the route guards send the browser to /login.
        clearTokens()
        setUser(null)
      }
      setLoading(false)
    })()
  }, [boot.loading, performRefresh, refreshPermissions])

  const logout = useCallback(async () => {
    const accessToken = localStorage.getItem('accessToken') || ''
    const refreshToken = localStorage.getItem('refreshToken') || ''
    try {
      await logoutMut.mutateAsync({ accessToken, refreshToken })
    } catch {
      // Best-effort server logout: local tokens are cleared regardless.
    }
    clearTokens()
    setUser(null)
    window.location.href = '/login'
  }, [logoutMut])

  const hasPermission = useCallback((required: string | string[]) => hasPerm(user?.permissions, required), [user])
  const updateProfileContext = useCallback((profile: Partial<User>) => {
    setUser((prev) => prev ? { ...prev, ...profile } : prev)
  }, [])

  return (
    <AuthContext.Provider value={{ user, loading, login, logout, hasPermission, refreshPermissions, updateProfileContext, refreshSession }}>
      {children}
    </AuthContext.Provider>
  )
}

export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used within AuthProvider')
  return ctx
}
