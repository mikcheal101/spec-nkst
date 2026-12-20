// API layer — handles all HTTP calls to backend services.
// Each service (auth, people, churches, etc.) has its own base URL
// configured via environment variables (see .env).
// The `request` helper adds auth headers, handles token refresh,
// and returns { data, error } for every call.

import toast from 'react-hot-toast'
import type { OnboardingRequirement, SecurityState } from '../shared/utils/securityState'

const API_BASE = import.meta.env.VITE_API_BASE_URL || ''
const AUTH_API_BASE = import.meta.env.VITE_AUTH_API_URL || API_BASE
const PROFILE_API_BASE = import.meta.env.VITE_PROFILE_API_URL || API_BASE
const CHURCH_API_BASE = import.meta.env.VITE_CHURCH_API_URL || API_BASE
const PEOPLE_API_BASE = import.meta.env.VITE_PEOPLE_API_URL || API_BASE
const CONTRIBUTION_API_BASE = import.meta.env.VITE_CONTRIBUTION_API_URL || API_BASE
const ANNOUNCEMENT_API_BASE = import.meta.env.VITE_ANNOUNCEMENT_API_URL || API_BASE
const MEDIA_API_BASE = import.meta.env.VITE_MEDIA_API_URL || API_BASE
const MESSAGING_API_BASE = import.meta.env.VITE_MESSAGING_API_URL || API_BASE
const NOTIFICATION_API_BASE = import.meta.env.VITE_NOTIFICATION_API_URL || API_BASE
const DASHBOARD_API_BASE = import.meta.env.VITE_DASHBOARD_API_URL || API_BASE
const PAYMENT_API_BASE = import.meta.env.VITE_PAYMENT_API_URL || API_BASE
const WORKFLOW_API_BASE = import.meta.env.VITE_WORKFLOW_API_URL || API_BASE

export interface ApiErrorMeta {
  status?: number
  code?: string
  correlationId?: string
  retryAfter?: string | null
  details?: Record<string, unknown>
}

export interface ApiResponse<T = unknown> {
  data?: T
  error?: string
  errorMeta?: ApiErrorMeta
}

function newCorrelationId(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') return crypto.randomUUID()
  return `web-${Date.now()}-${Math.random().toString(16).slice(2)}`
}

async function readBody(res: Response): Promise<unknown> {
  if (typeof res.text !== 'function') {
    return typeof res.json === 'function' ? await res.json() : {}
  }
  const text = await res.text()
  try {
    return JSON.parse(text)
  } catch {
    return text
  }
}

function extractErrorMeta(res: Response, body: unknown): ApiErrorMeta {
  const payload = (body && typeof body === 'object' ? body : {}) as Record<string, unknown>
  return {
    status: res.status,
    code: typeof payload.code === 'string' ? payload.code : undefined,
    correlationId: typeof payload.correlationId === 'string'
      ? payload.correlationId
      : (res.headers?.get?.('X-Correlation-ID') ?? undefined),
    retryAfter: res.headers?.get?.('Retry-After') ?? undefined,
    details: payload.details && typeof payload.details === 'object'
      ? payload.details as Record<string, unknown>
      : undefined,
  }
}

function mergeErrorMeta(retry: ApiErrorMeta, initial?: ApiErrorMeta): ApiErrorMeta {
  return {
    status: retry.status ?? initial?.status,
    code: retry.code ?? initial?.code,
    correlationId: retry.correlationId ?? initial?.correlationId,
    retryAfter: retry.retryAfter ?? initial?.retryAfter,
    details: retry.details ?? initial?.details,
  }
}

function refreshRetryFailure<T>(res: Response, body: unknown, initialMeta?: ApiErrorMeta): ApiResponse<T> {
  return {
    error: 'Request failed after token refresh',
    errorMeta: mergeErrorMeta(extractErrorMeta(res, body), initialMeta),
  }
}

async function retryResponse<T>(res: Response, initialMeta?: ApiErrorMeta): Promise<ApiResponse<T>> {
  if (res.status === 204) return {}
  if (res.ok) {
    const data = await readBody(res)
    return { data: (data as Record<string, unknown>)?.data as T ?? data as T }
  }
  const body = await readBody(res)
  if (res.status === 401) {
    return {
      error: "You don't have permission to perform this action.",
      errorMeta: mergeErrorMeta(extractErrorMeta(res, body), initialMeta),
    }
  }
  return refreshRetryFailure<T>(res, body, initialMeta)
}

let isRefreshing = false
let refreshQueue: Array<{ resolve: (token: string) => void; reject: (err: unknown) => void }> = []

export function refreshBackoffMs(retryAfter: string | null | undefined): number {
  if (retryAfter == null || retryAfter === '') return 1000
  const secs = Number(retryAfter)
  if (!Number.isFinite(secs) || secs < 0) return 1000
  return Math.min(secs, 120) * 1000
}

async function refreshAccessToken(): Promise<string | null> {
  const refreshToken = localStorage.getItem('refreshToken')
  if (!refreshToken) return null
  const rotate = () => fetch(`${AUTH_API_BASE}/api/v1/auth/refresh`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ refreshToken }),
  })
  try {
    let res = await rotate()
    if (res.status === 429) {
      // Rate limit is not an auth failure: keep stored tokens and retry
      // once after the advertised delay instead of signing the user out.
      await new Promise((r) => setTimeout(r, refreshBackoffMs(res.headers?.get?.('Retry-After'))))
      res = await rotate()
    }
    if (!res.ok) return null
    const body = await res.json()
    const authData = body?.data as { accessToken: string; refreshToken: string } | undefined
    if (!authData?.accessToken) return null
    localStorage.setItem('accessToken', authData.accessToken)
    if (authData.refreshToken) localStorage.setItem('refreshToken', authData.refreshToken)
    else localStorage.removeItem('refreshToken')
    return authData.accessToken
  } catch {
    return null
  }
}

function processRefreshQueue(token: string | null) {
  refreshQueue.forEach(({ resolve }) => resolve(token || ''))
  refreshQueue = []
}

/**
 * Performs an HTTP request against a backend service and normalises the result.
 *
 * Behaviour:
 * - Attaches the bearer access token from localStorage when present.
 * - Sets `Content-Type: application/json` unless the body is FormData.
 * - On 401 (excluding auth endpoints) it transparently attempts a token refresh,
 *   serialising concurrent callers through a refresh queue and retrying once.
 * - Normalises both success and failure paths to `ApiResponse<T>`, mapping HTTP
 *   status codes to human-readable messages and extracting the backend `data`
 *   envelope where present.
 *
 * @param endpoint - API path, e.g. `/api/v1/auth/login` (no trailing slash).
 * @param options  - standard fetch options.
 * @param baseUrl  - base URL of the target service (from env or the shared API_BASE).
 * @returns a promise resolving to `{ data }` on success or `{ error }` on failure.
 */
async function request<T>(
  endpoint: string,
  options: RequestInit = {},
  baseUrl: string = API_BASE,
): Promise<ApiResponse<T>> {
  const token = localStorage.getItem('accessToken')
  const isMultiPart = options.body instanceof FormData
  const headers: Record<string, string> = {
    ...(isMultiPart ? {} : { 'Content-Type': 'application/json' }),
    ...(options.headers as Record<string, string>),
  }
  if (token && !endpoint.includes('/auth/refresh')) {
    // The refresh endpoint authenticates via the refresh token in the request body.
    // Attaching a stale access token here would make AuthTokenFilter reject the call
    // with 401 AUTH_TOKEN_REVOKED before the refresh service runs — precisely when
    // the access token is expired and rotation is needed.
    headers['Authorization'] = `Bearer ${token}`
  }
  // Propagate a stable correlation id so backend audit/error records can be traced
  // back to the originating user action (FR-014 / observability).
  if (!headers['X-Correlation-ID']) {
    headers['X-Correlation-ID'] = newCorrelationId()
  }

  try {
    const res = await fetch(`${baseUrl}${endpoint}`, { ...options, headers })

    if (res.status === 401
      && !endpoint.includes('/auth/refresh')
      && !endpoint.includes('/auth/sign-in')
      && !endpoint.includes('/auth/sign-out')
      // A gated account must receive the first-login error (e.g. expired credential)
      // directly; trying to refresh would redirect away from the recovery screen.
      && !endpoint.includes('/auth/first-login/')) {
      const initialMeta = extractErrorMeta(res, await readBody(res))
      if (!isRefreshing) {
        isRefreshing = true
        const newToken = await refreshAccessToken()
        isRefreshing = false
        processRefreshQueue(newToken)

        if (newToken) {
          headers['Authorization'] = `Bearer ${newToken}`
          const retryRes = await fetch(`${baseUrl}${endpoint}`, { ...options, headers })
          return retryResponse<T>(retryRes, initialMeta)
        }

        localStorage.removeItem('accessToken')
        localStorage.removeItem('refreshToken')
        const hadToken = !!token
        if (typeof window !== 'undefined') {
          if (hadToken) {
            toast.error('Session expired. Please login again.')
            setTimeout(() => {
              if (typeof window !== 'undefined') window.location.href = '/login'
            }, 100)
          } else {
            window.location.href = '/login'
          }
        }
        return { error: 'Session expired. Please login again.', errorMeta: initialMeta }
      }

      return new Promise((resolve, reject) => {
        refreshQueue.push({ resolve, reject })
      }).then(async (newToken: unknown) => {
        if (!newToken) {
          // Refresh failed: mirror the primary branch, never retry empty.
          localStorage.removeItem('accessToken')
          localStorage.removeItem('refreshToken')
          const hadToken = !!token
          if (typeof window !== 'undefined') {
            if (hadToken) {
              toast.error('Session expired. Please login again.')
              setTimeout(() => {
                if (typeof window !== 'undefined') window.location.href = '/login'
              }, 100)
            } else {
              window.location.href = '/login'
            }
          }
          return { error: 'Session expired. Please login again.', errorMeta: initialMeta }
        }
        headers['Authorization'] = `Bearer ${newToken}`
        const retryRes = await fetch(`${baseUrl}${endpoint}`, { ...options, headers })
        return retryResponse<T>(retryRes, initialMeta)
      })
    }

    if (res.status === 204) return {}

    const body = await readBody(res)
    if (!res.ok) {
      const payload = (body && typeof body === 'object' ? body : {}) as Record<string, unknown>
      const serverMsg = payload.message as string || payload.error as string
      const errorMeta = extractErrorMeta(res, body)
      if (serverMsg) return { error: serverMsg, errorMeta }
      const statusMessages: Record<number, string> = {
        400: 'Invalid request. Please check your input.',
        401: 'Invalid username or password.',
        403: 'Access denied.',
        404: 'Service not available.',
        409: 'Conflict. The request could not be processed.',
        429: 'Too many requests. Please slow down.',
      }
      return { error: statusMessages[res.status] || `Request failed (${res.status})`, errorMeta }
    }
    return { data: normalizePagedResponse((body as Record<string, unknown>)?.data as T ?? body as T) }
  } catch {
    return { error: 'Network error. Please check your connection.' }
  }
}

// ─── Dashboard ───

export type CounterAvailabilityStatus = 'AVAILABLE' | 'UNAVAILABLE' | 'ERROR'
export type CounterUnavailableReason =
  | 'NO_PROVIDER_CONFIGURED'
  | 'PROVIDER_TIMEOUT'
  | 'PROVIDER_ERROR'
  | 'FORBIDDEN'

export interface CounterAvailability {
  status: CounterAvailabilityStatus
  value?: number | null
  reason?: CounterUnavailableReason | null
}

export interface DashboardCounters {
  dailyMessage: string | null
  members: number
  contributions: number
  churches: number
  projects: number
  announcements: number
  /** Present on live responses; optional so cached/legacy payloads stay readable. */
  availability?: {
    members: CounterAvailability
    contributions: CounterAvailability
    churches: CounterAvailability
    projects: CounterAvailability
    announcements: CounterAvailability
  }
}

export const dashboardApi = {
  getCounters() {
    return request<DashboardCounters>('/api/v1/dashboard/counters', {}, DASHBOARD_API_BASE)
  },
}

// ─── Search ───

export type SearchResultType = 'CHURCH' | 'MEMBER'
export type SearchBackend = 'ELASTICSEARCH' | 'MYSQL_FALLBACK'

export interface SearchResult {
  type: SearchResultType
  id: number
  title: string
  subtitle?: string | null
  context?: string | null
  targetPath: string
  facets?: string[]
}

export interface SearchGroup {
  type: SearchResultType
  label: string
  total: number
  hasMore: boolean
  results: SearchResult[]
}

export interface SearchResponse {
  query: string
  normalizedQuery: string
  backend: SearchBackend
  degraded: boolean
  tookMs: number
  groups: SearchGroup[]
}

export interface SearchParams {
  q: string
  types?: SearchResultType[]
  limit?: number
  page?: number
  includeEmpty?: boolean
}

/** Permission-scoped global search (api-service, `/api/v1/search`). */
export const searchApi = {
  search({ q, types, limit, page, includeEmpty }: SearchParams) {
    const qs = new URLSearchParams({ q })
    if (types && types.length > 0) qs.set('types', types.join(','))
    if (limit !== undefined) qs.set('limit', String(limit))
    if (page !== undefined) qs.set('page', String(page))
    if (includeEmpty !== undefined) qs.set('includeEmpty', String(includeEmpty))
    return request<SearchResponse>(`/api/v1/search?${qs.toString()}`, {}, CHURCH_API_BASE)
  },
}

// ─── Auth (identity-service) ───

export interface RegisterRequest {
  username: string
  /** Legacy field kept for the remaining admin flow; the provisioning path ignores it. */
  password?: string
  phoneNumber?: string
  baptismCardNumber?: string
  churchId?: string
  roles?: string[]
  status?: string
}

export interface LoginRequest {
  username: string
  password: string
}

export interface AuthResponse {
  accessToken: string
  refreshToken: string
  tokenType: string
  expiresIn: number
  securityState?: SecurityState
}

export interface RefreshTokenRequest {
  refreshToken: string
}

export interface PasswordResetRequest {
  phoneNumber: string
}

export interface PasswordResetConfirmRequest {
  phoneNumber: string
  otp: string
  newPassword: string
}

export interface ProfileUpdateRequest {
  firstName: string
  lastName: string
  middleName?: string
  tel: string
  /** Optional; format-validated when provided */
  emailAddress?: string
}

export interface ProfileResponse {
  firstName?: string
  middleName?: string
  lastName?: string
  email?: string
  phoneNumber?: string
  username?: string
}

export function normalizeProfileResponse(raw: unknown): ProfileResponse {
  const obj = (raw && typeof raw === 'object') ? raw as Record<string, unknown> : {}
  const data = (obj.data && typeof obj.data === 'object') ? obj.data as Record<string, unknown> : obj
  const profile = (data.profile && typeof data.profile === 'object') ? data.profile as Record<string, unknown> : data
  const pick = (...keys: string[]) => {
    for (const k of keys) { const v = profile[k]; if (typeof v === 'string') return v.trim() }
    return undefined
  }
  return {
    firstName: pick('firstName', 'first_name'),
    middleName: pick('middleName', 'middle_name'),
    lastName: pick('lastName', 'last_name'),
    email: pick('email', 'emailAddress', 'email_address'),
    phoneNumber: pick('phoneNumber', 'tel', 'phone_number'),
    username: pick('username', 'userName'),
  }
}

export interface ChangePasswordRequest {
  currentPassword: string
  newPassword: string
  stepUpToken?: string
}

export interface ManagedUser {
  id: string
  username: string
  roles: string[]
  status: string
  churchId: string
  permissions: string[]
  /** Present only on the provisioning/reset response; never re-fetched later. */
  oneTimePassword?: string | null
  credentialStatus?: string | null
  credentialExpiresAt?: string | null
}

export interface FirstLoginChangePasswordRequest {
  currentPassword: string
  newPassword: string
  confirmPassword: string
}

export interface OnboardingProfileRequest {
  fullName: string
  email: string
  phoneNumber: string
}

export interface OnboardingStatus {
  onboardingRequired: boolean
  passwordChangeRequired: boolean
  profileRequired: boolean
  missing: OnboardingRequirement[]
  fullName?: string | null
  email?: string | null
  phoneNumber?: string | null
}

export interface CredentialResetResponse {
  userId: number | string
  username: string
  temporaryPassword: string
  expiresAt: string
  credentialStatus: string
}

/** Auth & user management endpoints (identity-service, `AUTH_API_BASE`). */
export const authApi = {
  login(data: LoginRequest) {
    return request<AuthResponse>('/api/v1/auth/sign-in', {
      method: 'POST',
      body: JSON.stringify(data),
    }, AUTH_API_BASE)
  },

  refreshToken(data: RefreshTokenRequest) {
    return request<AuthResponse>('/api/v1/auth/refresh', {
      method: 'POST',
      body: JSON.stringify(data),
    }, AUTH_API_BASE)
  },

  logout(data: { accessToken: string; refreshToken: string }) {
    return request('/api/v1/auth/sign-out', {
      method: 'POST',
      body: JSON.stringify(data),
    }, AUTH_API_BASE)
  },

  requestPasswordReset(data: PasswordResetRequest) {
    return request<{ message: string; expiresIn: number }>(
      '/api/v1/auth/password-reset/request',
      { method: 'POST', body: JSON.stringify(data) },
      AUTH_API_BASE,
    )
  },

  confirmPasswordReset(data: PasswordResetConfirmRequest) {
    return request<{ message: string }>(
      '/api/v1/auth/password-reset/confirm',
      { method: 'POST', body: JSON.stringify(data) },
      AUTH_API_BASE,
    )
  },

  getRoles(userId: string) {
    return request(`/api/v1/users/${userId}/roles`, {}, AUTH_API_BASE)
  },
  assignRole(userId: string, roleId: string, stepUpToken?: string) {
    return request(`/api/v1/users/${userId}/roles/${encodeURIComponent(roleId)}`, { method: 'POST', body: JSON.stringify(stepUpToken ? { stepUpToken } : {}) }, AUTH_API_BASE)
  },
  revokeRole(userId: string, roleId: string, stepUpToken?: string) {
    return request(`/api/v1/users/${userId}/roles/${encodeURIComponent(roleId)}`, { method: 'DELETE', body: JSON.stringify(stepUpToken ? { stepUpToken } : {}) }, AUTH_API_BASE)
  },
  setUserStatus(userId: string, status: string, stepUpToken?: string) {
    return request(`/api/v1/users/${userId}/status`, { method: 'PATCH', body: JSON.stringify({ status, ...(stepUpToken ? { stepUpToken } : {}) }) }, AUTH_API_BASE)
  },

  listUsers() {
    return request<ManagedUser[]>('/api/v1/users', {}, AUTH_API_BASE)
  },
  getUser(userId: string) {
    return request<ManagedUser>(`/api/v1/users/${encodeURIComponent(userId)}`, {}, AUTH_API_BASE)
  },
  provisionUser(data: { username: string; roles?: string[]; status?: string; password?: string }) {
    return request<ManagedUser>('/api/v1/users', { method: 'POST', body: JSON.stringify(data) }, AUTH_API_BASE)
  },

  resetUserCredential(userId: string | number, stepUpToken?: string) {
    return request<CredentialResetResponse>(
      `/api/v1/users/${encodeURIComponent(String(userId))}/credential/reset`,
      { method: 'POST', body: JSON.stringify(stepUpToken ? { stepUpToken } : {}) },
      AUTH_API_BASE,
    )
  },

  firstLoginChangePassword(data: FirstLoginChangePasswordRequest) {
    return request<{ securityState: SecurityState }>(
      '/api/v1/auth/first-login/change-password',
      { method: 'POST', body: JSON.stringify(data) },
      AUTH_API_BASE,
    )
  },

  getOnboardingStatus() {
    return request<OnboardingStatus>('/api/v1/auth/onboarding/status', {}, AUTH_API_BASE)
  },

  updateOnboardingProfile(data: OnboardingProfileRequest) {
    return request<OnboardingStatus>(
      '/api/v1/auth/onboarding/profile',
      { method: 'PUT', body: JSON.stringify(data) },
      AUTH_API_BASE,
    )
  },

  changePassword(data: ChangePasswordRequest) {
    return request<{ message: string }>('/api/v1/profile/change-password', { method: 'POST', body: JSON.stringify(data) }, AUTH_API_BASE)
  },

  stepUp(password: string) {
    return request<{ stepUpToken: string; expiresAt?: string }>('/api/v1/auth/step-up', { method: 'POST', body: JSON.stringify({ password }) }, AUTH_API_BASE)
  },

  getMyPermissions() {
    return request<string[] | {
      permissions?: string[]
      roles?: string[]
      userId?: string | number
      permissionEpoch?: number
    }>('/api/v1/me/permissions', {}, AUTH_API_BASE)
  },
}

// ─── Profile (profile-service) ───

/** Current-user profile endpoints (profile-service, `PROFILE_API_BASE`). */
export const profileApi = {
  async getProfile() {
    const res = await request<ProfileResponse>('/api/v1/profile', {}, PROFILE_API_BASE)
    return res.error ? res : { data: normalizeProfileResponse(res.data) }
  },
  async updateProfile(data: ProfileUpdateRequest) {
    const res = await request<ProfileResponse>('/api/v1/profile', { method: 'POST', body: JSON.stringify(data) }, PROFILE_API_BASE)
    return res.error ? res : { data: normalizeProfileResponse(res.data) }
  },
}

// ─── Roles (auth-service) ───

export interface Role {
  id?: string
  name: string
  description?: string
  permissions: string[]
}

/** Role CRUD endpoints (auth-service, `AUTH_API_BASE`). */
export const rolesApi = {
  list() {
    return request<Role[]>('/api/v1/roles', {}, AUTH_API_BASE)
  },
  create(data: Omit<Role, 'id'>) {
    return request<Role>('/api/v1/roles', { method: 'POST', body: JSON.stringify(data) }, AUTH_API_BASE)
  },
  update(id: string, data: Omit<Role, 'id'>) {
    return request<Role>(`/api/v1/roles/${id}`, { method: 'PUT', body: JSON.stringify(data) }, AUTH_API_BASE)
  },
  delete(id: string) {
    return request(`/api/v1/roles/${id}`, { method: 'DELETE' }, AUTH_API_BASE)
  },
}

// ─── System Config (auth-service) ───

export interface SystemConfig {
  churchName: string
  churchAddress: string
  defaultCurrency: string
  locale?: string
}

export interface SystemConfigurationEntry {
  configKey: string
  configValue: string
  description?: string
  updatedAt?: string
  updatedBy?: string
}

/** System configuration endpoints (auth-service, `AUTH_API_BASE`). */
export const configApi = {
  get() {
    return request<SystemConfig>('/api/v1/system/config', {}, AUTH_API_BASE)
  },
  update(data: SystemConfig) {
    return request<SystemConfig>('/api/v1/system/config', { method: 'PUT', body: JSON.stringify(data) }, AUTH_API_BASE)
  },
  list() {
    return request<SystemConfigurationEntry[]>('/api/v1/system-configurations', {}, AUTH_API_BASE)
  },
  upsert(key: string, value: string, description?: string) {
    return request<SystemConfigurationEntry>(`/api/v1/system-configurations/${encodeURIComponent(key)}`, {
      method: 'PUT',
      body: JSON.stringify({ value, description }),
    }, AUTH_API_BASE)
  },
}

// ─── Churches (church-service) ───

export interface PositionHolder {
  id: number
  name: string
  position?: string
  phoneNumber?: string
  email?: string
}

export interface Church {
  id: number
  name: string
  address: string
  parentChurchId?: number | null
  parentChurch?: Church | null
  pastors?: PositionHolder[]
  elders?: PositionHolder[]
  deacons?: PositionHolder[]
}

export interface ChurchRequest {
  name: string
  address: string
  parentChurchId?: number | null
  pastors?: Omit<PositionHolder, 'position'>[]
  elders?: Omit<PositionHolder, 'position'>[]
  deacons?: Omit<PositionHolder, 'position'>[]
}

export interface SubChurchAdminAssignmentRequest {
  assigneeUserId: number
  reason?: string
}

export interface SubChurchAdminAssignmentResponse {
  assignmentId: number
  churchId: number
  assigneeUserId: number
  assigneeMemberId?: number | null
  status: string
  scopeType: string
  scopeIncludesDescendants: boolean
  assignedBy?: number | null
  createdAt?: string
  updatedAt?: string
  removedAt?: string | null
}

export interface PageResponse<T> {
  content: T[]
  totalPages: number
  totalElements: number
  number: number
  size: number
  last: boolean
  first: boolean
  empty: boolean
}

/**
 * Spring Data can serialize pages as `{ content, page: { size, number, totalElements, totalPages } }`
 * (`PageSerializationMode.VIA_DTO`). The UI consumes a flat page shape, so flatten the
 * metadata envelope once here instead of teaching every caller both shapes.
 */
function normalizePagedResponse<T>(payload: T): T {
  if (!payload || typeof payload !== 'object' || Array.isArray(payload)) return payload
  const record = payload as Record<string, unknown>
  const content = record.content
  const meta = record.page
  if (!Array.isArray(content) || !meta || typeof meta !== 'object') return payload
  const page = meta as Record<string, unknown>
  if (
    typeof page.number !== 'number' ||
    typeof page.size !== 'number' ||
    typeof page.totalElements !== 'number' ||
    typeof page.totalPages !== 'number'
  ) {
    return payload
  }
  return {
    ...record,
    number: page.number,
    size: page.size,
    totalElements: page.totalElements,
    totalPages: page.totalPages,
    first: page.number <= 0,
    last: page.number >= page.totalPages - 1,
    empty: content.length === 0,
  } as unknown as T
}

export type MemberChurchError = 'REQUIRED' | 'INACTIVE'

/**
 * Classifies the member-creation church rejections so the member form can attach
 * localized copy to the church selector instead of surfacing the raw cause.
 */
export function getMemberChurchError(err: unknown): MemberChurchError | null {
  if (!err || typeof err !== 'object') return null
  const candidate = err as {
    code?: unknown
    message?: unknown
    details?: { fieldErrors?: Array<{ field?: unknown; message?: unknown }> }
  }
  const fieldMessages = (candidate.details?.fieldErrors ?? [])
    .filter((entry) => entry?.field === 'churchId')
    .map((entry) => entry?.message)
  const haystack = [candidate.code, candidate.message, ...fieldMessages]
    .filter((value): value is string => typeof value === 'string')
    .join(' ')
    .toUpperCase()

  if (haystack.includes('MEMBER_CHURCH_INACTIVE') || haystack.includes('CHURCH IS NOT ACTIVE')) {
    return 'INACTIVE'
  }
  if (haystack.includes('MEMBER_CHURCH_REQUIRED') || haystack.includes('CHURCH ID IS REQUIRED')) {
    return 'REQUIRED'
  }
  return null
}

/** Search/paging parameters for the authorization-scoped church directory. */
export interface ChurchSearchParams {
  search?: string
  page?: number
  size?: number
  sort?: string
}

type ChurchListFn = {
  (params?: ChurchSearchParams): Promise<ApiResponse<PageResponse<Church>>>
  (page?: number, size?: number, search?: string, sort?: string): Promise<ApiResponse<PageResponse<Church>>>
}

const listChurches: ChurchListFn = (
  pageOrParams: number | ChurchSearchParams = 0,
  size: number = 10,
  search?: string,
  sort?: string,
) => {
  const params: ChurchSearchParams = typeof pageOrParams === 'object'
    ? pageOrParams
    : { page: pageOrParams, size, search, sort }
  const qs = new URLSearchParams({
    page: String(params.page ?? 0),
    size: String(params.size ?? 10),
  })
  if (params.search) qs.set('search', params.search)
  if (params.sort) qs.set('sort', params.sort)
  return request<PageResponse<Church>>(`/api/v1/churches?${qs.toString()}`, {}, CHURCH_API_BASE)
}

/** Church & sub-church endpoints (church-service, `CHURCH_API_BASE`). */
export const churchApi = {
  list: listChurches,
  get(id: number) {
    return request<Church>(`/api/v1/churches/${id}`, {}, CHURCH_API_BASE)
  },
  getSubChurches(id: number) {
    return request<Church[]>(`/api/v1/churches/sub-churches/${id}`, {}, CHURCH_API_BASE)
  },
  create(data: ChurchRequest) {
    return request<Church>('/api/v1/churches', { method: 'POST', body: JSON.stringify(data) }, CHURCH_API_BASE)
  },
  update(id: number, data: ChurchRequest) {
    return request<Church>(`/api/v1/churches/${id}`, { method: 'PUT', body: JSON.stringify(data) }, CHURCH_API_BASE)
  },
  delete(id: number) {
    return request(`/api/v1/churches/${id}`, { method: 'DELETE' }, CHURCH_API_BASE)
  },
  listAdminAssignments(churchId: number) {
    return request<SubChurchAdminAssignmentResponse[]>(`/api/v1/churches/${churchId}/admin-assignments`, {}, CHURCH_API_BASE)
  },
  assignAdmin(churchId: number, data: SubChurchAdminAssignmentRequest) {
    return request<SubChurchAdminAssignmentResponse>(`/api/v1/churches/${churchId}/admin-assignments`, { method: 'POST', body: JSON.stringify(data) }, CHURCH_API_BASE)
  },
  changeAdminAssignment(churchId: number, assignmentId: number, data: SubChurchAdminAssignmentRequest) {
    return request<SubChurchAdminAssignmentResponse>(`/api/v1/churches/${churchId}/admin-assignments/${assignmentId}`, { method: 'PUT', body: JSON.stringify(data) }, CHURCH_API_BASE)
  },
  removeAdminAssignment(churchId: number, assignmentId: number) {
    return request(`/api/v1/churches/${churchId}/admin-assignments/${assignmentId}`, { method: 'DELETE' }, CHURCH_API_BASE)
  },
}

// ─── People (people-service) ───

export interface BaptismRecordDTO {
  id?: number
  serialNumber?: number
  dateOfBaptism?: string
  worshipCenter?: string
  bibleVerse?: string
  baptizedBy?: string
  remark?: string
  address?: string
  imageUri?: string
}

export interface Person {
  id: number
  tel?: string
  firstName: string
  middleName?: string
  lastName: string
  gender: string
  emailAddress?: string
  isBaptised: boolean
  baptised?: boolean
  baptismRecord?: BaptismRecordDTO
  church?: Church
  position?: string
  pastorRoleId?: number
  dateOfBirth?: string
  address?: string
  profilePhotoUrl?: string
  userId?: string
  email?: string
  phoneNumber?: string
  admin?: boolean
  /** Role-holder provenance from the deacon/elder list: VERIFIED or UNVERIFIED. */
  roleAuditProvenance?: string
}

/** Minimal church affiliation for the read-only directory projection. */
export interface DirectoryChurch {
  id: number
  name: string
  address?: string
}

/** Read-only member projection: no account, role, admin, or baptism fields. */
export interface MemberDirectoryResponse {
  id: number
  firstName: string
  middleName?: string
  lastName: string
  gender?: string
  address?: string
  tel?: string
  emailAddress?: string
  church?: DirectoryChurch
  readOnly: true
}

/** Read-only account projection for an administrator with no member row. */
export interface AccountDirectoryResponse {
  userId: number
  username: string
  fullName?: string
  email?: string
  phoneNumber?: string
  church?: DirectoryChurch
  readOnly: true
}

/** Credential state reported by member creation and provisioning retry. */
export type CredentialStatus = 'ISSUED' | 'PENDING' | 'FAILED'

/** The plaintext lives only in the create response and is never re-fetched. */
export interface OneTimeCredential {
  username: string
  temporaryPassword: string
  expiresAt: string
}

export interface MemberCredentialError {
  code: string
  message: string
}

/**
 * Additive member-creation response: every legacy `Person` field plus the authoritative
 * credential state. Callers must not treat `PENDING`/`FAILED` as sign-in ready.
 */
export interface MemberCreateResponse extends Omit<Person, 'userId'> {
  userId?: number | string | null
  credentialStatus?: CredentialStatus | string | null
  credential?: OneTimeCredential | null
  credentialError?: MemberCredentialError | null
}

/** Response for `POST /api/v1/members/{id}/credentials/retry`; never contains plaintext. */
export interface CredentialStatusResponse {
  memberId: number
  userId?: number | null
  credentialStatus: CredentialStatus | string
  credentialExpiresAt?: string | null
  recoverableViaReset?: boolean
}

/** Stable member-onboarding error codes from the additive contract. */
export type MemberApiErrorCode =
  | 'MEMBER_CHURCH_REQUIRED'
  | 'MEMBER_PHONE_CONFLICT'
  | 'USERNAME_ALREADY_EXISTS'
  | 'AUTH_SECURITY_STATE_REQUIRED'
  | 'CREDENTIAL_PROVISIONING_FAILED'

const MEMBER_API_ERROR_CODES: ReadonlySet<string> = new Set<MemberApiErrorCode>([
  'MEMBER_CHURCH_REQUIRED',
  'MEMBER_PHONE_CONFLICT',
  'USERNAME_ALREADY_EXISTS',
  'AUTH_SECURITY_STATE_REQUIRED',
  'CREDENTIAL_PROVISIONING_FAILED',
])

/** Narrow an unknown error/code to the documented member-onboarding union. */
export function getMemberApiErrorCode(err: unknown): MemberApiErrorCode | null {
  if (!err || typeof err !== 'object') return null
  const code = (err as { code?: unknown }).code
  return typeof code === 'string' && MEMBER_API_ERROR_CODES.has(code)
    ? (code as MemberApiErrorCode)
    : null
}

/** Member/person endpoints (people-service, `PEOPLE_API_BASE`). */
export const peopleApi = {
  list(params?: { churchId?: string; search?: string; position?: string; page?: number; size?: number; sort?: string; baptised?: string }) {
    const qs = new URLSearchParams()
    if (params?.churchId) {
      if (params.page !== undefined) qs.set('page', params.page.toString())
      if (params.size !== undefined) qs.set('size', params.size.toString())
      if (params.sort) qs.set('sort', params.sort)
      if (params.baptised) qs.set('baptised', params.baptised)
      const churchQuery = qs.toString() ? `?${qs.toString()}` : ''
      return request<PageResponse<Person>>(`/api/v1/members/church-members/${params.churchId}${churchQuery}`, {}, PEOPLE_API_BASE)
    }
    // A search term must use the server-side search endpoint; the plain member
    // list endpoint ignores `search` and would otherwise filter only the page.
    if (params?.search) {
      qs.set('query', params.search)
      if (params.page !== undefined) qs.set('page', params.page.toString())
      if (params.size !== undefined) qs.set('size', params.size.toString())
      if (params.sort) qs.set('sort', params.sort)
      if (params.baptised) qs.set('baptised', params.baptised)
      return request<PageResponse<Person>>(`/api/v1/members/search?${qs.toString()}`, {}, PEOPLE_API_BASE)
    }
    if (params?.page !== undefined) qs.set('page', params.page.toString())
    if (params?.size !== undefined) qs.set('size', params.size.toString())
    if (params?.search) qs.set('search', params.search)
    if (params?.position) qs.set('position', params.position)
    if (params?.sort) qs.set('sort', params.sort)
    if (params?.baptised) qs.set('baptised', params.baptised)
    const query = qs.toString() ? `?${qs.toString()}` : ''
    return request<PageResponse<Person>>(`/api/v1/members${query}`, {}, PEOPLE_API_BASE)
  },
  search(query: string, page?: number, size?: number) {
    const qs = new URLSearchParams()
    qs.set('query', query)
    if (page !== undefined) qs.set('page', page.toString())
    if (size !== undefined) qs.set('size', size.toString())
    return request<PageResponse<Person>>(`/api/v1/members/search?${qs.toString()}`, {}, PEOPLE_API_BASE)
  },
  get(id: string) {
    return request<Person>(`/api/v1/members/${id}`, {}, PEOPLE_API_BASE)
  },
  getDirectory(id: string | number) {
    return request<MemberDirectoryResponse>(`/api/v1/members/${id}/directory`, {}, PEOPLE_API_BASE)
  },
  getDirectoryByUser(userId: string | number) {
    return request<AccountDirectoryResponse>(
      `/api/v1/members/directory/by-user/${userId}`, {}, PEOPLE_API_BASE)
  },
  create(data: Partial<Person>) {
    return request<MemberCreateResponse>('/api/v1/members', { method: 'POST', body: JSON.stringify(data) }, PEOPLE_API_BASE)
  },
  retryCredential(id: string | number) {
    return request<CredentialStatusResponse>(
      `/api/v1/members/${id}/credentials/retry`,
      { method: 'POST' },
      PEOPLE_API_BASE,
    )
  },
  update(id: string, data: Partial<Person>) {
    return request<Person>(`/api/v1/members/${id}`, { method: 'PUT', body: JSON.stringify(data) }, PEOPLE_API_BASE)
  },
  delete(id: string) {
    return request(`/api/v1/members/${id}`, { method: 'DELETE' }, PEOPLE_API_BASE)
  },
  makeChurchAdmin(id: string) {
    return request<boolean>(`/api/v1/church-admin/${id}`, { method: 'PUT' }, PEOPLE_API_BASE)
  },
  hasChurchAdmin(churchId: number) {
    return request<boolean>(`/api/v1/church-admin/${churchId}`, {}, PEOPLE_API_BASE)
  },
}

// ─── Backend DTO types ───

interface PastorResponse {
  id: number
  firstName: string
  middleName?: string
  lastName: string
  emailAddress?: string
  tel?: string
  gender?: string
  pastorRole?: { id: number; name: string } | null
  church?: { id: number; name: string } | null
}

interface ElderResponse {
  id: number
  userId?: number
  roleAuditProvenance?: string
  firstName: string
  middleName?: string
  lastName: string
  emailAddress?: string
  tel?: string
  gender?: string
  pastorRole?: { id: number; name: string } | null
  church?: { id: number; name: string } | null
}

export interface DeaconResponse {
  id: number
  userId?: number
  roleAuditProvenance?: string
  firstName: string
  middleName?: string
  lastName: string
  emailAddress?: string
  tel?: string
  gender?: string
  pastorRole?: { id: number; name: string } | null
  church?: { id: number; name: string } | null
}

interface SpringPage<T> {
  content: T[]
  totalPages: number
  totalElements: number
  size: number
  number: number
}

function mapPastorToPerson(p: PastorResponse): Person {
  return {
    id: p.id,
    userId: '',
    firstName: p.firstName, middleName: p.middleName, lastName: p.lastName,
    dateOfBirth: '', address: '',
    gender: p.gender === 'M' ? 'Male' : p.gender === 'F' ? 'Female' : (p.gender || ''),
    phoneNumber: p.tel || '', email: p.emailAddress,
    church: p.church ? { id: p.church.id, name: p.church.name, address: '' } : undefined,
    position: p.pastorRole?.name || '',
    pastorRoleId: p.pastorRole?.id,
    tel: p.tel || '',
    emailAddress: p.emailAddress,
    isBaptised: false,
  }
}

function mapElderToPerson(p: ElderResponse): Person {
  return {
    id: p.id,
    userId: p.userId != null ? String(p.userId) : '',
    roleAuditProvenance: p.roleAuditProvenance,
    firstName: p.firstName, middleName: p.middleName, lastName: p.lastName,
    dateOfBirth: '', address: '',
    gender: p.gender === 'M' ? 'Male' : p.gender === 'F' ? 'Female' : (p.gender || ''),
    phoneNumber: p.tel || '', email: p.emailAddress,
    church: p.church ? { id: p.church.id, name: p.church.name, address: '' } : undefined,
    position: p.pastorRole?.name || '',
    pastorRoleId: p.pastorRole?.id,
    tel: p.tel || '',
    emailAddress: p.emailAddress,
    isBaptised: false,
  }
}

export function mapDeaconToPerson(p: DeaconResponse): Person {
  return {
    id: p.id,
    userId: p.userId != null ? String(p.userId) : '',
    roleAuditProvenance: p.roleAuditProvenance,
    firstName: p.firstName, middleName: p.middleName, lastName: p.lastName,
    dateOfBirth: '', address: '',
    gender: p.gender === 'M' ? 'Male' : p.gender === 'F' ? 'Female' : (p.gender || ''),
    phoneNumber: p.tel || '', email: p.emailAddress,
    church: p.church ? { id: p.church.id, name: p.church.name, address: '' } : undefined,
    position: p.pastorRole?.name || '',
    pastorRoleId: p.pastorRole?.id,
    tel: p.tel || '',
    emailAddress: p.emailAddress,
    isBaptised: false,
  }
}

function toPersonRequest(data: Partial<Person> & { pastorRoleId?: number }): Record<string, unknown> {
  return {
    firstName: data.firstName, lastName: data.lastName, middleName: data.middleName,
    emailAddress: data.email || data.emailAddress,
    pastorRoleId: data.pastorRoleId ?? undefined,
    tel: data.phoneNumber || data.tel,
    churchId: data.church?.id ? Number(data.church.id) : null,
    gender: data.gender === 'Male' ? 'M' : data.gender === 'Female' ? 'F' : data.gender || undefined,
  }
}

function toPastorRequest(data: { memberId: number; pastorRoleId: number; churchId: number }): Record<string, unknown> {
  return { memberId: data.memberId, pastorRoleId: data.pastorRoleId, churchId: data.churchId }
}

// ─── Pastors ───

/** Pastor endpoints (pastor-service, `PEOPLE_API_BASE`). */
export const pastorsApi = {
  async list(page = 0, size = 100) { const res = await request<SpringPage<PastorResponse>>(`/api/v1/pastors?page=${page}&size=${size}`, {}, CHURCH_API_BASE); return res.error ? { error: res.error } : { data: (res.data?.content || []).map(mapPastorToPerson) } },
  async get(id: string) { const res = await request<PastorResponse>(`/api/v1/pastors/${id}`, {}, CHURCH_API_BASE); return res.error ? { error: res.error } : { data: res.data ? mapPastorToPerson(res.data) : undefined } },
  async create(data: { memberId: number; pastorRoleId: number; churchId: number }) { const body = JSON.stringify(toPastorRequest(data)); const res = await request<PastorResponse>('/api/v1/pastors', { method: 'POST', body }, CHURCH_API_BASE); return res.error ? { error: res.error } : { data: res.data ? mapPastorToPerson(res.data) : undefined } },
  async update(id: string, data: { memberId: number; pastorRoleId: number; churchId: number }) { const body = JSON.stringify(toPastorRequest(data)); const res = await request<PastorResponse>(`/api/v1/pastors/${id}`, { method: 'PUT', body }, CHURCH_API_BASE); return res.error ? { error: res.error } : { data: res.data ? mapPastorToPerson(res.data) : undefined } },
  async delete(id: string) { return request(`/api/v1/pastors/${id}`, { method: 'DELETE' }, CHURCH_API_BASE) },
}

// ─── Elders ───

/** Elder endpoints (elder-service, `PEOPLE_API_BASE`). */
export const eldersApi = {
  async list() {
    const res = await request<SpringPage<ElderResponse>>('/api/v1/elders', {}, CHURCH_API_BASE)
    return res.error ? { error: res.error } : { data: (res.data?.content || []).map(mapElderToPerson) }
  },
  async get(id: string) {
    const res = await request<ElderResponse>(`/api/v1/elders/${id}`, {}, CHURCH_API_BASE)
    return res.error ? { error: res.error } : { data: res.data ? mapElderToPerson(res.data) : undefined }
  },
  async create(data: { memberId: number }) {
    const body = JSON.stringify({ memberId: data.memberId })
    const res = await request<ElderResponse>('/api/v1/elders', { method: 'POST', body }, CHURCH_API_BASE)
    return res.error ? { error: res.error } : { data: res.data ? mapElderToPerson(res.data) : undefined }
  },
  async update(id: string, data: Partial<Person>) {
    const body = JSON.stringify(toPersonRequest(data))
    const res = await request<ElderResponse>(`/api/v1/elders/${id}`, { method: 'PUT', body }, CHURCH_API_BASE)
    return res.error ? { error: res.error } : { data: res.data ? mapElderToPerson(res.data) : undefined }
  },
  async delete(id: string) {
    return request(`/api/v1/elders/${id}`, { method: 'DELETE' }, CHURCH_API_BASE)
  },
}

// ─── Deacons ───

/** Deacon endpoints (deacon-service, `PEOPLE_API_BASE`). */
export const deaconsApi = {
  async list() { const res = await request<SpringPage<DeaconResponse>>('/api/v1/deacons', {}, CHURCH_API_BASE); return res.error ? { error: res.error } : { data: (res.data?.content || []).map(mapDeaconToPerson) } },
  async get(id: string) { const res = await request<DeaconResponse>(`/api/v1/deacons/${id}`, {}, CHURCH_API_BASE); return res.error ? { error: res.error } : { data: res.data ? mapDeaconToPerson(res.data) : undefined } },
  async create(data: { memberId: number }) { const body = JSON.stringify({ memberId: data.memberId }); const res = await request<DeaconResponse>('/api/v1/deacons', { method: 'POST', body }, CHURCH_API_BASE); return res.error ? { error: res.error } : { data: res.data ? mapDeaconToPerson(res.data) : undefined } },
  async update(id: string, data: Partial<Person>) { const body = JSON.stringify(toPersonRequest(data)); const res = await request<DeaconResponse>(`/api/v1/deacons/${id}`, { method: 'PUT', body }, CHURCH_API_BASE); return res.error ? { error: res.error } : { data: res.data ? mapDeaconToPerson(res.data) : undefined } },
  async delete(id: string) { return request(`/api/v1/deacons/${id}`, { method: 'DELETE' }, CHURCH_API_BASE) },
  search(query: string, page?: number, size?: number) {
    const qs = new URLSearchParams()
    qs.set('query', query)
    if (page !== undefined) qs.set('page', page.toString())
    if (size !== undefined) qs.set('size', size.toString())
    return request<SpringPage<DeaconResponse>>(`/api/v1/deacons/search?${qs.toString()}`, {}, CHURCH_API_BASE)
  },
}

// ─── Pastor Roles ───

interface PastorRole {
  id: number
  name: string
}

/** Pastor role lookup endpoints (`PEOPLE_API_BASE`). */
export const pastorRolesApi = {
  async list() { const res = await request<SpringPage<PastorRole>>('/api/v1/pastor-roles', {}, CHURCH_API_BASE); return res.error ? { error: res.error } : { data: res.data?.content || [] } },
  get(id: number) { return request<PastorRole>(`/api/v1/pastor-roles/${id}`, {}, CHURCH_API_BASE) },
}

// ─── Contributions (contribution-service) ───

/** Contribution endpoints (contribution-service, `CONTRIBUTION_API_BASE`). */
export const contributionApi = {
  listRequests(params?: { churchId?: string }) {
    const query = params?.churchId ? `?churchId=${params.churchId}` : ''
    return request(`/api/v1/contribution-requests${query}`, {}, CONTRIBUTION_API_BASE)
  },
  getRequest(id: string) {
    return request<{ id: string }>(`/api/v1/contribution-requests/${id}`, {}, CONTRIBUTION_API_BASE)
  },
  createRequest(data: Record<string, unknown>) {
    return request('/api/v1/contribution-requests', { method: 'POST', body: JSON.stringify(data) }, CONTRIBUTION_API_BASE)
  },
  listContributions(params?: { churchId?: string }) {
    const query = params?.churchId ? `?churchId=${params.churchId}` : ''
    return request(`/api/v1/contributions${query}`, {}, CONTRIBUTION_API_BASE)
  },
  recordContribution(data: Record<string, unknown>) {
    return request('/api/v1/contributions', { method: 'POST', body: JSON.stringify(data) }, CONTRIBUTION_API_BASE)
  },
}

// ─── Announcements (announcement-service) ───

/** Announcement & event endpoints (announcement-service, `ANNOUNCEMENT_API_BASE`). */
export const announcementApi = {
  list() {
    return request<SpringPage<Record<string, unknown>>>('/api/v1/announcements', {}, ANNOUNCEMENT_API_BASE)
      .then((res) => res.error ? { error: res.error } : { data: res.data?.content || [] })
  },
  get(id: string) {
    return request<{ id: string }>(`/api/v1/announcements/${id}`, {}, ANNOUNCEMENT_API_BASE)
  },
  create(data: Record<string, unknown>) {
    return request('/api/v1/announcements', { method: 'POST', body: JSON.stringify(data) }, ANNOUNCEMENT_API_BASE)
  },
  update(id: string, data: Record<string, unknown>) {
    return request(`/api/v1/announcements/${id}`, { method: 'PUT', body: JSON.stringify(data) }, ANNOUNCEMENT_API_BASE)
  },
  delete(id: string) {
    return request(`/api/v1/announcements/${id}`, { method: 'DELETE' }, ANNOUNCEMENT_API_BASE)
  },
  acknowledge(id: string) {
    return request(`/api/v1/announcements/${id}/acknowledgments`, { method: 'POST' }, ANNOUNCEMENT_API_BASE)
  },
  listEvents() {
    return request('/api/v1/events', {}, ANNOUNCEMENT_API_BASE)
  },
  createEvent(data: Record<string, unknown>) {
    return request('/api/v1/events', { method: 'POST', body: JSON.stringify(data) }, ANNOUNCEMENT_API_BASE)
  },
  updateEvent(id: string, data: Record<string, unknown>) {
    return request(`/api/v1/events/${id}`, { method: 'PUT', body: JSON.stringify(data) }, ANNOUNCEMENT_API_BASE)
  },
  deleteEvent(id: string) {
    return request(`/api/v1/events/${id}`, { method: 'DELETE' }, ANNOUNCEMENT_API_BASE)
  },
}

// ─── Media (media-service) ───

/** Media upload endpoints (media-service, `MEDIA_API_BASE`). */
export const mediaApi = {
  listSermons() {
    return request('/api/v1/sermons', {}, MEDIA_API_BASE)
  },
  getSermon(id: string) {
    return request<{ id: string }>(`/api/v1/sermons/${id}`, {}, MEDIA_API_BASE)
  },
  createSermon(data: Record<string, unknown>) {
    return request('/api/v1/sermons', { method: 'POST', body: JSON.stringify(data) }, MEDIA_API_BASE)
  },
  publishSermon(id: string) {
    return request(`/api/v1/sermons/${id}/publish`, { method: 'POST' }, MEDIA_API_BASE)
  },
  listMediaAssets() {
    return request('/api/v1/media-assets', {}, MEDIA_API_BASE)
  },
  uploadMediaAsset(data: Record<string, unknown>) {
    return request('/api/v1/media-assets', { method: 'POST', body: JSON.stringify(data) }, MEDIA_API_BASE)
  },
}

// ─── Messaging (messaging-service) ───

/** Messaging endpoints (messaging-service, `MESSAGING_API_BASE`). */
export const messagingApi = {
  listConversations(userId: string) {
    return request(`/api/v1/users/${userId}/conversations`, {}, MESSAGING_API_BASE)
  },
  getMessages(conversationId: string) {
    return request(`/api/v1/conversations/${conversationId}/messages`, {}, MESSAGING_API_BASE)
  },
  sendMessage(conversationId: string, data: Record<string, unknown>) {
    return request(`/api/v1/conversations/${conversationId}/messages`, { method: 'POST', body: JSON.stringify(data) }, MESSAGING_API_BASE)
  },
  createConversation(data: Record<string, unknown>) {
    return request('/api/v1/conversations', { method: 'POST', body: JSON.stringify(data) }, MESSAGING_API_BASE)
  },
}

// ─── Notifications (notification-service) ───

/** Notification template endpoints (notification-service, `NOTIFICATION_API_BASE`). */
export const notificationApi = {
  listTemplates() {
    return request('/api/v1/notifications/templates', {}, NOTIFICATION_API_BASE)
  },
}

// ─── Audit (auth) ───

export interface AuditLogEntry {
  id: string
  occurredAt: string
  actorUserId?: number | string | null
  actorUsername?: string | null
  action: string
  resourceType: string
  resourceId?: string | null
  outcome: 'SUCCESS' | 'DENIED' | 'FAILURE' | string
  reasonCode?: string | null
  correlationId: string
  ipAddress?: string | null
  userAgent?: string | null
  beforeJson?: string | null
  afterJson?: string | null
}

export interface AuditLogPage {
  content: AuditLogEntry[]
  totalElements?: number
  totalPages?: number
  number?: number
  size?: number
}

export interface AuditLogQuery {
  /** Zero-based Spring page number (server convention). */
  page?: number
  size?: number
  action?: string
  /** Actor username. */
  actor?: string
  /** Numeric actor id; the auth service filters these separately from the username. */
  actorUserId?: number
  targetUserId?: number
  correlationId?: string
}

/**
 * One auth audit read. `page` is the server's zero-based Spring page; use
 * `auditApi.listEvents` for the portal's one-based display page.
 */
function listAuditLogs(params?: AuditLogQuery) {
  const qs = new URLSearchParams()
  if (params?.page !== undefined) qs.set('page', String(Math.max(0, params.page)))
  if (params?.size !== undefined) qs.set('size', String(Math.max(1, params.size)))
  if (params?.action) qs.set('action', params.action)
  if (params?.actor) qs.set('actor', params.actor)
  if (params?.actorUserId !== undefined && Number.isFinite(params.actorUserId)) {
    qs.set('actorUserId', String(params.actorUserId))
  }
  if (params?.targetUserId !== undefined) qs.set('targetUserId', String(params.targetUserId))
  if (params?.correlationId) qs.set('correlationId', params.correlationId)
  const q = qs.toString() ? `?${qs}` : ''
  return request<AuditLogPage | AuditLogEntry[]>(`/api/v1/audit-logs${q}`, {}, AUTH_API_BASE)
}

export interface AuditEventsRequest {
  /** One-based display page. */
  page?: number
  size?: number
  action?: string
  /** Username filter, sent as `actor` (a digit-only username stays a username). */
  actor?: string
  /** Explicit numeric actor id, sent as `actorUserId`. */
  actorUserId?: number
}

export const auditApi = {
  /**
   * Auth audit read on the server's zero-based page. The name carries the
   * convention so it is not mixed up with the one-based `listEvents`.
   */
  listServerPage: listAuditLogs,
  /**
   * Portal audit read with a one-based display page, converted to the server's
   * zero-based page. The auth service owns /api/v1/audit-logs for the portal;
   * the ledger read API stays service-only until it can translate a verified
   * member session into AUDIT:READ plus church authorities. `actor` is always
   * the username filter; only an explicit `actorUserId` is sent as an id.
   */
  listEvents(params?: AuditEventsRequest) {
    const actor = params?.actor?.trim()
    return listAuditLogs({
      page: params?.page === undefined ? undefined : Math.max(params.page - 1, 0),
      size: params?.size,
      action: params?.action,
      ...(actor ? { actor } : {}),
      ...(params?.actorUserId === undefined ? {} : { actorUserId: params.actorUserId }),
    })
  },
}

// ─── Payments (payment-service) ───

export const paymentApi = {
  initialize(data: Record<string, unknown>) {
    return request('/api/v1/payments/initialize', { method: 'POST', body: JSON.stringify(data) }, PAYMENT_API_BASE)
  },
  getStatus(reference: string) {
    return request<{ status: string }>(`/api/v1/payments/${reference}`, {}, PAYMENT_API_BASE)
  },
}

// ─── Workflow (workflow-service) ───

export const workflowApi = {
  getPendingTasks() {
    return request('/api/v1/workflows/tasks/my-pending', {}, WORKFLOW_API_BASE)
  },
  startWorkflow(data: Record<string, unknown>) {
    return request('/api/v1/workflows/start', { method: 'POST', body: JSON.stringify(data) }, WORKFLOW_API_BASE)
  },
  takeAction(stepId: string, data: Record<string, unknown>) {
    return request(`/api/v1/workflows/steps/${stepId}/action`, { method: 'POST', body: JSON.stringify(data) }, WORKFLOW_API_BASE)
  },
}
