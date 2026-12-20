// Change-password hook (T034, US1): owns the form state around the password
// adapter (T033) and keeps the member signed in on success.
//
// Session retention is deliberate: a successful change keeps the current
// access/refresh tokens valid (contract: "A successful change keeps the
// current session valid"), so this hook never clears, rewrites, or re-saves
// stored credentials. Only the shell's session-expiry handler may clear them,
// and this hook merely forwards an authoritative `401 UNAUTHENTICATED` to it.
// Password values live in the request only: nothing here persists them.
// Strict TS: no `any`.

import { useCallback, useRef, useState } from 'react';

import { ROTATION_ROUTE, isRotationRequiredError, isSessionExpiredError } from '../../../api/client';
import { isApiErrorEnvelope } from '../../../api/types';
import { changePasswordWithStepUp, type PasswordRequest } from '../api/passwordApi';

/** Shown after the server confirms the change. */
const PASSWORD_CHANGED_MESSAGE = 'Password changed. Your session stays signed in.';

/** Fallback when a failure carries no usable server message. */
export const PASSWORD_CHANGE_FAILED_MESSAGE =
  'Password change failed. Check your connection and retry.';

/** Shown when the rotation gate blocks the request. */
export const PASSWORD_ROTATION_MESSAGE =
  'Password rotation is required before continuing. Complete rotation to proceed.';

/** Raw form values; the current password is never echoed into messages. */
export interface ChangePasswordValues {
  currentPassword: string;
  newPassword: string;
  confirmPassword: string;
}

type ChangePasswordField = keyof ChangePasswordValues;

type ChangePasswordFieldErrors = Partial<Record<ChangePasswordField, string>>;

export interface UseChangePasswordOptions {
  /** Gated transport (`ApiClient.request`). */
  client: PasswordRequest;
  /** Override for the operation path (tests and future versioning). */
  path?: string;
  /**
   * Step-up token for the first attempt. When the server answers `403
   * STEP_UP_REQUIRED`, the hook mints a fresh token itself and retries once.
   */
  stepUpToken?: string;
  /** Override for the step-up operation path (tests and future versioning). */
  stepUpPath?: string;
  /** Fired once after a confirmed change; the session is already retained. */
  onChanged?: () => void;
  /** Fired on an authoritative `401 UNAUTHENTICATED` denial. */
  onSessionExpired?: () => void;
  /** Fired when the rotation gate redirects or denies the request. */
  onRotationRequired?: (route: string) => void;
}

export interface UseChangePasswordResult {
  submitting: boolean;
  fieldErrors: ChangePasswordFieldErrors;
  errorMessage: string | null;
  successMessage: string | null;
  submit: (values: ChangePasswordValues) => Promise<boolean>;
  reset: () => void;
}

/** Local shape checks only; the auth service owns the password policy. */
function validateValues(values: ChangePasswordValues): ChangePasswordFieldErrors {
  const errors: ChangePasswordFieldErrors = {};
  if (values.currentPassword.trim().length === 0) {
    errors.currentPassword = 'Current password is required.';
  }
  if (values.newPassword.trim().length === 0) {
    errors.newPassword = 'New password is required.';
  } else if (values.newPassword === values.currentPassword) {
    errors.newPassword = 'New password must differ from the current password.';
  }
  if (values.confirmPassword.trim().length === 0) {
    errors.confirmPassword = 'Confirm the new password.';
  } else if (values.confirmPassword !== values.newPassword) {
    errors.confirmPassword = 'Passwords do not match.';
  }
  return errors;
}

function messageOf(error: unknown): string {
  if (isApiErrorEnvelope(error) && error.message.length > 0) return error.message;
  return PASSWORD_CHANGE_FAILED_MESSAGE;
}

/**
 * Forwards an authoritative gate denial to the caller's hooks when the client
 * itself did not (injected clients may own no-op callbacks). Returns the gate
 * kind so the message matches the denial.
 */
function forwardGateDenial(
  error: unknown,
  options: UseChangePasswordOptions,
): 'expired' | 'rotation' | null {
  if (isSessionExpiredError(error)) {
    options.onSessionExpired?.();
    return 'expired';
  }
  if (isRotationRequiredError(error)) {
    options.onRotationRequired?.(ROTATION_ROUTE);
    return 'rotation';
  }
  return null;
}

/** Setters the request helper writes its outcome into. */
interface SubmitSetters {
  setErrorMessage: (message: string | null) => void;
  setSuccessMessage: (message: string | null) => void;
}

/**
 * Sends one change and maps the outcome. A `403 STEP_UP_REQUIRED` denial
 * triggers exactly one mint-and-retry inside the adapter; every other denial
 * surfaces directly. Success retains the session; a gate denial only forwards
 * to the shell. Never touches stored credentials.
 */
async function performChange(
  values: ChangePasswordValues,
  optionsRef: { current: UseChangePasswordOptions },
  setters: SubmitSetters,
): Promise<boolean> {
  try {
    const current = optionsRef.current;
    await changePasswordWithStepUp(current.client, values, {
      path: current.path,
      stepUpToken: current.stepUpToken,
      stepUpPath: current.stepUpPath,
    });
    // Session retention: tokens stay untouched; only the success surface moves.
    setters.setSuccessMessage(PASSWORD_CHANGED_MESSAGE);
    current.onChanged?.();
    return true;
  } catch (error: unknown) {
    const gate = forwardGateDenial(error, optionsRef.current);
    setters.setErrorMessage(gate === 'rotation' ? PASSWORD_ROTATION_MESSAGE : messageOf(error));
    return false;
  }
}

export function useChangePassword(options: UseChangePasswordOptions): UseChangePasswordResult {
  const inFlight = useRef(false);
  const optionsRef = useRef(options);
  optionsRef.current = options;
  const [submitting, setSubmitting] = useState(false);
  const [fieldErrors, setFieldErrors] = useState<ChangePasswordFieldErrors>({});
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);

  const reset = useCallback((): void => {
    setFieldErrors({});
    setErrorMessage(null);
    setSuccessMessage(null);
  }, []);

  const submit = useCallback(async (values: ChangePasswordValues): Promise<boolean> => {
    if (inFlight.current) return false;
    const errors = validateValues(values);
    setFieldErrors(errors);
    setErrorMessage(null);
    setSuccessMessage(null);
    if (Object.keys(errors).length > 0) return false;
    inFlight.current = true;
    setSubmitting(true);
    try {
      return await performChange(values, optionsRef, { setErrorMessage, setSuccessMessage });
    } finally {
      inFlight.current = false;
      setSubmitting(false);
    }
  }, []);

  return { submitting, fieldErrors, errorMessage, successMessage, submit, reset };
}
