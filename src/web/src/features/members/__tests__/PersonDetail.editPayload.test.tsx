import { render, screen, fireEvent, waitFor } from '@testing-library/react'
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
import { defaultPersonData, getInputByLabel, mockMutateAsync, resetPersonDetailMocks } from './personDetailHarness'

beforeEach(() => {
  vi.clearAllMocks()
  mockNavigate.mockClear()
  mockLocation.pathname = '/members/1'
  resetPersonDetailMocks()
})

describe('PersonDetail edit payloads', () => {
  it('submits edit form with baptism toggled off', async () => {
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    const toggle = screen.getByRole('checkbox')
    await user.click(toggle)
    expect(screen.getByText('Non-Communicant Member')).toBeInTheDocument()
    fireEvent.submit(document.querySelector('form')!)
    await waitFor(() => expect(mockMutateAsync).toHaveBeenCalled())
    const callArg = mockMutateAsync.mock.calls[0][0]
    expect(callArg.data.isBaptised).toBe(false)
    expect(callArg.data).not.toHaveProperty('serialNumber')
    expect(callArg.data).not.toHaveProperty('dateOfBaptism')
  })

  it('submits edit form with empty churchId sending null', async () => {
    vi.mocked(usePerson).mockReturnValue({
      data: { ...defaultPersonData, church: null },
      isLoading: false,
    } as any)
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    fireEvent.submit(document.querySelector('form')!)
    await waitFor(() => expect(mockMutateAsync).toHaveBeenCalled())
    const callArg = mockMutateAsync.mock.calls[0][0]
    expect(callArg.data.churchId).toBeNull()
  })

  it('edit form submits with baptism on and empty serialNumber sends null', async () => {
    vi.mocked(usePerson).mockReturnValue({
      data: {
        ...defaultPersonData,
        baptismRecord: { serialNumber: null, dateOfBaptism: '2020-01-01', worshipCenter: 'Hall', baptizedBy: 'Pastor', bibleVerse: 'John 3:16', remark: '' },
      },
      isLoading: false,
    } as any)
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    fireEvent.submit(document.querySelector('form')!)
    await waitFor(() => expect(mockMutateAsync).toHaveBeenCalled())
    const callArg = mockMutateAsync.mock.calls[0][0]
    expect(callArg.data.isBaptised).toBe(true)
    expect(callArg.data.serialNumber).toBeNull()
  })

  it('handleEdit sends null for empty baptism fields', async () => {
    vi.mocked(usePerson).mockReturnValue({
      data: {
        ...defaultPersonData,
        baptismRecord: { serialNumber: 42, dateOfBaptism: '2020-01-01', worshipCenter: 'Main', baptizedBy: 'Pastor', bibleVerse: 'John', remark: 'Note' },
      },
      isLoading: false,
    } as any)
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    await user.clear(getInputByLabel('Serial Number'))
    await user.clear(getInputByLabel('Date of Baptism'))
    await user.clear(getInputByLabel('Worship Center'))
    await user.clear(getInputByLabel('Bible Verse'))
    await user.clear(getInputByLabel('Baptised By'))
    await user.clear(getInputByLabel('Remark'))
    fireEvent.submit(document.querySelector('form')!)
    await waitFor(() => expect(mockMutateAsync).toHaveBeenCalled())
    const callArg = mockMutateAsync.mock.calls[0][0]
    expect(callArg.data.serialNumber).toBeNull()
    expect(callArg.data.dateOfBaptism).toBeNull()
    expect(callArg.data.worshipCenter).toBeNull()
    expect(callArg.data.bibleVerse).toBeNull()
    expect(callArg.data.baptisedBy).toBeNull()
    expect(callArg.data.remark).toBeNull()
  })

  it('handleEdit with empty middleName sends null', async () => {
    vi.mocked(usePerson).mockReturnValue({
      data: { ...defaultPersonData, middleName: '' },
      isLoading: false,
    } as any)
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    fireEvent.submit(document.querySelector('form')!)
    await waitFor(() => expect(mockMutateAsync).toHaveBeenCalled())
    const callArg = mockMutateAsync.mock.calls[0][0]
    expect(callArg.data.middleName).toBeNull()
  })

  it('edit form with baptism on and non-empty worshipCenter sends correct value', async () => {
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    fireEvent.submit(document.querySelector('form')!)
    await waitFor(() => expect(mockMutateAsync).toHaveBeenCalled())
    const callArg = mockMutateAsync.mock.calls[0][0]
    expect(callArg.data.worshipCenter).toBe('Main Hall')
    expect(callArg.data.baptisedBy).toBe('Pastor James')
    expect(callArg.data.bibleVerse).toBe('John 3:16')
  })
})
