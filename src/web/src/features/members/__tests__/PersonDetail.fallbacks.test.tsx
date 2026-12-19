import { render, screen } from '@testing-library/react'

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

describe('PersonDetail fallbacks', () => {
  it('renders church without address', () => {
    vi.mocked(usePerson).mockReturnValue({
      data: { ...defaultPersonData, church: { id: 1, name: 'Grace Church', address: null } },
      isLoading: false,
    } as any)
    render(<PersonDetail />)
    expect(screen.getAllByText('Grace Church').length).toBeGreaterThan(0)
    expect(screen.queryByText('Church address')).not.toBeInTheDocument()
  })

  it('hides position when person has no position', () => {
    vi.mocked(usePerson).mockReturnValue({
      data: { ...defaultPersonData, position: null },
      isLoading: false,
    } as any)
    render(<PersonDetail />)
    expect(screen.queryByText('Position')).not.toBeInTheDocument()
  })

  it('hides baptism sub-fields when record fields are null', () => {
    vi.mocked(usePerson).mockReturnValue({
      data: {
        ...defaultPersonData,
        baptismRecord: { serialNumber: null, dateOfBaptism: null, worshipCenter: null, baptizedBy: null, bibleVerse: null, remark: null },
      },
      isLoading: false,
    } as any)
    render(<PersonDetail />)
    expect(screen.queryByText('Date of baptism')).not.toBeInTheDocument()
    expect(screen.queryByText('Serial number')).not.toBeInTheDocument()
    expect(screen.queryByText('Worship center')).not.toBeInTheDocument()
    expect(screen.queryByText('Baptised by')).not.toBeInTheDocument()
    expect(screen.queryByText('Bible verse')).not.toBeInTheDocument()
    expect(screen.queryByText('Remark')).not.toBeInTheDocument()
  })

  it('renders baptism record with only some fields present', () => {
    vi.mocked(usePerson).mockReturnValue({
      data: {
        ...defaultPersonData,
        baptismRecord: { serialNumber: 50, dateOfBaptism: '2020-03-15', worshipCenter: null, baptizedBy: null, bibleVerse: null, remark: null },
      },
      isLoading: false,
    } as any)
    render(<PersonDetail />)
    expect(screen.getByText('#50')).toBeInTheDocument()
    expect(screen.getByText(/March 15, 2020/)).toBeInTheDocument()
    expect(screen.queryByText('Worship center')).not.toBeInTheDocument()
    expect(screen.queryByText('Baptised by')).not.toBeInTheDocument()
  })

  it('formatDate returns raw string on invalid date', () => {
    vi.mocked(usePerson).mockReturnValue({
      data: {
        ...defaultPersonData,
        baptismRecord: { ...defaultPersonData.baptismRecord, dateOfBaptism: 'not-a-date' },
      },
      isLoading: false,
    } as any)
    render(<PersonDetail />)
    expect(screen.getByText('not-a-date')).toBeInTheDocument()
  })

  it('computeAge decrements age when birthday has not occurred yet this year', () => {
    const futureMonth = new Date().getMonth() + 1
    const futureDay = new Date().getDate() + 1
    const dob = `2000-${String(futureMonth).padStart(2, '0')}-${String(Math.min(futureDay, 28)).padStart(2, '0')}`
    vi.mocked(usePerson).mockReturnValue({
      data: { ...defaultPersonData, dateOfBirth: dob },
      isLoading: false,
    } as any)
    render(<PersonDetail />)
    expect(screen.getByText(/years old/)).toBeInTheDocument()
  })

  it('person baptised but with no baptism record shows neither record nor no-record text', () => {
    vi.mocked(usePerson).mockReturnValue({
      data: { ...defaultPersonData, baptismRecord: null, baptised: true, isBaptised: true },
      isLoading: false,
    } as any)
    render(<PersonDetail />)
    expect(screen.getAllByText('Communicant').length).toBeGreaterThan(0)
    expect(screen.queryByText('No baptism record available')).not.toBeInTheDocument()
  })

  it('person with no middle name hides middle name field', () => {
    vi.mocked(usePerson).mockReturnValue({
      data: { ...defaultPersonData, middleName: '' },
      isLoading: false,
    } as any)
    render(<PersonDetail />)
    expect(screen.queryByText('Middle name')).not.toBeInTheDocument()
  })

  it('contact bar shows only phone when no email or church', () => {
    vi.mocked(usePerson).mockReturnValue({
      data: { ...defaultPersonData, emailAddress: null, email: null, church: null },
      isLoading: false,
    } as any)
    render(<PersonDetail />)
    expect(screen.getAllByText('1234567').length).toBeGreaterThan(0)
    expect(screen.queryByText('john@test.com')).not.toBeInTheDocument()
  })

  it('contact bar shows only email when no phone or church', () => {
    vi.mocked(usePerson).mockReturnValue({
      data: { ...defaultPersonData, tel: null, phoneNumber: null, church: null },
      isLoading: false,
    } as any)
    render(<PersonDetail />)
    expect(screen.getAllByText('john@test.com').length).toBeGreaterThan(0)
  })

  it('person with baptised undefined falls back to isBaptised then false', () => {
    vi.mocked(usePerson).mockReturnValue({
      data: { ...defaultPersonData, baptised: undefined, isBaptised: undefined },
      isLoading: false,
    } as any)
    render(<PersonDetail />)
    expect(screen.getAllByText('Non-communicant').length).toBeGreaterThan(0)
  })

  it('person with baptised undefined uses isBaptised true', () => {
    vi.mocked(usePerson).mockReturnValue({
      data: { ...defaultPersonData, baptised: undefined, isBaptised: true },
      isLoading: false,
    } as any)
    render(<PersonDetail />)
    expect(screen.getAllByText('Communicant').length).toBeGreaterThan(0)
  })

  it('person with empty firstName and lastName renders correctly', () => {
    vi.mocked(usePerson).mockReturnValue({
      data: { ...defaultPersonData, firstName: '', lastName: '' },
      isLoading: false,
    } as any)
    render(<PersonDetail />)
    expect(screen.getAllByText('M').length).toBeGreaterThan(0)
  })

  it('baptism record with only worshipCenter and bibleVerse', () => {
    vi.mocked(usePerson).mockReturnValue({
      data: {
        ...defaultPersonData,
        baptismRecord: { serialNumber: null, dateOfBaptism: null, worshipCenter: 'Main', baptizedBy: null, bibleVerse: 'Romans', remark: 'Note' },
      },
      isLoading: false,
    } as any)
    render(<PersonDetail />)
    expect(screen.getByText('Main')).toBeInTheDocument()
    expect(screen.getByText('Romans')).toBeInTheDocument()
    expect(screen.getByText('Note')).toBeInTheDocument()
    expect(screen.queryByText('Serial number')).not.toBeInTheDocument()
    expect(screen.queryByText('Date of baptism')).not.toBeInTheDocument()
    expect(screen.queryByText('Baptised by')).not.toBeInTheDocument()
  })

  it('church name with no churchId renders plain text in both locations', () => {
    vi.mocked(usePerson).mockReturnValue({
      data: { ...defaultPersonData, church: { id: null, name: 'My Church' } },
      isLoading: false,
    } as any)
    render(<PersonDetail />)
    const allChurches = screen.getAllByText('My Church')
    expect(allChurches.length).toBeGreaterThanOrEqual(2)
  })

  it('person with only baptism record fields remark and baptizedBy', () => {
    vi.mocked(usePerson).mockReturnValue({
      data: {
        ...defaultPersonData,
        baptismRecord: { serialNumber: null, dateOfBaptism: null, worshipCenter: null, baptizedBy: 'Pastor John', bibleVerse: null, remark: 'Special' },
      },
      isLoading: false,
    } as any)
    render(<PersonDetail />)
    expect(screen.getByText('Pastor John')).toBeInTheDocument()
    expect(screen.getByText('Special')).toBeInTheDocument()
  })
})
