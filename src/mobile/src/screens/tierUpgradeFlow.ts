// Staff-mediated upgrade flow: the member files completed onboarding for
// review (P4 submit, existing shape), then the tier session refreshes from
// authoritative server-side data. No member-self transition POST exists:
// the backend denies self transitions (FR-013), so the app never posts one.
// The screen holds no form fields, so the flow reads the saved draft (P2)
// and posts it back whole: key-only submits 422 on the required profile
// fields, and a fresh key on a filed profile 403s locked. The refresh
// always runs after the submit attempt; the refreshed authoritative tier
// alone drives the display. Contract: tier-transitions, guard-errors.
//
// One shared src/mobile/ codebase serves iOS and Android. Strict TS.

import { refreshTierSession, type TierRequestClient, type TierSnapshot } from '../security/tierSession';

/** P2 resume path: read the saved draft to file it whole. */
const DRAFT_PATH = '/api/v1/members/me/profile/draft';

/** P4 submit path: files completed onboarding for staff review. */
const SUBMIT_PATH = '/api/v1/members/me/profile/submit';

/** Rendered when filing fails and the refreshed tier is still Guest. */
export const UPGRADE_ERROR_COPY = 'Upgrade failed. Check your connection and try again.';

/**
 * Rendered when the shell client refuses the filing without any network
 * call (rotation-gated `undefined`, mirroring the onboarding screen copy).
 * Nothing was filed, so this never means the filing itself failed.
 */
export const UPGRADE_GATED_COPY =
  'Password rotation is required before continuing. Complete rotation to proceed.';

/** Fresh key per submit intent (FR-116); one press makes one attempt. */
function makeSubmitKey(): string {
  return `${Date.now().toString(36)}-${Math.floor(Math.random() * 1000000000).toString(36)}`;
}

/** P2 shape: fixtures wrap fields in `draft`; the backend returns the flat view. */
function extractDraft(body: unknown): Record<string, unknown> | null {
  if (typeof body !== 'object' || body === null) return null;
  const record = body as Record<string, unknown>;
  if (!('draft' in record)) return record;
  const wrapped = record['draft'];
  return typeof wrapped === 'object' && wrapped !== null ? (wrapped as Record<string, unknown>) : null;
}

/** True iff the fresh snapshot shows staff-granted member access or better. */
function isAdvancedTier(snapshot: TierSnapshot | null): snapshot is TierSnapshot {
  if (snapshot === null || snapshot.revoked || snapshot.suspended) return false;
  return snapshot.tier === 'STANDARD_MEMBER' || snapshot.tier === 'VERIFIED_COMMUNICANT';
}

/** Filing outcome: the fresh snapshot plus whether filing failed. */
export interface TierUpgradeOutcome {
  readonly snapshot: TierSnapshot | null;
  readonly submitFailed: boolean;
  /**
   * True when the rotation gate refused the filing without any network
   * call (`undefined` draft/submit leg). Nothing was filed, so this never
   * counts as a filing failure and the snapshot (stale when gated) must not
   * drive the display.
   */
  readonly gated: boolean;
}

/** Files the saved draft whole, then always refreshes; throws when refresh is blocked. */
export async function performTierUpgrade(
  client: TierRequestClient,
  current: TierSnapshot | null,
  onPrivilegeLost?: () => void,
): Promise<TierUpgradeOutcome> {
  let submitFailed = false;
  let gated = false;
  try {
    // ASD-STE100: a rotation-gated client resolves `undefined` with zero
    // network calls (client-side redirect to rotation). That is a refused
    // filing, not a failed one: mark it distinctly so the press never
    // reports a connection error for a request that never left the device
    // (the Android round-10 misattribution), and never consult the snapshot
    // below — the gated tier read carries no authoritative tier.
    const draftBody = await client.request(DRAFT_PATH, { method: 'GET' });
    if (draftBody === undefined) {
      gated = true;
    } else {
      const draft = extractDraft(draftBody);
      if (draft === null) {
        submitFailed = true;
      } else {
        const filed = await client.request(SUBMIT_PATH, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ ...draft, idempotencyKey: makeSubmitKey() }),
        });
        if (filed === undefined) {
          gated = true;
        }
      }
    }
  } catch {
    submitFailed = true;
  }
  const refreshed = await refreshTierSession(client, current, onPrivilegeLost);
  return { snapshot: refreshed.snapshot, submitFailed, gated };
}

/** State and callbacks driving one submit press. */
export interface TierUpgradeSubmit {
  readonly client: TierRequestClient;
  readonly current: TierSnapshot | null;
  readonly busy: boolean;
  readonly onboardingComplete: boolean;
  readonly onPrivilegeLost?: () => void;
  readonly setBusy: (busy: boolean) => void;
  readonly setError: (message: string | null) => void;
  readonly setUpgraded: (upgraded: boolean) => void;
  readonly onUpgraded?: (snapshot: TierSnapshot) => void;
  readonly onRefreshNeeded?: () => void;
}

/** Guarded submit press: refuses while busy or incomplete, reports outcome. */
export async function submitTierUpgrade(submit: TierUpgradeSubmit): Promise<void> {
  if (submit.busy || !submit.onboardingComplete) return;
  submit.setBusy(true);
  submit.setError(null);
  try {
    const outcome = await performTierUpgrade(submit.client, submit.current, submit.onPrivilegeLost);
    // ASD-STE100: the gate short-circuits first — the refused filing sent
    // nothing, so the refreshed snapshot (stale while gated) must not
    // drive success or the connection-error copy. Fail closed: rotation
    // guidance only, no upgrade, no re-auth side effect.
    if (outcome.gated) {
      submit.setError(UPGRADE_GATED_COPY);
    } else if (isAdvancedTier(outcome.snapshot)) {
      submit.setUpgraded(true);
      submit.onUpgraded?.(outcome.snapshot);
    } else if (outcome.snapshot === null) {
      submit.onRefreshNeeded?.();
    } else if (outcome.submitFailed) {
      submit.setError(UPGRADE_ERROR_COPY);
    }
  } catch {
    submit.setError(UPGRADE_ERROR_COPY);
  } finally {
    submit.setBusy(false);
  }
}
