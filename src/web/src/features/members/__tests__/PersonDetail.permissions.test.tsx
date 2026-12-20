import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))

const mockNavigate = vi.fn()
const mockLocation = { pathname: '/members/1' }
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return { ...actual, useNavigate: () => mockNavigate, useParams: () => ({ id: '1' }), useLocation: () => mockLocation, useSearchParams: () => [new URLSearchParams(), vi.fn()] }
})
vi.mock('react-hot-toast', () => ({ default: { success: vi.fn(), error: vi.fn() } }))

const auth = vi.hoisted(() => ({
  permissions: [] as string[],
  userId: undefined as number | undefined,
}))
vi.mock('../../../context/AuthContext', () => ({
  useAuth: () => ({
    user: { username: 'admin', userId: auth.userId },
    login: vi.fn(), logout: vi.fn(), loading: false,
    hasPermission: (required: string | string[]) => {
      const reqs = Array.isArray(required) ? required : [required]
      return reqs.every((req) => auth.permissions.includes(req))
    },
  }),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))

vi.mock('../../../hooks/usePeople', () => ({
  usePerson: vi.fn(),
  useDeacon: vi.fn(),
  useElder: vi.fn(),
  useUpdatePerson: vi.fn(),
  useUpdateDeacon: vi.fn(),
  useUpdateElder: vi.fn(),
  useDeletePerson: vi.fn(),
  useDeleteDeacon: vi.fn(),
  useDeleteElder: vi.fn(),
  useMakeChurchAdmin: vi.fn(),
  useMemberDirectory: vi.fn(() => ({ data: undefined, isLoading: false, isError: false })),
  useAccountDirectory: vi.fn(() => ({ data: undefined, isLoading: false, isError: false })),
}))
vi.mock('../../../hooks/useChurches', () => ({
  useAllChurches: vi.fn(() => ({ data: { content: [{ id: 1, name: 'Grace Church' }] } })),
}))

import PersonDetail from '../components/PersonDetail'
import { usePerson } from '../../../hooks/usePeople'
import { defaultPersonData, resetPersonDetailMocks } from './personDetailHarness'

const ALL_PERMISSIONS = ['MEMBERS:READ', 'MEMBERS:UPDATE', 'MEMBERS:DELETE', 'CHURCHES:UPDATE']

beforeEach(() => {
  vi.clearAllMocks()
  mockNavigate.mockClear()
  mockLocation.pathname = '/members/1'
  auth.permissions = [...ALL_PERMISSIONS]
  auth.userId = undefined
  resetPersonDetailMocks()
})

describe('PersonDetail action permissions', () => {
  it('hides Edit and Delete when the user only has MEMBERS:READ', () => {
    auth.permissions = ['MEMBERS:READ']
    render(<PersonDetail />)
    expect(screen.queryByText('Edit')).not.toBeInTheDocument()
    expect(screen.queryByText('Delete')).not.toBeInTheDocument()
  })

  it('hides Edit and Delete on the signed-in member record', () => {
    auth.userId = 1
    vi.mocked(usePerson).mockReturnValue({
      data: { ...defaultPersonData, userId: 1 }, isLoading: false,
    } as any)
    render(<PersonDetail />)
    expect(screen.queryByText('Edit')).not.toBeInTheDocument()
    expect(screen.queryByText('Delete')).not.toBeInTheDocument()
  })

  it('shows Edit and Delete for another member with update and delete authority', () => {
    render(<PersonDetail />)
    expect(screen.getByText('Edit')).toBeInTheDocument()
    expect(screen.getByText('Delete')).toBeInTheDocument()
  })

  it('hides the make-admin action without CHURCHES:UPDATE', async () => {
    auth.permissions = ['MEMBERS:READ', 'MEMBERS:UPDATE']
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    expect(screen.queryByText('Make Church Admin')).not.toBeInTheDocument()
  })

  it('shows the make-admin action with CHURCHES:UPDATE and a selected church', async () => {
    const user = userEvent.setup()
    render(<PersonDetail />)
    await user.click(screen.getByText('Edit'))
    expect(screen.getByText('Make Church Admin')).toBeInTheDocument()
  })
})
