import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, fireEvent, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

const toastMock = vi.hoisted(() => ({ success: vi.fn(), error: vi.fn() }))
vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (k: string) => k, i18n: { language: 'en', changeLanguage: vi.fn() } }), Trans: ({ children }: any) => children }))
vi.mock('react-router-dom', async () => { const actual = await vi.importActual('react-router-dom'); return { ...actual, useNavigate: () => vi.fn(), useParams: () => ({}), useSearchParams: () => [new URLSearchParams(), vi.fn()] } })
vi.mock('react-hot-toast', () => ({ default: toastMock }))
vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({ hasPermission: () => true, user: { username: 'admin' } }),
}))
const createMut = { mutateAsync: vi.fn(), isPending: false }
const updateMut = { mutateAsync: vi.fn(), isPending: false }
vi.mock('../hooks/useChurches', () => ({
  useChurches: vi.fn(() => ({ data: { content: [], totalPages: 0, totalElements: 0 }, isLoading: false })),
  useCreateChurch: vi.fn(() => createMut),
  useUpdateChurch: vi.fn(() => updateMut),
  useDeleteChurch: vi.fn(() => ({ mutateAsync: vi.fn(), isPending: false })),
  useAllChurches: vi.fn(() => ({ data: { content: [{ id: 1, name: 'Parent' }] } })),
  useChurchesAdminStatus: vi.fn(() => new Map()),
}))
vi.mock('../shared/components', () => ({ SearchableSelect: ({ placeholder, onChange }: any) => <select data-testid="ss" onChange={(e)=>onChange(Number(e.target.value)||null)}><option value="">{placeholder}</option><option value="1">Parent</option></select> }))

import Churches from './Churches'

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
  return render(<QueryClientProvider client={client}><Churches /></QueryClientProvider>)
}

describe('Churches 009 subchurch create', () => {
  beforeEach(() => { vi.clearAllMocks(); createMut.mutateAsync.mockReset(); createMut.isPending = false })

  it('keeps form open and shows conflict error on duplicate create', async () => {
    createMut.mutateAsync.mockRejectedValueOnce(new Error('SUB_CHURCH_DUPLICATE: Sub-church with this name already exists under this parent church'))
    const user = userEvent.setup()
    renderPage()
    await user.click(screen.getByText('churches.createChurch'))
    const inputs = document.querySelectorAll('.mf-input')
    await user.type(inputs[0], 'Branch A')
    await user.type(inputs[1], 'Addr')
    fireEvent.change(screen.getByTestId('ss'), { target: { value: '1' } })
    await user.click(screen.getByRole('button', { name: /common.save/i }))
    await waitFor(() => expect(toastMock.error).toHaveBeenCalled())
    expect(screen.getByText('churches.createChurch', { selector: 'h3' })).toBeInTheDocument()
    expect(screen.getByDisplayValue('Branch A')).toBeInTheDocument()
  })

  it('prevents duplicate submit while pending', async () => {
    let resolve!: (v: any) => void
    createMut.mutateAsync.mockImplementation(() => new Promise(r => { resolve = r }))
    const user = userEvent.setup()
    renderPage()
    await user.click(screen.getByText('churches.createChurch'))
    const inputs = document.querySelectorAll('.mf-input')
    await user.type(inputs[0], 'Branch B')
    await user.type(inputs[1], 'Addr')
    const save = screen.getByRole('button', { name: /common.save|Saving/i })
    await user.click(save)
    await user.click(save)
    expect(createMut.mutateAsync).toHaveBeenCalledTimes(1)
    resolve({})
  })

  it('creates a sub-church successfully and closes the form without a false-success error', async () => {
    createMut.mutateAsync.mockResolvedValueOnce({ id: 11, name: 'Branch C' })
    const user = userEvent.setup()
    renderPage()
    await user.click(screen.getByText('churches.createChurch'))
    const inputs = document.querySelectorAll('.mf-input')
    await user.type(inputs[0], 'Branch C')
    await user.type(inputs[1], 'Addr')
    fireEvent.change(screen.getByTestId('ss'), { target: { value: '1' } })
    await user.click(screen.getByRole('button', { name: /common.save/i }))
    await waitFor(() => expect(toastMock.success).toHaveBeenCalledWith('churches.createdToast'))
    expect(createMut.mutateAsync).toHaveBeenCalledWith({ name: 'Branch C', address: 'Addr', parentChurchId: 1 })
    expect(toastMock.error).not.toHaveBeenCalled()
    expect(screen.queryByText('churches.createChurch', { selector: 'h3' })).not.toBeInTheDocument()
  })

  it('rejects empty required fields before calling the API', async () => {
    const user = userEvent.setup()
    renderPage()
    await user.click(screen.getByText('churches.createChurch'))
    fireEvent.submit(document.querySelector('form')!)
    await waitFor(() => expect(toastMock.error).toHaveBeenCalledWith('validation.requiredFields'))
    expect(createMut.mutateAsync).not.toHaveBeenCalled()
    expect(screen.getByText('churches.createChurch', { selector: 'h3' })).toBeInTheDocument()
  })

  it('shows actionable authorization feedback and keeps recoverable input on denial', async () => {
    const { ApiError } = await import('../shared/utils/error')
    createMut.mutateAsync.mockRejectedValueOnce(new ApiError('Church scope denied', { status: 403, code: 'AUTHZ_FORBIDDEN' }))
    const user = userEvent.setup()
    renderPage()
    await user.click(screen.getByText('churches.createChurch'))
    const inputs = document.querySelectorAll('.mf-input')
    await user.type(inputs[0], 'Branch D')
    await user.type(inputs[1], 'Addr')
    fireEvent.change(screen.getByTestId('ss'), { target: { value: '1' } })
    await user.click(screen.getByRole('button', { name: /common.save/i }))
    await waitFor(() => expect(toastMock.error).toHaveBeenCalledWith(expect.stringMatching(/not authorized/i)))
    expect(screen.getByDisplayValue('Branch D')).toBeInTheDocument()
    expect(toastMock.success).not.toHaveBeenCalled()
  })

  it('surfaces unexpected errors without closing the form', async () => {
    createMut.mutateAsync.mockRejectedValueOnce(new Error('Network unavailable'))
    const user = userEvent.setup()
    renderPage()
    await user.click(screen.getByText('churches.createChurch'))
    const inputs = document.querySelectorAll('.mf-input')
    await user.type(inputs[0], 'Branch E')
    await user.type(inputs[1], 'Addr')
    fireEvent.change(screen.getByTestId('ss'), { target: { value: '1' } })
    await user.click(screen.getByRole('button', { name: /common.save/i }))
    await waitFor(() => expect(toastMock.error).toHaveBeenCalledWith('Network unavailable'))
    expect(screen.getByDisplayValue('Branch E')).toBeInTheDocument()
  })
})
