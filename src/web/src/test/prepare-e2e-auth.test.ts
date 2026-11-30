import { describe, expect, it } from 'vitest'
import {
  generatePassword,
  generateUsername,
  parseEnvFile,
  withGeneratedCredentials,
} from '../../scripts/prepare-e2e-auth.mjs'

describe('prepare-e2e-auth helpers', () => {
  it('replaces only generated credential keys and preserves other env settings', () => {
    const original = [
      '# local E2E settings',
      'PLAYWRIGHT_BASE_URL=http://127.0.0.1:3000',
      'E2E_AUTH_API_URL=http://127.0.0.1:81',
      'PROFILE_E2E_USERNAME="old-user"',
      'PROFILE_E2E_PASSWORD=old-secret',
    ].join('\n')

    const result = withGeneratedCredentials(original, 'new-user', 'p@ss-word_123')
    const parsed = parseEnvFile(result)

    expect(parsed.get('PLAYWRIGHT_BASE_URL')).toBe('http://127.0.0.1:3000')
    expect(parsed.get('E2E_AUTH_API_URL')).toBe('http://127.0.0.1:81')
    expect(parsed.get('PROFILE_E2E_USERNAME')).toBe('new-user')
    expect(parsed.get('PROFILE_E2E_PASSWORD')).toBe('p@ss-word_123')
    expect(result).not.toContain('old-user')
    expect(result).not.toContain('old-secret')
  })

  it('generates a numeric member identifier and a high-entropy password', () => {
    expect(generateUsername()).toMatch(/^0\d{11}$/)
    expect(generatePassword()).toMatch(/^[A-Za-z0-9_-]{32}$/)
    expect(generatePassword()).not.toBe(generatePassword())
  })
})
