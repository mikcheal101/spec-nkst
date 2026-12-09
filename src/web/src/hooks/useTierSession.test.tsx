// Session-refresh hook test.
// Proves the system re-checks tier from server data, pushes state into
// the container, purges restricted caches on downgrade, and never keeps
// stale privilege after a 401.

import { act, renderHook, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import type { ReactNode } from 'react'

vi.mock('../services/memberTierApi', () => ({
  memberTierApi: { getMyTier: vi.fn() },
  TierDenied: class TierDenied extends Error {
    status: number
    constructor(message = 'Access denied', status = 403) {
      super(message)
      this.name = 'TierDenied'
      this.status = status
    }
  },
}))

import { memberTierApi } from '../services/memberTierApi'
import { resetMemberTier, setMemberTier, useMemberTier } from './useMemberTier'
import { purgeTierContentCache, refreshTierState } from './tierSessionRefresh'
import { useTierSession } from './useTierSession'

function createHarness() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  const Wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={qc}>{children}</QueryClientProvider>
  )
  return { qc, Wrapper }
}

beforeEach(() => {
  vi.clearAllMocks()
  resetMemberTier()
})

describe('useTierSession', () => {
  it('pushes the server tier into the container on mount', async () => {
    vi.mocked(memberTierApi.getMyTier).mockResolvedValue({
      tier: 'STANDARD_MEMBER', suspended: false, revoked: false, version: 3, churchId: 'c-1',
    })
    const { Wrapper } = createHarness()
    const { result } = renderHook(() => ({ session: useTierSession(), view: useMemberTier() }), { wrapper: Wrapper })
    await waitFor(() => expect(result.current.view.tier).toBe('STANDARD_MEMBER'))
    expect(result.current.view.version).toBe(3)
    expect(result.current.view.effectiveTier).toBe('STANDARD_MEMBER')
  })

  it('purges restricted caches when effective access narrows', async () => {
    setMemberTier({ tier: 'VERIFIED_COMMUNICANT', suspended: false, revoked: false, version: 5, churchId: 'c-1' })
    vi.mocked(memberTierApi.getMyTier).mockResolvedValue({
      tier: 'STANDARD_MEMBER', suspended: false, revoked: false, version: 6, churchId: 'c-1',
    })
    const { qc, Wrapper } = createHarness()
    qc.setQueryData(['announcements'], [{ id: 'a-1' }])
    qc.setQueryData(['contributions'], [{ id: 'c-9' }])
    const remove = vi.spyOn(qc, 'removeQueries')
    const { result } = renderHook(() => useTierSession(), { wrapper: Wrapper })
    await waitFor(() => expect(memberTierApi.getMyTier).toHaveBeenCalled())
    await act(async () => { await result.current.refresh() })
    expect(remove).toHaveBeenCalledWith({ queryKey: ['announcements'] })
    expect(remove).toHaveBeenCalledWith({ queryKey: ['contributions'] })
    expect(qc.getQueryData(['announcements'])).toBeUndefined()
  })

  it('keeps caches and grants no stale privilege after a 401', async () => {
    const { TierDenied } = await import('../services/memberTierApi')
    setMemberTier({ tier: 'VERIFIED_COMMUNICANT', suspended: false, revoked: false, version: 5, churchId: 'c-1' })
    vi.mocked(memberTierApi.getMyTier).mockRejectedValue(new TierDenied('Access denied', 401))
    const { Wrapper } = createHarness()
    const { result } = renderHook(() => ({ session: useTierSession(), view: useMemberTier() }), { wrapper: Wrapper })
    await waitFor(() => expect(memberTierApi.getMyTier).toHaveBeenCalled())
    expect(result.current.view.tier).toBeNull()
    expect(result.current.view.effectiveTier).toBeNull()
    expect(result.current.view.canSeeCommunicantOnly).toBe(false)
  })

  it('keeps the last known tier when the network fails', async () => {
    setMemberTier({ tier: 'STANDARD_MEMBER', suspended: false, revoked: false, version: 2, churchId: 'c-1' })
    vi.mocked(memberTierApi.getMyTier).mockRejectedValue(new Error('Network down'))
    const { Wrapper } = createHarness()
    const { result } = renderHook(() => ({ session: useTierSession(), view: useMemberTier() }), { wrapper: Wrapper })
    await waitFor(() => expect(memberTierApi.getMyTier).toHaveBeenCalled())
    await waitFor(() => expect(result.current.session.refreshing).toBe(false))
    expect(result.current.view.tier).toBe('STANDARD_MEMBER')
  })

  it('treats a suspended member as Guest-level after refresh', async () => {
    vi.mocked(memberTierApi.getMyTier).mockResolvedValue({
      tier: 'STANDARD_MEMBER', suspended: true, revoked: false, version: 7, churchId: 'c-1',
    })
    const { Wrapper } = createHarness()
    const { result } = renderHook(() => ({ session: useTierSession(), view: useMemberTier() }), { wrapper: Wrapper })
    await waitFor(() => expect(result.current.view.effectiveTier).toBe('GUEST'))
    expect(result.current.view.isGuestLevel).toBe(true)
    expect(result.current.view.canSeeCommunicantOnly).toBe(false)
  })

  it('purges restricted caches and resets tier on a non-401 denial', async () => {
    // Any TierDenied (401, 403, ...) revokes effective access: reset
    // state and purge restricted caches fail-closed, then report failure.
    const { TierDenied } = await import('../services/memberTierApi')
    setMemberTier({ tier: 'STANDARD_MEMBER', suspended: false, revoked: false, version: 2, churchId: 'c-1' })
    vi.mocked(memberTierApi.getMyTier).mockRejectedValue(new TierDenied('Access denied', 403))
    const { qc, Wrapper } = createHarness()
    qc.setQueryData(['announcements'], [{ id: 'a-1' }])
    qc.setQueryData(['contributions'], [{ id: 'c-9' }])
    const { result } = renderHook(() => ({ session: useTierSession(), view: useMemberTier() }), { wrapper: Wrapper })
    await waitFor(() => expect(memberTierApi.getMyTier).toHaveBeenCalled())
    let ok = true
    await act(async () => { ok = await result.current.session.refresh() })
    expect(ok).toBe(false)
    expect(result.current.view.tier).toBeNull()
    expect(result.current.view.effectiveTier).toBeNull()
    expect(qc.getQueryData(['announcements'])).toBeUndefined()
    expect(qc.getQueryData(['contributions'])).toBeUndefined()
  })

  it('purges query caches and tier content on any TierDenied via refreshTierState', async () => {
    // Direct unit test of refreshTierState: a 403 TierDenied returns
    // false, empties both restricted query caches, and purges
    // tier-scoped localStorage keys. Owned fake storage (same pattern
    // as the null-hole test below): never touches real localStorage,
    // so the test behaves identically on all Node versions.
    const { TierDenied } = await import('../services/memberTierApi')
    const data = new Map<string, string>([
      ['tier-content-cache', 'restricted'],
      ['tier-last-seen', '2026-01-01'],
    ])
    const fake = {
      get length() {
        return data.size
      },
      key(index: number) {
        return [...data.keys()][index] ?? null
      },
      getItem(k: string) {
        const v = data.get(String(k))
        return v === undefined ? null : v
      },
      setItem(k: string, v: string) {
        data.set(String(k), String(v))
      },
      removeItem(k: string) {
        data.delete(String(k))
      },
      clear() {
        data.clear()
      },
    }
    const prevGlobal = (globalThis as Record<string, unknown>).localStorage
    const prevWindow = typeof window !== 'undefined' ? (window as unknown as Record<string, unknown>).localStorage : undefined
    Object.defineProperty(globalThis, 'localStorage', { value: fake, configurable: true, writable: true })
    if (typeof window !== 'undefined') {
      Object.defineProperty(window, 'localStorage', { value: fake, configurable: true, writable: true })
    }
    try {
      setMemberTier({ tier: 'VERIFIED_COMMUNICANT', suspended: false, revoked: false, version: 5, churchId: 'c-1' })
      vi.mocked(memberTierApi.getMyTier).mockRejectedValue(new TierDenied('Access denied', 403))
      const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
      qc.setQueryData(['contributions'], [{ id: 'c-9' }])
      qc.setQueryData(['announcements'], [{ id: 'a-1' }])
      const ok = await refreshTierState(qc, { tier: 'VERIFIED_COMMUNICANT', suspended: false, revoked: false })
      expect(ok).toBe(false)
      expect(qc.getQueryData(['contributions'])).toBeUndefined()
      expect(qc.getQueryData(['announcements'])).toBeUndefined()
      expect(data.has('tier-content-cache')).toBe(false)
      expect(data.has('tier-last-seen')).toBe(false)
      const { result: view } = renderHook(() => useMemberTier())
      expect(view.current.tier).toBeNull()
      expect(view.current.effectiveTier).toBeNull()
    } finally {
      Object.defineProperty(globalThis, 'localStorage', { value: prevGlobal, configurable: true, writable: true })
      if (typeof window !== 'undefined') {
        Object.defineProperty(window, 'localStorage', { value: prevWindow, configurable: true, writable: true })
      }
    }
  })

  it('reports success when the refresh commits fresh state', async () => {
    vi.mocked(memberTierApi.getMyTier).mockResolvedValue({
      tier: 'VERIFIED_COMMUNICANT', suspended: false, revoked: false, version: 9, churchId: 'c-1',
    })
    const { Wrapper } = createHarness()
    const { result } = renderHook(() => useTierSession(), { wrapper: Wrapper })
    let ok = false
    await act(async () => { ok = await result.current.refresh() })
    expect(ok).toBe(true)
    expect(memberTierApi.getMyTier).toHaveBeenCalled()
  })

  it('skips restricted-cache purges when starting from an unknown tier', async () => {
    vi.mocked(memberTierApi.getMyTier).mockResolvedValue({
      tier: 'GUEST', suspended: false, revoked: false, version: 1, churchId: 'c-1',
    })
    const { qc, Wrapper } = createHarness()
    const remove = vi.spyOn(qc, 'removeQueries')
    const { result } = renderHook(() => useTierSession(), { wrapper: Wrapper })
    let ok = false
    await act(async () => { ok = await result.current.refresh() })
    expect(ok).toBe(true)
    expect(remove).not.toHaveBeenCalled()
  })

  it('refreshes without touching unmounted state', async () => {
    vi.mocked(memberTierApi.getMyTier).mockResolvedValue({
      tier: 'STANDARD_MEMBER', suspended: false, revoked: false, version: 2, churchId: 'c-1',
    })
    const { Wrapper } = createHarness()
    const { result, unmount } = renderHook(() => useTierSession(), { wrapper: Wrapper })
    unmount()
    let ok = false
    await act(async () => { ok = await result.current.refresh() })
    expect(ok).toBe(true)
    expect(memberTierApi.getMyTier).toHaveBeenCalled()
  })

  it('ignores the settle of an in-flight refresh after unmount', async () => {
    let release!: (v: { tier: 'GUEST'; suspended: boolean; revoked: boolean; version: number; churchId: string }) => void
    vi.mocked(memberTierApi.getMyTier).mockReturnValue(
      new Promise((resolve) => { release = resolve }),
    )
    const { Wrapper } = createHarness()
    const { result, unmount } = renderHook(() => ({ session: useTierSession(), view: useMemberTier() }), { wrapper: Wrapper })
    await waitFor(() => expect(result.current.session.refreshing).toBe(true))
    unmount()
    release({ tier: 'GUEST', suspended: false, revoked: false, version: 1, churchId: 'c-1' })
    await act(async () => { await Promise.resolve() })
    expect(memberTierApi.getMyTier).toHaveBeenCalled()
  })

  it('clears the tier content cache when the refresh resolves revoked', async () => {
    setMemberTier({ tier: 'STANDARD_MEMBER', suspended: false, revoked: false, version: 4, churchId: 'c-1' })
    localStorage.setItem(
      'tier-content-cache',
      JSON.stringify([{ id: 'a-comm-1', title: 'Communicant Assembly Memo', content: 'Restricted communicant-only assembly content.' }]),
    )
    localStorage.setItem('tier-last-seen', '2026-01-01')
    localStorage.setItem('accessToken', 'unrelated-token')
    vi.mocked(memberTierApi.getMyTier).mockResolvedValue({
      tier: 'STANDARD_MEMBER', suspended: false, revoked: true, version: 5, churchId: 'c-1',
    })
    const { qc, Wrapper } = createHarness()
    qc.setQueryData(['announcements'], [{ id: 'a-1' }])
    const { result } = renderHook(() => useTierSession(), { wrapper: Wrapper })
    await waitFor(() => expect(memberTierApi.getMyTier).toHaveBeenCalled())
    await act(async () => { await result.current.refresh() })
    expect(localStorage.getItem('tier-content-cache')).toBeNull()
    expect(localStorage.getItem('tier-last-seen')).toBeNull()
    expect(localStorage.getItem('accessToken')).toBe('unrelated-token')
    expect(qc.getQueryData(['announcements'])).toBeUndefined()
    expect(result.current.state.revoked).toBe(true)
    localStorage.clear()
  })

  it('clears seeded restricted content on fresh load resolving revoked', async () => {
    localStorage.setItem(
      'tier-content-cache',
      JSON.stringify([{ id: 'a-comm-1', title: 'Communicant Assembly Memo', content: 'Restricted communicant-only assembly content.' }]),
    )
    vi.mocked(memberTierApi.getMyTier).mockResolvedValue({
      tier: 'STANDARD_MEMBER', suspended: false, revoked: true, version: 5, churchId: 'c-1',
    })
    const { Wrapper } = createHarness()
    const { result } = renderHook(() => useTierSession(), { wrapper: Wrapper })
    await waitFor(() => expect(memberTierApi.getMyTier).toHaveBeenCalled())
    await waitFor(() => expect(localStorage.getItem('tier-content-cache')).toBeNull())
    expect(result.current.state.revoked).toBe(true)
    localStorage.clear()
  })

  it('treats unavailable web storage as already purged on revocation', async () => {
    setMemberTier({ tier: 'STANDARD_MEMBER', suspended: false, revoked: false, version: 4, churchId: 'c-1' })
    vi.mocked(memberTierApi.getMyTier).mockResolvedValue({
      tier: 'STANDARD_MEMBER', suspended: false, revoked: true, version: 5, churchId: 'c-1',
    })
    vi.stubGlobal('localStorage', undefined)
    try {
      const { Wrapper } = createHarness()
      const { result } = renderHook(() => useTierSession(), { wrapper: Wrapper })
      let ok = false
      await act(async () => { ok = await result.current.refresh() })
      expect(ok).toBe(true)
      expect(result.current.state.revoked).toBe(true)
    } finally {
      vi.unstubAllGlobals()
    }
  })

  it('still drops query caches when the storage purge throws', async () => {
    setMemberTier({ tier: 'STANDARD_MEMBER', suspended: false, revoked: false, version: 4, churchId: 'c-1' })
    localStorage.setItem('tier-content-cache', 'restricted')
    vi.mocked(memberTierApi.getMyTier).mockResolvedValue({
      tier: 'STANDARD_MEMBER', suspended: false, revoked: true, version: 5, churchId: 'c-1',
    })
    const removeItem = vi.spyOn(Storage.prototype, 'removeItem').mockImplementation(() => {
      throw new Error('storage denied')
    })
    try {
      const { qc, Wrapper } = createHarness()
      qc.setQueryData(['announcements'], [{ id: 'a-1' }])
      const { result } = renderHook(() => useTierSession(), { wrapper: Wrapper })
      let ok = false
      await act(async () => { ok = await result.current.refresh() })
      expect(ok).toBe(true)
      expect(qc.getQueryData(['announcements'])).toBeUndefined()
    } finally {
      removeItem.mockRestore()
      localStorage.clear()
    }
  })

  it('skips null storage keys while sweeping tier-scoped entries', () => {
    // Environment-independent by design: CI runs Node 26, where the setup
    // stub is a plain object (prototype spies never fire), while older Node
    // uses jsdom Storage (prototype spies fire). A test-owned fake replaces
    // the global for the test duration, so the null hole is injected
    // identically everywhere: synchronously, with no refresh, no act, and
    // no waits, so no stray async purge can slip between seeding and sweep.
    const data = new Map<string, string>([
      ['tier-content-cache', 'restricted'],
      ['tier-last-seen', '2026-01-01'],
    ])
    const keyCalls: number[] = []
    let hole = true
    const fake = {
      get length() {
        return data.size
      },
      key(index: number) {
        keyCalls.push(index)
        if (hole && index === 0) {
          hole = false
          return null
        }
        return [...data.keys()][index] ?? null
      },
      getItem(k: string) {
        const v = data.get(String(k))
        return v === undefined ? null : v
      },
      setItem(k: string, v: string) {
        data.set(String(k), String(v))
      },
      removeItem(k: string) {
        data.delete(String(k))
      },
      clear() {
        data.clear()
      },
    }
    const prevGlobal = (globalThis as Record<string, unknown>).localStorage
    const prevWindow = typeof window !== 'undefined' ? (window as unknown as Record<string, unknown>).localStorage : undefined
    Object.defineProperty(globalThis, 'localStorage', { value: fake, configurable: true, writable: true })
    if (typeof window !== 'undefined') {
      Object.defineProperty(window, 'localStorage', { value: fake, configurable: true, writable: true })
    }
    try {
      purgeTierContentCache()
      expect(keyCalls.length).toBeGreaterThan(0)
      // Fail-closed: the null hole must not shelter real tier-scoped content.
      expect(data.has('tier-content-cache')).toBe(false)
      expect(data.has('tier-last-seen')).toBe(false)
    } finally {
      Object.defineProperty(globalThis, 'localStorage', { value: prevGlobal, configurable: true, writable: true })
      if (typeof window !== 'undefined') {
        Object.defineProperty(window, 'localStorage', { value: prevWindow, configurable: true, writable: true })
      }
    }
  })
})
