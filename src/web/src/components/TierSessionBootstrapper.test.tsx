// Tier session bootstrapper test.
// Proves the app-root bootstrap renders nothing, seeds the tier store from
// server data when providers exist, and never crashes a tree that mounts it
// without a QueryClientProvider.

import { render, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import type { ReactNode } from 'react'

vi.mock('../services/memberTierApi', () => ({
  memberTierApi: {
    getMyTier: vi.fn().mockResolvedValue({
      tier: 'GUEST', suspended: false, revoked: false, version: 1, churchId: 'c-1',
    }),
  },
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
import { resetMemberTier } from '../hooks/useMemberTier'
import TierSessionBootstrapper from './TierSessionBootstrapper'

beforeEach(() => {
  vi.clearAllMocks()
  resetMemberTier()
})

describe('TierSessionBootstrapper', () => {
  it('renders nothing while seeding the tier store from the server', async () => {
    const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    const Wrapper = ({ children }: { children: ReactNode }) => (
      <QueryClientProvider client={qc}>{children}</QueryClientProvider>
    )
    const { container } = render(<TierSessionBootstrapper />, { wrapper: Wrapper })
    expect(container.textContent).toBe('')
    await waitFor(() => expect(memberTierApi.getMyTier).toHaveBeenCalled())
  })

  it('renders nothing and never crashes without a QueryClientProvider', () => {
    const { container } = render(<TierSessionBootstrapper />)
    expect(container.textContent).toBe('')
    expect(memberTierApi.getMyTier).not.toHaveBeenCalled()
  })
})
