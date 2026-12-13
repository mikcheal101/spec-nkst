import { describe, it, expect } from 'vitest'
import { parseToken } from './AuthContextSession'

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
