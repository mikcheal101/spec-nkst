import { render, screen, fireEvent, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const store = vi.hoisted(() => ({
  listData: { content: [] as any[], totalPages: 2, totalElements: 2 },
  createMutate: vi.fn(),
  listMock: vi.fn(),
}))

const toastMock = vi.hoisted(() => ({ success: vi.fn(), error: vi.fn() }))

vi.mock('react-i18next', () => ({
  useTranslation: () => ({
    t: (key: string, options?: { name?: string }) =>
      options?.name ? `${key}:${options.name}` : key,
    i18n: { language: 'en', changeLanguage: vi.fn() },
  }),
  Trans: ({ children }: any) => children,
}))
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return { ...actual, useNavigate: () => vi.fn(), useParams: () => ({}), useSearchParams: () => [new URLSearchParams(), vi.fn()] }
})
vi.mock('react-hot-toast', () => ({ default: toastMock }))
vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({ hasPermission: () => true, user: { username: 'admin' } }),
}))
vi.mock('../hooks/useChurches', () => ({
  useChurches: vi.fn(() => ({ data: store.listData, isLoading: false })),
  useCreateChurch: vi.fn(() => ({ mutateAsync: store.createMutate, isPending: false })),
  useUpdateChurch: vi.fn(() => ({ mutateAsync: vi.fn(), isPending: false })),
  useDeleteChurch: vi.fn(() => ({ mutateAsync: vi.fn(), isPending: false })),
  useAllChurches: vi.fn(() => ({ data: { content: [{ id: 1, name: 'Grace Church' }] } })),
  useChurchesAdminStatus: vi.fn(() => new Map()),
}))
vi.mock('../hooks/queryInvalidation', () => ({
  insertCreatedChurchIntoLookup: vi.fn(),
  prependCreatedChurch: vi.fn((_qc: unknown, church: any) => {
    store.listData = {
      ...store.listData,
      content: [church, ...store.listData.content],
      totalElements: store.listData.totalElements + 1,
    }
    return true
  }),
}))
vi.mock('../services/api', async () => {
  const actual = await vi.importActual<typeof import('../services/api')>('../services/api')
  return { ...actual, churchApi: { ...actual.churchApi, list: store.listMock } }
})
vi.mock('../shared/components', () => ({
  SearchableSelect: ({ placeholder, onChange }: any) => (
    <select data-testid="searchable-select" onChange={(e) => onChange(Number(e.target.value) || null)}>
      <option value="">{placeholder}</option>
      <option value="1">Grace Church</option>
    </select>
  ),
}))

import Churches from './Churches'
import { ApiError } from '../shared/utils/error'

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
  return render(<QueryClientProvider client={client}><Churches /></QueryClientProvider>)
}

async function fillAndSubmit(user: ReturnType<typeof userEvent.setup>) {
  await user.click(screen.getByText('churches.createChurch'))
  const inputs = document.querySelectorAll('.mf-input')
  await user.type(inputs[0], 'New Church')
  await user.type(inputs[1], '1 New Street')
  await user.click(screen.getByRole('button', { name: /common.save/i }))
}

beforeEach(() => {
  vi.clearAllMocks()
  store.listData = {
    content: [
      { id: 1, name: 'Grace Church', address: '123 Main St', parentChurch: null, parentChurchId: null },
      { id: 2, name: 'Hope Church', address: '456 Oak Ave', parentChurch: null, parentChurchId: null },
    ],
    totalPages: 2,
    totalElements: 2,
  }
  store.createMutate.mockReset()
  store.listMock.mockReset()
  Element.prototype.scrollIntoView = vi.fn()
})

describe('Churches created-church visibility', () => {
  it('names the created church, announces it, resets controls, and highlights the page-1 card', async () => {
    const user = userEvent.setup()
    const created = { id: 99, name: 'New Church', address: '1 New Street', parentChurch: null, parentChurchId: null }
    store.createMutate.mockResolvedValueOnce(created)
    renderPage()

    const search = screen.getByPlaceholderText('Search churches by name or address')
    fireEvent.change(search, { target: { value: 'no-match' } })
    fireEvent.change(document.querySelector('select') as HTMLSelectElement, { target: { value: 'name,desc' } })

    await fillAndSubmit(user)

    await waitFor(() => expect(toastMock.success).toHaveBeenCalledWith('churches.createdToast:New Church'))
    expect(search).toHaveValue('')
    expect(document.querySelector('select')).toHaveValue('')
    expect(screen.getByRole('status')).toHaveTextContent('churches.highlighted:New Church')

    const card = screen.getByText('New Church').closest('.church-card')
    expect(card).toHaveClass('church-card--highlight')
    expect(Element.prototype.scrollIntoView).toHaveBeenCalled()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(toastMock.error).not.toHaveBeenCalled()
  })

  it('keeps the highlight until a search/filter/sort/page change', async () => {
    const user = userEvent.setup()
    store.createMutate.mockResolvedValueOnce({ id: 99, name: 'New Church', address: '1 New Street' })
    renderPage()
    await fillAndSubmit(user)

    const card = await screen.findByText('New Church')
    const highlighted = card.closest('.church-card') as HTMLElement
    expect(highlighted).toHaveClass('church-card--highlight')

    await new Promise((resolve) => setTimeout(resolve, 25))
    expect(highlighted).toHaveClass('church-card--highlight')

    fireEvent.change(screen.getByPlaceholderText('Search churches by name or address'), { target: { value: 'new' } })
    expect(screen.getByText('New Church').closest('.church-card')).not.toHaveClass('church-card--highlight')
  })

  it('sends exactly one request when save is clicked repeatedly while pending', async () => {
    const user = userEvent.setup()
    let resolveCreate!: (value: any) => void
    store.createMutate.mockImplementationOnce(() => new Promise((resolve) => { resolveCreate = resolve }))
    renderPage()

    await user.click(screen.getByText('churches.createChurch'))
    const inputs = document.querySelectorAll('.mf-input')
    await user.type(inputs[0], 'New Church')
    await user.type(inputs[1], '1 New Street')
    const save = screen.getByRole('button', { name: /common.save|Saving/i })
    await user.click(save)
    await user.click(save)

    expect(store.createMutate).toHaveBeenCalledTimes(1)
    resolveCreate({ id: 99, name: 'New Church', address: '1 New Street' })
  })

  it('keeps entered values and shows an actionable error without a success toast', async () => {
    const user = userEvent.setup()
    store.createMutate.mockRejectedValueOnce(new ApiError('Name is invalid', { status: 400 }))
    renderPage()
    await fillAndSubmit(user)

    await waitFor(() => expect(toastMock.error).toHaveBeenCalled())
    expect(toastMock.success).not.toHaveBeenCalled()
    expect(screen.getByRole('dialog')).toBeInTheDocument()
    expect(screen.getByDisplayValue('New Church')).toBeInTheDocument()
    expect(screen.getByDisplayValue('1 New Street')).toBeInTheDocument()
  })

  it('scrolls to the created church without smooth motion when reduced motion is preferred', async () => {
    const user = userEvent.setup()
    vi.stubGlobal('matchMedia', vi.fn().mockReturnValue({ matches: true, addEventListener: vi.fn(), removeEventListener: vi.fn() }))
    try {
      store.createMutate.mockResolvedValueOnce({ id: 99, name: 'New Church', address: '1 New Street' })
      renderPage()
      await fillAndSubmit(user)

      await waitFor(() => expect(Element.prototype.scrollIntoView).toHaveBeenCalledWith({ behavior: 'auto', block: 'center' }))
    } finally {
      vi.unstubAllGlobals()
    }
  })

  it('keeps the form open when an ambiguous failure cannot be reconciled to exactly one church', async () => {
    const user = userEvent.setup()
    store.createMutate.mockRejectedValueOnce(new ApiError('Network error. Please check your connection.'))
    store.listMock.mockResolvedValueOnce({ data: { content: [], totalPages: 0, totalElements: 0 } })
    renderPage()
    await fillAndSubmit(user)

    await waitFor(() => expect(toastMock.error).toHaveBeenCalled())
    expect(toastMock.success).not.toHaveBeenCalled()
    expect(screen.getByRole('dialog')).toBeInTheDocument()
  })

  it('reconciles an ambiguous network failure to the single persisted church without a second POST', async () => {
    const user = userEvent.setup()
    store.createMutate.mockRejectedValueOnce(new ApiError('Network error. Please check your connection.'))
    store.listMock.mockResolvedValueOnce({
      data: {
        content: [{ id: 77, name: 'New Church', address: '1 New Street', parentChurch: null, parentChurchId: null }],
        totalPages: 1,
        totalElements: 1,
      },
    })
    renderPage()
    await fillAndSubmit(user)

    await waitFor(() => expect(toastMock.success).toHaveBeenCalledWith('churches.createdToast:New Church'))
    expect(store.createMutate).toHaveBeenCalledTimes(1)
    expect(store.listMock).toHaveBeenCalledWith(0, 50, 'New Church')
    expect(toastMock.error).not.toHaveBeenCalled()
    expect(screen.getByText('New Church').closest('.church-card')).toHaveClass('church-card--highlight')
  })
})
