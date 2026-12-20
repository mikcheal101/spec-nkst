// Clerk approval queue edge-case test.
// Covers the branches the happy-path suite misses: an empty queue, a clerk
// without a church scope (query disabled), baptism-pending disablement, a
// busy approve button, and generic/non-Error approval failures.

import { render, screen, fireEvent, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import type { ReactNode } from 'react'

const mocks = vi.hoisted(() => ({
  user: { username: 'clerk', permissions: ['MEMBERS:UPDATE'], churchId: 'c-1', roles: ['CLERK'] } as any,
  list: vi.fn(),
  approve: vi.fn(),
}))

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
}))
vi.mock('../../../context/AuthContext', () => ({
  useAuth: () => ({
    user: mocks.user,
    hasPermission: () => true,
  }),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))
vi.mock('../../../shared/utils/swal', () => ({
  showSuccessToast: vi.fn(),
  showErrorToast: vi.fn(),
  showConfirm: vi.fn(),
}))
vi.mock('../../../services/memberTierApi', () => ({
  memberTierApi: {
    listCommunicantApprovals: (...args: unknown[]) => mocks.list(...args),
    approveCommunicant: (...args: unknown[]) => mocks.approve(...args),
  },
  TierVersionConflict: class TierVersionConflict extends Error {
    constructor(message = 'Tier version conflict') { super(message); this.name = 'TierVersionConflict' }
  },
}))

import { showErrorToast, showSuccessToast } from '../../../shared/utils/swal'
import CommunicantApprovals from '../components/CommunicantApprovals'

const ITEM = {
  memberId: 'm-1', fullName: 'Adaeze Obi', churchId: 'c-1', tier: 'STANDARD_MEMBER', version: 2,
  baptismApproved: true, communicantApproved: true,
}

function renderPage() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  const Wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={qc}>{children}</QueryClientProvider>
  )
  window.innerWidth = 375
  return render(<CommunicantApprovals />, { wrapper: Wrapper })
}

beforeEach(() => {
  mocks.list.mockReset()
  mocks.approve.mockReset()
  vi.clearAllMocks()
  mocks.user = { username: 'clerk', permissions: ['MEMBERS:UPDATE'], churchId: 'c-1', roles: ['CLERK'] }
  mocks.list.mockResolvedValue([ITEM])
})

describe('CommunicantApprovals edge cases', () => {
  it('shows the empty state when the queue has no pending members', async () => {
    mocks.list.mockResolvedValue([])
    renderPage()
    await waitFor(() => expect(screen.getByText('No pending approvals.')).toBeInTheDocument())
    expect(screen.queryByRole('table')).not.toBeInTheDocument()
  })

  it('disables the queue query when the clerk has no church scope', async () => {
    mocks.user = null
    renderPage()
    await waitFor(() => expect(screen.getByText('No pending approvals.')).toBeInTheDocument())
    expect(mocks.list).not.toHaveBeenCalled()
  })

  it('disables approval while baptism evidence is pending', async () => {
    mocks.list.mockResolvedValue([{ ...ITEM, baptismApproved: false }])
    renderPage()
    await waitFor(() => expect(screen.getByText('Adaeze Obi')).toBeInTheDocument())
    expect(screen.getByRole('button', { name: 'Approve Adaeze Obi' })).toBeDisabled()
    expect(screen.getAllByText('Pending').length).toBeGreaterThan(0)
  })

  it('disables the button while an approval is in flight', async () => {
    let release!: (v: unknown) => void
    mocks.approve.mockReturnValue(new Promise((resolve) => { release = resolve }))
    renderPage()
    await waitFor(() => expect(screen.getByText('Adaeze Obi')).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Approve Adaeze Obi' }))
    await waitFor(() => expect(screen.getByRole('button', { name: 'Approve Adaeze Obi' })).toBeDisabled())
    release({ memberId: 'm-1', version: 3 })
    await waitFor(() => expect(showSuccessToast).toHaveBeenCalledWith('Communicant approved'))
  })

  it('surfaces the server message for a non-conflict approval failure', async () => {
    mocks.approve.mockRejectedValue(new Error('Church locked'))
    renderPage()
    await waitFor(() => expect(screen.getByText('Adaeze Obi')).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Approve Adaeze Obi' }))
    await waitFor(() => expect(showErrorToast).toHaveBeenCalledWith('Church locked'))
  })

  it('falls back to a generic message for a non-Error rejection', async () => {
    mocks.approve.mockRejectedValue('offline')
    renderPage()
    await waitFor(() => expect(screen.getByText('Adaeze Obi')).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Approve Adaeze Obi' }))
    await waitFor(() => expect(showErrorToast).toHaveBeenCalledWith('Approval failed'))
  })
})
