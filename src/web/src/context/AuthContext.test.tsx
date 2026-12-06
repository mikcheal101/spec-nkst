import { describe, it, expect, vi, beforeEach } from 'vitest'
import { renderHook, act, waitFor } from '@testing-library/react'
import { StrictMode, type ReactNode } from 'react'

const mockMutateAsyncLogin = vi.fn()
const mockMutateAsyncLogout = vi.fn()
const mockGetMyPermissions = vi.fn()
const mockRefreshToken = vi.fn()

vi.mock('../hooks/useAuth', () => ({
  useLogin: () => ({ mutateAsync: mockMutateAsyncLogin }),
  useLogout: () => ({ mutateAsync: mockMutateAsyncLogout }),
}))
vi.mock('../services/api', () => ({
  authApi: {
    getMyPermissions: (...args: any[]) => mockGetMyPermissions(...args),
    refreshToken: (...args: any[]) => mockRefreshToken(...args),
  },
}))

import { AuthProvider, useAuth } from './AuthContext'

function makeToken(payload: Record<string, unknown>): string {
  const header = btoa(JSON.stringify({ alg: 'HS256', typ: 'JWT' }))
  const body = btoa(JSON.stringify(payload))
  return `${header}.${body}.sig`
}

function wrapper({ children }: { children: ReactNode }) {
  return <AuthProvider>{children}</AuthProvider>
}

function strictWrapper({ children }: { children: ReactNode }) {
  return <StrictMode><AuthProvider>{children}</AuthProvider></StrictMode>
}

function deferred<T>() {
  let resolve!: (value: T) => void
  let reject!: (reason?: unknown) => void
  const promise = new Promise<T>((res, rej) => { resolve = res; reject = rej })
  return { promise, resolve, reject }
}

beforeEach(() => {
  vi.clearAllMocks()
  mockGetMyPermissions.mockResolvedValue({ data: { permissions: [] } })
  localStorage.clear()
  delete (window as any).location
  ;(window as any).location = { reload: vi.fn(), href: '' }
})

describe('useAuth', () => {
  it('throws when used outside AuthProvider', () => {
    expect(() => renderHook(() => useAuth())).toThrow(
      'useAuth must be used within AuthProvider',
    )
  })
})

describe('AuthProvider user', () => {
  it('provides user parsed from JWT in localStorage and refreshes effective permissions', async () => {
    const token = makeToken({ sub: 'testuser', churchId: '1', permissions: ['read'], roles: ['ADMIN'] })
    localStorage.setItem('accessToken', token)
    mockGetMyPermissions.mockResolvedValueOnce({ data: { permissions: ['MEMBERS:READ', 'CAN_UPDATE_MEMBERS'] } })

    const { result } = renderHook(() => useAuth(), { wrapper })

    await waitFor(() => expect(result.current.user?.permissions).toEqual(['MEMBERS:READ', 'MEMBERS:UPDATE']))
    expect(result.current.user?.username).toBe('testuser')
  })

  it('provides null user when no token', () => {
    const { result } = renderHook(() => useAuth(), { wrapper })
    expect(result.current.user).toBeNull()
  })

  it('handles invalid JWT token gracefully', () => {
    localStorage.setItem('accessToken', 'not-a-valid-token')
    const { result } = renderHook(() => useAuth(), { wrapper })
    expect(result.current.user).toBeNull()
  })
})

describe('parseToken variations', () => {
  it('handles sub field', () => {
    localStorage.setItem('accessToken', makeToken({ sub: 'alice', permissions: [], roles: [] }))
    const { result } = renderHook(() => useAuth(), { wrapper })
    expect(result.current.user!.username).toBe('alice')
  })

  it('handles username field fallback', () => {
    localStorage.setItem('accessToken', makeToken({ username: 'bob', permissions: [], roles: [] }))
    const { result } = renderHook(() => useAuth(), { wrapper })
    expect(result.current.user!.username).toBe('bob')
  })

  it('handles authorities fallback for permissions', () => {
    localStorage.setItem('accessToken', makeToken({ sub: 'u', authorities: ['write'], roles: [] }))
    const { result } = renderHook(() => useAuth(), { wrapper })
    expect(result.current.user!.permissions).toEqual(['write'])
  })

  it('handles singular role fallback', () => {
    localStorage.setItem('accessToken', makeToken({ sub: 'u', permissions: [], role: 'EDITOR' }))
    const { result } = renderHook(() => useAuth(), { wrapper })
    expect(result.current.user!.roles).toEqual(['EDITOR'])
  })

  it('defaults username to empty when neither sub nor username', () => {
    localStorage.setItem('accessToken', makeToken({ permissions: ['p'], roles: ['r'] }))
    const { result } = renderHook(() => useAuth(), { wrapper })
    expect(result.current.user!.username).toBe('')
  })

  it('defaults permissions to empty when neither permissions nor authorities', () => {
    localStorage.setItem('accessToken', makeToken({ sub: 'u', roles: ['r'] }))
    const { result } = renderHook(() => useAuth(), { wrapper })
    expect(result.current.user!.permissions).toEqual([])
  })

  it('defaults roles to empty when neither roles nor role', () => {
    localStorage.setItem('accessToken', makeToken({ sub: 'u', permissions: ['p'] }))
    const { result } = renderHook(() => useAuth(), { wrapper })
    expect(result.current.user!.roles).toEqual([])
  })

  it('derives roles from ROLE_ authorities when the token has no roles claim', () => {
    localStorage.setItem('accessToken', makeToken({
      sub: 'u',
      authorities: ['ROLE_CHURCH_ADMIN', 'MEMBERS:VIEW'],
    }))
    const { result } = renderHook(() => useAuth(), { wrapper })
    expect(result.current.user!.roles).toContain('CHURCH_ADMIN')
  })

  it('applies roles and userId from the effective-permissions endpoint', async () => {
    localStorage.setItem('accessToken', makeToken({ sub: 'u', authorities: ['MEMBERS:VIEW'] }))
    mockGetMyPermissions.mockResolvedValueOnce({
      data: { permissions: ['MEMBERS:VIEW'], roles: ['CHURCH_ADMIN'], userId: '42' },
    })

    const { result } = renderHook(() => useAuth(), { wrapper })

    await waitFor(() => expect(result.current.user?.roles).toContain('CHURCH_ADMIN'))
    expect(result.current.user?.userId).toBe(42)
  })

  it('parses phoneNumber from token', () => {
    localStorage.setItem('accessToken', makeToken({ sub: 'u', phoneNumber: '080123', permissions: [], roles: [] }))
    const { result } = renderHook(() => useAuth(), { wrapper })
    expect(result.current.user!.phoneNumber).toBe('080123')
  })
})

describe('login', () => {
  it('calls mutateAsync, persists tokens, and reloads on success', async () => {
    const accessToken = makeToken({ sub: 'u', permissions: [], roles: [] })
    mockMutateAsyncLogin.mockResolvedValueOnce({ accessToken, refreshToken: 'rt1' })

    const { result } = renderHook(() => useAuth(), { wrapper })

    let error: string | null = null
    await act(async () => {
      error = await result.current.login('user', 'pass')
    })

    expect(mockMutateAsyncLogin).toHaveBeenCalledWith({ username: 'user', password: 'pass' })
    expect(localStorage.getItem('accessToken')).toBe(accessToken)
    expect(localStorage.getItem('refreshToken')).toBe('rt1')
    expect(error).toBeNull()
    expect(window.location.reload).toHaveBeenCalled()
  })

  it('returns error message on failure', async () => {
    mockMutateAsyncLogin.mockRejectedValueOnce(new Error('Invalid credentials'))

    const { result } = renderHook(() => useAuth(), { wrapper })

    let error: string | null = null
    await act(async () => {
      error = await result.current.login('user', 'wrong')
    })

    expect(error).toBe('Invalid credentials')
  })

  it('returns generic message for non-Error rejection', async () => {
    mockMutateAsyncLogin.mockRejectedValueOnce('unknown')

    const { result } = renderHook(() => useAuth(), { wrapper })

    let error: string | null = null
    await act(async () => {
      error = await result.current.login('user', 'wrong')
    })

    expect(error).toBe('Login failed')
  })
})

describe('logout', () => {
  it('calls mutateAsync, clears tokens, redirects to /login', async () => {
    mockMutateAsyncLogout.mockResolvedValueOnce({})

    const { result } = renderHook(() => useAuth(), { wrapper })

    // Seed the session after mount so the boot-recovery effect does not rotate it.
    localStorage.setItem('accessToken', 'at')
    localStorage.setItem('refreshToken', 'rt')

    await act(async () => {
      await result.current.logout()
    })

    expect(mockMutateAsyncLogout).toHaveBeenCalledWith({ accessToken: 'at', refreshToken: 'rt' })
    expect(localStorage.getItem('accessToken')).toBeNull()
    expect(localStorage.getItem('refreshToken')).toBeNull()
    expect(window.location.href).toBe('/login')
  })

  it('clears tokens even when mutateAsync throws', async () => {
    localStorage.setItem('accessToken', 'at')
    localStorage.setItem('refreshToken', 'rt')
    mockMutateAsyncLogout.mockRejectedValueOnce(new Error('fail'))

    const { result } = renderHook(() => useAuth(), { wrapper })

    await act(async () => {
      await result.current.logout()
    })

    expect(localStorage.getItem('accessToken')).toBeNull()
    expect(localStorage.getItem('refreshToken')).toBeNull()
  })
})

describe('persistTokens', () => {
  it('handles token field fallback', async () => {
    mockMutateAsyncLogin.mockResolvedValueOnce({ token: 'tok1', refreshToken: 'rt1' })

    const { result } = renderHook(() => useAuth(), { wrapper })

    await act(async () => {
      await result.current.login('u', 'p')
    })

    expect(localStorage.getItem('accessToken')).toBe('tok1')
  })

  it('skips empty accessToken', async () => {
    mockMutateAsyncLogin.mockResolvedValueOnce({ accessToken: '', refreshToken: 'rt1' })

    const { result } = renderHook(() => useAuth(), { wrapper })

    await act(async () => {
      await result.current.login('u', 'p')
    })

    expect(localStorage.getItem('accessToken')).toBeNull()
    expect(localStorage.getItem('refreshToken')).toBe('rt1')
  })

  it('skips persist when login returns undefined', async () => {
    mockMutateAsyncLogin.mockResolvedValueOnce(undefined)

    const { result } = renderHook(() => useAuth(), { wrapper })

    await act(async () => {
      await result.current.login('u', 'p')
    })

    expect(localStorage.getItem('accessToken')).toBeNull()
    expect(localStorage.getItem('refreshToken')).toBeNull()
  })

  it('does not reload when parsed token is null after login', async () => {
    mockMutateAsyncLogin.mockResolvedValueOnce({ accessToken: 'invalid-junk', refreshToken: '' })

    const { result } = renderHook(() => useAuth(), { wrapper })

    await act(async () => {
      await result.current.login('u', 'p')
    })

    expect(window.location.reload).not.toHaveBeenCalled()
  })

  it('handles login with only refreshToken', async () => {
    mockMutateAsyncLogin.mockResolvedValueOnce({ refreshToken: 'rt1' })

    const { result } = renderHook(() => useAuth(), { wrapper })

    await act(async () => {
      await result.current.login('u', 'p')
    })

    expect(localStorage.getItem('accessToken')).toBeNull()
    expect(localStorage.getItem('refreshToken')).toBe('rt1')
  })

  it('skips empty refreshToken', async () => {
    mockMutateAsyncLogin.mockResolvedValueOnce({ accessToken: 'at', refreshToken: '' })

    const { result } = renderHook(() => useAuth(), { wrapper })

    await act(async () => {
      await result.current.login('u', 'p')
    })

    expect(localStorage.getItem('refreshToken')).toBeNull()
  })
})

describe('logout edge cases', () => {
  it('uses empty strings when localStorage is empty', async () => {
    mockMutateAsyncLogout.mockResolvedValueOnce({})

    const { result } = renderHook(() => useAuth(), { wrapper })

    await act(async () => {
      await result.current.logout()
    })

    expect(mockMutateAsyncLogout).toHaveBeenCalledWith({ accessToken: '', refreshToken: '' })
    expect(window.location.href).toBe('/login')
  })
})

describe('loading property', () => {
  it('is false with no stored session', () => {
    const { result } = renderHook(() => useAuth(), { wrapper })
    expect(result.current.loading).toBe(false)
    expect(result.current.user).toBeNull()
  })

  it('is false when a valid access token is stored (no boot refresh)', () => {
    localStorage.setItem('accessToken', makeToken({ sub: 'u' }))
    const { result } = renderHook(() => useAuth(), { wrapper })
    expect(result.current.loading).toBe(false)
    expect(mockRefreshToken).not.toHaveBeenCalled()
  })
})

describe('boot-time refresh recovery', () => {
  function expiredToken(): string {
    return makeToken({ sub: 'boot-user', exp: Math.floor(Date.now() / 1000) - 120 })
  }

  function freshToken(sub = 'boot-user'): string {
    return makeToken({ sub, exp: Math.floor(Date.now() / 1000) + 3600 })
  }

  it('expired access token + successful refresh hydrates the user and replaces tokens', async () => {
    localStorage.setItem('accessToken', expiredToken())
    localStorage.setItem('refreshToken', 'rt-boot')
    mockRefreshToken.mockResolvedValueOnce({
      data: { accessToken: freshToken(), refreshToken: 'rt-boot-2' },
    })

    const { result } = renderHook(() => useAuth(), { wrapper })

    await waitFor(() => expect(result.current.loading).toBe(false))
    expect(mockRefreshToken).toHaveBeenCalledTimes(1)
    expect(result.current.user?.username).toBe('boot-user')
    expect(localStorage.getItem('refreshToken')).toBe('rt-boot-2')
    const stored = localStorage.getItem('accessToken') ?? ''
    const payload = JSON.parse(atob(stored.split('.')[1]))
    expect(payload.exp * 1000).toBeGreaterThan(Date.now())
  })

  it('expired access token + failed refresh clears tokens and leaves user null', async () => {
    localStorage.setItem('accessToken', expiredToken())
    localStorage.setItem('refreshToken', 'rt-boot-bad')
    mockRefreshToken.mockResolvedValueOnce({ error: 'expired' })

    const { result } = renderHook(() => useAuth(), { wrapper })

    await waitFor(() => expect(result.current.loading).toBe(false))
    expect(result.current.user).toBeNull()
    expect(localStorage.getItem('accessToken')).toBeNull()
    expect(localStorage.getItem('refreshToken')).toBeNull()
  })

  it('missing access token + refresh token present attempts a refresh and hydrates', async () => {
    localStorage.setItem('refreshToken', 'rt-boot-only')
    mockRefreshToken.mockResolvedValueOnce({
      data: { accessToken: freshToken('only-refresh'), refreshToken: 'rt-boot-only-2' },
    })

    const { result } = renderHook(() => useAuth(), { wrapper })

    await waitFor(() => expect(result.current.loading).toBe(false))
    expect(mockRefreshToken).toHaveBeenCalledTimes(1)
    expect(result.current.user?.username).toBe('only-refresh')
  })

  it('performs exactly one boot refresh under StrictMode', async () => {
    localStorage.setItem('accessToken', expiredToken())
    localStorage.setItem('refreshToken', 'rt-boot-strict')
    const gate = deferred<{ data: { accessToken: string; refreshToken: string } }>()
    mockRefreshToken.mockReturnValueOnce(gate.promise)
    const { result } = renderHook(() => useAuth(), { wrapper: strictWrapper })
    // The effect must stay pending (loading) until the single refresh resolves.
    expect(result.current.loading).toBe(true)
    gate.resolve({ data: { accessToken: freshToken(), refreshToken: 'rt-boot-strict-2' } })
    await waitFor(() => expect(result.current.loading).toBe(false))
    expect(mockRefreshToken).toHaveBeenCalledTimes(1)
    expect(result.current.user?.username).toBe('boot-user')
  })
})

describe('permission refresh and session cutoff', () => {
  it('refreshSession fails when no refresh token is stored', async () => {
    const { result } = renderHook(() => useAuth(), { wrapper })
    await act(async () => {
      expect(await result.current.refreshSession()).toBe(false)
    })
    expect(mockRefreshToken).not.toHaveBeenCalled()
  })

  it('refreshSession fails when the refresh call errors or returns no data', async () => {
    const { result } = renderHook(() => useAuth(), { wrapper })
    // Seed after mount so the boot-recovery effect does not consume the mocks.
    localStorage.setItem('refreshToken', 'rt')

    mockRefreshToken.mockResolvedValueOnce({ error: 'expired' })
    await act(async () => {
      expect(await result.current.refreshSession()).toBe(false)
    })

    mockRefreshToken.mockResolvedValueOnce({ data: null })
    await act(async () => {
      expect(await result.current.refreshSession()).toBe(false)
    })
  })

  it('refreshSession fails closed when the rotated token cannot be parsed', async () => {
    const { result } = renderHook(() => useAuth(), { wrapper })
    localStorage.setItem('refreshToken', 'rt')
    mockRefreshToken.mockResolvedValueOnce({
      data: { accessToken: 'not-a-jwt', refreshToken: 'rt2' },
    })

    await act(async () => {
      expect(await result.current.refreshSession()).toBe(false)
    })
  })

  it('refreshSession returns the rotated gate state and handles a transport failure', async () => {
    const { result } = renderHook(() => useAuth(), { wrapper })
    localStorage.setItem('refreshToken', 'rt')
    const token = makeToken({
      sub: 'u',
      must_change_password: true,
      onboarding_required: false,
      onboarding_missing: [],
      cred_state: 'TEMPORARY',
      cred_epoch: 1,
      sec_state_v: 1,
    })
    mockRefreshToken.mockResolvedValueOnce({
      data: { accessToken: token, refreshToken: 'rt2' },
    })

    await act(async () => {
      expect(await result.current.refreshSession()).toBe(false)
    })
    expect(result.current.user?.username).toBe('u')

    mockRefreshToken.mockRejectedValueOnce(new Error('network down'))
    await act(async () => {
      expect(await result.current.refreshSession()).toBe(false)
    })
  })

  it('refreshPermissions normalizes canonical and legacy permission payloads', async () => {
    const token = makeToken({ sub: 'u', permissions: ['OLD'], roles: [] })
    localStorage.setItem('accessToken', token)
    mockGetMyPermissions.mockResolvedValueOnce({ data: ['CAN_READ_ROLES'] })
    const { result } = renderHook(() => useAuth(), { wrapper })
    await waitFor(() => expect(result.current.user?.permissions).toEqual(['ROLES:READ']))
    mockGetMyPermissions.mockResolvedValueOnce({ data: { permissions: ['SETTINGS:READ', 'CAN_UPDATE_SETTINGS'] } })
    await act(async () => { await result.current.refreshPermissions() })
    await waitFor(() => expect(result.current.user?.permissions).toEqual(['SETTINGS:READ', 'SETTINGS:UPDATE']))
  })

  it('handles auth:unauthorized by clearing tokens and redirecting to login', async () => {
    localStorage.setItem('accessToken', 'at')
    localStorage.setItem('refreshToken', 'rt')
    renderHook(() => useAuth(), { wrapper })
    act(() => { window.dispatchEvent(new Event('auth:unauthorized')) })
    expect(localStorage.getItem('accessToken')).toBeNull()
    expect(localStorage.getItem('refreshToken')).toBeNull()
    expect(window.location.href).toBe('/login')
  })
})
