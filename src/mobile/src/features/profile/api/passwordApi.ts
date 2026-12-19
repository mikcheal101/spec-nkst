// Password change transport (T033, US1): `POST /api/v1/profile/change-password`.
// Contract: member-profile-api.openapi.yaml (changePassword). The auth service
// validates the current password, the password policy, the rate limit, and (as
// deployed today) a step-up token; a successful change keeps the current
// session valid, so this adapter never touches stored tokens. Transport is the
// gated `ApiClient.request`: Authorization bearer header, rotation gate, and
// the authoritative 401 intercept all come from the client. Strict TS: no `any`.

import type { ApiClient } from '../../../api/client';
import { errorCodeOf } from '../../../api/types';
import { stepUp } from './stepUpApi';

/** Change-password operation path (owned by the auth service). */
export const CHANGE_PASSWORD_PATH = '/api/v1/profile/change-password';

const JSON_HEADERS = { 'Content-Type': 'application/json' };

/** Contract body: exactly the three password fields. */
export interface ChangePasswordRequest {
  currentPassword: string;
  newPassword: string;
  confirmPassword: string;
}

/** Injectable transport: the rotation-gated `ApiClient.request`. */
export type PasswordRequest = Pick<ApiClient, 'request'>;

/** Per-call overrides (tests, versioning, and the deployed step-up guard). */
export interface ChangePasswordOptions {
  /** Override for the operation path. */
  path?: string;
  /**
   * Step-up confirmation token. The deployed auth controller requires one for
   * this sensitive change; the contract carries it as an optional body field,
   * so it is appended only when the caller supplies it.
   */
  stepUpToken?: string;
}

/**
 * Serializes the contract body. Password values live only in this request
 * string: they are never logged, stored, or copied onto a session.
 */
export function changePasswordBodyOf(
  request: ChangePasswordRequest,
  stepUpToken?: string,
): ChangePasswordRequest & { stepUpToken?: string } {
  const body: ChangePasswordRequest & { stepUpToken?: string } = {
    currentPassword: request.currentPassword,
    newPassword: request.newPassword,
    confirmPassword: request.confirmPassword,
  };
  if (stepUpToken !== undefined && stepUpToken.length > 0) {
    body.stepUpToken = stepUpToken;
  }
  return body;
}

/**
 * Posts one password change. Resolves on any 2xx (the server answers 204 with
 * no body, so the resolved value is unused). Denials throw the contract
 * envelope unchanged for the hook to render.
 *
 * On a `403 STEP_UP_REQUIRED` denial use changePasswordWithStepUp, which
 * mints one token with the current password and retries the change once.
 */
export async function changePassword(
  client: PasswordRequest,
  request: ChangePasswordRequest,
  options: ChangePasswordOptions = {},
): Promise<void> {
  await client.request<unknown>(options.path ?? CHANGE_PASSWORD_PATH, {
    method: 'POST',
    headers: JSON_HEADERS,
    body: JSON.stringify(changePasswordBodyOf(request, options.stepUpToken)),
  });
}

/**
 * Matches ONLY the step-up denial: numeric status 403 plus the machine code
 * `STEP_UP_REQUIRED`. Other 403 codes and other statuses never match, so only
 * this denial triggers the single mint-and-retry below.
 */
export function isStepUpRequiredError(error: unknown): boolean {
  if (typeof error !== 'object' || error === null) return false;
  const record = error as Record<string, unknown>;
  return record.status === 403 && errorCodeOf(record) === 'STEP_UP_REQUIRED';
}

/** Overrides for the mint-and-retry change (tests and future versioning). */
export interface StepUpRetryOptions extends ChangePasswordOptions {
  /** Override for the step-up operation path. */
  stepUpPath?: string;
}

/**
 * Posts one change; on a `403 STEP_UP_REQUIRED` denial mints one token with
 * the current password and retries the change once with it. Bounded: at most
 * two change calls and one step-up call, no loops. The minted token lives in
 * this local only; it is never stored, logged, or written to the session.
 * Every denial throws the contract envelope unchanged for the hook to render.
 */
export async function changePasswordWithStepUp(
  client: PasswordRequest,
  request: ChangePasswordRequest,
  options: StepUpRetryOptions = {},
): Promise<void> {
  try {
    await changePassword(client, request, options);
  } catch (error: unknown) {
    if (!isStepUpRequiredError(error)) throw error;
    const minted = await stepUp(client, { password: request.currentPassword }, options.stepUpPath);
    await changePassword(client, request, { path: options.path, stepUpToken: minted.stepUpToken });
  }
}
