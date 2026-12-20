// Sign-in form state and submit (028-platform-stabilization T009: split out
// of SignInScreen.tsx so every function stays under 35 lines).

import { useState } from 'react';
import type { AuthSession } from '../../../api/types';
import { attemptSignIn, type SignInRequest } from '../api/signInApi';
import { describeSignInError, NON_DISCLOSING_SIGN_IN_MESSAGE } from '../api/signInError';
import { persistSessionIfPresent } from '../api/sessionNormalization';

type SignInField = 'username' | 'password';

export interface SignInForm {
  username: string;
  setUsername: (value: string) => void;
  temporaryPassword: string;
  setTemporaryPassword: (value: string) => void;
  errorMessage: string | null;
  submitting: boolean;
  showPassword: boolean;
  setShowPassword: (visible: boolean) => void;
  focusedField: SignInField | null;
  setFocusedField: (field: SignInField | null) => void;
  hasError: boolean;
  submit: () => void;
}

interface SubmitArgs {
  client: SignInRequest;
  username: string;
  temporaryPassword: string;
  submitting: boolean;
  onSuccess: (session: AuthSession) => void;
  onRotationRequired?: () => void;
  setErrorMessage: (message: string | null) => void;
  setSubmitting: (submitting: boolean) => void;
}

/** Validates locally, signs in, persists, and forwards the session. */
async function submitSignIn(args: SubmitArgs): Promise<void> {
  if (args.submitting) return;
  if (args.username.trim().length === 0 || args.temporaryPassword.length === 0) {
    args.setErrorMessage('Enter your username and temporary password.');
    return;
  }
  args.setSubmitting(true);
  args.setErrorMessage(null);
  try {
    const session = await attemptSignIn(
      args.client,
      args.username.trim(),
      args.temporaryPassword,
    );
    if (session === null) {
      args.setErrorMessage(NON_DISCLOSING_SIGN_IN_MESSAGE);
      return;
    }
    await persistSessionIfPresent(session);
    args.onSuccess(session);
    if (session.rotationRequired) args.onRotationRequired?.();
  } catch (error: unknown) {
    args.setErrorMessage(describeSignInError(error));
  } finally {
    args.setSubmitting(false);
  }
}

export function useSignInForm(
  client: SignInRequest,
  onSuccess: (session: AuthSession) => void,
  onRotationRequired?: () => void,
): SignInForm {
  const [username, setUsername] = useState('');
  const [temporaryPassword, setTemporaryPassword] = useState('');
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [showPassword, setShowPassword] = useState(false);
  const [focusedField, setFocusedField] = useState<SignInField | null>(null);
  const submit = (): void => {
    void submitSignIn({
      client, username, temporaryPassword, submitting, onSuccess, onRotationRequired,
      setErrorMessage, setSubmitting,
    });
  };
  return {
    username, setUsername, temporaryPassword, setTemporaryPassword,
    errorMessage, submitting, showPassword, setShowPassword,
    focusedField, setFocusedField, hasError: errorMessage !== null, submit,
  };
}
