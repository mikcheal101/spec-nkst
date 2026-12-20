// Proves the roles lookup in Announcements only runs for ROLES:VIEW, the
// authority GET /roles requires. A ROLES:READ-only principal must not fire a
// request the backend rejects with 403.

import { render, screen } from '@testing-library/react'

const rolesView = vi.hoisted(() => ({ granted: false }))

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))
vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({
    user: { username: 'admin', permissions: [], churchId: 'c-1', roles: ['ADMIN'] },
    login: vi.fn(), logout: vi.fn(), loading: false, refreshPermissions: vi.fn(),
    hasPermission: (req: string | string[]) => {
      const reqs = Array.isArray(req) ? req : [req]
      return reqs.every((r) => (r === 'ROLES:VIEW' ? rolesView.granted : false))
    },
  }),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))
vi.mock('../shared/utils/swal', () => ({
  showSuccessToast: vi.fn(),
  showErrorToast: vi.fn(),
  showConfirm: vi.fn().mockResolvedValue(true),
}))
vi.mock('../hooks/useAnnouncements', () => ({
  useAnnouncementsList: () => ({ data: [], isLoading: false }),
  useCreateAnnouncement: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useUpdateAnnouncement: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useDeleteAnnouncement: () => ({ mutateAsync: vi.fn(), isPending: false }),
}))
vi.mock('../hooks/useRoles', () => ({ useRolesList: vi.fn(() => ({ data: [] })) }))
vi.mock('../hooks/useMemberTier', () => ({
  useMemberTier: () => ({
    tier: 'VERIFIED_COMMUNICANT', suspended: false, revoked: false, version: 0,
    churchId: 'c-1', updatedAt: 1, effectiveTier: 'VERIFIED_COMMUNICANT',
    isGuestLevel: false, canSeeTargeted: true, canSeeCommunicantOnly: true,
  }),
}))
vi.mock('../hooks/useTierSession', () => ({
  useTierSession: () => ({ state: null, refreshing: false, refresh: vi.fn() }),
}))
// Expose the roles the page hands to the dialogs: that is where the role
// chips/options render.
vi.mock('./AnnouncementsDialogsHost', () => ({
  default: (props: { roles: string[] }) => <div data-testid="dialog-roles">{props.roles.join(',')}</div>,
}))

import Announcements from './Announcements'
import { useRolesList } from '../hooks/useRoles'

beforeEach(() => {
  vi.clearAllMocks()
  rolesView.granted = false
  vi.mocked(useRolesList).mockReturnValue({ data: [] } as any)
})

describe('Announcements roles lookup guard', () => {
  it('reads roles when ROLES:VIEW is granted', () => {
    rolesView.granted = true
    render(<Announcements />)
    expect(useRolesList).toHaveBeenCalledWith({ enabled: true })
  })

  it('skips the roles read without ROLES:VIEW', () => {
    rolesView.granted = false
    render(<Announcements />)
    expect(useRolesList).toHaveBeenCalledWith({ enabled: false })
  })

  it('does not render cached role chips after ROLES:VIEW is revoked', () => {
    // A cached QueryObserver still answers with data even though the query is
    // disabled: the page must gate consumption on the authority, not the fetch.
    vi.mocked(useRolesList).mockReturnValue({ data: [{ id: 1, name: 'ADMIN' }] } as any)
    rolesView.granted = false
    render(<Announcements />)
    expect(useRolesList).toHaveBeenCalledWith({ enabled: false })
    expect(screen.getByTestId('dialog-roles').textContent).toBe('')
  })

  it('renders role chips with ROLES:VIEW (positive control)', () => {
    vi.mocked(useRolesList).mockReturnValue({ data: [{ id: 1, name: 'ADMIN' }] } as any)
    rolesView.granted = true
    render(<Announcements />)
    expect(screen.getByTestId('dialog-roles').textContent).toBe('ADMIN')
  })
})
