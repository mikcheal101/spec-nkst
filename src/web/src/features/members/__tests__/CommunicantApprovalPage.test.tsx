/**
 * T020 [US1] Clerk communicant approval page (TDD: red first).
 *
 * The member approval workflow moves from mobile to the web portal. The page
 * reuses the existing approval queue UI (the CommunicantApprovals header,
 * states, table and memberTierApi) and adds a fail-closed authorization
 * boundary: a session without clerk authority renders the exact denial
 * contract and the queue never mounts, so no list, approve, toast, or cache
 * side effect can fire.
 */
import { render, screen, waitFor, fireEvent } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import type { ReactNode } from 'react'

const mocks = vi.hoisted(() => ({
  user: { username: 'clerk', permissions: ['MEMBERS:UPDATE'], churchId: 'c-1', roles: ['CLERK'] } as any,
  list: vi.fn(),
  approve: vi.fn(),
  successToast: vi.fn(),
  errorToast: vi.fn(),
}))

vi.mock('../../../context/AuthContext', () => ({
  useAuth: () => ({ user: mocks.user, hasPermission: () => true }),
  AuthProvider: ({ children }: { children: ReactNode }) => <>{children}</>,
}))

vi.mock('../../../shared/utils/swal', () => ({
  showSuccessToast: mocks.successToast,
  showErrorToast: mocks.errorToast,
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
  TierDenied: class TierDenied extends Error {
    status: number
    constructor(message = 'Access denied', status = 403) {
      super(message)
      this.name = 'TierDenied'
      this.status = status
    }
  },
}))

import { CommunicantApprovalPage } from '../components/CommunicantApprovalPage'
import { TierDenied } from '../../../services/memberTierApi'

const ITEM = {
  memberId: 'm-1',
  fullName: 'Adaeze Obi',
  churchId: 'c-1',
  tier: 'STANDARD_MEMBER',
  version: 2,
  baptismApproved: true,
  communicantApproved: true,
}

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  const Wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
  )
  return render(<CommunicantApprovalPage />, { wrapper: Wrapper })
}

beforeEach(() => {
  vi.clearAllMocks()
  mocks.user = { username: 'clerk', permissions: ['MEMBERS:UPDATE'], churchId: 'c-1', roles: ['CLERK'] }
  mocks.list.mockResolvedValue([ITEM])
})

describe('CommunicantApprovalPage', () => {
  it('shows a loading placeholder while the queue request is in flight', async () => {
    let resolveQueue!: (value: unknown) => void
    mocks.list.mockReturnValue(new Promise((resolve) => { resolveQueue = resolve }))
    renderPage()
    expect(document.querySelector('.skeleton-table')).toBeInTheDocument()
    expect(screen.queryByText('No pending approvals.')).not.toBeInTheDocument()
    expect(screen.queryByText('Adaeze Obi')).not.toBeInTheDocument()
    resolveQueue([ITEM])
    expect(await screen.findByText('Adaeze Obi')).toBeInTheDocument()
  })

  it('shows the empty state when no member awaits approval', async () => {
    mocks.list.mockResolvedValue([])
    renderPage()
    expect(await screen.findByText('No pending approvals.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /approve/i })).not.toBeInTheDocument()
    expect(mocks.approve).not.toHaveBeenCalled()
  })

  it('shows the error state with no approval side effects when the queue fails', async () => {
    mocks.list.mockRejectedValue(new Error('network down'))
    renderPage()
    expect(await screen.findByRole('alert')).toHaveTextContent('Access denied')
    expect(screen.queryByText('Adaeze Obi')).not.toBeInTheDocument()
    expect(mocks.approve).not.toHaveBeenCalled()
    expect(mocks.successToast).not.toHaveBeenCalled()
  })

  it('approves with the stored version, toasts success, and refreshes the queue', async () => {
    mocks.approve.mockResolvedValue({ memberId: 'm-1', version: 3 })
    renderPage()
    await screen.findByText('Adaeze Obi')
    fireEvent.click(screen.getByRole('button', { name: 'Approve Adaeze Obi' }))
    await waitFor(() => expect(mocks.approve).toHaveBeenCalledWith('m-1', 2))
    await waitFor(() => expect(mocks.successToast).toHaveBeenCalledWith('Communicant approved'))
    await waitFor(() => expect(mocks.list).toHaveBeenCalledTimes(2))
    expect(mocks.errorToast).not.toHaveBeenCalled()
  })

  it('surfaces an approval denial without success or refresh side effects', async () => {
    mocks.approve.mockRejectedValue(new TierDenied('Access denied', 403))
    renderPage()
    await screen.findByText('Adaeze Obi')
    fireEvent.click(screen.getByRole('button', { name: 'Approve Adaeze Obi' }))
    await waitFor(() => expect(mocks.errorToast).toHaveBeenCalledWith('Access denied'))
    expect(mocks.successToast).not.toHaveBeenCalled()
    expect(mocks.list).toHaveBeenCalledTimes(1)
  })

  it('denies a session without clerk authority using the exact 403 contract and zero side effects', () => {
    mocks.user = { username: 'viewer', permissions: ['MEMBERS:READ'], churchId: 'c-1', roles: ['CLERK'] }
    renderPage()
    expect(screen.getByTestId('communicant-approval-denied')).toBeInTheDocument()
    expect(screen.getByTestId('communicant-approval-denied-code')).toHaveTextContent('403 AUTHZ_FORBIDDEN')
    expect(screen.queryByRole('table')).not.toBeInTheDocument()
    expect(mocks.list).not.toHaveBeenCalled()
    expect(mocks.approve).not.toHaveBeenCalled()
    expect(mocks.successToast).not.toHaveBeenCalled()
    expect(mocks.errorToast).not.toHaveBeenCalled()
  })

  it('denies an unauthenticated session using the exact 401 contract and zero side effects', () => {
    mocks.user = null
    renderPage()
    expect(screen.getByTestId('communicant-approval-denied-code')).toHaveTextContent('401 UNAUTHENTICATED')
    expect(mocks.list).not.toHaveBeenCalled()
    expect(mocks.approve).not.toHaveBeenCalled()
  })
})
