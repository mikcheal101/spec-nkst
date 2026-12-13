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
  async function openAssignModalFor(role: number) {
    const user = userEvent.setup()
    render(<ChurchDetail />)
    const addBtns = document.querySelectorAll('.cd-add-btn')
    expect(addBtns.length).toBeGreaterThan(role)
    await user.click(addBtns[role])
    expect(screen.getByText(role === 0 ? 'Assign Pastors' : 'Assign Sub-Church Administrator')).toBeInTheDocument()
    return user
  }

describe('ChurchDetail coverage — modal focus and paging', () => {
  it('collapsible card toggles open via its header button', async () => {
    const user = userEvent.setup()
    render(<ChurchDetail />)
    const pastorsBtn = screen.getByText('Pastors').closest('button')!
    expect(pastorsBtn).toHaveAttribute('aria-expanded', 'false')
    await user.click(pastorsBtn)
    expect(pastorsBtn).toHaveAttribute('aria-expanded', 'true')
    expect(document.querySelector('.cd-card-chevron.rotate-90')).toBeInTheDocument()
    await user.click(pastorsBtn)
    expect(pastorsBtn).toHaveAttribute('aria-expanded', 'false')
  })
  it('tab trap recovers focus when the focused control unmounts', async () => {
    mockPeopleApiList.mockResolvedValueOnce({ content: [
      { id: 50, firstName: 'Ada', lastName: 'Admin', userId: 77, email: 'a@t.com', phoneNumber: '1', tel: '1', emailAddress: 'a@t.com' },
    ] })
    await openAssignModalFor(0)
    fireEvent.submit(screen.getByText('Search').closest('form')!)
    await screen.findByText('Ada Admin')
    const assignBtn = screen.getByRole('button', { name: 'Assign' })
    assignBtn.focus()
    expect(document.activeElement).toBe(assignBtn)
    // A fresh search unmounts the focused button; the trap must pull focus
    // back inside instead of leaving it on <body>.
    mockPeopleApiList.mockResolvedValueOnce({ content: [] })
    fireEvent.submit(screen.getByText('Search').closest('form')!)
    await screen.findByText('No matching people found')
    fireEvent.keyDown(document, { key: 'Tab' })
    expect(document.activeElement).toBe(screen.getByPlaceholderText('Filter by name'))
  })
  it('assign modal closes on Escape', async () => {
    await openAssignModalFor(0)
    fireEvent.keyDown(document, { key: 'Escape' })
    expect(screen.queryByText('Assign Pastors')).not.toBeInTheDocument()
  })
  it('assign modal Tab trap wraps focus within the dialog', async () => {
    await openAssignModalFor(0)
    const nameInput = screen.getByPlaceholderText('Filter by name')
    expect(document.activeElement).toBe(nameInput)
    fireEvent.keyDown(document, { key: 'Tab', shiftKey: true })
    expect(document.activeElement).toBe(screen.getByText('Cancel'))
    fireEvent.keyDown(document, { key: 'Tab' })
    expect(document.activeElement).toBe(nameInput)
    ;(document.activeElement as HTMLElement).blur()
    fireEvent.keyDown(document, { key: 'Tab' })
    expect(document.activeElement).toBe(nameInput)
    fireEvent.keyDown(document, { key: 'a' })
    expect(document.activeElement).toBe(nameInput)
  })
  it('assign modal focus guards pull focus back inside', async () => {
    await openAssignModalFor(0)
    const nameInput = screen.getByPlaceholderText('Filter by name')
    const emailInput = screen.getByPlaceholderText('Filter by email')
    emailInput.focus()
    expect(document.activeElement).toBe(emailInput)
    fireEvent.focusIn(document.body)
    expect(document.activeElement).toBe(nameInput)
    fireEvent.focusOut(nameInput, { relatedTarget: emailInput })
    fireEvent.focusOut(emailInput, { relatedTarget: document.body })
    expect(document.activeElement).toBe(nameInput)
  })
  it('assign modal paginates server results across pages', async () => {
    const people = Array.from({ length: 6 }, (_, i) => ({
      id: 100 + i, firstName: `Mp${i}`, lastName: `Lp${i}`, email: `mp${i}@t.com`, phoneNumber: '1', tel: '1', emailAddress: `mp${i}@t.com`,
    }))
    mockPeopleApiList.mockResolvedValue({ content: people, totalPages: 5, totalElements: 30 })
    const user = userEvent.setup()
    render(<ChurchDetail />)
    await user.click(document.querySelectorAll('.cd-add-btn')[0])
    fireEvent.submit(screen.getByText('Search').closest('form')!)
    await screen.findByText('30 total')
    const dialog = document.querySelector('.dialog-lg')!
    expect(dialog.textContent).toContain('…')
    const nextBtn = Array.from(dialog.querySelectorAll('.st-page-btn')).find((b) => b.getAttribute('aria-label') === 'Next page')!
    await user.click(nextBtn)
    await vi.waitFor(() => {
      expect(mockPeopleApiList).toHaveBeenCalledWith(expect.objectContaining({ page: 1 }))
    })
    const dialogAfter = document.querySelector('.dialog-lg')!
    const pageOneBtn = Array.from(dialogAfter.querySelectorAll('.st-page-btn')).find((b) => b.textContent === '1')!
    await user.click(pageOneBtn)
    await vi.waitFor(() => {
      expect(mockPeopleApiList).toHaveBeenCalledWith(expect.objectContaining({ page: 0 }))
    })
    // Clicking the current page is a no-op (early return in goToPage).
    const dialogCurrent = document.querySelector('.dialog-lg')!
    const callsBefore = mockPeopleApiList.mock.calls.length
    const currentPageBtn = Array.from(dialogCurrent.querySelectorAll('.st-page-btn')).find((b) => b.textContent === '1')!
    await user.click(currentPageBtn)
    await vi.waitFor(() => {
      expect(screen.getByText('30 total')).toBeInTheDocument()
    })
    expect(mockPeopleApiList.mock.calls.length).toBe(callsBefore)
    // Previous-page navigation refetches the prior page.
    const prevBtn = Array.from(dialogCurrent.querySelectorAll('.st-page-btn')).find((b) => b.getAttribute('aria-label') === 'Next page')!
    await user.click(prevBtn)
    await vi.waitFor(() => {
      expect(mockPeopleApiList).toHaveBeenCalledWith(expect.objectContaining({ page: 1 }))
    })
    const dialogPrev = document.querySelector('.dialog-lg')!
    const modalPrevBtn = Array.from(dialogPrev.querySelectorAll('.st-page-btn')).find((b) => b.getAttribute('aria-label') === 'Previous page')!
    await user.click(modalPrevBtn)
    await vi.waitFor(() => {
      expect(mockPeopleApiList.mock.calls.filter((c) => (c[0] as any)?.page === 0).length).toBeGreaterThan(1)
    })
  })
})
