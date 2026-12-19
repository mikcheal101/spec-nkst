import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))

const mockNavigate = vi.fn()
const shared = vi.hoisted(() => ({
  rows: [] as any[],
  setSearchParams: vi.fn(),
  createAsync: vi.fn(),
  deleteAsync: vi.fn(),
  adminAsync: vi.fn(),
}))

vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return {
    ...actual,
    useNavigate: () => mockNavigate,
    useParams: () => ({ id: '1' }),
    useSearchParams: () => [new URLSearchParams(), shared.setSearchParams],
  }
})
vi.mock('react-hot-toast', () => ({ default: { success: vi.fn(), error: vi.fn() } }))
vi.mock('../../../context/AuthContext', () => ({
  useAuth: () => ({ user: { username: 'admin', userId: 999 }, hasPermission: () => true }),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))
vi.mock('../../../hooks/usePeople', () => ({
  usePeopleList: () => ({ data: { content: shared.rows, totalPages: 1, totalElements: shared.rows.length }, isLoading: false, refetch: vi.fn() }),
  useCreatePerson: () => ({ mutateAsync: shared.createAsync, isPending: false }),
  useUpdatePerson: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useDeletePerson: () => ({ mutateAsync: shared.deleteAsync, isPending: false }),
  useMakeChurchAdmin: () => ({ mutateAsync: shared.adminAsync, isPending: false }),
  useRetryMemberCredential: () => ({ mutateAsync: vi.fn(), isPending: false }),
}))
vi.mock('../../../hooks/useChurches', () => ({
  useChurches: () => ({ data: { totalElements: 1 } }),
  useChurch: () => ({ data: null, isLoading: false }),
  useChurchSearch: () => ({
    churches: [{ id: 1, name: 'Test Church', address: '1 Test Way' }],
    totalElements: 1, isLoading: false, isError: false, error: null,
    hasNextPage: false, isFetchingNextPage: false, fetchNextPage: vi.fn(), refetch: vi.fn(),
  }),
}))

import Members from '../components/MembersPage'

const defaultRows = [
  { id: 1, firstName: 'John', lastName: 'Doe', middleName: 'M', emailAddress: 'john@test.com', tel: '1234567', gender: 'Male', address: '123 St', baptised: true, admin: false, church: { id: 1, name: 'Test Church' }, baptismRecord: { serialNumber: 101 } },
  { id: 2, firstName: 'Jane', lastName: 'Smith', middleName: '', emailAddress: 'jane@test.com', tel: '9876543', gender: 'Female', address: '456 Ave', baptised: false, admin: true, church: { id: 2, name: 'Other Church' } },
]

function mockMatchMedia(matches: boolean) {
  Object.defineProperty(window, 'matchMedia', {
    writable: true,
    configurable: true,
    value: vi.fn().mockImplementation((query: string) => ({
      matches,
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
  mockNavigate.mockClear()
  mockMatchMedia(true)
  shared.rows = [...defaultRows]
  shared.createAsync.mockReset().mockResolvedValue(undefined)
  shared.deleteAsync.mockReset().mockResolvedValue(undefined)
  shared.adminAsync.mockReset().mockResolvedValue(undefined)
})

async function renderCards() {
  render(<Members />)
  await waitFor(() => expect(document.querySelector('.members-cards')).toBeInTheDocument())
}

function cardAction(cardIndex: number, tooltip: string): HTMLElement {
  const cards = document.querySelectorAll('.members-card')
  const button = cards[cardIndex].querySelector(`[data-tooltip="${tooltip}"]`)
  if (!button) throw new Error(`Missing ${tooltip} button on card ${cardIndex}`)
  return button as HTMLElement
}

describe('Members stacked-card row actions', () => {
  it('opens the edit dialog for the tapped card without navigating', async () => {
    const user = userEvent.setup()
    await renderCards()
    await user.click(cardAction(0, 'Edit'))
    const dialog = await screen.findByRole('dialog')
    expect(dialog).toBeInTheDocument()
    expect((document.getElementById('member-first-name') as HTMLInputElement).value).toBe('John')
    expect(mockNavigate).not.toHaveBeenCalled()
  })

  it('promotes the tapped card member through the confirm dialog', async () => {
    const user = userEvent.setup()
    await renderCards()
    await user.click(cardAction(0, 'Make admin'))
    expect(await screen.findByText('Make Church Admin')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Make Admin' }))
    await waitFor(() => expect(shared.adminAsync).toHaveBeenCalledWith(1))
    expect(mockNavigate).not.toHaveBeenCalled()
  })

  it('deletes the tapped card member through the confirm dialog', async () => {
    const user = userEvent.setup()
    await renderCards()
    await user.click(cardAction(0, 'Delete'))
    expect(await screen.findByText('members.confirmDelete')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'common.confirm' }))
    await waitFor(() => expect(shared.deleteAsync).toHaveBeenCalledWith(1))
    expect(mockNavigate).not.toHaveBeenCalled()
  })
})

describe('Members admin confirm church-name fallbacks', () => {
  it('names the fallback church when the current admin row has no church name', async () => {
    shared.rows = [{ ...defaultRows[1], admin: 1 as unknown as boolean, church: { id: 2 } }]
    const user = userEvent.setup()
    await renderCards()
    await user.click(cardAction(0, 'Make admin'))
    expect(await screen.findByText(/is already the admin of their church/)).toBeInTheDocument()
  })

  it('warns with a fallback name when the replacement church has no name', async () => {
    shared.rows = [
      { ...defaultRows[0], church: { id: 3 } },
      { ...defaultRows[1], church: { id: 3, name: 'Headquarters' } },
    ]
    const user = userEvent.setup()
    await renderCards()
    await user.click(cardAction(0, 'Make admin'))
    expect(await screen.findByText(/This church already has an admin/)).toBeInTheDocument()
  })

  it('asks with a fallback name when the target church has no name', async () => {
    shared.rows = [{ ...defaultRows[0], church: { id: 3 } }]
    const user = userEvent.setup()
    await renderCards()
    await user.click(cardAction(0, 'Make admin'))
    expect(await screen.findByText(/Are you sure you want to make John Doe the admin of their church/)).toBeInTheDocument()
  })
})

describe('Members create validation without a church node', () => {
  it('blocks submit and surfaces the church error when the combobox node is missing', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => expect(document.querySelector('.members-cards')).toBeInTheDocument())
    await user.click(screen.getByRole('button', { name: /members\.addMember/ }))
    await user.type(document.getElementById('member-first-name')!, 'Test')
    await user.type(document.getElementById('member-last-name')!, 'Person')
    await user.type(document.getElementById('member-phone')!, '08012345678')

    const realGetById = document.getElementById.bind(document)
    const spy = vi.spyOn(document, 'getElementById')
      .mockImplementation((id: string) => (id === 'member-church-combobox' ? null : realGetById(id)))
    try {
      fireEvent.submit(document.querySelector('form')!)
      expect(await screen.findByText('members.churchRequired')).toBeInTheDocument()
      expect(shared.createAsync).not.toHaveBeenCalled()
    } finally {
      spy.mockRestore()
    }
  })
})
