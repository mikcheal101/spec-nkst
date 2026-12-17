// Clerk approval queue test.
// Proves the queue lists pending Standard Members at 375px, approval
// sends the stored version, conflicts surface a retry message, and the
// page uses approved icons with zero raw Unicode emojis.

import { render, screen, fireEvent, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import type { ReactNode } from 'react'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
}))
vi.mock('../../../context/AuthContext', () => ({
  useAuth: () => ({
    user: { username: 'clerk', permissions: ['MEMBERS:UPDATE'], churchId: 'c-1', roles: ['CLERK'] },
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
  memberTierApi: { listCommunicantApprovals: vi.fn(), approveCommunicant: vi.fn() },
  TierVersionConflict: class TierVersionConflict extends Error {
    constructor(message = 'Tier version conflict') { super(message); this.name = 'TierVersionConflict' }
  },
}))

import { memberTierApi } from '../../../services/memberTierApi'
import { showErrorToast, showSuccessToast } from '../../../shared/utils/swal'
import CommunicantApprovals from '../components/CommunicantApprovals'

const queue = [
  { memberId: 'm-1', fullName: 'Adaeze Obi', churchId: 'c-1', tier: 'STANDARD_MEMBER', version: 2, baptismApproved: true, communicantApproved: true },
  { memberId: 'm-2', fullName: 'Tunde Bakare', churchId: 'c-1', tier: 'STANDARD_MEMBER', version: 4, baptismApproved: true, communicantApproved: false },
]

function renderQueue() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  const Wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={qc}>{children}</QueryClientProvider>
  )
  window.innerWidth = 375
  return render(<CommunicantApprovals />, { wrapper: Wrapper })
}

const EMOJI_MIN = 0x1f300
const EMOJI_MAX = 0x1faff
const SYMBOL_MIN = 0x2600
const SYMBOL_MAX = 0x27bf

function hasEmoji(text: string): boolean {
  for (const ch of text) {
    const cp = ch.codePointAt(0) ?? 0
    if ((cp >= EMOJI_MIN && cp <= EMOJI_MAX) || (cp >= SYMBOL_MIN && cp <= SYMBOL_MAX)) return true
  }
  return false
}

beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(memberTierApi.listCommunicantApprovals).mockResolvedValue(queue as any)
})

describe('CommunicantApprovals', () => {
  it('lists pending members with approved icons and no emojis', async () => {
    const { container } = renderQueue()
    await waitFor(() => expect(screen.getByText('Adaeze Obi')).toBeInTheDocument())
    expect(screen.getByText('Tunde Bakare')).toBeInTheDocument()
    expect(memberTierApi.listCommunicantApprovals).toHaveBeenCalledWith('c-1')
    expect(container.querySelectorAll('svg').length).toBeGreaterThan(0)
    expect(hasEmoji(document.body.textContent ?? '')).toBe(false)
  })

  it('approves with the stored version and toasts success', async () => {
    vi.mocked(memberTierApi.approveCommunicant).mockResolvedValue({} as any)
    renderQueue()
    await waitFor(() => expect(screen.getByText('Adaeze Obi')).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Approve Adaeze Obi' }))
    await waitFor(() => expect(memberTierApi.approveCommunicant).toHaveBeenCalledWith('m-1', 2))
    expect(showSuccessToast).toHaveBeenCalled()
  })

  it('disables approval while communicant evidence is pending', async () => {
    renderQueue()
    await waitFor(() => expect(screen.getByText('Tunde Bakare')).toBeInTheDocument())
    expect(screen.getByRole('button', { name: 'Approve Tunde Bakare' })).toBeDisabled()
  })

  it('surfaces a retry message on version conflict', async () => {
    const { TierVersionConflict } = await import('../../../services/memberTierApi')
    vi.mocked(memberTierApi.approveCommunicant).mockRejectedValue(new TierVersionConflict())
    renderQueue()
    await waitFor(() => expect(screen.getByText('Adaeze Obi')).toBeInTheDocument())
    fireEvent.click(screen.getByRole('button', { name: 'Approve Adaeze Obi' }))
    await waitFor(() => expect(showErrorToast).toHaveBeenCalledWith(expect.stringMatching(/reload/i)))
  })

  it('renders identical denial when the queue read is forbidden', async () => {
    vi.mocked(memberTierApi.listCommunicantApprovals).mockRejectedValue(new Error('Access denied'))
    renderQueue()
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Access denied'))
  })
})
