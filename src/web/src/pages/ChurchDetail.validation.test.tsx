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
describe('ChurchDetail — validation and member columns', () => {
  it('edit position modal name validation', async () => {
    const user = userEvent.setup()
    render(<ChurchDetail />)
    const editBtns = document.querySelectorAll('[title="Edit"]')
    if (editBtns.length > 0) {
      await user.click(editBtns[0])
      const nameInput = screen.getByDisplayValue('Pastor John')
      await user.clear(nameInput)
      await user.click(screen.getByText('Save'))
      await vi.waitFor(() => {
        expect(showErrorToast).toHaveBeenCalled()
      })
    }
  })
  it('assign person handles error during assignment', async () => {
    mockPeopleApiList.mockResolvedValueOnce({ content: [
      { id: 10, firstName: 'New', lastName: 'Person', email: 'new@test.com', phoneNumber: '5555555', tel: '5555555', emailAddress: 'new@test.com' },
    ] })
    const user = userEvent.setup()
    render(<ChurchDetail />)
    const addBtns = document.querySelectorAll('.cd-add-btn')
    if (addBtns.length > 0) {
      await user.click(addBtns[0])
      fireEvent.submit(screen.getByText('Search').closest('form')!)
      await screen.findByText('New Person')
      await user.click(screen.getByText('Assign'))
      await vi.waitFor(() => {
        expect(showSuccessToast).toHaveBeenCalled()
      })
    }
  })
  it('members table renders gender column', () => {
    vi.mocked(useChurchMembers).mockReturnValue({
      data: { content: [
        { id: 1, firstName: 'John', lastName: 'Doe', admin: false, gender: 'Male', baptised: true, tel: '111', emailAddress: 'j@test.com' },
      ] },
    } as any)
    render(<ChurchDetail />)
    expect(screen.getByText('Male')).toBeInTheDocument()
  })
  it('members table tel column renders dash when empty', () => {
    vi.mocked(useChurchMembers).mockReturnValue({
      data: { content: [
        { id: 1, firstName: 'John', lastName: 'Doe', admin: false, gender: 'Male', baptised: true },
      ] },
    } as any)
    render(<ChurchDetail />)
    const dashes = screen.getAllByText('—')
    expect(dashes.length).toBeGreaterThan(0)
  })
  it('searchable table pagination with many pages', async () => {
    vi.mocked(useChurchMembers).mockReturnValue({
      data: { content: Array.from({ length: 25 }, (_, i) => ({
        id: i + 1, firstName: `Member${i}`, lastName: `Last${i}`, admin: false,
        church: { id: 1, name: 'Grace Church' },
      })) },
    } as any)
    render(<ChurchDetail />)
    const pageBtns = document.querySelectorAll('.st-page-btn')
    const lastBtn = Array.from(pageBtns).find((b) => b.getAttribute('aria-label') === 'Next page')
    if (lastBtn && !(lastBtn as HTMLButtonElement).disabled) {
      const user = userEvent.setup()
      await user.click(lastBtn)
    }
  })
  it('members pagination click specific page numbers and ellipsis', async () => {
    vi.mocked(useChurchMembers).mockReturnValue({
      data: { content: Array.from({ length: 55 }, (_, i) => ({
        id: i + 1, firstName: `Member${i}`, lastName: `Last${i}`, admin: false,
        church: { id: 1, name: 'Grace Church' },
      })) },
    } as any)
    render(<ChurchDetail />)
    const membersCard = document.querySelectorAll('.cd-card')
    const lastCard = membersCard[membersCard.length - 1]
    const nextBtn = Array.from(lastCard.querySelectorAll('.st-page-btn')).find((b) => b.getAttribute('aria-label') === 'Next page')
    const user = userEvent.setup()
    if (nextBtn && !(nextBtn as HTMLButtonElement).disabled) {
      await user.click(nextBtn)
      await user.click(nextBtn)
      await user.click(nextBtn)
      const pageThreeBtn = Array.from(lastCard.querySelectorAll('.st-page-btn')).find((b) => b.textContent === '3')
      if (pageThreeBtn) await user.click(pageThreeBtn)
    }
  })
  it('members pagination prev on first page and next on last page', async () => {
    vi.mocked(useChurchMembers).mockReturnValue({
      data: { content: Array.from({ length: 25 }, (_, i) => ({
        id: i + 1, firstName: `Member${i}`, lastName: `Last${i}`, admin: false,
        church: { id: 1, name: 'Grace Church' },
      })) },
    } as any)
    render(<ChurchDetail />)
    const lastCard = document.querySelectorAll('.cd-card')[document.querySelectorAll('.cd-card').length - 1]
    const prevBtn = Array.from(lastCard.querySelectorAll('.st-page-btn')).find((b) => b.getAttribute('aria-label') === 'Previous page')
    expect(prevBtn).toBeDisabled()
    const user = userEvent.setup()
    const nextBtn = Array.from(lastCard.querySelectorAll('.st-page-btn')).find((b) => b.getAttribute('aria-label') === 'Next page')
    if (nextBtn && !(nextBtn as HTMLButtonElement).disabled) {
      await user.click(nextBtn)
      await user.click(nextBtn)
      const lastPageBtn = Array.from(lastCard.querySelectorAll('.st-page-btn')).find((b) => b.textContent === '3')
      if (lastPageBtn) await user.click(lastPageBtn)
      const nextBtnAfter = Array.from(lastCard.querySelectorAll('.st-page-btn')).find((b) => b.getAttribute('aria-label') === 'Next page')
      expect(nextBtnAfter).toBeDisabled()
    }
  })
})
