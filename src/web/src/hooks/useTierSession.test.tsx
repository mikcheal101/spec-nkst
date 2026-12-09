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

  it('keeps the stored tier on a non-401 denial and reports failure', async () => {
    const { TierDenied } = await import('../services/memberTierApi')
    setMemberTier({ tier: 'STANDARD_MEMBER', suspended: false, revoked: false, version: 2, churchId: 'c-1' })
    vi.mocked(memberTierApi.getMyTier).mockRejectedValue(new TierDenied('Access denied', 403))
    const { Wrapper } = createHarness()
    const { result } = renderHook(() => ({ session: useTierSession(), view: useMemberTier() }), { wrapper: Wrapper })
    await waitFor(() => expect(memberTierApi.getMyTier).toHaveBeenCalled())
    let ok = true
    await act(async () => { ok = await result.current.session.refresh() })
    expect(ok).toBe(false)
    expect(result.current.view.tier).toBe('STANDARD_MEMBER')
    expect(result.current.view.effectiveTier).toBe('STANDARD_MEMBER')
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

  it('skips null storage keys while sweeping tier-scoped entries', async () => {
    setMemberTier({ tier: 'STANDARD_MEMBER', suspended: false, revoked: false, version: 4, churchId: 'c-1' })
    vi.mocked(memberTierApi.getMyTier).mockResolvedValue({
      tier: 'STANDARD_MEMBER', suspended: false, revoked: true, version: 5, churchId: 'c-1',
    })
    const { Wrapper } = createHarness()
    const { result } = renderHook(() => useTierSession(), { wrapper: Wrapper })
    // Let the mount refresh settle so the null-hole purge below runs in isolation.
    await waitFor(() => expect(memberTierApi.getMyTier).toHaveBeenCalled())
    await waitFor(() => expect(result.current.state.revoked).toBe(true))
    // Re-seed tier-scoped content, then punch a single null hole in the sweep.
    // `key` lives on Storage.prototype in this environment (an instance
    // spy is silently a no-op), so the hole must be punched on the prototype.
    localStorage.setItem('tier-content-cache', 'restricted')
    localStorage.setItem('tier-last-seen', '2026-01-01')
    const keySpy = vi.spyOn(Storage.prototype, 'key').mockReturnValueOnce(null)
    try {
      let ok = false
      await act(async () => { ok = await result.current.refresh() })
      expect(ok).toBe(true)
      expect(keySpy).toHaveBeenCalled()
      // Fail-closed: the null hole must not shelter real tier-scoped content.
      expect(localStorage.getItem('tier-content-cache')).toBeNull()
      expect(localStorage.getItem('tier-last-seen')).toBeNull()
    } finally {
      keySpy.mockRestore()
      localStorage.clear()
    }
  })
})
