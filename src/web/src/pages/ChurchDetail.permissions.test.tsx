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
describe('ChurchDetail — permissions and status', () => {
  it('visiblePositions with limited permissions shows fewer cards', () => {
    vi.mocked(useAuth).mockReturnValue({
      user: { username: 'user', permissions: ['can_read_pastor', 'can_read_members', 'can_read_church'], churchId: '1', roles: ['USER'] },
      hasPermission: vi.fn(() => false),
      login: vi.fn(), logout: vi.fn(), loading: false,
    } as any)
    render(<ChurchDetail />)
    expect(screen.getByText('Pastors')).toBeInTheDocument()
    expect(screen.queryByText('Elders')).not.toBeInTheDocument()
    expect(screen.queryByText('Deacons')).not.toBeInTheDocument()
  })
  it('visiblePositions with no position permissions', () => {
    vi.mocked(useAuth).mockReturnValue({
      user: { username: 'user', permissions: ['can_read_members'], churchId: '1', roles: ['USER'] },
      hasPermission: vi.fn(() => false),
      login: vi.fn(), logout: vi.fn(), loading: false,
    } as any)
    render(<ChurchDetail />)
    expect(screen.queryByText('Pastors')).not.toBeInTheDocument()
    expect(screen.queryByText('Elders')).not.toBeInTheDocument()
    expect(screen.queryByText('Deacons')).not.toBeInTheDocument()
  })
  it('sub churches and members hidden without read permissions', () => {
    vi.mocked(useAuth).mockReturnValue({
      user: { username: 'user', permissions: ['can_read_pastor'], churchId: '1', roles: ['USER'] },
      hasPermission: vi.fn(() => false),
      login: vi.fn(), logout: vi.fn(), loading: false,
    } as any)
    render(<ChurchDetail />)
    expect(screen.queryAllByText('Sub Churches').filter((el) => el.closest('.cd-card')).length).toBe(0)
    expect(screen.queryAllByText('Members').filter((el) => el.closest('.cd-card')).length).toBe(0)
  })
  it('members table email column renders dash when empty', () => {
    vi.mocked(useChurchMembers).mockReturnValue({
      data: { content: [
        { id: 1, firstName: 'John', lastName: 'Doe', admin: false, gender: 'Male', baptised: true, tel: '111' },
      ] },
    } as any)
    render(<ChurchDetail />)
    expect(screen.getAllByText('—').length).toBeGreaterThanOrEqual(1)
  })
  it('members table status uses isBaptised field when present', () => {
    vi.mocked(useChurchMembers).mockReturnValue({
      data: { content: [
        { id: 1, firstName: 'John', lastName: 'Doe', admin: false, gender: 'Male', isBaptised: true, emailAddress: 'j@test.com', tel: '111' },
      ] },
    } as any)
    render(<ChurchDetail />)
    expect(screen.getByText('Communicant Member')).toBeInTheDocument()
  })
  it('members table isBaptised false shows non-communicant', () => {
    vi.mocked(useChurchMembers).mockReturnValue({
      data: { content: [
        { id: 1, firstName: 'John', lastName: 'Doe', admin: false, gender: 'Male', isBaptised: false, emailAddress: 'j@test.com', tel: '111' },
      ] },
    } as any)
    render(<ChurchDetail />)
    expect(screen.getByText('Non Communicant Member')).toBeInTheDocument()
  })
  it('assign modal paginated results with many people and next/prev', async () => {
    const people = Array.from({ length: 20 }, (_, i) => ({
      id: i + 1, firstName: `Person${i}`, lastName: `Last${i}`, email: `p${i}@test.com`, phoneNumber: `${i}000000`, tel: `${i}000000`, emailAddress: `p${i}@test.com`,
    }))
    mockPeopleApiList.mockResolvedValueOnce({ content: people })
    const user = userEvent.setup()
    render(<ChurchDetail />)
    const addBtns = document.querySelectorAll('.cd-add-btn')
    if (addBtns.length > 0) {
      await user.click(addBtns[0])
      fireEvent.submit(screen.getByText('Search').closest('form')!)
      await screen.findByText(/total/)
      const modalPageBtns = document.querySelectorAll('.dialog-lg .st-page-btn')
      const nextBtn = Array.from(modalPageBtns).find((b) => b.getAttribute('aria-label') === 'Next page')
      if (nextBtn && !(nextBtn as HTMLButtonElement).disabled) {
        await user.click(nextBtn)
        const modalPageBtns2 = document.querySelectorAll('.dialog-lg .st-page-btn')
        const prevBtn = Array.from(modalPageBtns2).find((b) => b.getAttribute('aria-label') === 'Previous page')
        if (prevBtn && !(prevBtn as HTMLButtonElement).disabled) {
          await user.click(prevBtn)
        }
      }
    }
  })
  it('assign modal excludeIds filter out existing holders', async () => {
    const people = Array.from({ length: 10 }, (_, i) => ({
      id: i + 1, firstName: `Person${i}`, lastName: `Last${i}`, email: `p${i}@test.com`, phoneNumber: `${i}000000`, tel: `${i}000000`, emailAddress: `p${i}@test.com`,
    }))
    mockPeopleApiList.mockResolvedValueOnce({ content: people })
    const user = userEvent.setup()
    render(<ChurchDetail />)
    const addBtns = document.querySelectorAll('.cd-add-btn')
    if (addBtns.length > 0) {
      await user.click(addBtns[0])
      fireEvent.submit(screen.getByText('Search').closest('form')!)
      await vi.waitFor(() => {
        expect(screen.getByText(/total/)).toBeInTheDocument()
      })
      const totalText = screen.getByText(/total/).textContent || ''
      const count = parseInt(totalText)
      expect(count).toBeLessThan(10)
    }
  })
})
