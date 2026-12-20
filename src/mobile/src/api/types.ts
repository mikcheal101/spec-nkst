// Shared mobile API contract types for feature 019 (member mobile onboarding).
// Mirrors specs/019-member-mobile-onboarding/contracts/ sections 2.x.
// One shared src/mobile/ codebase serves iOS and Android. Strict TS: no `any`.

/** Credential lifecycle state (auth-contract A1/A2/A3). */
export type CredentialState = 'TEMPORARY' | 'ACTIVE' | 'EXPIRED';

/** Outstanding onboarding requirements attached to a session. */
export type OnboardingRequirement = 'PASSWORD' | 'PROFILE';

/**
 * Parsed `securityState` from a sign-in response (camelCase) or access-token
 * claims (snake_case, see R-01). The mobile rotation guard reads
 * `mustChangePassword`; it is a convenience only — the backend gate is
 * authoritative (auth-contract 2.3).
 */
export interface SecurityState {
  mustChangePassword: boolean;
  onboardingRequired: boolean;
  onboardingMissing: OnboardingRequirement[];
  credentialState: CredentialState;
  credentialEpoch: number;
}

/** Verification status values; exactly these four exist (verification-contract 2.1). */
export type VerificationStatusValue =
  | 'onboarding_incomplete'
  | 'pending_verification'
  | 'verified'
  | 'rejected';

/** Status object driving the mobile status screens (verification-contract 2.1). */
export interface VerificationStatusObject {
  status: VerificationStatusValue;
  /** ISO-8601 time of the last status change. */
  effectiveTime: string;
  /** At least one item when `rejected`; empty otherwise. */
  reasons: string[];
  /** Wait guidance when pending; correction steps when rejected. */
  correctionSteps: string[];
  /** Member home church; scope derives from server-side principal claims. */
  churchId: string;
}

/**
 * Error envelope shared by all endpoints (contracts 2.x), mirroring the
 * server `ApiErrorResponse` record: `status` repeats the numeric status code,
 * `error` is the HTTP reason phrase (e.g. `"Forbidden"`), `code` is the stable
 * machine code (e.g. `"ROTATION_REQUIRED"`), `message` is human-readable and
 * discloses no account existence, `path` echoes the request path,
 * `correlationId` supports tracing, and `details` carries machine-readable
 * context (`violations` for 422s, `retryAfterSeconds` for 429s).
 *
 * Legacy `{ status, error: <CODE>, message, requestId }` bodies (machine code
 * in `error`, `requestId` instead of `correlationId`) are still recognised by
 * the guards below: fail-open parsing would gate wrong, so `code` wins and
 * the legacy slots are tolerated as fallback.
 */
export interface ApiErrorEnvelope {
  status: number;
  /** HTTP reason phrase on the server shape; legacy bodies carry the machine code here. */
  error: string;
  /** Stable machine code. Absent only on legacy bodies. */
  code?: string;
  message: string;
  path?: string;
  /** Tracing id. Legacy bodies use `requestId` instead. */
  correlationId?: string;
  /** Legacy tracing id; prefer `correlationId` on new code. */
  requestId?: string;
  /** Machine-readable context: `violations`, `retryAfterSeconds`, … */
  details?: ApiErrorDetails;
  /** Legacy validation shape kept as a fallback rendering source. */
  fields?: Record<string, readonly string[]>;
  conflictingField?: string;
  currentStatus?: VerificationStatusValue | string;
  requestedStatus?: VerificationStatusValue | string;
}

/** Machine-readable error context carried in `details`. */
interface ApiErrorDetails {
  /** One `{ code, message }` entry per violated rule (server 422 shape). */
  violations?: ReadonlyArray<ApiErrorViolation | string>;
  /** Wait guidance in seconds (server 429 shape). */
  retryAfterSeconds?: unknown;
  [key: string]: unknown;
}

/** One violated rule inside `details.violations`. */
interface ApiErrorViolation {
  code: string;
  message: string;
}

/** Token pair issued on sign-in / rotation (auth-contract A1/A3). */
interface AuthTokens {
  accessToken: string;
  refreshToken: string;
}

/**
 * Session returned by A1 (limited: `rotationRequired: true`,
 * `credentialState: TEMPORARY`) and A3 (full: `rotationRequired: false`).
 * `securityState` may be absent; callers then fall back to token claims.
 */
export interface AuthSession extends AuthTokens {
  rotationRequired: boolean;
  credentialState: CredentialState;
  securityState?: SecurityState;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

/** Legacy machine-code slot: UPPER_SNAKE tokens only, never an HTTP phrase. */
const LEGACY_CODE_PATTERN = /^[A-Z][A-Z0-9_]*$/;

/**
 * Resolves the machine code for any envelope shape: the server `code` slot
 * wins; a legacy body carrying the code in `error` falls back. Returns
 * `undefined` when neither slot holds a code (e.g. a bare HTTP phrase).
 */
export function errorCodeOf(value: unknown): string | undefined {
  if (!isRecord(value)) return undefined;
  if (typeof value.code === 'string' && value.code.length > 0) return value.code;
  if (typeof value.error === 'string' && LEGACY_CODE_PATTERN.test(value.error)) {
    return value.error;
  }
  return undefined;
}

/** Resolves the tracing id: `correlationId` first, legacy `requestId` next. */
export function correlationIdOf(value: unknown): string | undefined {
  if (!isRecord(value)) return undefined;
  if (typeof value.correlationId === 'string' && value.correlationId.length > 0) {
    return value.correlationId;
  }
  if (typeof value.requestId === 'string' && value.requestId.length > 0) {
    return value.requestId;
  }
  return undefined;
}

function asPositiveSeconds(value: unknown): number | undefined {
  if (typeof value !== 'number' || !Number.isFinite(value) || value <= 0) {
    return undefined;
  }
  return Math.ceil(value);
}

/**
 * Resolves 429 wait guidance in seconds: a client-plumbed top-level
 * `retryAfterSeconds` (see `ApiClient`, which copies the `Retry-After`
 * header there) wins, then `details.retryAfterSeconds`.
 */
export function retryAfterSecondsOf(value: unknown): number | undefined {
  if (!isRecord(value)) return undefined;
  const topLevel = asPositiveSeconds(value.retryAfterSeconds);
  if (topLevel !== undefined) return topLevel;
  if (!isRecord(value.details)) return undefined;
  return asPositiveSeconds(value.details.retryAfterSeconds);
}

/**
 * Lists one message per violated rule from `details.violations`
 * (`{ code, message }` entries, occasionally bare strings), falling back to
 * the legacy `fields` map. Empty when the body carries no rule detail, in
 * which case callers render their generic fallback.
 */
export function violationMessagesOf(value: unknown): string[] {
  if (!isRecord(value)) return [];
  const details = isRecord(value.details) ? value.details : undefined;
  const fromViolations = violationListMessages(details?.violations);
  if (fromViolations.length > 0) return fromViolations;
  return isRecord(value.fields) ? fieldViolationMessages(value.fields) : [];
}

/** Reads one `details.violations` entry as display text, or null when empty. */
function violationEntryMessage(entry: unknown): string | null {
  if (typeof entry === 'string') return entry.length > 0 ? entry : null;
  if (!isRecord(entry)) return null;
  if (typeof entry.message === 'string' && entry.message.length > 0) {
    return entry.message;
  }
  if (typeof entry.code === 'string' && entry.code.length > 0) return entry.code;
  return null;
}

function violationListMessages(violations: unknown): string[] {
  if (!Array.isArray(violations)) return [];
  const messages: string[] = [];
  for (const entry of violations) {
    const message = violationEntryMessage(entry);
    if (message !== null) messages.push(message);
  }
  return messages;
}

/** Flattens the legacy `fields` map (`{ field: string[] }`) into lines. */
function fieldViolationMessages(fields: Record<string, unknown>): string[] {
  const messages: string[] = [];
  for (const [field, fieldMessages] of Object.entries(fields)) {
    if (!Array.isArray(fieldMessages)) continue;
    const text = fieldMessages
      .filter((message): message is string => typeof message === 'string')
      .join(', ');
    if (text.length > 0) messages.push(`${field}: ${text}`);
  }
  return messages;
}

/** Type guard for error envelopes in unknown fetch bodies. */
export function isApiErrorEnvelope(value: unknown): value is ApiErrorEnvelope {
  if (!isRecord(value)) return false;
  return (
    typeof value.status === 'number' &&
    typeof value.message === 'string' &&
    (typeof value.error === 'string' || typeof value.code === 'string') &&
    (typeof value.correlationId === 'string' || typeof value.requestId === 'string')
  );
}
