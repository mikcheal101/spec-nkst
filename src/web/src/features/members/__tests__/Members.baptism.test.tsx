// Single baptism control test for the add-member form.
// One switch only, hit target >= 44 px, same boolean value.
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({
    t: (key: string) => key,
    i18n: { language: 'en', changeLanguage: vi.fn() },
  }),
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

vi.mock('react-hot-toast', () => ({
  default: { success: vi.fn(), error: vi.fn(), dismiss: vi.fn() },
}))

vi.mock('../../../context/AuthContext', () => ({
  useAuth: () => ({
    user: { username: 'admin', churchId: '1', roles: ['ADMIN'] },
    loading: false,
    hasPermission: () => true,
  }),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))

vi.mock('../../../hooks/usePeople', () => ({
  usePeopleList: () => ({
    data: { content: [], totalPages: 1, totalElements: 0 },
    isLoading: false,
    refetch: vi.fn().mockResolvedValue(undefined),
  }),
  useCreatePerson: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useUpdatePerson: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useDeletePerson: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useMakeChurchAdmin: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useRetryMemberCredential: () => ({ mutateAsync: vi.fn(), isPending: false }),
}))

vi.mock('../../../hooks/useChurches', () => ({
  useChurches: () => ({ data: { totalElements: 0 } }),
  useChurchSearch: () => ({
    churches: [], totalElements: 0, isLoading: false, isError: false,
    error: null, hasNextPage: false, isFetchingNextPage: false,
    fetchNextPage: vi.fn(), refetch: vi.fn(),
  }),
  useChurch: () => ({ data: null, isLoading: false }),
  useAllChurches: () => ({ data: { content: [] } }),
}))

import Members from '../components/MembersPage'

async function openForm(user: ReturnType<typeof userEvent.setup>) {
  render(<Members />)
  await user.click(screen.getByRole('button', { name: /members\.addMember/ }))
  expect(await screen.findByRole('dialog')).toBeInTheDocument()
}

function baptismBoxes(): HTMLElement[] {
  return screen.getAllByRole('switch', { name: /baptis/i })
}

describe('Add-member baptism control', () => {
  it('exposes one single baptism switch', async () => {
    const user = userEvent.setup()
    await openForm(user)
    expect(baptismBoxes()).toHaveLength(1)
  })

  it('shows one visible switch with no layered checkbox', async () => {
    const user = userEvent.setup()
    await openForm(user)
    expect(baptismBoxes()[0]).not.toHaveClass('sr-only')
    expect(screen.queryAllByRole('checkbox')).toHaveLength(0)
  })

  it('offers a hit target of at least 44 px', async () => {
    const user = userEvent.setup()
    await openForm(user)
    const box = baptismBoxes()[0]
    const target = box.closest('label') as HTMLElement
    expect(target.tagName).toBe('LABEL')
    const tallEnough =
      target.className.includes('min-h-[44px]') ||
      (target.getBoundingClientRect().height >= 44)
    expect(tallEnough).toBe(true)
  })

  it('keeps the stored boolean value on toggle', async () => {
    const user = userEvent.setup()
    await openForm(user)
    const box = baptismBoxes()[0]
    expect(box).toHaveAttribute('aria-checked', 'false')
    expect(screen.queryByText('Baptism Details')).not.toBeInTheDocument()
    await user.click(box)
    expect(box).toHaveAttribute('aria-checked', 'true')
    expect(screen.getByText('Baptism Details')).toBeInTheDocument()
    await user.click(box)
    expect(box).toHaveAttribute('aria-checked', 'false')
    expect(screen.queryByText('Baptism Details')).not.toBeInTheDocument()
  })
})
