// Step-up confirmation transport: POST /api/v1/auth/step-up (auth service).
// Mints a short-lived one-time token for a sensitive change. The password is
// sent only in the request body; callers must not log or persist it or the
// returned token. Strict TS: no `any`.

import type { ApiClient } from '../../../api/client';

/** Step-up operation path (auth service). */
export const STEP_UP_PATH = '/api/v1/auth/step-up';

const JSON_HEADERS = { 'Content-Type': 'application/json' };

/** Contract body: current password confirms the caller's identity. */
export interface StepUpRequestBody {
  readonly password: string;
}

/** Contract response: a short-lived, one-time step-up token. */
export interface StepUpResult {
  readonly stepUpToken: string;
  readonly expiresIn: number;
}

/** Injectable transport: the rotation-gated `ApiClient.request`. */
export type StepUpRequest = Pick<ApiClient, 'request'>;

/** Shown when a 2xx step-up response cannot be trusted. */
const STEP_UP_UNREADABLE_MESSAGE =
  'Step-up confirmation could not be completed. Try again.';

/** Serializes the step-up body. Password lives only in this request string. */
export function stepUpBodyOf(request: StepUpRequestBody): StepUpRequestBody {
  return { password: request.password };
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

/** Parses the step-up response; returns null when the token is missing. */
export function parseStepUpResult(body: unknown): StepUpResult | null {
  if (!isRecord(body)) return null;
  const token = body.stepUpToken;
  const expiresIn = body.expiresIn;
  if (typeof token !== 'string' || token.length === 0) return null;
  if (typeof expiresIn !== 'number' || !Number.isFinite(expiresIn) || expiresIn <= 0) {
    return null;
  }
  return { stepUpToken: token, expiresIn };
}

/**
 * Mints one step-up token. Resolves only for a readable 2xx body. Denials
 * throw the contract envelope unchanged for the caller to render.
 */
export async function stepUp(
  client: StepUpRequest,
  request: StepUpRequestBody,
  path: string = STEP_UP_PATH,
): Promise<StepUpResult> {
  const body = await client.request<unknown>(path, {
    method: 'POST',
    headers: JSON_HEADERS,
    body: JSON.stringify(stepUpBodyOf(request)),
  });
  const result = parseStepUpResult(body);
  if (result === null) throw new Error(STEP_UP_UNREADABLE_MESSAGE);
  return result;
}
