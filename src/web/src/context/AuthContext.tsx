import { createContext, useContext, useCallback, useEffect, useState, type ReactNode } from 'react'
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

  const [user, setUser] = useState<User | null>(() => readUser())
  const loading = false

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

  const refreshSession = useCallback(async (): Promise<boolean> => {
    const refreshToken = localStorage.getItem('refreshToken')
    if (!refreshToken) return false
    try {
      const res = await authApi.refreshToken({ refreshToken })
      if (res.error || !res.data) return false
      persistTokens(res.data)
      const parsed = parseToken(localStorage.getItem('accessToken') || '')
      if (!parsed) return false
      setUser(parsed)
      return parsed.mustChangePassword !== true
    } catch {
      return false
    }
  }, [])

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
