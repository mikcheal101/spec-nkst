import { render, screen, fireEvent } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

const mockUseParams = vi.fn().mockReturnValue({ id: '1' })

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return { ...actual, useNavigate: () => vi.fn(), useParams: (...args: any[]) => mockUseParams(...args), useSearchParams: () => [new URLSearchParams(), vi.fn()] }
})
vi.mock('react-hot-toast', () => ({ default: { success: vi.fn(), error: vi.fn() } }))
vi.mock('../context/AuthContext', () => ({
  useAuth: vi.fn(() => ({
    user: { username: 'admin', permissions: ['can_read_members', 'can_update_members', 'can_create_members', 'can_delete_members', 'can_read_church', 'can_update_church', 'can_create_church', 'can_delete_church', 'can_read_pastor', 'can_read_elders', 'can_read_deacons', 'can_update_deacons', 'can_delete_deacons', 'can_read_settings'], churchId: '1', roles: ['ADMIN'] },
    login: vi.fn(), logout: vi.fn(), loading: false,
  })),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))
vi.mock('../shared/utils/swal', () => ({
  showSuccessToast: vi.fn(),
  showErrorToast: vi.fn(),
  showConfirm: vi.fn().mockResolvedValue(true),
}))

const mockMutateAsync = vi.fn().mockResolvedValue(undefined)
const mockAssignAdminMut = vi.fn().mockResolvedValue(undefined)
const mockChangeAdminMut = vi.fn().mockResolvedValue(undefined)
const mockRemoveAdminMut = vi.fn().mockResolvedValue(undefined)
const mockPeopleApiList = vi.fn()
vi.mock('../hooks/useChurches', () => ({
  useChurch: vi.fn(() => ({
    data: {
      id: 1, name: 'Grace Church', address: '123 Main St',
      parentChurch: null, parentChurchId: null,
      pastors: [{ id: 1, name: 'Pastor John', phoneNumber: '1111111', email: 'pastor@test.com' }],
      elders: [{ id: 2, name: 'Elder Jane', phoneNumber: '2222222', email: 'elder@test.com' }],
      deacons: [{ id: 3, name: 'Deacon Bob', phoneNumber: '3333333', email: 'deacon@test.com' }],
    },
    isLoading: false,
  })),
  useUpdateChurch: vi.fn(() => ({ mutateAsync: mockMutateAsync, isPending: false })),
  useSubChurches: vi.fn(() => ({
    data: [{ id: 3, name: 'Branch Church', address: '789 Branch St' }],
  })),
  useSubChurchAdminAssignments: vi.fn(() => ({ data: [], isLoading: false })),
  useAssignSubChurchAdmin: vi.fn(() => ({ mutateAsync: mockAssignAdminMut, isPending: false })),
  useChangeSubChurchAdmin: vi.fn(() => ({ mutateAsync: mockChangeAdminMut, isPending: false })),
  useRemoveSubChurchAdmin: vi.fn(() => ({ mutateAsync: mockRemoveAdminMut, isPending: false })),
}))
vi.mock('../hooks/usePeople', () => ({
  useChurchMembers: vi.fn(() => ({
    data: {
      content: [
        { id: 1, firstName: 'John', lastName: 'Doe', admin: true, church: { id: 1, name: 'Grace Church' } },
        { id: 2, firstName: 'Jane', lastName: 'Smith', admin: false, church: { id: 1, name: 'Grace Church' } },
      ],
    },
  })),
}))
vi.mock('../hooks/useApi', () => ({
  unwrap: vi.fn((p: any) => Promise.resolve(p)),
}))
vi.mock('../services/api', () => ({
  peopleApi: { list: (...args: any[]) => mockPeopleApiList(...args), search: vi.fn().mockResolvedValue([]) },
}))

import ChurchDetail from './ChurchDetail'
import { useChurch, useUpdateChurch, useSubChurchAdminAssignments, useAssignSubChurchAdmin, useChangeSubChurchAdmin, useRemoveSubChurchAdmin } from '../hooks/useChurches'
import { useChurchMembers } from '../hooks/usePeople'
import { useAuth } from '../context/AuthContext'
import { showErrorToast } from '../shared/utils/swal'

const defaultChurchData = {
  id: 1, name: 'Grace Church', address: '123 Main St',
  parentChurch: null, parentChurchId: null,
  pastors: [{ id: 1, name: 'Pastor John', phoneNumber: '1111111', email: 'pastor@test.com' }],
  elders: [{ id: 2, name: 'Elder Jane', phoneNumber: '2222222', email: 'elder@test.com' }],
  deacons: [{ id: 3, name: 'Deacon Bob', phoneNumber: '3333333', email: 'deacon@test.com' }],
}

beforeEach(() => {
  vi.clearAllMocks()
  mockUseParams.mockReturnValue({ id: '1' })
  mockPeopleApiList.mockResolvedValue({ content: [] })
  mockMutateAsync.mockResolvedValue(undefined)
  mockAssignAdminMut.mockResolvedValue(undefined)
  mockChangeAdminMut.mockResolvedValue(undefined)
  mockRemoveAdminMut.mockResolvedValue(undefined)
  vi.mocked(useChurch).mockReturnValue({ data: defaultChurchData, isLoading: false } as any)
  vi.mocked(useUpdateChurch).mockReturnValue({ mutateAsync: mockMutateAsync, isPending: false } as any)
  vi.mocked(useSubChurchAdminAssignments).mockReturnValue({ data: [], isLoading: false } as any)
  vi.mocked(useAssignSubChurchAdmin).mockReturnValue({ mutateAsync: mockAssignAdminMut, isPending: false } as any)
  vi.mocked(useChangeSubChurchAdmin).mockReturnValue({ mutateAsync: mockChangeAdminMut, isPending: false } as any)
  vi.mocked(useRemoveSubChurchAdmin).mockReturnValue({ mutateAsync: mockRemoveAdminMut, isPending: false } as any)
  vi.mocked(useChurchMembers).mockReturnValue({
    data: { content: [
      { id: 1, firstName: 'John', lastName: 'Doe', admin: true, church: { id: 1, name: 'Grace Church' } },
      { id: 2, firstName: 'Jane', lastName: 'Smith', admin: false, church: { id: 1, name: 'Grace Church' } },
    ] },
  } as any)
  vi.mocked(useAuth).mockReturnValue({
    user: { username: 'admin', permissions: ['can_read_members', 'can_update_members', 'can_create_members', 'can_delete_members', 'can_read_church', 'can_update_church', 'can_create_church', 'can_delete_church', 'can_read_pastor', 'can_read_elders', 'can_read_deacons', 'can_update_deacons', 'can_delete_deacons', 'can_read_settings'], churchId: '1', roles: ['ADMIN'] },
    hasPermission: vi.fn(() => true),
    login: vi.fn(), logout: vi.fn(), loading: false,
  } as any)
})
  const adminAssignments = [
    { assignmentId: 11, assigneeUserId: 42, status: 'ACTIVE', scopeType: 'SUBCHURCH', scopeIncludesDescendants: true, createdAt: '2024-01-01T00:00:00.000Z' },
    { assignmentId: 12, assigneeUserId: 43, status: 'ACTIVE', scopeType: 'SUBCHURCH', scopeIncludesDescendants: false },
  ]

  function mockAdminAssignments(data: any = adminAssignments) {
    vi.mocked(useSubChurchAdminAssignments).mockReturnValue({ data, isLoading: false } as any)
  }

  function adminCard(): Element {
    const card = Array.from(document.querySelectorAll('.cd-card')).find((c) => c.textContent?.includes('Sub-Church Administrators'))
    expect(card).toBeTruthy()
    return card!
  }

describe('ChurchDetail coverage — change and remove flows', () => {
  it('remove assignment dialog cancels', async () => {
    mockAdminAssignments()
    const user = userEvent.setup()
    render(<ChurchDetail />)
    await user.click(adminCard().querySelector('[title="Remove"]') as Element)
    expect(screen.getByText('Remove Administrator Assignment')).toBeInTheDocument()
    await user.click(screen.getByText('common.cancel'))
    await vi.waitFor(() => {
      expect(screen.queryByText('Remove Administrator Assignment')).not.toBeInTheDocument()
    })
    expect(mockRemoveAdminMut).not.toHaveBeenCalled()
  })
  it('remove assignment surfaces server errors', async () => {
    mockAdminAssignments()
    mockRemoveAdminMut.mockRejectedValueOnce(new Error('Gone'))
    const user = userEvent.setup()
    render(<ChurchDetail />)
    await user.click(adminCard().querySelector('[title="Remove"]') as Element)
    const dialog = screen.getByText('Remove Administrator Assignment').closest('.dialog')!
    const confirmBtn = Array.from(dialog.querySelectorAll('button')).find((b) => b.textContent === 'Remove')!
    await user.click(confirmBtn)
    await vi.waitFor(() => {
      expect(showErrorToast).toHaveBeenCalledWith('Gone')
    })
    expect(screen.getByText('Remove Administrator Assignment')).toBeInTheDocument()
  })
  it('remove assignment returns early when church id is missing', async () => {
    mockAdminAssignments()
    const user = userEvent.setup()
    const { rerender } = render(<ChurchDetail />)
    await user.click(adminCard().querySelector('[title="Remove"]') as Element)
    mockUseParams.mockReturnValue({ id: undefined })
    rerender(<ChurchDetail />)
    const dialog = screen.getByText('Remove Administrator Assignment').closest('.dialog')!
    const confirmBtn = Array.from(dialog.querySelectorAll('button')).find((b) => b.textContent === 'Remove')!
    await user.click(confirmBtn)
    await vi.waitFor(() => {
      expect(screen.getByText('Remove Administrator Assignment')).toBeInTheDocument()
    })
    expect(mockRemoveAdminMut).not.toHaveBeenCalled()
  })
  it('assign modal blocks people without a usable linked user for admin roles', async () => {
    mockAdminAssignments()
    mockPeopleApiList.mockResolvedValueOnce({ content: [
      { id: 51, firstName: 'No', lastName: 'Link' },
      { id: 52, firstName: 'Al', lastName: 'Ias', userId: 'abc' },
    ] })
    const user = userEvent.setup()
    render(<ChurchDetail />)
    await user.click(screen.getByText('Assign Admin'))
    fireEvent.submit(screen.getByText('Search').closest('form')!)
    // A person with no linked user at all renders the inline hint …
    const noLinkMatches = await screen.findAllByText('No Link', { exact: false })
    expect(noLinkMatches.length).toBeGreaterThan(0)
    expect(screen.getByText('(no linked user)')).toBeInTheDocument()
    // … while a truthy-but-invalid userId keeps the button enabled and hits the guard.
    await screen.findByText('Al Ias')
    const assignBtns = screen.getAllByRole('button', { name: 'Assign' })
    expect(assignBtns).toHaveLength(2)
    expect(assignBtns[0]).toBeDisabled()
    expect(assignBtns[1]).not.toBeDisabled()
    await user.click(assignBtns[1])
    await vi.waitFor(() => {
      expect(showErrorToast).toHaveBeenCalledWith('Selected member has no linked user account. Link a user before assigning admin access.')
    })
    expect(mockAssignAdminMut).not.toHaveBeenCalled()
    expect(screen.getByText('Assign Sub-Church Administrator')).toBeInTheDocument()
  })
  it('assign admin handles linked user revoked before assign completes', async () => {
    // Simulates the linked user being revoked between the modal's own check
    // and the page-level guard: the modal sees a usable userId while the
    // page-level re-read observes none.
    const person: any = { id: 52, firstName: 'Al', lastName: 'Ias', email: 'a@t.com', phoneNumber: '1', tel: '1', emailAddress: 'a@t.com' }
    Object.defineProperty(person, 'userId', {
      enumerable: true,
      get() {
        const stack = new Error().stack ?? ''
        if (stack.includes('getLinkedAssigneeUserId')) return undefined
        return 77
      },
    })
    mockAdminAssignments()
    mockPeopleApiList.mockResolvedValueOnce({ content: [person] })
    const user = userEvent.setup()
    render(<ChurchDetail />)
    await user.click(screen.getByText('Assign Admin'))
    fireEvent.submit(screen.getByText('Search').closest('form')!)
    await screen.findByText('Al Ias')
    // The row renders as assignable because the modal-facing reads see 77.
    const assignBtn = screen.getByRole('button', { name: 'Assign' })
    expect(assignBtn).not.toBeDisabled()
    await user.click(assignBtn)
    await vi.waitFor(() => {
      expect(showErrorToast).toHaveBeenCalledWith('Selected member has no linked user account. Link a user before assigning admin access.')
    })
    expect(mockAssignAdminMut).not.toHaveBeenCalled()
    expect(screen.getByText('Assign Sub-Church Administrator')).toBeInTheDocument()
  })
  it('change assignment handles linked user revoked before assign completes', async () => {
    const person: any = { id: 60, firstName: 'Beth', lastName: 'Boss', email: 'b@t.com', phoneNumber: '2', tel: '2', emailAddress: 'b@t.com' }
    Object.defineProperty(person, 'userId', {
      enumerable: true,
      get() {
        const stack = new Error().stack ?? ''
        if (stack.includes('getLinkedAssigneeUserId')) return undefined
        return 78
      },
    })
    mockAdminAssignments()
    mockPeopleApiList.mockResolvedValueOnce({ content: [person] })
    const user = userEvent.setup()
    render(<ChurchDetail />)
    await user.click(adminCard().querySelector('[title="Change"]') as Element)
    expect(screen.getByText('Assign Change Assignment #11')).toBeInTheDocument()
    fireEvent.submit(screen.getByText('Search').closest('form')!)
    await screen.findByText('Beth Boss')
    const assignBtn = screen.getByRole('button', { name: 'Assign' })
    expect(assignBtn).not.toBeDisabled()
    await user.click(assignBtn)
    await vi.waitFor(() => {
      expect(showErrorToast).toHaveBeenCalledWith('Selected member has no linked user account. Link a user before assigning admin access.')
    })
    expect(mockChangeAdminMut).not.toHaveBeenCalled()
    expect(screen.getByText('Assign Change Assignment #11')).toBeInTheDocument()
  })
})
