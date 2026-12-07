import { StrictMode } from 'react'
import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return { ...actual, useNavigate: () => vi.fn(), useParams: () => ({ id: '1' }), useSearchParams: () => [new URLSearchParams(), vi.fn()] }
})

const { toastSuccess, toastError } = vi.hoisted(() => ({ toastSuccess: vi.fn(), toastError: vi.fn() }))
vi.mock('react-hot-toast', () => ({ default: { success: toastSuccess, error: toastError } }))
const { mockAuthUser } = vi.hoisted(() => ({
  mockAuthUser: vi.fn(() => ({
    user: { username: 'admin', permissions: ['can_update_church', 'can_update_member'], churchId: '1', roles: ['ADMIN'] } as any,
    login: vi.fn(), logout: vi.fn(), loading: false,
    refreshPermissions: vi.fn(),
    hasPermission: (_req: any) => true,
  })),
}))
vi.mock('../context/AuthContext', () => ({
  useAuth: () => mockAuthUser(),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))

const mockMutateAsync = vi.fn().mockResolvedValue(undefined)

const defaultMembers = [
  { id: 1, firstName: 'John', lastName: 'Doe', middleName: '', tel: '1234567', church: { id: 1, name: 'Grace Church' }, userId: 'u1', phoneNumber: '1234567' },
  { id: 2, firstName: 'Jane', lastName: 'Smith', middleName: '', tel: '9876543', church: { id: 2, name: 'Hope Church' }, userId: null, phoneNumber: '9876543' },
]

vi.mock('../hooks/usePeople', () => ({
  usePeopleList: vi.fn(() => ({
    data: { content: defaultMembers, totalPages: 1, totalElements: 2 },
    isLoading: false,
  })),
}))
vi.mock('../hooks/useAuth', () => ({
  useUsers: vi.fn(() => ({
    data: [{ id: 'u1', username: 'admin', roles: ['CHURCH_ADMIN'], status: 'active' }],
    isLoading: false,
  })),
  useAssignRole: vi.fn(() => ({ mutateAsync: mockMutateAsync, isPending: false })),
  useRevokeRole: vi.fn(() => ({ mutateAsync: mockMutateAsync, isPending: false })),
  useRegister: vi.fn(() => ({ mutateAsync: mockMutateAsync, isPending: false })),
}))

import Admins from './Admins'
import { usePeopleList } from '../hooks/usePeople'
import { useRegister } from '../hooks/useAuth'

beforeEach(() => {
  vi.clearAllMocks()
  vi.unstubAllGlobals()
  vi.mocked(usePeopleList).mockReturnValue({
    data: { content: defaultMembers, totalPages: 1, totalElements: 2 },
    isLoading: false,
  } as any)
  mockMutateAsync.mockResolvedValue(undefined)
})

async function openInviteDialogViaHeaderCTA() {
  render(<Admins />)
  const user = userEvent.setup()
  await user.click(screen.getByRole('button', { name: /invite admin/i }))
  const dialog = await screen.findByRole('dialog', { name: /invite admin/i })
  return { user, dialog }
}

describe('Admins members-standard parity (US5 T039)', () => {
  it('places a clearly labeled Invite admin CTA in the page header with primary styling', () => {
    const { container } = render(<Admins />)
    const cta = screen.getByRole('button', { name: /invite admin/i })
    expect(container.querySelector('.page-header')).toContainElement(cta)
    expect(cta.className).toMatch(/bg-accent/)
    expect(cta.className).toMatch(/text-on-accent/)
  })

  it('groups search and directory meta in a structured toolbar like /members', () => {
    const { container } = render(<Admins />)
    const toolbar = container.querySelector('.admins-toolbar')
    expect(toolbar).not.toBeNull()
    expect(toolbar!.className).toMatch(/flex-wrap/)
    expect(within(toolbar as HTMLElement).getByPlaceholderText('Search members...')).toBeInTheDocument()
  })

  it('renders the directory table with the shared settings-table rhythm', () => {
    const { container } = render(<Admins />)
    expect(container.querySelector('.settings-table-wrap table.settings-table')).not.toBeNull()
  })

  it('renders the primary member name typographically distinct from secondary metadata', () => {
    const { container } = render(<Admins />)
    const tableName = container.querySelector('.settings-table td.font-semibold')
    expect(tableName).not.toBeNull()
    expect(tableName).toHaveTextContent('John Doe')
  })

  it('announces the empty directory through a polite live region', () => {
    vi.mocked(usePeopleList).mockReturnValue({
      data: { content: [], totalPages: 0, totalElements: 0 },
      isLoading: false,
    } as any)
    render(<Admins />)
    const status = screen.getByRole('status')
    expect(status).toHaveTextContent(/no members/i)
  })

  it('renders stacked directory cards for viewports below 768px', () => {
    vi.stubGlobal('matchMedia', (query: string) => ({
      matches: false,
      media: query,
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
      dispatchEvent: vi.fn(() => false),
    }))
    const { container } = render(<Admins />)
    const cards = container.querySelectorAll('.admins-cards .admin-card')
    expect(cards.length).toBe(2)
    expect(cards[0]).toHaveTextContent('John Doe')
    expect(cards[1]).toHaveTextContent('Jane Smith')
  })
})

describe('Admins invite-admin modal dialog (US5 T040)', () => {
  it('opens a dedicated dialog with title, subtitle, and body copy from the header CTA', async () => {
    const { dialog } = await openInviteDialogViaHeaderCTA()
    expect(dialog).toHaveAttribute('aria-modal', 'true')
    expect(within(dialog).getByText(/create a login account for a new administrator/i)).toBeInTheDocument()
    expect(within(dialog).getByText(/one-time temporary password/i)).toBeInTheDocument()
    expect(within(dialog).getByText(/receives login access/i)).toBeInTheDocument()
    expect(within(dialog).getByRole('button', { name: /^cancel$/i })).toBeInTheDocument()
  })

  it('labels the dialog programmatically for assistive technology', async () => {
    const { dialog } = await openInviteDialogViaHeaderCTA()
    const labelledBy = dialog.getAttribute('aria-labelledby')
    const describedBy = dialog.getAttribute('aria-describedby')
    expect(labelledBy).toBeTruthy()
    expect(describedBy).toBeTruthy()
    expect(document.getElementById(labelledBy!)?.textContent).toMatch(/invite admin/i)
    expect(document.getElementById(describedBy!)?.textContent).toMatch(/one-time temporary password/i)
  })

  it('states how to cancel safely in the dialog body', async () => {
    const { dialog } = await openInviteDialogViaHeaderCTA()
    expect(within(dialog).getByText(/cancel.*creates nothing|closing this dialog creates nothing/i)).toBeInTheDocument()
  })

  it('explicit Cancel closes the dialog without provisioning anything', async () => {
    const register = vi.mocked(useRegister)()
    const { user, dialog } = await openInviteDialogViaHeaderCTA()
    await user.click(within(dialog).getByRole('button', { name: /^cancel$/i }))
    expect(screen.queryByRole('dialog', { name: /invite admin/i })).not.toBeInTheDocument()
    expect(register.mutateAsync).not.toHaveBeenCalled()
  })

  it('Escape closes the dialog without provisioning anything', async () => {
    const register = vi.mocked(useRegister)()
    const { user } = await openInviteDialogViaHeaderCTA()
    await user.keyboard('{Escape}')
    expect(screen.queryByRole('dialog', { name: /invite admin/i })).not.toBeInTheDocument()
    expect(register.mutateAsync).not.toHaveBeenCalled()
  })

  it('backdrop click closes the dialog without provisioning anything', async () => {
    const register = vi.mocked(useRegister)()
    const { user } = await openInviteDialogViaHeaderCTA()
    const overlay = document.querySelector('.mf-overlay')!
    await user.click(overlay)
    expect(screen.queryByRole('dialog', { name: /invite admin/i })).not.toBeInTheDocument()
    expect(register.mutateAsync).not.toHaveBeenCalled()
  })

  it('traps keyboard focus inside the dialog', async () => {
    const { user, dialog } = await openInviteDialogViaHeaderCTA()
    expect(dialog.contains(document.activeElement)).toBe(true)
    for (let i = 0; i < 8; i += 1) {
      await user.tab()
      expect(dialog.contains(document.activeElement)).toBe(true)
    }
    for (let i = 0; i < 8; i += 1) {
      await user.tab({ shift: true })
      expect(dialog.contains(document.activeElement)).toBe(true)
    }
  })

  it('keeps the existing provisioning API path: submit calls register with the username', async () => {
    const register = vi.mocked(useRegister)()
    render(<Admins />)
    const user = userEvent.setup()
    await user.click(screen.getByRole('button', { name: /invite admin/i }))
    const dialog = await screen.findByRole('dialog', { name: /invite admin/i })
    await user.type(within(dialog).getByLabelText(/username/i), 'newadmin')
    await user.click(within(dialog).getByRole('button', { name: /create account/i }))
    expect(register.mutateAsync).toHaveBeenCalledWith({ username: 'newadmin' })
  })

  it('keeps the per-row Create Account entry point opening the same dedicated dialog', async () => {
    render(<Admins />)
    const user = userEvent.setup()
    await user.click(screen.getAllByRole('button', { name: /create account/i })[0])
    const dialog = await screen.findByRole('dialog', { name: /invite admin/i })
    expect(dialog).toBeInTheDocument()
    expect(within(dialog).getAllByText(/jane smith/i).length).toBe(2)
  })

  it('captures the opener from the active element when the ref is empty (StrictMode remount)', async () => {
    render(<StrictMode><Admins /></StrictMode>)
    const user = userEvent.setup()
    await user.click(screen.getByRole('button', { name: /invite admin/i }))
    const dialog = await screen.findByRole('dialog', { name: /invite admin/i })
    expect(dialog).toBeInTheDocument()
    await user.keyboard('{Escape}')
    expect(screen.queryByRole('dialog', { name: /invite admin/i })).not.toBeInTheDocument()
  })

  it('handles tab and focus guards when the dialog node is absent (member id 0)', async () => {
    vi.mocked(usePeopleList).mockReturnValue({
      data: {
        content: [{ id: 0, firstName: 'Zero', lastName: 'Id', middleName: '', tel: '1', church: { id: 1, name: 'Grace Church' }, userId: null, phoneNumber: '1' }],
        totalPages: 1, totalElements: 1,
      },
      isLoading: false,
    } as any)
    render(<Admins />)
    const user = userEvent.setup()
    await user.click(screen.getByRole('button', { name: /create account/i }))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    await user.tab()
    document.body.dispatchEvent(new FocusEvent('focusin', { bubbles: true }))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })
})
