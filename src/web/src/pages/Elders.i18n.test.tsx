import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import en from '../shared/i18n/en.json'

vi.mock('react-i18next', async () => {
  const bundle = ((await import('../shared/i18n/en.json')) as { default: Record<string, unknown> }).default
  const lookup = (key: string, opts?: Record<string, unknown>): string => {
    const value = key.split('.').reduce<unknown>((current, part) => {
      if (current && typeof current === 'object' && part in (current as Record<string, unknown>)) {
        return (current as Record<string, unknown>)[part]
      }
      return undefined
    }, bundle)
    if (typeof value !== 'string') return key
    if (!opts) return value
    return Object.entries(opts).reduce(
      (text, [name, param]) => text.split(`{{${name}}}`).join(String(param)),
      value,
    )
  }
  return {
    useTranslation: () => ({ t: lookup, i18n: { language: 'en', changeLanguage: () => {} } }),
    Trans: ({ children }: { children?: unknown }) => children,
  }
})

const toastMock = vi.hoisted(() => ({ success: vi.fn(), error: vi.fn() }))
vi.mock('react-hot-toast', () => ({ default: toastMock }))
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return { ...actual, useNavigate: () => vi.fn(), useParams: () => ({ id: '1' }), useSearchParams: () => [new URLSearchParams(), vi.fn()] }
})
vi.mock('../context/AuthContext', () => ({
  useAuth: vi.fn(() => ({
    user: { username: 'admin', permissions: ['can_read_members', 'can_update_members', 'can_create_members', 'can_delete_members', 'can_read_church', 'can_update_church', 'can_read_pastor', 'can_read_elders', 'can_create_elders', 'can_delete_elders', 'can_read_deacons', 'can_update_deacons', 'can_delete_deacons', 'can_read_settings'], churchId: '1', roles: ['ADMIN'] },
    login: vi.fn(), logout: vi.fn(), loading: false,
  })),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))
vi.mock('../shared/utils/swal', () => ({
  showSuccessToast: vi.fn(),
  showErrorToast: vi.fn(),
  showConfirm: vi.fn().mockResolvedValue(true),
}))

const mockCreateElderMut = vi.fn().mockResolvedValue(undefined)
const mockDeleteElderMut = vi.fn().mockResolvedValue(undefined)
vi.mock('../hooks/usePeople', () => ({
  useEldersList: vi.fn(() => ({
    data: [
      { id: 1, firstName: 'Elder John', lastName: 'Doe', emailAddress: 'elder@test.com', tel: '1111111', gender: 'Male' },
      { id: 2, firstName: 'Elder Jane', lastName: 'Smith', emailAddress: 'elderj@test.com', tel: '2222222', gender: 'Female' },
    ],
    isLoading: false,
  })),
  useCreateElder: vi.fn(() => ({ mutateAsync: mockCreateElderMut, isPending: false })),
  useDeleteElder: vi.fn(() => ({ mutateAsync: mockDeleteElderMut, isPending: false })),
}))

const mockPeopleSearch = vi.fn().mockResolvedValue({ content: [] })
vi.mock('../services/api', () => ({
  peopleApi: { search: (...args: any[]) => mockPeopleSearch(...args) },
}))
vi.mock('../hooks/useApi', () => ({
  unwrap: vi.fn((p: any) => Promise.resolve(p)),
}))

import Elders from './Elders'

function fill(template: string, params: Record<string, string>): string {
  return Object.entries(params).reduce(
    (text, [name, value]) => text.split(`{{${name}}}`).join(value),
    template,
  )
}

describe('Elders leadership copy (T092)', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    mockCreateElderMut.mockResolvedValue(undefined)
    mockDeleteElderMut.mockResolvedValue(undefined)
    mockPeopleSearch.mockResolvedValue({ content: [] })
  })

  it('titles the removal dialog from the en bundle, not a literal', async () => {
    const user = userEvent.setup()
    render(<Elders />)
    const deleteBtns = document.querySelectorAll('[data-tooltip="Remove"]')
    await user.click(deleteBtns[0])
    const expectedTitle = fill(en.leadership.removalTitle, { roleLabel: 'Elder' })
    expect(screen.getByText(expectedTitle)).toBeInTheDocument()
  })

  it('explains member retention from the en bundle, not a literal', async () => {
    const user = userEvent.setup()
    render(<Elders />)
    const deleteBtns = document.querySelectorAll('[data-tooltip="Remove"]')
    await user.click(deleteBtns[0])
    const expectedMessage = fill(en.leadership.removalMessage, { name: 'Elder John Doe', roleLabel: 'elder' })
    expect(screen.getByText(expectedMessage)).toBeInTheDocument()
  })

  it('confirms removal with the en bundle toast, not a literal', async () => {
    const user = userEvent.setup()
    render(<Elders />)
    const deleteBtns = document.querySelectorAll('[data-tooltip="Remove"]')
    await user.click(deleteBtns[0])
    await user.click(screen.getByText('Remove'))
    await waitFor(() => expect(mockDeleteElderMut).toHaveBeenCalled())
    const expectedToast = fill(en.leadership.removalKeptToast, { roleLabel: 'Elder' })
    expect(toastMock.success).toHaveBeenCalledWith(expectedToast)
  })

  it('notes assignment-only scope from the en bundle, not a literal', async () => {
    const user = userEvent.setup()
    render(<Elders />)
    await user.click(screen.getByText('Add Elder'))
    const hint = screen.getByText(/Search for a baptised member to assign as elder/)
    expect(hint.textContent).toContain(en.leadership.assignmentOnlyNote)
  })
})
