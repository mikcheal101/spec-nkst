import { render, screen } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return {
    ...actual,
    useNavigate: () => vi.fn(),
    useParams: () => ({ userId: '77' }),
    useLocation: () => ({ pathname: '/members/by-user/77' }),
  }
})
vi.mock('react-hot-toast', () => ({ default: { success: vi.fn(), error: vi.fn() } }))

const mockUseAllChurches = vi.fn(() => ({ data: { content: [] } }))
vi.mock('../../../hooks/useChurches', () => ({
  useAllChurches: (...args: unknown[]) => mockUseAllChurches(...args),
}))

const mockUseAccountDirectory = vi.fn()
vi.mock('../../../hooks/usePeople', () => ({
  usePerson: vi.fn(() => ({ data: undefined, isLoading: false })),
  useDeacon: vi.fn(() => ({ data: undefined, isLoading: false })),
  useElder: vi.fn(() => ({ data: undefined, isLoading: false })),
  useUpdatePerson: vi.fn(() => ({ mutateAsync: vi.fn(), isPending: false })),
  useUpdateDeacon: vi.fn(() => ({ mutateAsync: vi.fn(), isPending: false })),
  useUpdateElder: vi.fn(() => ({ mutateAsync: vi.fn(), isPending: false })),
  useDeletePerson: vi.fn(() => ({ mutateAsync: vi.fn(), isPending: false })),
  useDeleteDeacon: vi.fn(() => ({ mutateAsync: vi.fn(), isPending: false })),
  useDeleteElder: vi.fn(() => ({ mutateAsync: vi.fn(), isPending: false })),
  useMakeChurchAdmin: vi.fn(() => ({ mutateAsync: vi.fn(), isPending: false })),
  useMemberDirectory: vi.fn(() => ({ data: undefined, isLoading: false, isError: false })),
  useAccountDirectory: () => mockUseAccountDirectory(),
}))

vi.mock('../../../context/AuthContext', () => ({
  useAuth: () => ({
    user: { username: 'elder-a', permissions: ['MEMBERS:VIEW'], roles: ['ELDER'] },
    hasPermission: (required: string | string[]) => {
      const values = Array.isArray(required) ? required : [required]
      return values.every((value) => ['MEMBERS:VIEW'].includes(value))
    },
  }),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))

import PersonDetail from '../components/PersonDetail'

describe('PersonDetail account-only directory', () => {
  beforeEach(() => {
    mockUseAllChurches.mockClear()
  })

  it('renders the account identity and affiliation with no management fetch or controls', () => {
    mockUseAccountDirectory.mockReturnValue({
      data: {
        userId: 77, username: 'admin-a', fullName: 'Ada Admin',
        email: 'ada@example.test', phoneNumber: '08000000001',
        church: { id: 3, name: 'A1', address: '1 Main' }, readOnly: true,
      },
      isLoading: false,
      isError: false,
    })

    render(<PersonDetail />)

    expect(screen.getByText('scoping.readOnlyProfileHeading')).toBeInTheDocument()
    expect(screen.getAllByText('Ada Admin').length).toBeGreaterThan(0)
    expect(screen.getByText('admin-a')).toBeInTheDocument()
    expect(screen.getByText('ada@example.test')).toBeInTheDocument()
    expect(screen.getByText('A1')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /^edit$/i })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /^delete$/i })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /make church admin/i })).not.toBeInTheDocument()
    expect(mockUseAllChurches).toHaveBeenCalledWith(200, false)
  })

  it('shows the same non-disclosing unavailable state for a missing or out-of-scope account', () => {
    mockUseAccountDirectory.mockReturnValue({ data: undefined, isLoading: false, isError: true })

    render(<PersonDetail />)

    expect(screen.getByText('scoping.directoryUnavailable')).toBeInTheDocument()
    expect(screen.queryByText(/Ada Admin/)).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /^edit$/i })).not.toBeInTheDocument()
  })
})
