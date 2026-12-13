import { describe, it, expect, vi, beforeEach } from 'vitest'
import { renderHook, waitFor } from '@testing-library/react'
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

function expiredToken(): string {
  return makeToken({ sub: 'boot-user', exp: Math.floor(Date.now() / 1000) - 120 })
}

beforeEach(() => {
  vi.clearAllMocks()
  localStorage.clear()
  mockGetMyPermissions.mockResolvedValue({ data: { permissions: [] } })
})

describe('boot-time rate limit', () => {
  it('expired access token plus 429 keeps stored tokens and leaves user null', async () => {
    localStorage.setItem('accessToken', expiredToken())
    localStorage.setItem('refreshToken', 'rt-boot-limited')
    mockRefreshToken.mockResolvedValueOnce({
      error: 'Too many requests. Please slow down.',
      errorMeta: { status: 429, retryAfter: '1' },
    })

    const { result } = renderHook(() => useAuth(), { wrapper })

    await waitFor(() => expect(result.current.loading).toBe(false))
    expect(mockRefreshToken).toHaveBeenCalledTimes(1)
    expect(result.current.user).toBeNull()
    expect(localStorage.getItem('accessToken')).not.toBeNull()
    expect(localStorage.getItem('refreshToken')).toBe('rt-boot-limited')
  })

  it('expired access token plus 401 still clears tokens fail-closed', async () => {
    localStorage.setItem('accessToken', expiredToken())
    localStorage.setItem('refreshToken', 'rt-boot-bad')
    mockRefreshToken.mockResolvedValueOnce({ error: 'expired' })

    const { result } = renderHook(() => useAuth(), { wrapper })

    await waitFor(() => expect(result.current.loading).toBe(false))
    expect(result.current.user).toBeNull()
    expect(localStorage.getItem('accessToken')).toBeNull()
    expect(localStorage.getItem('refreshToken')).toBeNull()
  })
})
