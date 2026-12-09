// Headless tier-state container.
// Holds authoritative tier state only. Performs no fetch. Runs no
// lifecycle. The refresh lifecycle lives in `useTierSession.ts`, which
// pushes fresh server state here. Grants no stale privilege: unknown
// state (tier null) means "not yet known", never a permit.

import { useSyncExternalStore } from 'react'
import type { MemberTier } from '../services/memberTierApi'

export type { MemberTier }
export type EffectiveTier = MemberTier | 'NONE'

export interface MemberTierState {
  tier: MemberTier | null
  suspended: boolean
  revoked: boolean
  version: number
  churchId: string | null
  updatedAt: number | null
}

const INITIAL: MemberTierState = {
  tier: null,
  suspended: false,
  revoked: false,
  version: 0,
  churchId: null,
  updatedAt: null,
}

let state: MemberTierState = { ...INITIAL }
const listeners = new Set<() => void>()

function emit(): void {
  for (const l of listeners) l()
}

export function setMemberTier(partial: Partial<MemberTierState>): void {
  state = { ...state, ...partial, updatedAt: Date.now() }
  emit()
}

export function resetMemberTier(): void {
  state = { ...INITIAL }
  emit()
}

function subscribe(fn: () => void): () => void {
  listeners.add(fn)
  return () => { listeners.delete(fn) }
}

function snapshot(): MemberTierState {
  return state
}

/** Guest-level access covers Guest tier and suspended members. */
export function toEffectiveTier(s: Pick<MemberTierState, 'tier' | 'suspended' | 'revoked'>): EffectiveTier | null {
  if (s.revoked) return 'NONE'
  if (s.tier === null) return null
  if (s.suspended) return 'GUEST'
  return s.tier
}

const RANK: Record<MemberTier, number> = {
  GUEST: 0,
  STANDARD_MEMBER: 1,
  VERIFIED_COMMUNICANT: 2,
}

export interface MemberTierView extends MemberTierState {
  effectiveTier: EffectiveTier | null
  isGuestLevel: boolean
  canSeeTargeted: boolean
  canSeeCommunicantOnly: boolean
}

export function useMemberTier(): MemberTierView {
  const s = useSyncExternalStore(subscribe, snapshot)
  const effectiveTier = toEffectiveTier(s)
  return {
    ...s,
    effectiveTier,
    isGuestLevel: effectiveTier === 'GUEST',
    canSeeTargeted: effectiveTier === 'STANDARD_MEMBER' || effectiveTier === 'VERIFIED_COMMUNICANT',
    canSeeCommunicantOnly: effectiveTier === 'VERIFIED_COMMUNICANT',
  }
}

/** Rank compare for narrowing detection. Revoked access ranks below Guest. */
export function rankOf(t: EffectiveTier | null): number {
  if (t === null) return -1
  if (t === 'NONE') return -2
  return RANK[t]
}
