import userEvent from '@testing-library/user-event'
import toast from 'react-hot-toast'

import { render, screen, waitFor, fireEvent } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import toast from 'react-hot-toast'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({
    t: (key: string, opts?: Record<string, unknown>) =>
      opts && Object.keys(opts).length
        ? `${key}:${Object.entries(opts).map(([k, v]) => `${k}=${String(v)}`).join(',')}`
        : key,
    i18n: { language: 'en', changeLanguage: vi.fn() },
  }),
  Trans: ({ children }: any) => children,
}))

const mockNavigate = vi.fn()
const shared = vi.hoisted(() => ({
  searchParams: new URLSearchParams(),
  setSearchParams: vi.fn(),
  auth: null as any,
  defaultAuth: () => ({
    user: { username: 'admin', permissions: [], churchId: '1', roles: ['ADMIN'] } as any,
    login: vi.fn(), logout: vi.fn(), loading: false, refreshPermissions: vi.fn(),
    hasPermission: () => true,
  }),
  createAsync: vi.fn(),
  updateAsync: vi.fn(),
  deleteAsync: vi.fn(),
  adminAsync: vi.fn(),
  retryAsync: vi.fn(),
  refetch: vi.fn(),
  peopleList: vi.fn(),
  useChurch: vi.fn(),
  peopleListApi: vi.fn(),
  createPending: { current: false },
  updatePending: { current: false },
  deletePending: { current: false },
  adminPending: { current: false },
  retryPending: { current: false },
  scopeProbe: { totalElements: 1 },
}))
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return { ...actual, useNavigate: () => mockNavigate, useParams: () => ({ id: '1' }), useSearchParams: () => [shared.searchParams, shared.setSearchParams] }
})
vi.mock('react-hot-toast', () => ({ default: { success: vi.fn(), error: vi.fn(), dismiss: vi.fn() } }))

vi.mock('../../../context/AuthContext', () => ({
  useAuth: () => shared.auth ?? shared.defaultAuth(),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))

const membersData = [
  { id: 1, firstName: 'John', lastName: 'Doe', middleName: 'M', emailAddress: 'john@test.com', tel: '1234567', gender: 'Male', address: '123 St', baptised: true, admin: false, church: { id: 1, name: 'Test Church' }, baptismRecord: { serialNumber: 101, dateOfBaptism: '2015-06-20', worshipCenter: 'Main Hall', baptizedBy: 'Pastor James', bibleVerse: 'John 3:16', remark: 'First baptism' } },
  { id: 2, firstName: 'Jane', lastName: 'Smith', middleName: '', emailAddress: 'jane@test.com', tel: '9876543', gender: 'Female', address: '456 Ave', baptised: false, admin: true, church: { id: 2, name: 'Other Church' }, baptismRecord: null },
]

const mockCreateAsync = shared.createAsync
const mockUpdateAsync = shared.updateAsync
const mockDeleteAsync = shared.deleteAsync
const mockAdminAsync = shared.adminAsync
const mockRetryAsync = shared.retryAsync
const mockRefetch = shared.refetch
const mockPeopleList = shared.peopleList
const mockUseChurch = shared.useChurch
const createPending = shared.createPending
const updatePending = shared.updatePending
const deletePending = shared.deletePending
const adminPending = shared.adminPending
const retryPending = shared.retryPending
const scopeProbe = shared.scopeProbe

vi.mock('../../../hooks/usePeople', () => ({
  usePeopleList: shared.peopleList,
  useCreatePerson: () => ({ mutateAsync: shared.createAsync, isPending: shared.createPending.current }),
  useUpdatePerson: () => ({ mutateAsync: shared.updateAsync, isPending: shared.updatePending.current }),
  useDeletePerson: () => ({ mutateAsync: shared.deleteAsync, isPending: shared.deletePending.current }),
  useMakeChurchAdmin: () => ({ mutateAsync: shared.adminAsync, isPending: shared.adminPending.current }),
  useRetryMemberCredential: () => ({ mutateAsync: shared.retryAsync, isPending: shared.retryPending.current }),
}))

const churches = [
  { id: 1, name: 'Test Church', address: '1 Test Way' },
  { id: 2, name: 'Other Church', address: '2 Other Way' },
]

vi.mock('../../../hooks/useChurches', () => ({
  useChurches: () => ({ data: shared.scopeProbe }),
  useChurchSearch: vi.fn(() => ({
    churches, totalElements: churches.length, isLoading: false, isError: false, error: null,
    hasNextPage: false, isFetchingNextPage: false, fetchNextPage: vi.fn(), refetch: vi.fn(),
  })),
  useChurch: shared.useChurch,
  useAllChurches: vi.fn(() => ({ data: { content: churches } })),
}))

vi.mock('../../../services/api', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../../services/api')>()
  return { ...actual, peopleApi: { ...actual.peopleApi, list: vi.fn() } }
})

import Members from '../components/MembersPage'
import { peopleApi } from '../../../services/api'

const mockPeopleListApi = vi.mocked(peopleApi.list)
import { mockMatchMedia, renderPopulated, fieldInput, submitForm, addButton } from './members-layout-helpers'
function defaultListReturn(content: any = membersData, totalPages = 2, totalElements = 24) {
  return { data: { content, totalPages, totalElements }, isLoading: false, refetch: mockRefetch } as any
}

beforeEach(() => {
  vi.clearAllMocks()
  mockNavigate.mockClear()
  shared.setSearchParams.mockClear()
  shared.searchParams = new URLSearchParams()
  mockMatchMedia(false)
  shared.auth = null
  scopeProbe.totalElements = 1
  mockUseChurch.mockReturnValue({ data: null, isLoading: false })
  mockPeopleList.mockReturnValue(defaultListReturn())
  mockCreateAsync.mockReset().mockResolvedValue(undefined)
  mockUpdateAsync.mockReset().mockResolvedValue(undefined)
  mockDeleteAsync.mockReset().mockResolvedValue(undefined)
  mockAdminAsync.mockReset().mockResolvedValue(undefined)
  mockRetryAsync.mockReset().mockResolvedValue(undefined)
  mockRefetch.mockReset().mockResolvedValue(undefined)
  mockPeopleListApi.mockReset()
  createPending.current = false
  updatePending.current = false
  deletePending.current = false
  adminPending.current = false
  retryPending.current = false
  document.body.style.overflow = ''
  if (!('scrollIntoView' in HTMLElement.prototype)) {
    // jsdom default: no scrollIntoView; leave as is
  }
})

describe('Members add/edit form (fields, church, baptism)', () => {
  it('handles edit failures with Error and non-Error causes', async () => {
    mockUpdateAsync.mockRejectedValueOnce(new Error('Update failed'))
    const user = userEvent.setup()
    await renderPopulated()
    await user.click(document.querySelector('[data-tooltip="Edit"]')!)
    submitForm()
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('Update failed'))
    mockUpdateAsync.mockRejectedValueOnce('str err')
    submitForm()
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith('Operation failed'))
  })

  it('shows the save spinner while mutations are pending', async () => {
    createPending.current = true
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    expect(screen.getByText('Saving...')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: /Saving/ })).toBeDisabled()
    createPending.current = false
  })

  it('shows the save spinner while an update is pending', async () => {
    updatePending.current = true
    const user = userEvent.setup()
    await renderPopulated()
    await user.click(document.querySelector('[data-tooltip="Edit"]')!)
    expect(screen.getByText('Saving...')).toBeInTheDocument()
    updatePending.current = false
  })

  it('fills personal, contact and gender fields', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    const inputs = Array.from(document.querySelectorAll('.mf-input')) as HTMLElement[]
    const byLabel = (needle: string) => inputs.find((el) => el.closest('.mf-field')?.querySelector('.mf-label')?.textContent === needle)
    await user.type(byLabel('Middle Name')!, 'M')
    await user.type(byLabel('Address')!, '123 Street')
    await user.type(inputs.find((el) => el.closest('.mf-field')?.querySelector('.mf-label')?.textContent?.includes('members.email'))!, 'test@test.com')
    const genderSelect = inputs.find((el) => el.tagName === 'SELECT') as HTMLSelectElement
    await user.selectOptions(genderSelect, 'Male')
    expect(fieldInput('members.firstName')).toHaveValue('')
  })

  it('selects a church through the combobox and clears the selection', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    const combobox = screen.getByRole('combobox', { name: /members\.churchSearch\.label/ })
    await user.click(combobox)
    await user.click(screen.getByRole('option', { name: /Test Church/ }))
    expect(combobox).toHaveValue('Test Church')
    await user.click(screen.getByRole('button', { name: /members\.churchSearch\.clear/ }))
    expect(combobox).toHaveValue('')
  })

  it('resolves a saved church by id outside the search results', async () => {
    mockPeopleList.mockReturnValue(defaultListReturn([{
      id: 7, firstName: 'Remote', lastName: 'Member', tel: '08099999999', gender: 'Female',
      isBaptised: false, church: { id: 99, name: 'Remote Church' },
    }], 1, 1))
    mockUseChurch.mockReturnValue({ data: { id: 99, name: 'Remote Church', address: 'Remote Way' }, isLoading: false })
    render(<Members />)
    await waitFor(() => expect(document.querySelector('[data-tooltip="Edit"]')).toBeInTheDocument())
    fireEvent.click(document.querySelector('[data-tooltip="Edit"]')!)
    await waitFor(() => expect(mockUseChurch).toHaveBeenCalledWith(99))
    expect(screen.getByLabelText('members.churchSearch.selected: Remote Church')).toBeInTheDocument()
  })

  it('ignores a fetched church that does not match the form', async () => {
    mockPeopleList.mockReturnValue(defaultListReturn([{
      id: 7, firstName: 'Remote', lastName: 'Member', tel: '08099999999', gender: 'Female',
      isBaptised: false, church: { id: 99, name: 'Remote Church' },
    }], 1, 1))
    mockUseChurch.mockReturnValue({ data: { id: 100, name: 'Other Church', address: 'Elsewhere' }, isLoading: false })
    render(<Members />)
    await waitFor(() => expect(document.querySelector('[data-tooltip="Edit"]')).toBeInTheDocument())
    fireEvent.click(document.querySelector('[data-tooltip="Edit"]')!)
    await waitFor(() => expect(mockUseChurch).toHaveBeenCalledWith(99))
    expect(screen.queryByLabelText('members.churchSearch.selected: Other Church')).not.toBeInTheDocument()
  })

  it('toggles baptism details on and off', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    const toggle = screen.getByRole('switch')
    expect(toggle).not.toBeChecked()
    await user.click(toggle)
    expect(toggle).toBeChecked()
    expect(screen.getByText('Communicant Member')).toBeInTheDocument()
    expect(screen.getByText('Serial Number')).toBeInTheDocument()
    await user.click(toggle)
    expect(screen.queryByText('Serial Number')).not.toBeInTheDocument()
  })

  it('fills every baptism detail field', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await user.click(addButton())
    await user.click(screen.getByRole('switch'))
    const allInputs = Array.from(document.querySelectorAll('.mf-input')) as HTMLElement[]
    const byText = (needle: string) => allInputs.find((el) => el.closest('.mf-field')?.querySelector('.mf-label')?.textContent?.includes(needle)) as HTMLInputElement
    fireEvent.change(document.querySelector('input[type="number"]')!, { target: { value: '999' } })
    fireEvent.change(byText('Date of Baptism'), { target: { value: '2020-06-15' } })
    fireEvent.change(byText('Worship Center'), { target: { value: 'Main Hall' } })
    fireEvent.change(byText('Bible Verse'), { target: { value: 'John 3:16' } })
    fireEvent.change(byText('Baptised By'), { target: { value: 'Pastor James' } })
    fireEvent.change(document.querySelector('textarea')!, { target: { value: 'Good standing' } })
  })

  it('shows the make-admin action inside the edit form', async () => {
    const user = userEvent.setup()
    await renderPopulated()
    await user.click(document.querySelector('[data-tooltip="Edit"]')!)
    expect(screen.getByText('Make Church Admin')).toBeInTheDocument()
    await user.click(screen.getByText('Make Church Admin'))
    expect(screen.getByText(/Are you sure you want to make/)).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: /common\.cancel/ }))
  })

  it('shows the admin badge inside the edit form for admins', async () => {
    const user = userEvent.setup()
    await renderPopulated()
    const editButtons = document.querySelectorAll('[data-tooltip="Edit"]')
    await user.click(editButtons[1])
    expect(screen.getByText('Church Admin')).toBeInTheDocument()
  })
})

