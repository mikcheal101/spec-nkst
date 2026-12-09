// Announcements tier-filtering coverage test.
// Proves audience gating per tier (Guest sees `all` only, Standard Member
// sees `targeted`, Verified sees everything, unknown sees the server
// results), the missing/uppercase audience backfill, role-toggle removal,
// edit defaults for sparse records, and the pending-update saving state.

import { render, screen, fireEvent, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))
vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({
    user: { username: 'admin', permissions: ['ANNOUNCEMENTS:READ'], churchId: 'c-1', roles: ['ADMIN'] },
    login: vi.fn(), logout: vi.fn(), loading: false,
    refreshPermissions: vi.fn(),
    hasPermission: () => true,
  }),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))
vi.mock('../shared/utils/swal', () => ({
  showSuccessToast: vi.fn(),
  showErrorToast: vi.fn(),
  showConfirm: vi.fn().mockResolvedValue(true),
}))

const tierState = vi.hoisted(() => ({
  view: {
    tier: 'GUEST', suspended: false, revoked: false, version: 0, churchId: 'c-1', updatedAt: 1,
    effectiveTier: 'GUEST', isGuestLevel: true, canSeeTargeted: false, canSeeCommunicantOnly: false,
  },
}))
vi.mock('../hooks/useMemberTier', () => ({
  useMemberTier: () => tierState.view,
}))
vi.mock('../hooks/useTierSession', () => ({
  useTierSession: () => ({ state: null, refreshing: false, refresh: vi.fn() }),
}))

const listMock = vi.fn()
const createMock = vi.fn()
const updateMock = vi.fn()
const deleteMock = vi.fn()
const rolesMock = vi.fn()
vi.mock('../hooks/useAnnouncements', () => ({
  useAnnouncementsList: () => listMock(),
  useCreateAnnouncement: () => createMock(),
  useUpdateAnnouncement: () => updateMock(),
  useDeleteAnnouncement: () => deleteMock(),
}))
vi.mock('../hooks/useRoles', () => ({
  useRolesList: () => rolesMock(),
}))

import Announcements from './Announcements'

const MIXED = [
  { id: 'a1', title: 'Sunday Service', content: 'All welcome', priority: 'LOW', expiresAt: '', rolesAllowed: [], audience: 'all' },
  { id: 'a2', title: 'Choir Practice', content: 'Members group', priority: 'LOW', expiresAt: '', rolesAllowed: [], audience: 'targeted' },
  { id: 'a3', title: 'Retreat', content: 'Restricted', priority: 'LOW', expiresAt: '', rolesAllowed: [], audience: 'communicant-only' },
]

function guestView() {
  return {
    tier: 'GUEST', suspended: false, revoked: false, version: 0, churchId: 'c-1', updatedAt: 1,
    effectiveTier: 'GUEST', isGuestLevel: true, canSeeTargeted: false, canSeeCommunicantOnly: false,
  }
}

beforeEach(() => {
  vi.clearAllMocks()
  tierState.view = guestView() as any
  listMock.mockReturnValue({ data: MIXED, isLoading: false })
  createMock.mockReturnValue({ mutateAsync: vi.fn().mockResolvedValue(undefined), isPending: false })
  updateMock.mockReturnValue({ mutateAsync: vi.fn().mockResolvedValue(undefined), isPending: false })
  deleteMock.mockReturnValue({ mutateAsync: vi.fn().mockResolvedValue(undefined), isPending: false })
  rolesMock.mockReturnValue({ data: [{ name: 'ADMIN' }, { name: 'PASTOR' }], isLoading: false })
})

describe('Announcements tier filtering', () => {
  it('lets a Standard Member see targeted but not communicant-only', () => {
    tierState.view = {
      ...guestView(), tier: 'STANDARD_MEMBER', effectiveTier: 'STANDARD_MEMBER',
      isGuestLevel: false, canSeeTargeted: true,
    } as any
    render(<Announcements />)
    expect(screen.getByText('Sunday Service')).toBeInTheDocument()
    expect(screen.getByText('Choir Practice')).toBeInTheDocument()
    expect(screen.queryByText('Retreat')).not.toBeInTheDocument()
    expect(screen.getByRole('alert')).toHaveTextContent('1 restricted announcement is hidden. Access denied.')
    expect(screen.getByText('Become a Verified Communicant')).toBeInTheDocument()
  })

  it('lets a Verified Communicant see every audience with no denial', () => {
    tierState.view = {
      ...guestView(), tier: 'VERIFIED_COMMUNICANT', effectiveTier: 'VERIFIED_COMMUNICANT',
      isGuestLevel: false, canSeeTargeted: true, canSeeCommunicantOnly: true,
    } as any
    render(<Announcements />)
    expect(screen.getByText('Sunday Service')).toBeInTheDocument()
    expect(screen.getByText('Choir Practice')).toBeInTheDocument()
    expect(screen.getByText('Retreat')).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('shows server results untouched while the tier is unknown', () => {
    tierState.view = {
      ...guestView(), tier: null, effectiveTier: null, isGuestLevel: false,
    } as any
    render(<Announcements />)
    expect(screen.getByText('Sunday Service')).toBeInTheDocument()
    expect(screen.getByText('Choir Practice')).toBeInTheDocument()
    expect(screen.getByText('Retreat')).toBeInTheDocument()
    expect(screen.queryByText(/Become a/)).not.toBeInTheDocument()
  })

  it('backfills a missing audience to `all` and matches uppercase audiences', () => {
    tierState.view = guestView() as any
    listMock.mockReturnValue({
      data: [
        { id: 'b1', title: 'Open House', content: 'Everyone', priority: 'LOW', expiresAt: '', rolesAllowed: [] },
        { id: 'b2', title: 'Leaders Sync', content: 'Leaders', priority: 'LOW', expiresAt: '', rolesAllowed: [], audience: 'TARGETED' },
        { id: 'b3', title: 'Elders Retreat', content: 'Elders', priority: 'LOW', expiresAt: '', rolesAllowed: [], audience: 'Communicant-Only' },
      ],
      isLoading: false,
    })
    render(<Announcements />)
    expect(screen.getByText('Open House')).toBeInTheDocument()
    expect(screen.queryByText('Leaders Sync')).not.toBeInTheDocument()
    expect(screen.queryByText('Elders Retreat')).not.toBeInTheDocument()
  })

  it('removes a role on second toggle and submits an empty role list', async () => {
    const mutate = vi.fn().mockResolvedValue(undefined)
    createMock.mockReturnValue({ mutateAsync: mutate, isPending: false })
    const user = userEvent.setup()
    render(<Announcements />)
    await user.click(screen.getByText('New Announcement'))
    const dialog = document.querySelector('.announcement-dialog') as HTMLElement
    await user.click(within(dialog).getByRole('button', { name: 'PASTOR' }))
    expect(within(dialog).getByRole('button', { name: 'PASTOR' })).toHaveAttribute('aria-pressed', 'true')
    await user.click(within(dialog).getByRole('button', { name: 'PASTOR' }))
    expect(within(dialog).getByRole('button', { name: 'PASTOR' })).toHaveAttribute('aria-pressed', 'false')
    await user.type(screen.getByLabelText(/Title/), 'Role-free notice')
    fireEvent.submit(dialog.querySelector('form')!)
    await waitFor(() => {
      expect(mutate).toHaveBeenCalledWith(expect.objectContaining({ title: 'Role-free notice', rolesAllowed: [] }))
    })
  })

  it('edits a sparse record with safe defaults', async () => {
    const mutate = vi.fn().mockResolvedValue(undefined)
    updateMock.mockReturnValue({ mutateAsync: mutate, isPending: false })
    listMock.mockReturnValue({
      data: [{ id: 's1', title: 'Sparse', content: 'Legacy import', audience: 'all' }],
      isLoading: false,
    })
    const user = userEvent.setup()
    render(<Announcements />)
    await user.click(screen.getByLabelText('Edit'))
    const dialog = document.querySelector('.announcement-dialog') as HTMLElement
    expect(dialog.querySelector('.seg-btn.active')?.textContent).toBe('LOW')
    fireEvent.submit(dialog.querySelector('form')!)
    await waitFor(() => {
      expect(mutate).toHaveBeenCalledWith(expect.objectContaining({
        id: 's1',
        data: expect.objectContaining({ priority: 'LOW', expiresAt: '', rolesAllowed: [] }),
      }))
    })
  })

  it('disables submit while an update is pending', async () => {
    updateMock.mockReturnValue({ mutateAsync: vi.fn(), isPending: true })
    const user = userEvent.setup()
    render(<Announcements />)
    await user.click(screen.getAllByLabelText('Edit')[0])
    expect(document.querySelector('button[type="submit"]') as HTMLButtonElement).toBeDisabled()
  })

  it('closes the read-only view on Escape', async () => {
    const user = userEvent.setup()
    render(<Announcements />)
    await user.click(screen.getAllByLabelText('View')[0])
    expect(screen.getByRole('dialog')).toBeInTheDocument()
    await user.keyboard('{Escape}')
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })
})
