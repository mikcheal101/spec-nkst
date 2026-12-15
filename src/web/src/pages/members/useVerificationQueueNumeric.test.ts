import { describe, expect, it } from 'vitest'
import { resolveChurchId } from './useVerificationQueue'

describe('resolveChurchId numeric churchId (D2)', () => {
  it('coerces numeric tier id to string', () => {
    expect(resolveChurchId(10 as unknown as string)).toBe('10')
  })

  it('trims string tier id and falls back to stored/default otherwise', () => {
    expect(resolveChurchId('  7  ')).toBe('7')
    expect(resolveChurchId(null)).toBeTruthy()
  })
})
