import { render, screen } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return {
    ...actual,
    useNavigate: () => vi.fn(),
    useParams: () => ({ id: '1' }),
    useSearchParams: () => [new URLSearchParams(), vi.fn()],
  }
})
vi.mock('react-hot-toast', () => ({ default: { success: vi.fn(), error: vi.fn() } }))
vi.mock('../../../hooks/usePeople', () => ({
  usePeopleList: () => ({
    data: {
      content: [
        { id: 1, userId: '100', firstName: 'Ada', lastName: 'Admin', middleName: '', tel: '1', gender: 'Female', baptised: true, admin: true, church: { id: 1, name: 'A' } },
        { id: 2, userId: '101', firstName: 'Bola', lastName: 'Member', middleName: '', tel: '2', gender: 'Male', baptised: false, admin: false, church: { id: 2, name: 'A1' } },
      ],
      totalPages: 1, totalElements: 2,
    },
    isLoading: false,
  }),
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
    user: { username: 'admin-a', userId: 100, permissions: ['MEMBERS:READ', 'MEMBERS:UPDATE', 'MEMBERS:DELETE'], roles: ['CHURCH_ADMIN'] },
    hasPermission: (required: string | string[]) => {
      const values = Array.isArray(required) ? required : [required]
      return values.every((value) => ['MEMBERS:READ', 'MEMBERS:UPDATE', 'MEMBERS:DELETE', 'CHURCH:UPDATE'].includes(value))
    },
  }),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))
vi.mock('../../../shared/components/ConfirmDialog', () => ({ default: () => null }))

import Members from '../components/MembersPage'

describe('Members self-action UX', () => {
  it('hides edit/delete/make-admin for the signed-in administrator and keeps them for another row', () => {
    render(<Members />)

    const selfRow = screen.getByRole('row', { name: /ada admin/i })
    expect(selfRow.querySelectorAll('.btn-icon').length).toBe(1) // view only
    const otherRow = screen.getByRole('row', { name: /bola member/i })
    expect(otherRow.querySelectorAll('.btn-icon').length).toBeGreaterThan(1)
  })
})
