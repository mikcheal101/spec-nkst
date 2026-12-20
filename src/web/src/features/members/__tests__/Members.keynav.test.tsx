import { fireEvent, render, screen, waitFor } from '@testing-library/react'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))

const shared = vi.hoisted(() => ({
  searchParams: new URLSearchParams(),
  setSearchParams: vi.fn(),
}))

vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return {
    ...actual,
    useNavigate: () => vi.fn(),
    useParams: () => ({ id: '1' }),
    useSearchParams: () => [shared.searchParams, shared.setSearchParams],
  }
})
vi.mock('react-hot-toast', () => ({ default: { success: vi.fn(), error: vi.fn() } }))
vi.mock('../../../context/AuthContext', () => ({
  useAuth: () => ({ user: { username: 'admin' }, hasPermission: () => true }),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))

const membersData = [
  { id: 1, firstName: 'John', lastName: 'Doe', middleName: 'M', emailAddress: 'john@test.com', tel: '1234567', gender: 'Male', address: '123 St', baptised: true, admin: false, church: { id: 1, name: 'Test Church' }, baptismRecord: { serialNumber: 101 } },
  { id: 2, firstName: 'Jane', lastName: 'Smith', middleName: '', emailAddress: 'jane@test.com', tel: '9876543', gender: 'Female', address: '456 Ave', baptised: false, admin: true, church: { id: 2, name: 'Other Church' } },
]

vi.mock('../../../hooks/usePeople', () => ({
  usePeopleList: () => ({ data: { content: membersData, totalPages: 1, totalElements: 2 }, isLoading: false, refetch: vi.fn() }),
  useCreatePerson: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useUpdatePerson: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useDeletePerson: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useMakeChurchAdmin: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useRetryMemberCredential: () => ({ mutateAsync: vi.fn(), isPending: false }),
}))
vi.mock('../../../hooks/useChurches', () => ({
  useChurches: () => ({ data: { totalElements: 1 } }),
  useChurch: () => ({ data: null, isLoading: false }),
  useChurchSearch: () => ({
    churches: [], totalElements: 0, isLoading: false, isError: false, error: null,
    hasNextPage: false, isFetchingNextPage: false, fetchNextPage: vi.fn(), refetch: vi.fn(),
  }),
}))
vi.mock('../../../shared/components/ConfirmDialog', () => ({ default: () => null }))

import Members from '../components/MembersPage'

function mockMatchMedia() {
  Object.defineProperty(window, 'matchMedia', {
    writable: true,
    configurable: true,
    value: vi.fn().mockImplementation((query: string) => ({
      matches: false,
      media: query,
      onchange: null,
      addListener: vi.fn(),
      removeListener: vi.fn(),
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
      dispatchEvent: vi.fn(),
    })),
  })
}

beforeEach(() => {
  vi.clearAllMocks()
  shared.searchParams = new URLSearchParams()
  mockMatchMedia()
})

async function renderPopulated() {
  render(<Members />)
  await waitFor(() => expect(screen.getByText(/John/)).toBeInTheDocument())
  shared.setSearchParams.mockClear()
}

function filterSelect(name: string): HTMLSelectElement {
  return screen.getByRole('combobox', { name }) as HTMLSelectElement
}

function lastParam(key: string): string | null {
  const calls = shared.setSearchParams.mock.calls
  expect(calls.length).toBeGreaterThan(0)
  return (calls.at(-1)?.[0] as URLSearchParams).get(key)
}

describe('Members filter/sort select keyboard nav', () => {
  it('commits the next option on ArrowDown', async () => {
    await renderPopulated()
    const position = filterSelect('Position')
    expect(position).toHaveValue('')
    fireEvent.keyDown(position, { key: 'ArrowDown' })
    expect(position).toHaveValue('Pastor')
    expect(lastParam('position')).toBe('Pastor')
  })

  it('commits the previous option on ArrowUp', async () => {
    shared.searchParams = new URLSearchParams('gender=Male')
    await renderPopulated()
    const gender = filterSelect('Gender')
    expect(gender).toHaveValue('Male')
    fireEvent.keyDown(gender, { key: 'ArrowUp' })
    expect(gender).toHaveValue('')
  })

  it('jumps to the first and last sort options on Home and End', async () => {
    shared.searchParams = new URLSearchParams('sort=firstName,asc')
    await renderPopulated()
    const sort = filterSelect('Sort')
    fireEvent.keyDown(sort, { key: 'Home' })
    expect(sort).toHaveValue('')
    fireEvent.keyDown(sort, { key: 'End' })
    expect(sort).toHaveValue('dateOfBirth,desc')
  })

  it('ignores keys outside the navigation set', async () => {
    await renderPopulated()
    const status = filterSelect('Status')
    fireEvent.keyDown(status, { key: 'Enter' })
    fireEvent.keyDown(status, { key: 'a' })
    expect(status).toHaveValue('')
    expect(shared.setSearchParams).not.toHaveBeenCalled()
  })

  it('stays silent when ArrowUp cannot move above the first option', async () => {
    await renderPopulated()
    const gender = filterSelect('Gender')
    fireEvent.keyDown(gender, { key: 'ArrowUp' })
    expect(gender).toHaveValue('')
    expect(shared.setSearchParams).not.toHaveBeenCalled()
  })

  it('stays silent when ArrowDown cannot move past the last option', async () => {
    shared.searchParams = new URLSearchParams('gender=Female')
    render(<Members />)
    await waitFor(() => expect(screen.getByText(/Jane/)).toBeInTheDocument())
    shared.setSearchParams.mockClear()
    const gender = filterSelect('Gender')
    fireEvent.keyDown(gender, { key: 'ArrowDown' })
    expect(gender).toHaveValue('Female')
    expect(shared.setSearchParams).not.toHaveBeenCalled()
  })

  it('recovers an unknown filter value with the last option on ArrowUp', async () => {
    shared.searchParams = new URLSearchParams('position=Bishop')
    await renderPopulated()
    const position = filterSelect('Position')
    fireEvent.keyDown(position, { key: 'ArrowUp' })
    expect(position).toHaveValue('Deacon')
    expect(lastParam('position')).toBe('Deacon')
  })

  it('recovers an unknown filter value with the first option on ArrowDown', async () => {
    shared.searchParams = new URLSearchParams('position=Bishop')
    await renderPopulated()
    const position = filterSelect('Position')
    fireEvent.keyDown(position, { key: 'ArrowDown' })
    expect(position).toHaveValue('')
    expect(lastParam('position')).toBeNull()
  })
})
