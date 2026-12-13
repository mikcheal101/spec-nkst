import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { renderHook } from '@testing-library/react'
import { oneTimeCredentialFrom, useSecurityState } from './useSecurityState'

function makeToken(payload: Record<string, unknown>): string {
  const header = btoa(JSON.stringify({ alg: 'HS256', typ: 'JWT' }))
  const body = btoa(JSON.stringify(payload))
  return `${header}.${body}.sig`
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

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('useSecurityState branch lines', () => {
  it('reads stored token when storage exists', () => {
    localStorage.setItem('accessToken', makeToken(activeClaims))
    const { result } = renderHook(() => useSecurityState())
    expect(result.current.gated).toBe(false)
  })

  it('fails closed when storage is absent', () => {
    vi.stubGlobal('localStorage', undefined)
    const { result } = renderHook(() => useSecurityState())
    expect(result.current.state).toBeNull()
    expect(result.current.gated).toBe(true)
  })
})

describe('oneTimeCredentialFrom expiry branch', () => {
  it('keeps expiry when provision holds it', () => {
    const out = oneTimeCredentialFrom({
      id: '1',
      username: '0240000001',
      roles: [],
      status: 'ACTIVE',
      churchId: '1',
      permissions: [],
      oneTimePassword: 'Temp!Passw0rd1',
      credentialExpiresAt: '2027-01-01T00:00:00Z',
    } as any)
    expect(out?.expiresAt).toBe('2027-01-01T00:00:00Z')
  })

  it('falls back to empty expiry when provision lacks it', () => {
    const out = oneTimeCredentialFrom({
      id: '1',
      username: '0240000001',
      roles: [],
      status: 'ACTIVE',
      churchId: '1',
      permissions: [],
      oneTimePassword: 'Temp!Passw0rd1',
    } as any)
    expect(out?.expiresAt).toBe('')
  })
})
