export const SECURITY_STATE_VERSION = 1

export type CredentialState = 'TEMPORARY' | 'ACTIVE' | 'EXPIRED'
export type OnboardingRequirement = 'PASSWORD' | 'PROFILE'

export interface SecurityState {
  mustChangePassword: boolean
  onboardingRequired: boolean
  onboardingMissing: OnboardingRequirement[]
  credentialState: CredentialState
  credentialEpoch: number
}

export type SecurityStateIssue = 'ABSENT' | 'UNSUPPORTED_VERSION' | 'MALFORMED'

export interface ParsedSecurityState {
  state: SecurityState | null
  gated: boolean
  issue?: SecurityStateIssue
}

const CLAIM_MUST_CHANGE_PASSWORD = 'must_change_password'
const CLAIM_ONBOARDING_REQUIRED = 'onboarding_required'
const CLAIM_ONBOARDING_MISSING = 'onboarding_missing'
const CLAIM_CREDENTIAL_STATE = 'cred_state'
const CLAIM_CREDENTIAL_EPOCH = 'cred_epoch'
const CLAIM_SECURITY_STATE_VERSION = 'sec_state_v'

const SECURITY_CLAIMS = [
  CLAIM_MUST_CHANGE_PASSWORD,
  CLAIM_ONBOARDING_REQUIRED,
  CLAIM_ONBOARDING_MISSING,
  CLAIM_CREDENTIAL_STATE,
  CLAIM_CREDENTIAL_EPOCH,
  CLAIM_SECURITY_STATE_VERSION,
]

const CREDENTIAL_STATES: readonly CredentialState[] = ['TEMPORARY', 'ACTIVE', 'EXPIRED']
const ONBOARDING_REQUIREMENTS: readonly OnboardingRequirement[] = ['PASSWORD', 'PROFILE']

function gated(issue: SecurityStateIssue): ParsedSecurityState {
  return { state: null, gated: true, issue }
}

function evaluate(state: SecurityState): ParsedSecurityState {
  const gatedByState =
    state.mustChangePassword ||
    state.onboardingRequired ||
    state.onboardingMissing.length > 0 ||
    state.credentialState !== 'ACTIVE'
  return { state, gated: gatedByState }
}

/**
 * Parse the canonical snake_case security claims from a decoded access token.
 *
 * A token that predates the claim schema is explicitly `ABSENT`; partial, malformed, or
 * unsupported claims are `PRESENT` but gated. There is no permissive fallback.
 */
export function parseSecurityState(claims: Record<string, unknown> | null | undefined): ParsedSecurityState {
  if (!claims || typeof claims !== 'object') return gated('ABSENT')
  if (!SECURITY_CLAIMS.some((claim) => claim in claims)) return gated('ABSENT')
  if (!SECURITY_CLAIMS.every((claim) => claim in claims)) return gated('MALFORMED')

  const version = claims[CLAIM_SECURITY_STATE_VERSION]
  if (version !== SECURITY_STATE_VERSION) return gated('UNSUPPORTED_VERSION')

  const mustChangePassword = claims[CLAIM_MUST_CHANGE_PASSWORD]
  const onboardingRequired = claims[CLAIM_ONBOARDING_REQUIRED]
  const onboardingMissing = claims[CLAIM_ONBOARDING_MISSING]
  const credentialState = claims[CLAIM_CREDENTIAL_STATE]
  const credentialEpoch = claims[CLAIM_CREDENTIAL_EPOCH]

  if (typeof mustChangePassword !== 'boolean' || typeof onboardingRequired !== 'boolean') {
    return gated('MALFORMED')
  }
  if (!Array.isArray(onboardingMissing)) return gated('MALFORMED')
  if (!onboardingMissing.every((value): value is OnboardingRequirement =>
    typeof value === 'string' && ONBOARDING_REQUIREMENTS.includes(value as OnboardingRequirement))) {
    return gated('MALFORMED')
  }
  if (typeof credentialState !== 'string' ||
      !CREDENTIAL_STATES.includes(credentialState as CredentialState)) {
    return gated('MALFORMED')
  }
  if (typeof credentialEpoch !== 'number' || !Number.isInteger(credentialEpoch) || credentialEpoch < 0) {
    return gated('MALFORMED')
  }

  return evaluate({
    mustChangePassword,
    onboardingRequired,
    onboardingMissing: [...onboardingMissing],
    credentialState: credentialState as CredentialState,
    credentialEpoch,
  })
}

/** Decode a bearer access token and parse its security claims. */
export function parseAccessTokenSecurityState(token: string | null | undefined): ParsedSecurityState {
  if (!token) return gated('ABSENT')
  try {
    const payload = token.split('.')[1]
    if (!payload) return gated('MALFORMED')
    const normalized = payload.replace(/-/g, '+').replace(/_/g, '/')
    const padded = normalized.padEnd(normalized.length + ((4 - (normalized.length % 4)) % 4), '=')
    const decoded = JSON.parse(atob(padded)) as Record<string, unknown>
    return parseSecurityState(decoded)
  } catch {
    return gated('MALFORMED')
  }
}

/**
 * Parse the sign-in response's camelCase `securityState`; if the server omitted it, fall back
 * to the access token claims. A response with neither is gated rather than assumed active.
 */
export function parseSignInSecurityState(response: {
  securityState?: unknown
  accessToken?: string | null
  token?: string | null
} | null | undefined): ParsedSecurityState {
  if (!response) return gated('ABSENT')
  const raw = response.securityState
  if (raw && typeof raw === 'object') {
    const value = raw as Record<string, unknown>
    const mustChangePassword = value.mustChangePassword
    const onboardingRequired = value.onboardingRequired
    const onboardingMissing = value.onboardingMissing
    const credentialState = value.credentialState
    const credentialEpoch = value.credentialEpoch

    if (typeof mustChangePassword !== 'boolean' || typeof onboardingRequired !== 'boolean') {
      return gated('MALFORMED')
    }
    if (!Array.isArray(onboardingMissing)) return gated('MALFORMED')
    if (!onboardingMissing.every((item): item is OnboardingRequirement =>
      typeof item === 'string' && ONBOARDING_REQUIREMENTS.includes(item as OnboardingRequirement))) {
      return gated('MALFORMED')
    }
    if (typeof credentialState !== 'string' ||
        !CREDENTIAL_STATES.includes(credentialState as CredentialState)) {
      return gated('MALFORMED')
    }
    if (typeof credentialEpoch !== 'number' || !Number.isInteger(credentialEpoch) || credentialEpoch < 0) {
      return gated('MALFORMED')
    }
    return evaluate({
      mustChangePassword,
      onboardingRequired,
      onboardingMissing: [...onboardingMissing],
      credentialState: credentialState as CredentialState,
      credentialEpoch,
    })
  }
  return parseAccessTokenSecurityState(response.accessToken ?? response.token)
}
