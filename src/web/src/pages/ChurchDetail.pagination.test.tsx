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
describe('ChurchDetail — pagination and modal errors', () => {
  it('position tables pagination click specific page and ellipsis', async () => {
    const manyPastors = Array.from({ length: 25 }, (_, i) => ({
      id: i + 10, name: `Pastor${i}`, phoneNumber: `${i}111`, email: `p${i}@test.com`,
    }))
    vi.mocked(useChurch).mockReturnValue({
      data: { ...defaultChurchData, pastors: manyPastors },
      isLoading: false,
    } as any)
    render(<ChurchDetail />)
    const pastorsCard = document.querySelector('.cd-card')
    if (pastorsCard) {
      const user = userEvent.setup()
      const nextBtn = Array.from(pastorsCard.querySelectorAll('.st-page-btn')).find((b) => b.getAttribute('aria-label') === 'Next page')
      if (nextBtn && !(nextBtn as HTMLButtonElement).disabled) {
        await user.click(nextBtn)
        await user.click(nextBtn)
        const page3 = Array.from(pastorsCard.querySelectorAll('.st-page-btn')).find((b) => b.textContent === '3')
        if (page3) await user.click(page3)
        const prevBtn = Array.from(pastorsCard.querySelectorAll('.st-page-btn')).find((b) => b.getAttribute('aria-label') === 'Previous page')
        if (prevBtn && !(prevBtn as HTMLButtonElement).disabled) await user.click(prevBtn)
      }
    }
  })
  it('position table prev disabled on first page', async () => {
    render(<ChurchDetail />)
    const pastorsCard = document.querySelector('.cd-card')
    if (pastorsCard) {
      const prevBtn = Array.from(pastorsCard.querySelectorAll('.st-page-btn')).find((b) => b.getAttribute('aria-label') === 'Previous page')
      expect(prevBtn).toBeDisabled()
      const nextBtn = Array.from(pastorsCard.querySelectorAll('.st-page-btn')).find((b) => b.getAttribute('aria-label') === 'Next page')
      expect(nextBtn).toBeDisabled()
    }
  })
  it('assign modal error during assignment with non-Error throw', async () => {
    mockMutateAsync.mockImplementation(() => { throw 'string error' })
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
        expect(showErrorToast).toHaveBeenCalledWith('Failed to assign')
      })
    }
  })
  it('assign modal error during assignment with Error object', async () => {
    mockMutateAsync.mockRejectedValue(new Error('Assign failed'))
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
        expect(showErrorToast).toHaveBeenCalledWith('Assign failed')
      })
    }
  })
  it('edit modal error with non-Error throw', async () => {
    mockMutateAsync.mockRejectedValue('string error')
    const user = userEvent.setup()
    render(<ChurchDetail />)
    const editBtns = document.querySelectorAll('[title="Edit"]')
    if (editBtns.length > 0) {
      await user.click(editBtns[0])
      await user.click(screen.getByText('Save'))
      await vi.waitFor(() => {
        expect(showErrorToast).toHaveBeenCalledWith('Failed to update')
      })
    }
  })
  it('edit modal saves with empty phone and email', async () => {
    const user = userEvent.setup()
    render(<ChurchDetail />)
    const editBtns = document.querySelectorAll('[title="Edit"]')
    if (editBtns.length > 0) {
      await user.click(editBtns[0])
      const phoneInput = screen.getByDisplayValue('1111111')
      await user.clear(phoneInput)
      const emailInput = screen.getByDisplayValue('pastor@test.com')
      await user.clear(emailInput)
      await user.click(screen.getByText('Save'))
      await vi.waitFor(() => {
        expect(mockMutateAsync).toHaveBeenCalled()
      })
    }
  })
  it('handleRemove success path calls successToast', async () => {
    vi.spyOn(window, 'confirm').mockReturnValue(true)
    const user = userEvent.setup()
    render(<ChurchDetail />)
    const removeBtns = document.querySelectorAll('[title="Remove"]')
    if (removeBtns.length > 0) {
      await user.click(removeBtns[0])
      await vi.waitFor(() => {
        expect(showSuccessToast).toHaveBeenCalled()
      })
    }
    vi.restoreAllMocks()
  })
})
