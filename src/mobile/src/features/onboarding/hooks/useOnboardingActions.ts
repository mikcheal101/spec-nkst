// Draft save and profile submit actions (028-platform-stabilization T009:
// split out of OnboardingScreen.tsx so every function stays under 35 lines).
// Strict TS: no `any`.

import { ROTATION_ROUTE } from '../../../api/client';
import {
  ROTATION_REQUIRED_MESSAGE,
  SAVE_DRAFT_PATH,
  SUBMIT_PATH,
  describeEnvelope,
  forwardGateDenial,
  makeIdempotencyKey,
  persistSessionIfPresent,
} from '../api/model';
import { isRecord } from '../validation/draftReading';
import {
  draftPayloadOf,
  missingFieldsOf,
  submitPayloadOf,
  type OnboardingFields,
} from '../validation/fields';
import type { OnboardingTransport } from './useOnboardingTransport';

/** State writes shared by both actions. */
interface OnboardingStatusSetters {
  busy: boolean;
  setBusy: (busy: boolean) => void;
  setError: (error: string | null) => void;
  setSuccess: (success: string | null) => void;
  setSavedNotice: (notice: string | null) => void;
  setMissingFields: (missing: readonly string[] | null) => void;
}

interface ActionArgs {
  transport: OnboardingTransport;
  fields: OnboardingFields;
  draftKeyRef: { current: string };
  submitKeyRef: { current: string };
  status: OnboardingStatusSetters;
}

export interface OnboardingActions {
  saveDraft: () => void;
  submit: () => void;
}

export function useOnboardingActions(args: ActionArgs): OnboardingActions {
  const saveDraft = (): void => {
    void saveDraftRequest(args);
  };
  const submit = (): void => {
    void submitRequest(args);
  };
  return { saveDraft, submit };
}

async function saveDraftRequest(args: ActionArgs): Promise<void> {
  if (args.status.busy) return;
  args.status.setBusy(true);
  args.status.setError(null);
  try {
    const gated = args.transport.clientRef.current;
    const body: unknown = await gated.request<unknown>(SAVE_DRAFT_PATH, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: draftPayloadOf(args.fields, args.draftKeyRef.current),
    });
    if (body === undefined) {
      args.transport.onRotationRequiredRef.current?.(ROTATION_ROUTE);
      args.status.setError(ROTATION_REQUIRED_MESSAGE);
      return;
    }
    await persistSessionIfPresent(body);
    args.status.setSavedNotice('Draft saved.');
    // Saved: the next save is a new intent with a fresh key (FR-116).
    args.draftKeyRef.current = makeIdempotencyKey();
  } catch (error: unknown) {
    handleActionError(error, args, 'Draft save failed. Check your connection and try again.');
  } finally {
    args.status.setBusy(false);
  }
}

async function submitRequest(args: ActionArgs): Promise<void> {
  // FR-111/FR-112: every missing field is listed and nothing is filed.
  const missing = missingFieldsOf(args.fields);
  if (missing.length > 0) {
    args.status.setMissingFields(missing);
    return;
  }
  args.status.setMissingFields(null);
  if (args.status.busy) return;
  args.status.setBusy(true);
  args.status.setError(null);
  try {
    const gated = args.transport.clientRef.current;
    const body: unknown = await gated.request<unknown>(SUBMIT_PATH, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: submitPayloadOf(args.fields, args.submitKeyRef.current),
    });
    if (body === undefined) {
      args.transport.onRotationRequiredRef.current?.(ROTATION_ROUTE);
      args.status.setError(ROTATION_REQUIRED_MESSAGE);
      return;
    }
    await persistSessionIfPresent(body);
    args.status.setSuccess(`Verification has started - status: ${statusOf(body)}.`);
  } catch (error: unknown) {
    handleActionError(error, args, 'Submit failed. Check your connection and try again.');
  } finally {
    args.status.setBusy(false);
  }
}

function statusOf(body: unknown): string {
  if (isRecord(body) && typeof body['verificationStatus'] === 'string') {
    return body['verificationStatus'];
  }
  return 'pending_verification';
}

function handleActionError(error: unknown, args: ActionArgs, networkCopy: string): void {
  // 401s already fired `onSessionExpired` on a wired client; the screen
  // envelope still renders fail-closed with no success state.
  forwardGateDenial(error, args.transport);
  args.status.setError(error instanceof Error ? networkCopy : describeEnvelope(error));
}
