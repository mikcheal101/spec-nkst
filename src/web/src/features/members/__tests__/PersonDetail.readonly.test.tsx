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
    useParams: () => ({ id: '1' }),
    useLocation: () => ({ pathname: '/members/1' }),
  }
})
vi.mock('react-hot-toast', () => ({ default: { success: vi.fn(), error: vi.fn() } }))

const mockUseAllChurches = vi.fn(() => ({ data: { content: [] } }))
vi.mock('../../../hooks/useChurches', () => ({
  useAllChurches: (...args: unknown[]) => mockUseAllChurches(...args),
}))

const mockUseMemberDirectory = vi.fn()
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
  useMemberDirectory: () => mockUseMemberDirectory(),
  useAccountDirectory: vi.fn(() => ({ data: undefined, isLoading: false, isError: false })),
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

describe('PersonDetail read-only directory', () => {
  beforeEach(() => {
    mockUseMemberDirectory.mockReturnValue({
      data: {
        id: 1, firstName: 'Ada', lastName: 'Obi', gender: 'FEMALE',
        church: { id: 3, name: 'A1', address: '1 Main' }, readOnly: true,
      },
      isLoading: false,
      isError: false,
    })
    mockUseAllChurches.mockClear()
  })

  it('renders identity and affiliation without management controls or a church fetch', () => {
    render(<PersonDetail />)

    expect(screen.getByText('scoping.readOnlyMemberHeading')).toBeInTheDocument()
    expect(screen.getAllByText('Ada Obi').length).toBeGreaterThan(0)
    expect(screen.getByText('A1')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /^edit$/i })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /^delete$/i })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /make church admin/i })).not.toBeInTheDocument()
    expect(mockUseAllChurches).toHaveBeenCalledWith(200, false)
  })
})
