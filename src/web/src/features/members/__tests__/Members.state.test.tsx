import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))

const mockSetSearchParams = vi.fn()
const initialParams = new URLSearchParams('q=grace&page=2&position=Deacon&gender=Male&status=Communicant&sort=firstName,asc')
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return {
    ...actual,
    useNavigate: () => vi.fn(),
    useParams: () => ({ id: '1' }),
    useSearchParams: () => [initialParams, mockSetSearchParams],
  }
})
vi.mock('react-hot-toast', () => ({ default: { success: vi.fn(), error: vi.fn() } }))
vi.mock('../../../hooks/usePeople', () => ({
  usePeopleList: () => ({ data: { content: [], totalPages: 1, totalElements: 0 }, isLoading: false }),
  useCreatePerson: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useUpdatePerson: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useDeletePerson: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useMakeChurchAdmin: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useRetryMemberCredential: () => ({ mutateAsync: vi.fn(), isPending: false }),
}))
vi.mock('../../../hooks/useChurches', () => ({
  useChurches: () => ({ data: { totalElements: 1 } }),
  useChurch: () => ({ data: null, isLoading: false }),
  useChurchSearch: () => ({
    churches: [], totalElements: 0, isLoading: false, isError: false,
    hasNextPage: false, isFetchingNextPage: false, fetchNextPage: vi.fn(), refetch: vi.fn(),
  }),
}))
vi.mock('../../../context/AuthContext', () => ({
  useAuth: () => ({
    user: { username: 'admin', permissions: ['MEMBERS:READ'], roles: ['CHURCH_ADMIN'] },
    hasPermission: (required: string | string[]) => {
      const values = Array.isArray(required) ? required : [required]
      return values.every((value) => value === 'MEMBERS:READ')
    },
  }),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))
vi.mock('../../../shared/components/ConfirmDialog', () => ({ default: () => null }))

import Members from '../components/MembersPage'

describe('Members URL state', () => {
  beforeEach(() => mockSetSearchParams.mockClear())

  it('restores search, filters, sort, and page from the URL', async () => {
    render(<Members />)

    await waitFor(() => {
      expect(screen.getByPlaceholderText('Search by name, email or phone')).toHaveValue('grace')
    })
    expect(screen.getByDisplayValue('Deacon')).toBeInTheDocument()
    expect(screen.getByDisplayValue('Male')).toBeInTheDocument()
    expect(screen.getByDisplayValue('Communicant')).toBeInTheDocument()
    expect(screen.getByDisplayValue('Name A–Z')).toBeInTheDocument()
  })

  it('writes a new search term back to the URL', async () => {
    render(<Members />)
    fireEvent.change(screen.getByPlaceholderText('Search by name, email or phone'), {
      target: { value: 'hope' },
    })

    await waitFor(() => {
      const last = mockSetSearchParams.mock.calls.at(-1)?.[0] as URLSearchParams
      expect(last.get('q')).toBe('hope')
    })
  })
})
