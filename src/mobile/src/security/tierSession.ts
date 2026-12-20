/**
 * Tier session helper: never honors a stale token tier. Every refresh
 * re-reads the current tier from authoritative server-side data and persists
 * the fresh snapshot in the encrypted keystore. Downgrade, suspension, or
 * revocation reports privilege lost so the caller purges cached restricted
 * data at once. Contracts: tier-transitions, guard-errors (identical 403).
 *
 * One shared src/mobile/ codebase serves iOS and Android. Strict TS.
 */

import * as SecureStore from 'expo-secure-store';

import { isTierDeniedError, normalizeTier, tierRank, type MemberTier } from './tierGuard';

/** Server read path for the current tier snapshot (authoritative). */
export const TIER_STATUS_PATH = '/api/v1/members/me/tier';

/** Keystore key holding the tier snapshot beside the session tokens. */
export const TIER_SNAPSHOT_KEY = 'nkst.member.tier.v1';

/** Current tier snapshot. Null tier means revoked: no access at all. */
export interface TierSnapshot {
  readonly tier: MemberTier | null;
  readonly churchId: string;
  readonly version: number;
  readonly suspended: boolean;
  readonly revoked: boolean;
}

/** Minimal request transport (the rotation-gated `ApiClient` in the shell). */
interface TierRequestOptions {
  readonly method?: string;
  readonly headers?: Record<string, string>;
  readonly body?: string | FormData;
}

export interface TierRequestClient {
  request(path: string, options?: TierRequestOptions): Promise<unknown>;
}

/** Refresh outcome: the fresh snapshot plus whether privilege was lost. */
export interface TierRefreshResult {
  readonly snapshot: TierSnapshot | null;
  readonly privilegeLost: boolean;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

function asChurchId(value: unknown): string | null {
  if (typeof value === 'string' && value.length > 0) return value;
  if (typeof value === 'number' && Number.isFinite(value)) return String(value);
  return null;
}

function asVersion(value: unknown): number {
  if (typeof value === 'number' && Number.isInteger(value) && value >= 0) return value;
  return 0;
}

/**
 * Parses a tier snapshot body fail-closed. Unknown tiers, missing church
 * scope, or malformed bodies yield null (revoked semantics: no access).
 * A `revoked: true` body also yields a revoked snapshot, never a tier.
 */
export function parseTierSnapshot(body: unknown): TierSnapshot | null {
  if (!isRecord(body)) return null;
  if (body['revoked'] === true) {
    const churchId = asChurchId(body['churchId']);
    if (churchId === null) return null;
    return { tier: null, churchId, version: asVersion(body['version']), suspended: false, revoked: true };
  }
  const tier = normalizeTier(body['tier']);
  const churchId = asChurchId(body['churchId']);
  if (tier === null || churchId === null) return null;
  return {
    tier,
    churchId,
    version: asVersion(body['version']),
    suspended: body['suspended'] === true,
    revoked: false,
  };
}

/** Effective rank of a snapshot: revoked is below Guest, suspended is Guest. */
function snapshotRank(snapshot: TierSnapshot | null): number {
  if (snapshot === null || snapshot.revoked) return -1;
  if (snapshot.suspended) return tierRank('GUEST');
  if (snapshot.tier === null) return -1;
  return tierRank(snapshot.tier);
}

/**
 * True iff moving from `previous` to `fresh` loses privilege: revocation,
 * new suspension, a lower tier rank, or a church scope change. A null
 * previous snapshot never counts as lost (first read establishes access).
 */
export function hasLostPrivilege(
  previous: TierSnapshot | null,
  fresh: TierSnapshot | null,
): boolean {
  if (previous === null) return false;
  if (fresh === null) return true;
  if (previous.churchId !== fresh.churchId) return true;
  return snapshotRank(fresh) < snapshotRank(previous);
}

/** Reads the persisted snapshot, or null when absent or malformed. */
export async function readTierSnapshot(): Promise<TierSnapshot | null> {
  let raw: string | null;
  try {
    raw = await SecureStore.getItemAsync(TIER_SNAPSHOT_KEY);
  } catch {
    return null;
  }
  if (raw === null) return null;
  let parsed: unknown;
  try {
    parsed = JSON.parse(raw) as unknown;
  } catch {
    return null;
  }
  return parseTierSnapshot(parsed);
}

/** Persists the snapshot in the encrypted keystore. Never throws. */
export async function saveTierSnapshot(snapshot: TierSnapshot): Promise<void> {
  try {
    await SecureStore.setItemAsync(TIER_SNAPSHOT_KEY, JSON.stringify(snapshot));
  } catch {
    // Ephemeral keystore failure: the in-memory session still carries the
    // fresh tier for this launch; the next refresh repairs the keystore.
  }
}

/** Deletes the persisted snapshot (sign-out and revocation semantics). */
export async function clearTierSnapshot(): Promise<void> {
  try {
    await SecureStore.deleteItemAsync(TIER_SNAPSHOT_KEY);
  } catch {
    // Best effort: a locked store keeps no readable tier after refresh
    // because callers treat a denied read as revoked immediately.
  }
}

/** Clears the snapshot and reports whether a previous tier was lost. */
async function clearAndReportLost(
  previous: TierSnapshot | null,
  onPrivilegeLost: (() => void) | undefined,
  isCancelled: () => boolean,
): Promise<TierRefreshResult> {
  await clearTierSnapshot();
  if (isCancelled()) return cancelledRefresh();
  const lost = previous !== null;
  if (lost) onPrivilegeLost?.();
  return { snapshot: null, privilegeLost: lost };
}

/**
 * Superseded read: no snapshot authority and no callback. A keystore write
 * already in flight is healed by teardown's delete.
 */
function cancelledRefresh(): TierRefreshResult {
  return { snapshot: null, privilegeLost: false };
}

/**
 * Re-reads the current tier from authoritative server-side data and
 * persists the fresh snapshot. Downgrade, suspension, or revocation reports
 * `privilegeLost: true`; an identical-403 denial means revoked; a gated
 * (`undefined`) read carries no authority and fails closed the same way —
 * never silently keeping a stale previous. Fires `onPrivilegeLost` exactly
 * once when privilege is lost so the caller purges cached restricted data.
 * `isCancelled` (Odin round 5) makes a superseded read inert: it resolves
 * `cancelledRefresh()` and never fires the callback. A keystore write already
 * in flight when the switch lands can still complete; teardown's delete heals
 * it.
 */
export async function refreshTierSession(
  client: TierRequestClient,
  previous: TierSnapshot | null,
  onPrivilegeLost?: () => void,
  isCancelled: () => boolean = () => false,
): Promise<TierRefreshResult> {
  let body: unknown;
  try {
    body = await client.request(TIER_STATUS_PATH, { method: 'GET' });
  } catch (error: unknown) {
    if (isCancelled()) return cancelledRefresh();
    if (isTierDeniedError(error)) {
      return clearAndReportLost(previous, onPrivilegeLost, isCancelled);
    }
    throw error;
  }
  if (isCancelled()) return cancelledRefresh();
  if (body === undefined) {
    // ASD-STE100 (020, N4): the rotation gate refused the read, so no
    // authoritative tier exists — keeping `previous` would surface a stale
    // tier (revoked reads as content, VERIFIED reads as denial). Fail closed.
    return clearAndReportLost(previous, onPrivilegeLost, isCancelled);
  }
  const fresh = parseTierSnapshot(body);
  if (fresh === null) {
    return clearAndReportLost(previous, onPrivilegeLost, isCancelled);
  }
  const privilegeLost = hasLostPrivilege(previous, fresh);
  if (privilegeLost) {
    return persistLostPrivilege(fresh, onPrivilegeLost, isCancelled);
  }
  await saveTierSnapshot(fresh);
  if (isCancelled()) return cancelledRefresh();
  return { snapshot: fresh, privilegeLost };
}

/**
 * Persists a privilege-loss snapshot. The clear runs first; a switch during
 * that await supersedes the read, so the save is skipped (it would queue
 * after the teardown delete and re-persist the previous account's snapshot).
 * A cancellation during the save await is self-healing: teardown's delete
 * queues after it. Resolves the cancelled shape when superseded, without
 * firing the callback.
 */
async function persistLostPrivilege(
  fresh: TierSnapshot,
  onPrivilegeLost: (() => void) | undefined,
  isCancelled: () => boolean,
): Promise<TierRefreshResult> {
  await clearTierSnapshot();
  if (isCancelled()) return cancelledRefresh();
  await saveTierSnapshot(fresh);
  if (isCancelled()) return cancelledRefresh();
  onPrivilegeLost?.();
  return { snapshot: fresh, privilegeLost: true };
}
