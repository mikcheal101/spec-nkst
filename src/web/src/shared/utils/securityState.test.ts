import {
  parseAccessTokenSecurityState,
  parseSecurityState,
  parseSignInSecurityState,
} from './securityState'

function tokenWith(payload: Record<string, unknown>): string {
  return [
    btoa(JSON.stringify({ alg: 'HS256', typ: 'JWT' })),
    btoa(JSON.stringify(payload)),
    'signature',
  ].join('.')
}

function validClaims(overrides: Record<string, unknown> = {}) {
  return {
    must_change_password: false,
    onboarding_required: false,
    onboarding_missing: [],
    cred_state: 'ACTIVE',
    cred_epoch: 4,
    sec_state_v: 1,
    ...overrides,
  }
}

describe('parseSecurityState', () => {
  it('parses a complete active claim set', () => {
    const parsed = parseSecurityState(validClaims())

    expect(parsed.gated).toBe(false)
    expect(parsed.state).toEqual({
      mustChangePassword: false,
      onboardingRequired: false,
      onboardingMissing: [],
      credentialState: 'ACTIVE',
      credentialEpoch: 4,
    })
  })

  it('gates a token with no security claims as absent', () => {
    expect(parseSecurityState({})).toEqual({ state: null, gated: true, issue: 'ABSENT' })
    expect(parseSecurityState(null)).toEqual({ state: null, gated: true, issue: 'ABSENT' })
  })

  it('gates a missing or unsupported schema version', () => {
    const missing = validClaims()
    delete (missing as Record<string, unknown>).sec_state_v
    expect(parseSecurityState(missing).issue).toBe('MALFORMED')

    expect(parseSecurityState(validClaims({ sec_state_v: 2 })).issue).toBe('UNSUPPORTED_VERSION')
  })

  it('gates partial and malformed claims instead of assuming active', () => {
    const partial = validClaims()
    delete (partial as Record<string, unknown>).cred_epoch
    expect(parseSecurityState(partial)).toMatchObject({ state: null, gated: true, issue: 'MALFORMED' })

    expect(parseSecurityState(validClaims({ must_change_password: 'false' })).issue).toBe('MALFORMED')
    expect(parseSecurityState(validClaims({ onboarding_missing: 'PROFILE' })).issue).toBe('MALFORMED')
    expect(parseSecurityState(validClaims({ onboarding_missing: ['PROFILE', 'UNKNOWN'] })).issue)
      .toBe('MALFORMED')
    expect(parseSecurityState(validClaims({ cred_state: 'UNKNOWN' })).issue).toBe('MALFORMED')
    expect(parseSecurityState(validClaims({ cred_epoch: 1.5 })).issue).toBe('MALFORMED')
    expect(parseSecurityState(validClaims({ cred_epoch: -1 })).issue).toBe('MALFORMED')
  })

  it('gates known rotation and onboarding requirements', () => {
    expect(parseSecurityState(validClaims({ must_change_password: true })).gated).toBe(true)
    expect(parseSecurityState(validClaims({
      onboarding_required: true,
      onboarding_missing: ['PROFILE'],
    })).gated).toBe(true)
    expect(parseSecurityState(validClaims({ cred_state: 'TEMPORARY' })).gated).toBe(true)
    expect(parseSecurityState(validClaims({ cred_state: 'EXPIRED' })).gated).toBe(true)
  })
})

describe('parseAccessTokenSecurityState', () => {
  it('reads the canonical claims from a decoded access token', () => {
    const parsed = parseAccessTokenSecurityState(tokenWith(validClaims()))

    expect(parsed.gated).toBe(false)
    expect(parsed.state?.credentialEpoch).toBe(4)
  })

  it('gates missing, malformed, and legacy tokens', () => {
    expect(parseAccessTokenSecurityState(null)).toMatchObject({ gated: true, issue: 'ABSENT' })
    expect(parseAccessTokenSecurityState('not-a-jwt')).toMatchObject({ gated: true, issue: 'MALFORMED' })
    expect(parseAccessTokenSecurityState('header..signature')).toMatchObject({ gated: true, issue: 'MALFORMED' })
    expect(parseAccessTokenSecurityState('header.!!!.signature')).toMatchObject({ gated: true, issue: 'MALFORMED' })
    expect(parseAccessTokenSecurityState(tokenWith({ must_change_password: false })).issue)
      .toBe('MALFORMED')
  })
})

describe('parseSignInSecurityState', () => {
  it('parses the camelCase sign-in response state', () => {
    const parsed = parseSignInSecurityState({
      securityState: {
        mustChangePassword: true,
        onboardingRequired: true,
        onboardingMissing: ['PASSWORD'],
        credentialState: 'TEMPORARY',
        credentialEpoch: 7,
      },
    })

    expect(parsed.gated).toBe(true)
    expect(parsed.state?.credentialEpoch).toBe(7)
  })

  it('falls back to the access token when the response state is omitted', () => {
    const parsed = parseSignInSecurityState({ accessToken: tokenWith(validClaims()) })

    expect(parsed.gated).toBe(false)
    expect(parsed.state?.credentialState).toBe('ACTIVE')
  })

  it('gates a response with neither state nor token', () => {
    expect(parseSignInSecurityState({})).toMatchObject({ state: null, gated: true, issue: 'ABSENT' })
    expect(parseSignInSecurityState(null)).toMatchObject({ state: null, gated: true, issue: 'ABSENT' })
  })

  it('gates malformed response state', () => {
    expect(parseSignInSecurityState({
      securityState: { mustChangePassword: false },
    })).toMatchObject({ state: null, gated: true, issue: 'MALFORMED' })

    const valid = {
      mustChangePassword: false,
      onboardingRequired: false,
      onboardingMissing: [] as unknown[],
      credentialState: 'ACTIVE',
      credentialEpoch: 1,
    }
    expect(parseSignInSecurityState({
      securityState: { ...valid, onboardingMissing: 'PROFILE' },
    })).toMatchObject({ state: null, gated: true, issue: 'MALFORMED' })
    expect(parseSignInSecurityState({
      securityState: { ...valid, onboardingMissing: ['UNKNOWN'] },
    })).toMatchObject({ state: null, gated: true, issue: 'MALFORMED' })
    expect(parseSignInSecurityState({
      securityState: { ...valid, credentialState: 'UNKNOWN' },
    })).toMatchObject({ state: null, gated: true, issue: 'MALFORMED' })
    expect(parseSignInSecurityState({
      securityState: { ...valid, credentialEpoch: 1.5 },
    })).toMatchObject({ state: null, gated: true, issue: 'MALFORMED' })
  })
})
