// Rotation form state and submit (028-platform-stabilization T009: split out
// of ForcedRotationScreen.tsx so every function stays under 35 lines).

import { useState } from 'react';
import type { AuthSession } from '../../../api/types';
import { describeRotationError } from '../api/rotationError';
import {
  isAuthSession,
  persistSessionIfPresent,
  requestRotation,
  type RotationRequest,
} from '../api/rotationApi';
import { validateRotationPassword } from '../validation/rotationValidation';
import type { RotationField } from '../api/types';

const GENERIC_FAILURE = 'Rotation failed. Check your temporary password and try again.';

export interface RotationForm {
  currentPassword: string;
  setCurrentPassword: (value: string) => void;
  newPassword: string;
  setNewPassword: (value: string) => void;
  confirmPassword: string;
  setConfirmPassword: (value: string) => void;
  showCurrent: boolean;
  setShowCurrent: (visible: boolean) => void;
  showNew: boolean;
  setShowNew: (visible: boolean) => void;
  showConfirm: boolean;
  setShowConfirm: (visible: boolean) => void;
  focusedField: RotationField | null;
  setFocusedField: (field: RotationField | null) => void;
  violations: string[];
  errorMessage: string | null;
  submitting: boolean;
  hasError: boolean;
  handleSubmit: () => Promise<void>;
}

function useRotationFields() {
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [showCurrent, setShowCurrent] = useState(false);
  const [showNew, setShowNew] = useState(false);
  const [showConfirm, setShowConfirm] = useState(false);
  const [focusedField, setFocusedField] = useState<RotationField | null>(null);
  return {
    currentPassword, setCurrentPassword, newPassword, setNewPassword,
    confirmPassword, setConfirmPassword, showCurrent, setShowCurrent,
    showNew, setShowNew, showConfirm, setShowConfirm, focusedField, setFocusedField,
  };
}

interface SubmitArgs {
  client: RotationRequest;
  fields: ReturnType<typeof useRotationFields>;
  submitting: boolean;
  onSuccess: (session: AuthSession) => void;
  setViolations: (violations: string[]) => void;
  setErrorMessage: (message: string | null) => void;
  setSubmitting: (submitting: boolean) => void;
}

/** Validates locally, posts A2, persists on success, maps denials to copy. */
async function submitRotation(args: SubmitArgs): Promise<void> {
  if (args.submitting) return;
  const localViolations = validateRotationPassword(args.fields);
  args.setViolations(localViolations);
  if (localViolations.length > 0) return;
  args.setSubmitting(true);
  args.setErrorMessage(null);
  try {
    const body = await requestRotation(args.client, args.fields);
    if (!isAuthSession(body)) {
      args.setErrorMessage(GENERIC_FAILURE);
      return;
    }
    await persistSessionIfPresent(body);
    args.onSuccess(body);
  } catch (error: unknown) {
    args.setErrorMessage(describeRotationError(error));
  } finally {
    args.setSubmitting(false);
  }
}

export function useRotationForm(
  client: RotationRequest,
  onSuccess: (session: AuthSession) => void,
): RotationForm {
  const fields = useRotationFields();
  const [violations, setViolations] = useState<string[]>([]);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const handleSubmit = (): Promise<void> =>
    submitRotation({ client, fields, submitting, onSuccess, setViolations, setErrorMessage, setSubmitting });

  return {
    ...fields,
    violations,
    errorMessage,
    submitting,
    hasError: errorMessage !== null || violations.length > 0,
    handleSubmit,
  };
}
