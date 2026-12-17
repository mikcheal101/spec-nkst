// Form draft for the T133 profile container: the field values, the per-field
// errors, and the ref the save action reads without re-subscribing.

import { useCallback, useRef, useState } from 'react';

import type { ProfileFieldErrors, ProfileFormValues } from '../validation/profileValidation';

export interface ProfileDraft {
  fields: ProfileFormValues;
  fieldErrors: ProfileFieldErrors;
  fieldsRef: { current: ProfileFormValues };
  setFields: (fields: ProfileFormValues) => void;
  setFieldErrors: (errors: ProfileFieldErrors) => void;
  onChangeField: (field: keyof ProfileFormValues, value: string) => void;
}

/** Drops one field error after an edit; returns the same map when absent. */
function withoutError(
  errors: ProfileFieldErrors,
  field: keyof ProfileFieldErrors,
): ProfileFieldErrors {
  if (errors[field] === undefined) return errors;
  const next: ProfileFieldErrors = { ...errors };
  delete next[field];
  return next;
}

export function useProfileDraft(): ProfileDraft {
  const [fields, setFields] = useState<ProfileFormValues>({
    phone: '',
    email: '',
    address: '',
  });
  const [fieldErrors, setFieldErrors] = useState<ProfileFieldErrors>({});
  const fieldsRef = useRef(fields);
  fieldsRef.current = fields;
  const onChangeField = useCallback(
    (field: keyof ProfileFormValues, value: string): void => {
      setFields((current) => ({ ...current, [field]: value }));
      setFieldErrors((current) => withoutError(current, field));
    },
    [],
  );
  return { fields, fieldErrors, fieldsRef, setFields, setFieldErrors, onChangeField };
}
