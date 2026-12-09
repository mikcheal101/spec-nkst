// Headless tier-state container test.
// Proves the effective-tier mapping (revoked wins, suspended degrades to
// Guest, unknown stays unknown), the rank ordering used for narrowing
// detection, and the set/reset store lifecycle.

import { act, renderHook } from '@testing-library/react'
import {
  rankOf,
  resetMemberTier,
  setMemberTier,
  toEffectiveTier,
  useMemberTier,
} from './useMemberTier'

beforeEach(() => {
  resetMemberTier()
})

describe('toEffectiveTier', () => {
  it('maps an unknown tier to null: never a permit', () => {
    expect(toEffectiveTier({ tier: null, suspended: false, revoked: false })).toBeNull()
  })

  it('lets revocation win over suspension', () => {
    expect(toEffectiveTier({ tier: 'VERIFIED_COMMUNICANT', suspended: true, revoked: true })).toBe('NONE')
  })

  it('degrades a suspended member to Guest-level', () => {
    expect(toEffectiveTier({ tier: 'STANDARD_MEMBER', suspended: true, revoked: false })).toBe('GUEST')
  })

  it('passes stored tiers through untouched', () => {
    expect(toEffectiveTier({ tier: 'GUEST', suspended: false, revoked: false })).toBe('GUEST')
    expect(toEffectiveTier({ tier: 'STANDARD_MEMBER', suspended: false, revoked: false })).toBe('STANDARD_MEMBER')
    expect(toEffectiveTier({ tier: 'VERIFIED_COMMUNICANT', suspended: false, revoked: false })).toBe('VERIFIED_COMMUNICANT')
  })
})

describe('rankOf', () => {
  it('ranks revoked access below unknown below Guest', () => {
    expect(rankOf('NONE')).toBeLessThan(rankOf(null))
    expect(rankOf(null)).toBeLessThan(rankOf('GUEST'))
  })

  it('orders Guest below Standard Member below Verified Communicant', () => {
    expect(rankOf('GUEST')).toBeLessThan(rankOf('STANDARD_MEMBER'))
    expect(rankOf('STANDARD_MEMBER')).toBeLessThan(rankOf('VERIFIED_COMMUNICANT'))
  })
})

describe('useMemberTier', () => {
  it('starts unknown with no visibility flags', () => {
    const { result } = renderHook(() => useMemberTier())
    expect(result.current.tier).toBeNull()
    expect(result.current.effectiveTier).toBeNull()
    expect(result.current.isGuestLevel).toBe(false)
    expect(result.current.canSeeTargeted).toBe(false)
    expect(result.current.canSeeCommunicantOnly).toBe(false)
    expect(result.current.version).toBe(0)
    expect(result.current.churchId).toBeNull()
    expect(result.current.updatedAt).toBeNull()
  })

  it('merges partial updates and stamps the update time', () => {
    const { result } = renderHook(() => useMemberTier())
    const before = Date.now()
    act(() => {
      setMemberTier({ tier: 'STANDARD_MEMBER', version: 4, churchId: 'c-1' })
    })
    expect(result.current.tier).toBe('STANDARD_MEMBER')
    expect(result.current.effectiveTier).toBe('STANDARD_MEMBER')
    expect(result.current.canSeeTargeted).toBe(true)
    expect(result.current.canSeeCommunicantOnly).toBe(false)
    expect(result.current.updatedAt).not.toBeNull()
    expect(result.current.updatedAt as number).toBeGreaterThanOrEqual(before)
  })

  it('exposes communicant-only visibility for Verified Communicants', () => {
    setMemberTier({ tier: 'VERIFIED_COMMUNICANT', version: 5, churchId: 'c-1' })
    const { result } = renderHook(() => useMemberTier())
    expect(result.current.effectiveTier).toBe('VERIFIED_COMMUNICANT')
    expect(result.current.isGuestLevel).toBe(false)
    expect(result.current.canSeeTargeted).toBe(true)
    expect(result.current.canSeeCommunicantOnly).toBe(true)
  })

  it('notifies every subscriber and resets to the initial state', () => {
    const first = renderHook(() => useMemberTier())
    const second = renderHook(() => useMemberTier())
    act(() => {
      setMemberTier({ tier: 'GUEST', version: 1, churchId: 'c-9' })
    })
    expect(first.result.current.tier).toBe('GUEST')
    expect(second.result.current.tier).toBe('GUEST')
    act(() => {
      resetMemberTier()
    })
    expect(first.result.current.tier).toBeNull()
    expect(first.result.current.effectiveTier).toBeNull()
    expect(second.result.current.version).toBe(0)
  })
})
