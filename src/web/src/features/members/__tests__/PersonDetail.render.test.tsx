import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))

const mockNavigate = vi.fn()
const mockLocation = { pathname: '/members/1' }
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return { ...actual, useNavigate: () => mockNavigate, useParams: () => ({ id: '1' }), useLocation: () => mockLocation, useSearchParams: () => [new URLSearchParams(), vi.fn()] }
})
vi.mock('react-hot-toast', () => ({ default: { success: vi.fn(), error: vi.fn() } }))
vi.mock('../../../context/AuthContext', () => ({
  useAuth: () => ({
    user: { username: 'admin', permissions: ['can_read_members', 'can_update_members', 'can_create_members', 'can_delete_members', 'can_read_church', 'can_update_church', 'can_read_pastor', 'can_read_elders', 'can_read_deacons', 'can_update_deacons', 'can_delete_deacons', 'can_read_settings'], churchId: '1', roles: ['ADMIN'] },
    login: vi.fn(), logout: vi.fn(), loading: false,
    hasPermission: () => true,
  }),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))

vi.mock('../../../hooks/usePeople', () => ({
  usePerson: vi.fn(),
  useDeacon: vi.fn(),
  useElder: vi.fn(),
  useUpdatePerson: vi.fn(),
  useUpdateDeacon: vi.fn(),
  useUpdateElder: vi.fn(),
  useDeletePerson: vi.fn(),
  useDeleteDeacon: vi.fn(),
  useDeleteElder: vi.fn(),
  useMakeChurchAdmin: vi.fn(),
  useMemberDirectory: vi.fn(() => ({ data: undefined, isLoading: false, isError: false })),
  useAccountDirectory: vi.fn(() => ({ data: undefined, isLoading: false, isError: false })),
}))
vi.mock('../../../hooks/useChurches', () => ({
  useAllChurches: vi.fn(() => ({
    data: { content: [{ id: 1, name: 'Grace Church' }] },
  })),
}))

import PersonDetail from '../components/PersonDetail'
import { usePerson } from '../../../hooks/usePeople'
import { defaultPersonData, resetPersonDetailMocks } from './personDetailHarness'

beforeEach(() => {
  vi.clearAllMocks()
  mockNavigate.mockClear()
  mockLocation.pathname = '/members/1'
  resetPersonDetailMocks()
})

describe('PersonDetail rendering', () => {
  it('renders person details', () => {
    render(<PersonDetail />)
    expect(screen.getAllByText('John M Doe').length).toBeGreaterThan(0)
    expect(screen.getAllByText('Grace Church').length).toBeGreaterThan(0)
    expect(screen.getAllByText('1234567').length).toBeGreaterThan(0)
    expect(screen.getAllByText('john@test.com').length).toBeGreaterThan(0)
    expect(screen.getAllByText('Male').length).toBeGreaterThan(0)
  })

  it('shows loading state', () => {
    vi.mocked(usePerson).mockReturnValue({ data: undefined, isLoading: true } as any)
    render(<PersonDetail />)
    expect(document.querySelector('.skeleton')).toBeInTheDocument()
  })

  it('shows not found when person is null', () => {
    vi.mocked(usePerson).mockReturnValue({ data: null, isLoading: false } as any)
    render(<PersonDetail />)
    expect(screen.getByText('Member not found')).toBeInTheDocument()
    expect(screen.getByText('Back to Members')).toBeInTheDocument()
  })

  it('navigates back from not found state', async () => {
    vi.mocked(usePerson).mockReturnValue({ data: null, isLoading: false } as any)
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Back to Members'))
    expect(mockNavigate).toHaveBeenCalledWith('/members')
  })

  it('navigates back via breadcrumb', async () => {
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Members'))
    expect(mockNavigate).toHaveBeenCalledWith('/members')
  })

  it('shows baptism record details', () => {
    render(<PersonDetail />)
    expect(screen.getAllByText('Communicant').length).toBeGreaterThan(0)
    expect(screen.getByText('John 3:16')).toBeInTheDocument()
    expect(screen.getByText('Pastor James')).toBeInTheDocument()
    expect(screen.getByText('First baptism')).toBeInTheDocument()
    expect(screen.getByText('Main Hall')).toBeInTheDocument()
    expect(screen.getByText('#101')).toBeInTheDocument()
  })

  it('renders person without baptism record', () => {
    vi.mocked(usePerson).mockReturnValue({
      data: { ...defaultPersonData, baptismRecord: null, baptised: false, isBaptised: false },
      isLoading: false,
    } as any)
    render(<PersonDetail />)
    expect(screen.getByText('No baptism record available')).toBeInTheDocument()
  })

  it('renders person without church', () => {
    vi.mocked(usePerson).mockReturnValue({
      data: { ...defaultPersonData, church: null },
      isLoading: false,
    } as any)
    render(<PersonDetail />)
    expect(screen.getByText('Not assigned')).toBeInTheDocument()
  })

  it('renders person without date of birth', () => {
    vi.mocked(usePerson).mockReturnValue({
      data: { ...defaultPersonData, dateOfBirth: null },
      isLoading: false,
    } as any)
    render(<PersonDetail />)
    expect(screen.queryByText('years')).not.toBeInTheDocument()
  })

  it('renders person without email and phone', () => {
    vi.mocked(usePerson).mockReturnValue({
      data: { ...defaultPersonData, emailAddress: null, email: null, tel: null, phoneNumber: null },
      isLoading: false,
    } as any)
    render(<PersonDetail />)
    expect(screen.getAllByText('Not provided').length).toBeGreaterThan(0)
  })

  it('renders person without address', () => {
    vi.mocked(usePerson).mockReturnValue({
      data: { ...defaultPersonData, address: null },
      isLoading: false,
    } as any)
    render(<PersonDetail />)
    expect(screen.getByText('Not recorded')).toBeInTheDocument()
  })

  it('navigates to church detail', async () => {
    const user = userEvent.setup()
    render(<PersonDetail />)
    const churchBtns = screen.getAllByText('Grace Church')
    await user.click(churchBtns[0])
    expect(mockNavigate).toHaveBeenCalled()
  })

  it('shows position field', () => {
    render(<PersonDetail />)
    expect(screen.getAllByText('Member').length).toBeGreaterThan(0)
  })

  it('renders person with fallback gender', () => {
    vi.mocked(usePerson).mockReturnValue({
      data: { ...defaultPersonData, gender: null },
      isLoading: false,
    } as any)
    render(<PersonDetail />)
  })

  it('renders person with email fallback', () => {
    vi.mocked(usePerson).mockReturnValue({
      data: { ...defaultPersonData, emailAddress: null, email: 'fallback@test.com', tel: null, phoneNumber: '9999' },
      isLoading: false,
    } as any)
    render(<PersonDetail />)
    expect(screen.getAllByText('fallback@test.com').length).toBeGreaterThan(0)
    expect(screen.getAllByText('9999').length).toBeGreaterThan(0)
  })

  it('renders church name without id as plain text', () => {
    vi.mocked(usePerson).mockReturnValue({
      data: { ...defaultPersonData, church: { id: null, name: 'Unknown Church' } },
      isLoading: false,
    } as any)
    render(<PersonDetail />)
    const spans = screen.getAllByText('Unknown Church')
    expect(spans.length).toBeGreaterThan(0)
    expect(mockNavigate).not.toHaveBeenCalled()
  })
})
