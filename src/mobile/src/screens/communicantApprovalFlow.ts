// Approval execution for the communicant approval screen. Sends one
// same-church approval with `expectedVersion`; the backend rejects
// self-approval and cross-church approval fail-closed. Contract:
// tier-transitions (approval needs baptism plus communicant evidence).
//
// One shared src/mobile/ codebase serves iOS and Android. Strict TS.

import type { ApprovalCandidate } from './CommunicantApprovalScreen';
import type { TierRequestClient } from '../security/tierSession';

/** Approval path carrying the clerk decision. */
const APPROVAL_PATH = '/api/v1/members/communicant-approval';

/** Rendered when the approval call fails. */
export const APPROVAL_ERROR_COPY = 'Approval failed. Check your connection and try again.';

/** State and callbacks driving one approval press. */
export interface CommunicantApprovalSubmit {
  readonly client: TierRequestClient;
  readonly candidate: ApprovalCandidate;
  readonly approvingId: string | null;
  readonly offline: boolean;
  readonly setApprovingId: (id: string | null) => void;
  readonly setError: (message: string | null) => void;
  readonly onApproved?: (memberId: string) => void;
}

/** Guarded approval press: refuses while busy or offline, reports outcome. */
export async function submitCommunicantApproval(submit: CommunicantApprovalSubmit): Promise<void> {
  if (submit.approvingId !== null || submit.offline) return;
  submit.setApprovingId(submit.candidate.memberId);
  submit.setError(null);
  try {
    await submit.client.request(APPROVAL_PATH, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        targetMemberId: submit.candidate.memberId,
        expectedVersion: submit.candidate.version,
        approved: true,
      }),
    });
    submit.onApproved?.(submit.candidate.memberId);
  } catch {
    submit.setError(APPROVAL_ERROR_COPY);
  } finally {
    submit.setApprovingId(null);
  }
}
