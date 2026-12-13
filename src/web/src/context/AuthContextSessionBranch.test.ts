import { describe, it, expect, beforeEach } from 'vitest'
import { parseToken, persistTokens } from './AuthContextSession'

function makeToken(payload: Record<string, unknown>): string {
  const header = btoa(JSON.stringify({ alg: 'HS256', typ: 'JWT' }))
  const body = btoa(JSON.stringify(payload))
  return `${header}.${body}.sig`
}

describe('AuthContextSession user id branch', () => {
  it('keeps numeric uid as userId', () => {
    const user = parseToken(makeToken({ sub: 'u', uid: 7 }))
    expect(user?.userId).toBe(7)
  })

  it('leaves userId empty when uid is missing', () => {
    const user = parseToken(makeToken({ sub: 'u' }))
    expect(user?.username).toBe('u')
    expect(user?.userId).toBeUndefined()
  })

  it('leaves userId empty when uid is not numeric', () => {
    const user = parseToken(makeToken({ sub: 'u', uid: '7' }))
    expect(user?.userId).toBeUndefined()
  })
})

describe('persistTokens overwrite', () => {
  beforeEach(() => { localStorage.clear() })

  it('overwrites both keys on refresh success', () => {
    localStorage.setItem('accessToken', 'old-at')
    localStorage.setItem('refreshToken', 'old-rt')
    persistTokens({ accessToken: 'new-at', refreshToken: 'new-rt' })
    expect(localStorage.getItem('accessToken')).toBe('new-at')
    expect(localStorage.getItem('refreshToken')).toBe('new-rt')
  })

  it('removes the stored refresh key when the reply omits it', () => {
    localStorage.setItem('accessToken', 'old-at')
    localStorage.setItem('refreshToken', 'old-rt')
    persistTokens({ accessToken: 'new-at' })
    expect(localStorage.getItem('accessToken')).toBe('new-at')
    expect(localStorage.getItem('refreshToken')).toBeNull()
  })

  it('treats a reply with nothing new as login failure', () => {
    expect(() => persistTokens({})).toThrow('Login failed')
    expect(localStorage.getItem('accessToken')).toBeNull()
    expect(localStorage.getItem('refreshToken')).toBeNull()
  })
})
