// Onboarding field state as one reducer (028-platform-stabilization T009:
// split out of OnboardingScreen.tsx so every function stays under 35 lines).

import { useCallback, useReducer } from 'react';
import type { UploadedPhoto } from '../api/model';
import {
  INITIAL_FIELDS,
  draftToFields,
  fieldsWithPhoto,
  type OnboardingFields,
} from '../validation/fields';

type FieldAction =
  | { type: 'set'; key: keyof OnboardingFields; value: OnboardingFields[keyof OnboardingFields] }
  | { type: 'draft'; draft: Record<string, unknown> }
  | { type: 'photo'; photo: UploadedPhoto };

function fieldsReducer(state: OnboardingFields, action: FieldAction): OnboardingFields {
  if (action.type === 'draft') return draftToFields(action.draft);
  if (action.type === 'photo') return fieldsWithPhoto(state, action.photo);
  return { ...state, [action.key]: action.value };
}

export interface OnboardingFieldState {
  fields: OnboardingFields;
  setField: <K extends keyof OnboardingFields>(key: K, value: OnboardingFields[K]) => void;
  applyDraft: (draft: Record<string, unknown>) => void;
  applyPhoto: (photo: UploadedPhoto) => void;
}

export function useOnboardingFields(): OnboardingFieldState {
  const [fields, dispatch] = useReducer(fieldsReducer, INITIAL_FIELDS);
  const setField = <K extends keyof OnboardingFields>(key: K, value: OnboardingFields[K]): void => {
    dispatch({ type: 'set', key, value });
  };
  // Stable callbacks: the resume effect depends on applyDraft.
  const applyDraft = useCallback(
    (draft: Record<string, unknown>): void => dispatch({ type: 'draft', draft }),
    [],
  );
  const applyPhoto = useCallback(
    (photo: UploadedPhoto): void => dispatch({ type: 'photo', photo }),
    [],
  );
  return { fields, setField, applyDraft, applyPhoto };
}
