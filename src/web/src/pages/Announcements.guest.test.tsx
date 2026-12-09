// Web Guest contract test (T020).
// Proves a Guest renders only audience `all` announcements plus denial
// states, upgrade guidance, and no restricted controls at 375px.

import { render, screen } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import type { ReactNode } from 'react'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))
vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({
    user: { username: 'guest', permissions: ['ANNOUNCEMENTS:READ'], churchId: 'c-1', roles: ['GUEST'] },
    login: vi.fn(), logout: vi.fn(), loading: false,
    refreshPermissions: vi.fn(),
    hasPermission: (req: any) => {
      const reqs = Array.isArray(req) ? req : [req]
      return reqs.every((r: string) => ['ANNOUNCEMENTS:READ', 'ANNOUNCEMENTS:VIEW'].includes(String(r).toUpperCase()))
    },
  }),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))
vi.mock('../shared/utils/swal', () => ({
  showSuccessToast: vi.fn(),
  showErrorToast: vi.fn(),
  showConfirm: vi.fn().mockResolvedValue(true),
}))
vi.mock('../hooks/useMemberTier', () => ({
  useMemberTier: () => ({
    tier: 'GUEST', suspended: false, revoked: false, version: 0, churchId: 'c-1', updatedAt: 1,
    effectiveTier: 'GUEST', isGuestLevel: true, canSeeTargeted: false, canSeeCommunicantOnly: false,
  }),
}))
vi.mock('../hooks/useTierSession', () => ({
  useTierSession: () => ({ state: null, refreshing: false, refresh: vi.fn() }),
}))

const announcements = [
  { id: 'a1', title: 'Sunday Service', content: 'All welcome', priority: 'HIGH', expiresAt: '', rolesAllowed: [], audience: 'all' },
  { id: 'a2', title: 'Choir Practice', content: 'Members only group', priority: 'LOW', expiresAt: '', rolesAllowed: [], audience: 'targeted' },
  { id: 'a3', title: 'Communicant Retreat', content: 'Restricted retreat', priority: 'LOW', expiresAt: '', rolesAllowed: [], audience: 'communicant-only' },
]

vi.mock('../hooks/useAnnouncements', () => ({
  useAnnouncementsList: vi.fn(() => ({ data: announcements, isLoading: false })),
  useCreateAnnouncement: vi.fn(() => ({ mutateAsync: vi.fn(), isPending: false })),
  useUpdateAnnouncement: vi.fn(() => ({ mutateAsync: vi.fn(), isPending: false })),
  useDeleteAnnouncement: vi.fn(() => ({ mutateAsync: vi.fn(), isPending: false })),
}))
vi.mock('../hooks/useRoles', () => ({
  useRolesList: vi.fn(() => ({ data: [], isLoading: false })),
}))

import Announcements from './Announcements'

function renderGuest() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  const Wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={qc}>{children}</QueryClientProvider>
  )
  window.innerWidth = 375
  return render(<Announcements />, { wrapper: Wrapper })
}

describe('Announcements guest contract', () => {
  it('renders only audience `all` announcements for a Guest', () => {
    renderGuest()
    expect(screen.getByText('Sunday Service')).toBeInTheDocument()
    expect(screen.queryByText('Choir Practice')).not.toBeInTheDocument()
    expect(screen.queryByText('Communicant Retreat')).not.toBeInTheDocument()
    expect(screen.getByText(/1 announcement/)).toBeInTheDocument()
  })

  it('shows denial states and upgrade guidance without restricted controls', () => {
    const { container } = renderGuest()
    expect(screen.getByRole('alert')).toHaveTextContent('Access denied')
    expect(screen.getByText('Become a Standard Member')).toBeInTheDocument()
    expect(screen.getByLabelText('Guest')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'New Announcement' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Edit' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Delete' })).not.toBeInTheDocument()
    const page = container.querySelector('.page')
    expect(page?.scrollWidth ?? 0).toBeLessThanOrEqual(375)
  })
})
