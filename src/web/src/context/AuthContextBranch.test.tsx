import { describe, it, expect, vi, beforeEach } from 'vitest'
import { renderHook, act } from '@testing-library/react'
import type { ReactNode } from 'react'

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

beforeEach(() => {
  vi.clearAllMocks()
  localStorage.clear()
  mockGetMyPermissions.mockResolvedValue({ data: { permissions: [] } })
  delete (window as any).location
  ;(window as any).location = { reload: vi.fn(), href: '' }
})

describe('AuthContext branch lines', () => {
  it('uses empty list when permission body holds no array', async () => {
    localStorage.setItem('accessToken', makeToken({ sub: 'u' }))
    mockGetMyPermissions.mockResolvedValue({ data: { roles: ['ADMIN'] } })
    const { result } = renderHook(() => useAuth(), { wrapper })
    await act(async () => { await result.current.refreshPermissions() })
    expect(result.current.user?.permissions).toEqual([])
  })

  it('keeps array permissions from object body', async () => {
    localStorage.setItem('accessToken', makeToken({ sub: 'u' }))
    mockGetMyPermissions.mockResolvedValue({ data: { permissions: ['profile:read'] } })
    const { result } = renderHook(() => useAuth(), { wrapper })
    await act(async () => { await result.current.refreshPermissions() })
    expect(result.current.hasPermission('profile:read')).toBe(true)
  })

  it('skips reload when login passes reload false', async () => {
    const token = makeToken({ sub: 'u' })
    mockMutateAsyncLogin.mockResolvedValue({ accessToken: token, refreshToken: 'rt' })
    const { result } = renderHook(() => useAuth(), { wrapper })
    let err: string | null = 'unset'
    await act(async () => { err = await result.current.login('u', 'p', { reload: false }) })
    expect(err).toBeNull()
    expect(result.current.user?.username).toBe('u')
    expect((window as any).location.reload).not.toHaveBeenCalled()
  })

  it('reloads when login passes reload true', async () => {
    const token = makeToken({ sub: 'u' })
    mockMutateAsyncLogin.mockResolvedValue({ accessToken: token, refreshToken: 'rt' })
    const { result } = renderHook(() => useAuth(), { wrapper })
    await act(async () => { await result.current.login('u', 'p', { reload: true }) })
    expect((window as any).location.reload).toHaveBeenCalled()
  })

  it('refreshSession fails when rotated token cannot parse', async () => {
    const { result } = renderHook(() => useAuth(), { wrapper })
    localStorage.setItem('refreshToken', 'rt')
    mockRefreshToken.mockResolvedValueOnce({ data: { accessToken: 'not-a-jwt', refreshToken: 'rt2' } })
    await act(async () => {
      expect(await result.current.refreshSession()).toBe(false)
    })
  })

  it('refreshSession wins when rotated token parses clean', async () => {
    const { result } = renderHook(() => useAuth(), { wrapper })
    localStorage.setItem('refreshToken', 'rt')
    mockRefreshToken.mockResolvedValueOnce({
      data: { accessToken: makeToken({ sub: 'u' }), refreshToken: 'rt2' },
    })
    await act(async () => {
      expect(await result.current.refreshSession()).toBe(true)
    })
  })

  it('refreshSession fails when rotation stores no access token', async () => {
    const { result } = renderHook(() => useAuth(), { wrapper })
    localStorage.setItem('refreshToken', 'rt')
    mockRefreshToken.mockResolvedValueOnce({ data: { refreshToken: 'rt2' } })
    await act(async () => {
      expect(await result.current.refreshSession()).toBe(false)
    })
    expect(result.current.user).toBeNull()
  })
})
