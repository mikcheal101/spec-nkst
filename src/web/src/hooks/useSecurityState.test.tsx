import { describe, expect, it, vi, beforeEach } from 'vitest'
import { renderHook, act, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import type { ReactNode } from 'react'

vi.mock('../services/api', () => ({
  authApi: {
    firstLoginChangePassword: vi.fn(),
    resetUserCredential: vi.fn(),
    getOnboardingStatus: vi.fn(),
    updateOnboardingProfile: vi.fn(),
  },
}))

vi.mock('./useApi', () => ({
  unwrap: async (promise: Promise<any>) => {
    const response = await promise
    if (response?.error) throw new Error(response.error)
    return response?.data ?? response
  },
}))

import {
  oneTimeCredentialFrom,
  useFirstLoginChangePassword,
  useOnboardingStatus,
  useResetUserCredential,
  useSecurityState,
  useUpdateOnboardingProfile,
} from './useSecurityState'
import { authApi } from '../services/api'

const mock = authApi as any

function makeToken(payload: Record<string, unknown>): string {
  const header = btoa(JSON.stringify({ alg: 'HS256', typ: 'JWT' }))
  const body = btoa(JSON.stringify(payload))
  return `${header}.${body}.sig`
}

function wrapper({ children }: { children: ReactNode }) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
  return <QueryClientProvider client={client}>{children}</QueryClientProvider>
}

const activeClaims = {
  must_change_password: false,
  onboarding_required: false,
  onboarding_missing: [] as string[],
  cred_state: 'ACTIVE',
  cred_epoch: 2,
  sec_state_v: 1,
}

beforeEach(() => {
  vi.clearAllMocks()
  localStorage.clear()
})

describe('useSecurityState', () => {
  it('parses the current access token claims', () => {
    localStorage.setItem('accessToken', makeToken(activeClaims))
    const { result } = renderHook(() => useSecurityState())
    expect(result.current.gated).toBe(false)
    expect(result.current.state).toMatchObject({ mustChangePassword: false, credentialEpoch: 2 })
  })

  it('fails closed when no token is stored', () => {
    const { result } = renderHook(() => useSecurityState())
    expect(result.current).toMatchObject({ state: null, gated: true, issue: 'ABSENT' })
  })

  it('calls the first-login endpoint without a step-up token', async () => {
    mock.firstLoginChangePassword.mockResolvedValue({ data: { securityState: activeClaims } })
    const { result } = renderHook(() => useFirstLoginChangePassword(), { wrapper })
    await act(async () => {
      await result.current.mutateAsync({
        currentPassword: 'Temp!Passw0rd1',
        newPassword: 'New!Passw0rd2',
        confirmPassword: 'New!Passw0rd2',
      })
    })
    expect(mock.firstLoginChangePassword).toHaveBeenCalledWith({
      currentPassword: 'Temp!Passw0rd1',
      newPassword: 'New!Passw0rd2',
      confirmPassword: 'New!Passw0rd2',
    })
  })

  it('resets a credential and forwards the step-up token when present', async () => {
    mock.resetUserCredential.mockResolvedValue({
      data: {
        userId: 7,
        username: '0240000001',
        temporaryPassword: 'Temp!Passw0rd1',
        expiresAt: '2027-01-01T00:00:00Z',
        credentialStatus: 'ISSUED',
      },
    })
    const { result } = renderHook(() => useResetUserCredential(), { wrapper })
    await act(async () => {
      await result.current.mutateAsync({ userId: 7, stepUpToken: 'step-up' })
    })
    await waitFor(() => expect(mock.resetUserCredential).toHaveBeenCalledWith(7, 'step-up'))
  })

  it('loads onboarding status with an optional enabled flag', async () => {
    mock.getOnboardingStatus.mockResolvedValue({
      data: {
        onboardingRequired: true,
        passwordChangeRequired: true,
        profileRequired: true,
        missing: ['PASSWORD', 'PROFILE'],
        fullName: null,
        email: null,
        phoneNumber: null,
      },
    })
    const { result } = renderHook(() => useOnboardingStatus(), { wrapper })
    await waitFor(() => expect(result.current.isLoading).toBe(false))
    expect(result.current.data?.missing).toEqual(['PASSWORD', 'PROFILE'])

    const disabled = renderHook(() => useOnboardingStatus({ enabled: false }), { wrapper })
    expect(disabled.result.current.fetchStatus).toBe('idle')
  })

  it('updates the onboarding profile and refreshes the status cache', async () => {
    const client = new QueryClient({
      defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
    })
    const setSpy = vi.spyOn(client, 'setQueryData')
    const invalidateSpy = vi.spyOn(client, 'invalidateQueries')
    const localWrapper = ({ children }: { children: ReactNode }) => (
      <QueryClientProvider client={client}>{children}</QueryClientProvider>
    )
    const status = {
      onboardingRequired: false,
      passwordChangeRequired: false,
      profileRequired: false,
      missing: [],
      fullName: 'Ada',
      email: 'ada@example.org',
      phoneNumber: '08012345678',
    }
    mock.updateOnboardingProfile.mockResolvedValue({ data: status })
    const { result } = renderHook(() => useUpdateOnboardingProfile(), { wrapper: localWrapper })

    await act(async () => {
      await result.current.mutateAsync({
        fullName: 'Ada',
        email: 'ada@example.org',
        phoneNumber: '08012345678',
      })
    })

    expect(mock.updateOnboardingProfile).toHaveBeenCalledWith({
      fullName: 'Ada',
      email: 'ada@example.org',
      phoneNumber: '08012345678',
    })
    expect(setSpy).toHaveBeenCalledWith(['onboardingStatus'], status)
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['onboardingStatus'] })
  })
})

describe('oneTimeCredentialFrom', () => {
  it('returns the plaintext only when the provisioning response issued one', () => {
    expect(oneTimeCredentialFrom({
      id: '1',
      username: '0240000001',
      roles: [],
      status: 'ACTIVE',
      churchId: '1',
      permissions: [],
      oneTimePassword: 'Temp!Passw0rd1',
      credentialExpiresAt: '2027-01-01T00:00:00Z',
    })).toEqual({
      username: '0240000001',
      temporaryPassword: 'Temp!Passw0rd1',
      expiresAt: '2027-01-01T00:00:00Z',
    })
  })

  it('returns null for a replayed provision with no plaintext', () => {
    expect(oneTimeCredentialFrom({
      id: '1',
      username: '0240000001',
      roles: [],
      status: 'ACTIVE',
      churchId: '1',
      permissions: [],
      oneTimePassword: null,
    })).toBeNull()
    expect(oneTimeCredentialFrom(null)).toBeNull()
  })
})
