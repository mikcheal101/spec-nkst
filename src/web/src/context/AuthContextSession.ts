import {
  parseAccessTokenSecurityState,
  type ParsedSecurityState,
  type SecurityState,
} from '../shared/utils/securityState'

export interface User {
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
  leadershipTitles?: string[]
  leadershipTitle?: string
  hasAuthority?: boolean
  securityState?: SecurityState
  mustChangePassword?: boolean
  onboardingRequired?: boolean
  securityStateGated?: boolean
  securityStateIssue?: ParsedSecurityState['issue']
}

export function parseToken(token: string): User | null {
  try {
    const payload = JSON.parse(atob(token.split('.')[1]))
    if (typeof payload.exp === 'number' && payload.exp * 1000 < Date.now()) return null
    const security = parseAccessTokenSecurityState(token)
    const permissions = Array.isArray(payload.permissions)
      ? payload.permissions
      : Array.isArray(payload.authorities) ? payload.authorities : []
    // The access token carries role names as ROLE_* authorities, not a roles claim.
    // Derive them so role-gated UI works before /me/permissions resolves.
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
      leadershipTitles: Array.isArray(payload.leadership_titles)
        ? payload.leadership_titles
        : Array.isArray(payload.leadershipTitles) ? payload.leadershipTitles : undefined,
      leadershipTitle: typeof payload.leadershipTitle === 'string' ? payload.leadershipTitle : undefined,
      hasAuthority: payload.hasAuthority === true,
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

export function readUser(): User | null {
  const token = localStorage.getItem('accessToken')
  return token ? parseToken(token) : null
}

export interface BootState {
  user: User | null
  /**
   * Boot is only "loading" when a refresh token exists but the access token cannot be
   * trusted (missing, expired, or unparsable). The mount effect then performs exactly
   * one refresh before the route guards are allowed to decide the session is gone.
   */
  loading: boolean
}

export function readBootState(): BootState {
  const user = readUser()
  if (user) return { user, loading: false }
  const refreshToken = localStorage.getItem('refreshToken')
  return { user: null, loading: Boolean(refreshToken) }
}

export function persistTokens(raw: unknown) {
  const d = raw as Record<string, string> | undefined
  const accessToken = d?.accessToken ?? d?.token ?? ''
  const refreshToken = d?.refreshToken ?? ''
  if (!accessToken && !refreshToken) throw new Error('Login failed')
  if (accessToken) localStorage.setItem('accessToken', accessToken)
  else localStorage.removeItem('accessToken')
  if (refreshToken) localStorage.setItem('refreshToken', refreshToken)
  else localStorage.removeItem('refreshToken')
}

export function clearTokens() {
  localStorage.removeItem('accessToken')
  localStorage.removeItem('refreshToken')
}
