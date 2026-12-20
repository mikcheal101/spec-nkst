import { render, screen, fireEvent, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import toast from 'react-hot-toast'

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
import { useMakeChurchAdmin, usePerson, useUpdatePerson } from '../../../hooks/usePeople'
import { defaultPersonData, getInputByLabel, mockMutateAsync, resetPersonDetailMocks } from './personDetailHarness'

beforeEach(() => {
  vi.clearAllMocks()
  mockNavigate.mockClear()
  mockLocation.pathname = '/members/1'
  resetPersonDetailMocks()
})

describe('PersonDetail edit dialog', () => {
  it('opens edit form', async () => {
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    expect(screen.getByText('Edit Member')).toBeInTheDocument()
  })

  it('closes edit form via cancel', async () => {
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    const cancelBtn = screen.getByText('Cancel')
    await user.click(cancelBtn)
    expect(screen.queryByText('Edit Member')).not.toBeInTheDocument()
  })

  it('closes edit form via overlay click', async () => {
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    fireEvent.click(document.querySelector('.mf-overlay')!)
    expect(screen.queryByText('Edit Member')).not.toBeInTheDocument()
  })

  it('closes edit form via close button', async () => {
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    const closeBtn = document.querySelector('.mf-close')!
    await user.click(closeBtn)
    expect(screen.queryByText('Edit Member')).not.toBeInTheDocument()
  })

  it('submits edit form successfully', async () => {
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    fireEvent.submit(document.querySelector('form')!)
    await waitFor(() => expect(mockMutateAsync).toHaveBeenCalled())
  })

  it('handles edit form error', async () => {
    mockMutateAsync.mockRejectedValueOnce(new Error('Update failed'))
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    fireEvent.submit(document.querySelector('form')!)
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('Update failed'))
  })

  it('handles edit form non-Error exception', async () => {
    mockMutateAsync.mockRejectedValueOnce('string err')
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    fireEvent.submit(document.querySelector('form')!)
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('Failed to update member'))
  })

  it('opens edit form with baptism fields', async () => {
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    expect(screen.getByText('Baptism Details')).toBeInTheDocument()
  })

  it('toggles baptism off in edit form', async () => {
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    const toggle = screen.getByRole('checkbox')
    await user.click(toggle)
    expect(screen.queryByText('Baptism Details')).not.toBeInTheDocument()
    expect(screen.getByText('Non-Communicant Member')).toBeInTheDocument()
  })

  it('shows Make Church Admin button when church selected', async () => {
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    expect(screen.getByText('Make Church Admin')).toBeInTheDocument()
  })

  it('calls Make Church Admin', async () => {
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    await user.click(screen.getByText('Make Church Admin'))
    await waitFor(() => expect(mockMutateAsync).toHaveBeenCalled())
  })

  it('handles Make Church Admin error', async () => {
    mockMutateAsync.mockRejectedValueOnce(new Error('Admin failed'))
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    await user.click(screen.getByText('Make Church Admin'))
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('Admin failed'))
  })

  it('handles Make Church Admin non-Error', async () => {
    mockMutateAsync.mockRejectedValueOnce('str err')
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    await user.click(screen.getByText('Make Church Admin'))
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('Failed to make admin'))
  })

  it('shows pending state during update', async () => {
    vi.mocked(useUpdatePerson).mockReturnValue({ mutateAsync: mockMutateAsync, isPending: true } as any)
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    expect(screen.getByText('Saving...')).toBeInTheDocument()
  })

  it('types into baptism edit fields when toggle is on', async () => {
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    const serialInput = getInputByLabel('Serial Number')
    await user.clear(serialInput)
    await user.type(serialInput, '200')
    expect(serialInput).toHaveValue(200)
    const dateInput = getInputByLabel('Date of Baptism')
    await user.clear(dateInput)
    await user.type(dateInput, '2020-01-01')
    expect(dateInput).toHaveValue('2020-01-01')
    const worshipInput = getInputByLabel('Worship Center')
    await user.clear(worshipInput)
    await user.type(worshipInput, 'New Hall')
    expect(worshipInput).toHaveValue('New Hall')
    const bibleInput = getInputByLabel('Bible Verse')
    await user.clear(bibleInput)
    await user.type(bibleInput, 'Romans 8:28')
    expect(bibleInput).toHaveValue('Romans 8:28')
    const baptisedByInput = getInputByLabel('Baptised By')
    await user.clear(baptisedByInput)
    await user.type(baptisedByInput, 'Pastor John')
    expect(baptisedByInput).toHaveValue('Pastor John')
    const remarkInput = getInputByLabel('Remark')
    await user.clear(remarkInput)
    await user.type(remarkInput, 'New remark')
    expect(remarkInput).toHaveValue('New remark')
  }, 15000)

  it('hides Make Church Admin button when churchId is empty in edit form', async () => {
    vi.mocked(usePerson).mockReturnValue({
      data: { ...defaultPersonData, church: null },
      isLoading: false,
    } as any)
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    expect(screen.queryByText('Make Church Admin')).not.toBeInTheDocument()
  })

  it('openEdit fills form with fallbacks for null person fields', async () => {
    vi.mocked(usePerson).mockReturnValue({
      data: {
        ...defaultPersonData,
        middleName: null, gender: null, emailAddress: null, email: null,
        tel: null, phoneNumber: null, dateOfBirth: null, address: null,
        church: null, baptismRecord: null,
      },
      isLoading: false,
    } as any)
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    expect(screen.getByText('Edit Member')).toBeInTheDocument()
  })

  it('openEdit fills form with fallbacks when baptismRecord fields are all null', async () => {
    vi.mocked(usePerson).mockReturnValue({
      data: {
        ...defaultPersonData,
        baptismRecord: { serialNumber: null, dateOfBaptism: null, worshipCenter: null, baptizedBy: null, bibleVerse: null, remark: null },
      },
      isLoading: false,
    } as any)
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    expect(screen.getByText('Edit Member')).toBeInTheDocument()
  })

  it('openEdit with baptised undefined uses isBaptised fallback', async () => {
    vi.mocked(usePerson).mockReturnValue({
      data: { ...defaultPersonData, baptised: undefined, isBaptised: false },
      isLoading: false,
    } as any)
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    expect(screen.getByText('Edit Member')).toBeInTheDocument()
  })

  it('makeChurchAdmin button shows pending state', async () => {
    vi.mocked(useMakeChurchAdmin).mockReturnValue({ mutateAsync: mockMutateAsync, isPending: true } as any)
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    expect(screen.getByText('Setting admin...')).toBeInTheDocument()
  })
})
