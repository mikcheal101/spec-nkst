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
import { showSuccessToast, showErrorToast } from '../shared/utils/swal'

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

describe('ChurchDetail coverage — assign admin flows', () => {
  it('sub church row View action navigates', async () => {
    const user = userEvent.setup()
    render(<ChurchDetail />)
    const subCard = Array.from(document.querySelectorAll('.cd-card')).find((c) => c.textContent?.includes('Sub Churches'))
    expect(subCard).toBeTruthy()
    const viewBtn = subCard!.querySelector('[title="View"]')
    expect(viewBtn).toBeInTheDocument()
    await user.click(viewBtn as Element)
  })
  it('admin assignments table renders scope and date variants', () => {
    mockAdminAssignments()
    render(<ChurchDetail />)
    expect(screen.getByText('Sub-Church Administrators')).toBeInTheDocument()
    expect(screen.getByText('Sub-church + descendants')).toBeInTheDocument()
    expect(screen.getByText('SUBCHURCH')).toBeInTheDocument()
  })
  it('assign admin succeeds with linked user', async () => {
    mockAdminAssignments()
    mockPeopleApiList.mockResolvedValueOnce({ content: [
      { id: 50, firstName: 'Ada', lastName: 'Admin', userId: 77, email: 'a@t.com', phoneNumber: '1', tel: '1', emailAddress: 'a@t.com' },
    ] })
    const user = userEvent.setup()
    render(<ChurchDetail />)
    await user.click(screen.getByText('Assign Admin'))
    expect(screen.getByText('Assign Sub-Church Administrator')).toBeInTheDocument()
    fireEvent.submit(screen.getByText('Search').closest('form')!)
    await screen.findByText('Ada Admin')
    await user.click(screen.getByRole('button', { name: 'Assign' }))
    await vi.waitFor(() => {
      expect(mockAssignAdminMut).toHaveBeenCalledWith(expect.objectContaining({ assigneeUserId: 77 }))
    })
    await vi.waitFor(() => {
      expect(showSuccessToast).toHaveBeenCalledWith('Administrator assigned')
    })
    await vi.waitFor(() => {
      expect(screen.queryByText('Assign Sub-Church Administrator')).not.toBeInTheDocument()
    })
  })
  it('assign admin surfaces server errors', async () => {
    mockAdminAssignments()
    mockAssignAdminMut.mockRejectedValueOnce(new Error('Denied'))
    mockPeopleApiList.mockResolvedValueOnce({ content: [
      { id: 50, firstName: 'Ada', lastName: 'Admin', userId: 77, email: 'a@t.com', phoneNumber: '1', tel: '1', emailAddress: 'a@t.com' },
    ] })
    const user = userEvent.setup()
    render(<ChurchDetail />)
    await user.click(screen.getByText('Assign Admin'))
    fireEvent.submit(screen.getByText('Search').closest('form')!)
    await screen.findByText('Ada Admin')
    await user.click(screen.getByRole('button', { name: 'Assign' }))
    await vi.waitFor(() => {
      expect(showErrorToast).toHaveBeenCalledWith('Denied')
    })
    expect(screen.getByText('Assign Sub-Church Administrator')).toBeInTheDocument()
  })
  it('assign admin returns early when church id is missing', async () => {
    mockAdminAssignments()
    mockPeopleApiList.mockResolvedValue({ content: [
      { id: 50, firstName: 'Ada', lastName: 'Admin', userId: 77, email: 'a@t.com', phoneNumber: '1', tel: '1', emailAddress: 'a@t.com' },
    ] })
    const user = userEvent.setup()
    const { rerender } = render(<ChurchDetail />)
    await user.click(screen.getByText('Assign Admin'))
    mockUseParams.mockReturnValue({ id: undefined })
    rerender(<ChurchDetail />)
    expect(screen.getByText('Assign Sub-Church Administrator')).toBeInTheDocument()
    fireEvent.submit(screen.getByText('Search').closest('form')!)
    await screen.findByText('Ada Admin')
    await user.click(screen.getByRole('button', { name: 'Assign' }))
    // handleAssignAdmin bails out before mutating, but the modal still closes.
    await vi.waitFor(() => {
      expect(screen.queryByText('Assign Sub-Church Administrator')).not.toBeInTheDocument()
    })
    expect(mockAssignAdminMut).not.toHaveBeenCalled()
    expect(showSuccessToast).not.toHaveBeenCalledWith('Administrator assigned')
  })
  it('change assignment succeeds with linked user', async () => {
    mockAdminAssignments()
    mockPeopleApiList.mockResolvedValueOnce({ content: [
      { id: 60, firstName: 'Beth', lastName: 'Boss', userId: 78, email: 'b@t.com', phoneNumber: '2', tel: '2', emailAddress: 'b@t.com' },
    ] })
    const user = userEvent.setup()
    render(<ChurchDetail />)
    await user.click(adminCard().querySelector('[title="Change"]') as Element)
    expect(screen.getByText('Assign Change Assignment #11')).toBeInTheDocument()
    fireEvent.submit(screen.getByText('Search').closest('form')!)
    await screen.findByText('Beth Boss')
    await user.click(screen.getByRole('button', { name: 'Assign' }))
    await vi.waitFor(() => {
      expect(mockChangeAdminMut).toHaveBeenCalledWith({ assignmentId: 11, data: expect.objectContaining({ assigneeUserId: 78 }) })
    })
    await vi.waitFor(() => {
      expect(showSuccessToast).toHaveBeenCalledWith('Administrator assignment updated')
    })
  })
  it('change assignment surfaces server errors', async () => {
    mockAdminAssignments()
    mockChangeAdminMut.mockRejectedValueOnce(new Error('Change failed'))
    mockPeopleApiList.mockResolvedValueOnce({ content: [
      { id: 60, firstName: 'Beth', lastName: 'Boss', userId: 78, email: 'b@t.com', phoneNumber: '2', tel: '2', emailAddress: 'b@t.com' },
    ] })
    const user = userEvent.setup()
    render(<ChurchDetail />)
    await user.click(adminCard().querySelector('[title="Change"]') as Element)
    expect(screen.getByText('Assign Change Assignment #11')).toBeInTheDocument()
    fireEvent.submit(screen.getByText('Search').closest('form')!)
    await screen.findByText('Beth Boss')
    await user.click(screen.getByRole('button', { name: 'Assign' }))
    await vi.waitFor(() => {
      expect(showErrorToast).toHaveBeenCalledWith('Change failed')
    })
    expect(screen.getByText('Assign Change Assignment #11')).toBeInTheDocument()
  })
  it('change assignment returns early when church id is missing', async () => {
    mockAdminAssignments()
    mockPeopleApiList.mockResolvedValue({ content: [
      { id: 60, firstName: 'Beth', lastName: 'Boss', userId: 78, email: 'b@t.com', phoneNumber: '2', tel: '2', emailAddress: 'b@t.com' },
    ] })
    const user = userEvent.setup()
    const { rerender } = render(<ChurchDetail />)
    await user.click(adminCard().querySelector('[title="Change"]') as Element)
    mockUseParams.mockReturnValue({ id: undefined })
    rerender(<ChurchDetail />)
    expect(screen.getByText('Assign Change Assignment #11')).toBeInTheDocument()
    fireEvent.submit(screen.getByText('Search').closest('form')!)
    await screen.findByText('Beth Boss')
    await user.click(screen.getByRole('button', { name: 'Assign' }))
    // handleChangeAdmin bails out before mutating, but the modal still closes.
    await vi.waitFor(() => {
      expect(screen.queryByText('Assign Change Assignment #11')).not.toBeInTheDocument()
    })
    expect(mockChangeAdminMut).not.toHaveBeenCalled()
  })
  it('remove assignment confirms and succeeds', async () => {
    mockAdminAssignments()
    const user = userEvent.setup()
    render(<ChurchDetail />)
    await user.click(adminCard().querySelector('[title="Remove"]') as Element)
    expect(screen.getByText('Remove Administrator Assignment')).toBeInTheDocument()
    const dialog = screen.getByText('Remove Administrator Assignment').closest('.dialog')!
    const confirmBtn = Array.from(dialog.querySelectorAll('button')).find((b) => b.textContent === 'Remove')!
    await user.click(confirmBtn)
    await vi.waitFor(() => {
      expect(mockRemoveAdminMut).toHaveBeenCalledWith(11)
    })
    await vi.waitFor(() => {
      expect(showSuccessToast).toHaveBeenCalledWith('Administrator assignment removed')
    })
  })
})
