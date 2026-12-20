import { beforeEach, describe, expect, it, vi } from 'vitest'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { ApiError } from '../../../shared/utils/error'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))

const mockNavigate = vi.fn()
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return { ...actual, useNavigate: () => mockNavigate, useSearchParams: () => [new URLSearchParams(), vi.fn()] }
})

vi.mock('react-hot-toast', () => ({ default: { success: vi.fn(), error: vi.fn() } }))

const mockAuthUser = () => ({
  user: { username: 'admin', permissions: ['can_create_members', 'can_update_members'], churchId: '1', roles: ['ADMIN'] },
  login: vi.fn(),
  logout: vi.fn(),
  loading: false,
  refreshPermissions: vi.fn(),
  hasPermission: (req: string | string[]) => {
    const reqs = Array.isArray(req) ? req : [req]
    const perms = ['MEMBERS:READ', 'MEMBERS:UPDATE', 'MEMBERS:CREATE', 'MEMBERS:DELETE', 'CHURCHES:READ', 'CHURCHES:UPDATE', 'CHURCH:READ', 'CHURCH:UPDATE']
    return reqs.every((r) => perms.includes(String(r).toUpperCase()))
  },
})

vi.mock('../../../context/AuthContext', () => ({
  useAuth: () => mockAuthUser(),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))

const { mockCreateAsync, mockUpdateAsync, mockUseChurch, mockPeopleList } = vi.hoisted(() => ({
  mockCreateAsync: vi.fn(),
  mockUpdateAsync: vi.fn(),
  mockUseChurch: vi.fn(() => ({ data: null, isLoading: false })),
  mockPeopleList: vi.fn(() => ({
    data: { content: [], totalPages: 1, totalElements: 0 },
    isLoading: false,
  })),
}))

vi.mock('../../../hooks/usePeople', () => ({
  usePeopleList: mockPeopleList,
  useCreatePerson: () => ({ mutateAsync: mockCreateAsync, isPending: false }),
  useUpdatePerson: () => ({ mutateAsync: mockUpdateAsync, isPending: false }),
  useDeletePerson: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useMakeChurchAdmin: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useRetryMemberCredential: () => ({ mutateAsync: vi.fn(), isPending: false }),
}))

const churches = [
  { id: 1, name: 'Grace Church', address: '1 Grace Way', parentChurch: null },
  { id: 2, name: 'Hope Chapel', address: '2 Hope Road', parentChurch: { id: 9, name: 'Diocese North' } },
]

vi.mock('../../../hooks/useChurches', () => ({
  useChurches: () => ({ data: { totalElements: 1 } }),
  useAllChurches: () => ({ data: { content: churches, totalElements: churches.length } }),
  useChurch: mockUseChurch,
  useChurchSearch: () => ({
    churches,
    totalElements: churches.length,
    isLoading: false,
    isError: false,
    error: null,
    hasNextPage: false,
    isFetchingNextPage: false,
    fetchNextPage: vi.fn(),
    refetch: vi.fn(),
  }),
}))

import Members from '../components/MembersPage'
import toast from 'react-hot-toast'

function openCreateForm() {
  fireEvent.click(screen.getByRole('button', { name: /members\.addMember/ }))
}

function fieldInput(labelKey: string): HTMLInputElement {
  const input = Array.from(document.querySelectorAll<HTMLInputElement>('.mf-input')).find((element) => {
    const label = element.closest('.mf-field')?.querySelector('.mf-label')
    return label?.textContent?.includes(labelKey)
  })
  if (!input) throw new Error(`Input not found for ${labelKey}`)
  return input
}

function fillRequiredFields() {
  fireEvent.change(fieldInput('members.firstName'), { target: { value: 'Ada' } })
  fireEvent.change(fieldInput('members.lastName'), { target: { value: 'Lovelace' } })
  fireEvent.change(fieldInput('members.phone'), { target: { value: '08012345678' } })
}

function submitForm() {
  fireEvent.submit(document.querySelector('form')!)
}

beforeEach(() => {
  vi.clearAllMocks()
  mockCreateAsync.mockResolvedValue(undefined)
  mockUpdateAsync.mockResolvedValue(undefined)
  mockUseChurch.mockReturnValue({ data: null, isLoading: false })
  mockPeopleList.mockReturnValue({
    data: { content: [], totalPages: 1, totalElements: 0 },
    isLoading: false,
  })
})

describe('Members required church selection', () => {
  it('blocks the API call, marks the field invalid, focuses the selector, and preserves other values', async () => {
    render(<Members />)
    openCreateForm()
    fillRequiredFields()

    submitForm()

    await waitFor(() => expect(screen.getByRole('combobox', { name: /members\.churchSearch\.label/ })).toBeInTheDocument())
    const combobox = screen.getByRole('combobox', { name: /members\.churchSearch\.label/ })
    expect(mockCreateAsync).not.toHaveBeenCalled()
    expect(combobox).toHaveAttribute('aria-invalid', 'true')
    expect(combobox).toHaveFocus()
    expect(screen.getByRole('alert')).toHaveTextContent('members.churchRequired')
    expect(fieldInput('members.firstName')).toHaveValue('Ada')
    expect(fieldInput('members.lastName')).toHaveValue('Lovelace')
    expect(fieldInput('members.phone')).toHaveValue('08012345678')
    expect(screen.getByText('members.addMember', { selector: 'h3' })).toBeInTheDocument()
  })

  it('submits the selected church id once a church is chosen', async () => {
    const user = userEvent.setup()
    render(<Members />)
    openCreateForm()
    fillRequiredFields()

    const combobox = screen.getByRole('combobox', { name: /members\.churchSearch\.label/ })
    await user.click(combobox)
    await user.click(screen.getByRole('option', { name: /Grace Church/ }))
    submitForm()

    await waitFor(() => expect(mockCreateAsync).toHaveBeenCalledTimes(1))
    expect(mockCreateAsync).toHaveBeenCalledWith(expect.objectContaining({ churchId: 1 }))
  })

  it('maps a server MEMBER_CHURCH_REQUIRED rejection to the church field without the raw cause', async () => {
    mockCreateAsync.mockRejectedValueOnce(
      new ApiError('MEMBER_CHURCH_REQUIRED', { code: 'MEMBER_CHURCH_REQUIRED', status: 400 }),
    )
    const user = userEvent.setup()
    render(<Members />)
    openCreateForm()
    fillRequiredFields()

    const combobox = screen.getByRole('combobox', { name: /members\.churchSearch\.label/ })
    await user.click(combobox)
    await user.click(screen.getByRole('option', { name: /Grace Church/ }))
    submitForm()

    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('members.churchRequired'))
    expect(screen.getByRole('combobox', { name: /members\.churchSearch\.label/ })).toHaveAttribute('aria-invalid', 'true')
    expect(toast.error).not.toHaveBeenCalled()
    expect(screen.getByText('members.addMember', { selector: 'h3' })).toBeInTheDocument()
  })

  it('maps an inactive church rejection to an actionable selector error', async () => {
    mockCreateAsync.mockRejectedValueOnce(
      new ApiError('The selected church is not active', { code: 'MEMBER_CHURCH_INACTIVE', status: 400 }),
    )
    const user = userEvent.setup()
    render(<Members />)
    openCreateForm()
    fillRequiredFields()

    const combobox = screen.getByRole('combobox', { name: /members\.churchSearch\.label/ })
    await user.click(combobox)
    await user.click(screen.getByRole('option', { name: /Grace Church/ }))
    submitForm()

    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('members.churchInactive'))
    expect(toast.error).not.toHaveBeenCalled()
  })

  it('resolves a saved church by id when it is outside the current search results', async () => {
    mockPeopleList.mockReturnValue({
      data: {
        content: [{
          id: 7,
          firstName: 'Remote',
          lastName: 'Member',
          tel: '08099999999',
          gender: 'Female',
          isBaptised: false,
          church: { id: 99, name: 'Remote Church' },
        }],
        totalPages: 1,
        totalElements: 1,
      },
      isLoading: false,
    })
    mockUseChurch.mockReturnValue({
      data: { id: 99, name: 'Remote Church', address: 'Remote Way' },
      isLoading: false,
    })

    render(<Members />)
    await waitFor(() => expect(document.querySelector('[data-tooltip="Edit"]')).toBeInTheDocument())
    fireEvent.click(document.querySelector('[data-tooltip="Edit"]')!)

    await waitFor(() => expect(mockUseChurch).toHaveBeenCalledWith(99))
    expect(screen.getByLabelText('members.churchSearch.selected: Remote Church')).toBeInTheDocument()
    expect(screen.getByRole('combobox', { name: /members\.churchSearch\.label/ })).toHaveValue('Remote Church')
  })
})
