import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

const mockUseParams = vi.fn().mockReturnValue({ id: '1' })
vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (k: string) => k, i18n: { language: 'en', changeLanguage: vi.fn() } }), Trans: ({ children }: any) => children }))
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return { ...actual, useNavigate: () => vi.fn(), useParams: (...args: any[]) => mockUseParams(...args), useSearchParams: () => [new URLSearchParams(), vi.fn()] }
})
const toastMock = vi.hoisted(() => ({ success: vi.fn(), error: vi.fn() }))
vi.mock('../shared/utils/swal', () => ({ showSuccessToast: (...a:any[]) => toastMock.success(...a), showErrorToast: (...a:any[]) => toastMock.error(...a) }))
vi.mock('react-hot-toast', () => ({ default: toastMock }))
vi.mock('../context/AuthContext', () => ({
  useAuth: vi.fn(() => ({
    user: { username: 'admin', permissions: ['CHURCHES:READ','CHURCHES:UPDATE','MEMBERS:READ'], churchId: '1', roles: ['ADMIN'] },
    hasPermission: (req: any) => { const reqs=Array.isArray(req)?req:[req]; return reqs.every((r:string)=>['CHURCHES:READ','CHURCHES:UPDATE','CHURCH:UPDATE','MEMBERS:READ'].includes(String(r).toUpperCase())) },
    login: vi.fn(), logout: vi.fn(), loading: false,
  })),
}))

const assignMut = { mutateAsync: vi.fn().mockResolvedValue({}), isPending: false }
const changeMut = { mutateAsync: vi.fn().mockResolvedValue({}), isPending: false }
const removeMut = { mutateAsync: vi.fn().mockResolvedValue({}), isPending: false }
vi.mock('../hooks/useChurches', () => ({
  useChurch: vi.fn(() => ({ data: { id: 1, name: 'Grace Church', address: '123 Main St', parentChurch: null, parentChurchId: null, pastors: [], elders: [], deacons: [] }, isLoading: false })),
  useUpdateChurch: vi.fn(() => ({ mutateAsync: vi.fn(), isPending: false })),
  useSubChurches: vi.fn(() => ({ data: [] })),
  useSubChurchAdminAssignments: vi.fn(() => ({ data: [{ assignmentId: 10, churchId: 1, assigneeUserId: 100, assigneeMemberId: 5, status: 'ACTIVE', scopeType: 'SUB_CHURCH_HIERARCHY', scopeIncludesDescendants: true }], isLoading: false })),
  useAssignSubChurchAdmin: vi.fn(() => assignMut),
  useChangeSubChurchAdmin: vi.fn(() => changeMut),
  useRemoveSubChurchAdmin: vi.fn(() => removeMut),
}))
vi.mock('../hooks/usePeople', () => ({
  useChurchMembers: vi.fn(() => ({ data: { content: [] } })),
}))
vi.mock('../hooks/useApi', () => ({ unwrap: vi.fn(async (p: any) => { const r = await p; if (r?.error) throw new Error(r.error); return r?.data ?? r }) }))
vi.mock('../services/api', async () => {
  const actual = await vi.importActual<any>('../services/api')
  return {
    ...actual,
    peopleApi: { list: vi.fn().mockResolvedValue({ data: { content: [
      { id: 5, userId: 100, firstName: 'Linked', lastName: 'Admin', emailAddress: 'a@test.com', tel: '1' },
      { id: 6, firstName: 'NoLink', lastName: 'Member', emailAddress: 'b@test.com', tel: '2' },
    ] }, error: null }) },
  }
})

import ChurchDetail from './ChurchDetail'

describe('ChurchDetail 009 subchurch admin', () => {
  beforeEach(() => { vi.clearAllMocks(); assignMut.mutateAsync.mockResolvedValue({}) })

  it('shows assignment card and rejects assignee without linked userId', async () => {
    const user = userEvent.setup()
    render(<ChurchDetail />)
    await user.click(screen.getByText('Sub-Church Administrators'))
    await user.click(screen.getByRole('button', { name: /Assign Admin/i }))
    await user.click(screen.getByRole('button', { name: 'Search' }))
    await waitFor(() => expect(screen.getByText(/NoLink Member/)).toBeInTheDocument())
    expect(screen.getByText('(no linked user)')).toBeInTheDocument()
    const row = screen.getByText(/NoLink Member/).closest('tr')!
    const btn = row.querySelector('button') as HTMLButtonElement
    expect(btn).toBeDisabled()
  })

  it('assigns using canonical linked userId', async () => {
    const user = userEvent.setup()
    render(<ChurchDetail />)
    await user.click(screen.getByText('Sub-Church Administrators'))
    await user.click(screen.getByRole('button', { name: /Assign Admin/i }))
    await user.click(screen.getByRole('button', { name: 'Search' }))
    await waitFor(() => expect(screen.getByText(/NoLink Member/)).toBeInTheDocument())
    // Linked Admin row is excluded by active assignment userId 100
    expect(screen.queryByText(/Linked Admin/)).not.toBeInTheDocument()
    // reopen and test assign with a different linked user
    await user.click(screen.getByRole('button', { name: 'Cancel' }))
    ;((await import('../services/api')).peopleApi.list as any).mockResolvedValueOnce({ data: { content: [{ id: 7, userId: 101, firstName: 'Another', lastName: 'Linked', emailAddress: 'c@test.com', tel: '3' }] }, error: null })
    await user.click(screen.getByRole('button', { name: /Assign Admin/i }))
    await user.click(screen.getByRole('button', { name: 'Search' }))
    await waitFor(() => expect(screen.getByText(/Another Linked/)).toBeInTheDocument())
    const row = screen.getByText(/Another Linked/).closest('tr')!
    await user.click(row.querySelector('button') as HTMLButtonElement)
    await waitFor(() => expect(assignMut.mutateAsync).toHaveBeenCalledWith({ assigneeUserId: 101, reason: 'Assigned from ChurchDetail' }))
    await waitFor(() => expect(toastMock.success).toHaveBeenCalledTimes(1))
    expect(toastMock.success).toHaveBeenCalledWith('Administrator assigned')
    expect(toastMock.error).not.toHaveBeenCalled()
  })

  it('changes an assignment using the canonical linked userId', async () => {
    ;((await import('../services/api')).peopleApi.list as any).mockResolvedValueOnce({ data: { content: [{ id: 8, userId: 102, firstName: 'Change', lastName: 'Target', emailAddress: 'd@test.com', tel: '4' }] }, error: null })
    const user = userEvent.setup()
    render(<ChurchDetail />)
    await user.click(screen.getByText('Sub-Church Administrators'))
    await user.click(screen.getByRole('button', { name: /^Change$/ }))
    await user.click(screen.getByRole('button', { name: 'Search' }))
    await waitFor(() => expect(screen.getByText(/Change Target/)).toBeInTheDocument())
    const row = screen.getByText(/Change Target/).closest('tr')!
    await user.click(row.querySelector('button') as HTMLButtonElement)
    await waitFor(() => expect(changeMut.mutateAsync).toHaveBeenCalledWith({
      assignmentId: 10,
      data: { assigneeUserId: 102, reason: 'Reassigned from ChurchDetail' },
    }))
    await waitFor(() => expect(toastMock.success).toHaveBeenCalledTimes(1))
    expect(toastMock.success).toHaveBeenCalledWith('Administrator assignment updated')
    expect(toastMock.error).not.toHaveBeenCalled()
  })

  it('removes an assignment only after confirmation', async () => {
    const user = userEvent.setup()
    render(<ChurchDetail />)
    await user.click(screen.getByText('Sub-Church Administrators'))
    await user.click(screen.getByRole('button', { name: /^Remove$/ }))
    expect(screen.getByText('Remove Administrator Assignment')).toBeInTheDocument()
    expect(removeMut.mutateAsync).not.toHaveBeenCalled()
    const removeButtons = screen.getAllByRole('button', { name: /^Remove$/ })
    await user.click(removeButtons[removeButtons.length - 1])
    await waitFor(() => expect(removeMut.mutateAsync).toHaveBeenCalledWith(10))
    await waitFor(() => expect(toastMock.success).toHaveBeenCalledTimes(1))
    expect(toastMock.success).toHaveBeenCalledWith('Administrator assignment removed')
    expect(toastMock.error).not.toHaveBeenCalled()
  })

  it('shows actionable conflict feedback and does not report false success on assign denial', async () => {
    const { ApiError } = await import('../shared/utils/error')
    assignMut.mutateAsync.mockRejectedValueOnce(new ApiError('Assignment already exists', { status: 409, code: 'ASSIGNMENT_DUPLICATE' }))
    ;((await import('../services/api')).peopleApi.list as any).mockResolvedValueOnce({ data: { content: [{ id: 9, userId: 103, firstName: 'Conflict', lastName: 'User', emailAddress: 'e@test.com', tel: '5' }] }, error: null })
    const user = userEvent.setup()
    render(<ChurchDetail />)
    await user.click(screen.getByText('Sub-Church Administrators'))
    await user.click(screen.getByRole('button', { name: /Assign Admin/i }))
    await user.click(screen.getByRole('button', { name: 'Search' }))
    await waitFor(() => expect(screen.getByText(/Conflict User/)).toBeInTheDocument())
    const row = screen.getByText(/Conflict User/).closest('tr')!
    await user.click(row.querySelector('button') as HTMLButtonElement)
    await waitFor(() => expect(toastMock.error).toHaveBeenCalledWith(expect.stringMatching(/No duplicate record was created/)))
    expect(toastMock.error).toHaveBeenCalledTimes(1)
    expect(toastMock.success).not.toHaveBeenCalled()
  })

  it('requests paginated member search results from the API', async () => {
    const api = await import('../services/api')
    ;(api.peopleApi.list as any)
      .mockResolvedValueOnce({ data: { content: [{ id: 20, userId: 201, firstName: 'Page', lastName: 'Zero', emailAddress: 'p0@test.com', tel: '1' }], totalPages: 2, totalElements: 2, number: 0, size: 6, last: false, first: true, empty: false }, error: null })
      .mockResolvedValueOnce({ data: { content: [{ id: 21, userId: 202, firstName: 'Page', lastName: 'One', emailAddress: 'p1@test.com', tel: '2' }], totalPages: 2, totalElements: 2, number: 1, size: 6, last: true, first: false, empty: false }, error: null })
    const user = userEvent.setup()
    render(<ChurchDetail />)
    await user.click(screen.getByText('Sub-Church Administrators'))
    await user.click(screen.getByRole('button', { name: /Assign Admin/i }))
    await user.type(screen.getByPlaceholderText('Filter by name'), 'Page')
    await user.click(screen.getByRole('button', { name: 'Search' }))
    await waitFor(() => expect(screen.getByText(/Page Zero/)).toBeInTheDocument())
    expect(api.peopleApi.list).toHaveBeenCalledWith({ search: expect.any(String), page: 0, size: 6 })

    await user.click(screen.getByRole('button', { name: '2' }))
    await waitFor(() => expect(screen.getByText(/Page One/)).toBeInTheDocument())
    expect(api.peopleApi.list).toHaveBeenCalledWith({ search: expect.any(String), page: 1, size: 6 })
  })

  it('does not fetch assignments without update permission', async () => {
    const { useAuth } = await import('../context/AuthContext')
    const { useSubChurchAdminAssignments } = await import('../hooks/useChurches')
    vi.mocked(useAuth).mockReturnValueOnce({
      user: { username: 'reader', permissions: ['CHURCHES:READ', 'MEMBERS:READ'], churchId: '1', roles: [] },
      hasPermission: () => false,
      login: vi.fn(), logout: vi.fn(), loading: false,
    } as any)
    render(<ChurchDetail />)
    expect(useSubChurchAdminAssignments).toHaveBeenCalledWith(1, false)
    expect(screen.queryByText('Sub-Church Administrators')).not.toBeInTheDocument()
  })
})
