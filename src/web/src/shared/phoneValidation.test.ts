import { describe, expect, it } from 'vitest'
import { normalizeEmailToNull } from './emailNormalize'
import { isValidPhone } from './phoneValidation'

describe('shared phone validation', () => {
  it('accepts plain digits', () => {
    expect(isValidPhone('08012345678')).toBe(true)
  })

  it('accepts international format with leading plus', () => {
    expect(isValidPhone('+2348012345678')).toBe(true)
  })

  it('accepts the minimum of 7 digits', () => {
    expect(isValidPhone('1234567')).toBe(true)
  })

  it('accepts the maximum of 15 digits', () => {
    expect(isValidPhone('123456789012345')).toBe(true)
  })

  it('strips spaces, dashes, and parentheses before checking', () => {
    expect(isValidPhone('(080) 123-4567')).toBe(true)
    expect(isValidPhone('+234 (801) 234-5678')).toBe(true)
  })

  it('rejects letters', () => {
    expect(isValidPhone('080abc1234')).toBe(false)
  })

  it('rejects blank input', () => {
    expect(isValidPhone('')).toBe(false)
    expect(isValidPhone('   ')).toBe(false)
  })

  it('rejects separators-only input that leaves nothing to check', () => {
    expect(isValidPhone(' - () ')).toBe(false)
  })

  it('rejects non-string input', () => {
    expect(isValidPhone(null)).toBe(false)
    expect(isValidPhone(undefined)).toBe(false)
  })

  it('rejects fewer than 7 digits', () => {
    expect(isValidPhone('123456')).toBe(false)
  })

  it('rejects more than 15 digits', () => {
    expect(isValidPhone('1234567890123456')).toBe(false)
  })

  it('rejects a second plus sign', () => {
    expect(isValidPhone('++1234567')).toBe(false)
    expect(isValidPhone('+123+4567')).toBe(false)
  })
})

describe('shared email normalize', () => {
  it('maps blank input to null', () => {
    expect(normalizeEmailToNull('')).toBeNull()
    expect(normalizeEmailToNull('   ')).toBeNull()
  })

  it('maps nullish input to null', () => {
    expect(normalizeEmailToNull(null)).toBeNull()
    expect(normalizeEmailToNull(undefined)).toBeNull()
  })

  it('trims surrounding whitespace', () => {
    expect(normalizeEmailToNull('  ada@example.com  ')).toBe('ada@example.com')
  })

  it('passes a plain address through unchanged', () => {
    expect(normalizeEmailToNull('ada@example.com')).toBe('ada@example.com')
  })
})
