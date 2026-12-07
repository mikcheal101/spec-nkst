import { render, screen, waitFor, within } from '@testing-library/react'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))

const mockNavigate = vi.fn()
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return { ...actual, useNavigate: () => mockNavigate, useParams: () => ({ id: '1' }), useSearchParams: () => [new URLSearchParams(), vi.fn()] }
})
vi.mock('react-hot-toast', () => ({ default: { success: vi.fn(), error: vi.fn() } }))
const mockAuthUser = vi.fn(() => ({
  user: { username: 'admin', permissions: [], churchId: '1', roles: ['ADMIN'] } as any,
  login: vi.fn(), logout: vi.fn(), loading: false, refreshPermissions: vi.fn(),
  hasPermission: () => true,
}))
vi.mock('../context/AuthContext', () => ({
  useAuth: () => mockAuthUser(),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))

const membersData = [
  { id: 1, firstName: 'John', lastName: 'Doe', middleName: 'M', emailAddress: 'john@test.com', tel: '1234567', gender: 'Male', address: '123 St', baptised: true, admin: false, church: { id: 1, name: 'Test Church' }, baptismRecord: null },
  { id: 2, firstName: 'Jane', lastName: 'Smith', middleName: '', emailAddress: 'jane@test.com', tel: '9876543', gender: 'Female', address: '456 Ave', baptised: false, admin: true, church: { id: 2, name: 'Other Church' } },
]

vi.mock('../hooks/usePeople', () => ({
  usePeopleList: vi.fn(() => ({
    data: { content: membersData, totalPages: 2, totalElements: 24 },
    isLoading: false,
  })),
  useCreatePerson: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useUpdatePerson: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useDeletePerson: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useMakeChurchAdmin: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useRetryMemberCredential: () => ({ mutateAsync: vi.fn(), isPending: false }),
}))
vi.mock('../hooks/useChurches', () => ({
  useChurches: () => ({ data: { totalElements: 0 } }),
  useChurchSearch: vi.fn(() => ({
    churches: [], totalElements: 0, isLoading: false, isError: false, error: null,
    hasNextPage: false, isFetchingNextPage: false, fetchNextPage: vi.fn(), refetch: vi.fn(),
  })),
  useChurch: vi.fn(() => ({ data: null, isLoading: false })),
  useAllChurches: vi.fn(() => ({ data: { content: [] } })),
}))
vi.mock('../shared/components/ConfirmDialog', () => ({
  default: () => null,
}))

import Members from './Members'
import { usePeopleList } from '../hooks/usePeople'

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
  mockMatchMedia(false)
  vi.mocked(usePeopleList).mockReturnValue({
    data: { content: membersData, totalPages: 2, totalElements: 24 },
    isLoading: false,
  } as any)
})

async function renderPopulated() {
  render(<Members />)
  await waitFor(() => { expect(screen.getByText(/John/)).toBeInTheDocument() })
}

describe('Members layout (US4)', () => {
  it('exposes the filter/action toolbar as a structured landmark with filter and sort groups', async () => {
    await renderPopulated()
    const toolbar = screen.getByRole('toolbar', { name: /member filters and actions/i })
    expect(toolbar).toHaveClass('members-toolbar')

    const filters = toolbar.querySelector('.members-filter-group') as HTMLElement
    expect(filters).toBeInTheDocument()
    expect(within(filters as HTMLElement).getByPlaceholderText('Search by name, email or phone')).toBeInTheDocument()
    expect(within(filters as HTMLElement).getByRole('combobox', { name: 'Position' })).toBeInTheDocument()
    expect(within(filters as HTMLElement).getByRole('combobox', { name: 'Gender' })).toBeInTheDocument()
    expect(within(filters as HTMLElement).getByRole('combobox', { name: 'Status' })).toBeInTheDocument()

    const sort = toolbar.querySelector('.members-sort-group') as HTMLElement
    expect(sort).toBeInTheDocument()
    expect(within(sort as HTMLElement).getByRole('combobox', { name: 'Sort' })).toBeInTheDocument()
  })

  it('gives table rows generous padding', async () => {
    await renderPopulated()
    const cells = Array.from(document.querySelectorAll('tbody td'))
    expect(cells.length).toBeGreaterThan(0)
    for (const cell of cells) {
      expect(cell.className).toMatch(/py-4/)
    }
  })

  it('renders the primary name typographically distinct from secondary metadata', async () => {
    await renderPopulated()
    const name = document.querySelector('.members-name')
    const meta = document.querySelector('.members-meta')
    expect(name).toBeInTheDocument()
    expect(meta).toBeInTheDocument()
    expect(name!.className).toMatch(/font-semibold/)
    expect(name!.className).toMatch(/text-\[15px\]/)
    expect(meta!.className).toMatch(/text-ink-muted/)
    expect(meta!.className).toMatch(/text-xs/)
  })

  it('wraps the table in a full-width card with scoped, balanced columns', async () => {
    await renderPopulated()
    expect(document.querySelector('.members-table-card')).toBeInTheDocument()
    const headers = Array.from(document.querySelectorAll('thead th'))
    expect(headers).toHaveLength(5)
    for (const th of headers) {
      expect(th.getAttribute('scope')).toBe('col')
      expect(th.className).toMatch(/members-col/)
    }
  })

  it('renders the table on tablet/desktop viewports', async () => {
    await renderPopulated()
    const tableWrap = document.querySelector('.members-table-wrap')
    expect(tableWrap).toBeInTheDocument()
    expect(document.querySelector('.members-cards')).not.toBeInTheDocument()
    expect(tableWrap!.querySelectorAll('tbody tr')).toHaveLength(2)
  })

  it('renders stacked cards instead of the table below 768px', async () => {
    mockMatchMedia(true)
    await renderPopulated()
    const cards = document.querySelector('.members-cards')
    expect(cards).toBeInTheDocument()
    expect(cards!.querySelectorAll('.members-card')).toHaveLength(2)
    expect(document.querySelector('.members-table-wrap')).not.toBeInTheDocument()
    // Cards keep the same name hierarchy as the table rows.
    expect(cards!.querySelector('.members-name')).toBeInTheDocument()
    expect(cards!.querySelector('.members-meta')).toBeInTheDocument()
  })

  it('gives stacked-card row actions accessible touch targets', async () => {
    mockMatchMedia(true)
    await renderPopulated()
    const actions = Array.from(document.querySelectorAll('.members-card .btn-icon'))
    expect(actions.length).toBeGreaterThan(0)
    for (const btn of actions) {
      expect(btn.className).toMatch(/min-h-\[44px\]/)
      expect(btn.className).toMatch(/min-w-\[44px\]/)
    }
  })

  it('aligns the active pagination button to the accent token (T014)', async () => {
    await renderPopulated()
    const active = document.querySelector('.pagination .btn-primary') as HTMLElement
    expect(active).toBeInTheDocument()
    expect(active.className).toMatch(/bg-accent/)
    expect(active.className).toMatch(/text-on-accent/)
  })
})
