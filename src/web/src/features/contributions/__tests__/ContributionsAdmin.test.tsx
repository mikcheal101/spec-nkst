import { render, screen, fireEvent, waitFor, act } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

vi.mock('react-i18next', () => {
  const t = (key: string) => key
  const i18n = { language: 'en', changeLanguage: vi.fn() }
  return { useTranslation: () => ({ t, i18n }), Trans: ({ children }: any) => children }
})
vi.mock('../../../shared/utils/swal', () => ({ showSuccessToast: vi.fn(), showErrorToast: vi.fn() }))

import ContributionsAdmin, { CategoryGovernanceSection } from '../components/ContributionsAdmin'
import { showSuccessToast, showErrorToast } from '../../../shared/utils/swal'

const BASE = 'http://localhost:82'
type Cat = { id: string; name: string; type: string; currency: string; active: boolean }
const cat = (o: Partial<Cat> = {}): Cat => ({ id: 'c1', name: 'Tithe', type: 'tithe', currency: 'NGN', active: true, ...o })
const res = (body: unknown, status = 200) => ({ ok: status < 400, status, json: vi.fn().mockResolvedValue(body) })
const fetchMock = vi.fn()

beforeEach(() => { vi.clearAllMocks(); fetchMock.mockReset(); localStorage.setItem('accessToken', 'tok'); vi.stubGlobal('fetch', fetchMock) })
afterEach(() => { localStorage.clear(); vi.unstubAllGlobals() })

async function openForm() {
  const user = userEvent.setup()
  render(<CategoryGovernanceSection />)
  await user.click(screen.getByRole('button', { name: 'New category' }))
  return user
}
function submitForm() {
  fireEvent.submit(screen.getByLabelText(/Name/).closest('form')!)
}

describe('ContributionsAdmin', () => {
  it('renders the page with category, records, and totals sections', async () => {
    fetchMock.mockImplementation((url: string) => {
      if (url.includes('/admin/categories')) return Promise.resolve(res({ data: [] }))
      if (url.includes('/totals')) return Promise.resolve(res({ NGN: 5000 }))
      return Promise.resolve(res([]))
    })
    render(<ContributionsAdmin />)
    expect(screen.getByText('contributions.title')).toBeInTheDocument()
    expect(await screen.findByRole('region', { name: 'Contribution categories' })).toBeInTheDocument()
    expect(await screen.findByText('NGN 50.00')).toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'contributions.records' })).toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'contributions.totals' })).toBeInTheDocument()
  })

  it('loads categories with the stored token and renders rows', async () => {
    localStorage.setItem('accessToken', 'tok')
    fetchMock.mockResolvedValueOnce(res({ data: [cat(), cat({ id: 'c2', name: 'Offering', active: false })] }))
    render(<CategoryGovernanceSection />)
    expect(screen.getByText('common.loading')).toBeInTheDocument()
    expect(await screen.findByText('Tithe')).toBeInTheDocument()
    expect(screen.getByText('Active')).toBeInTheDocument()
    expect(screen.getByText('Inactive')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Deactivate' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Activate' })).toBeInTheDocument()
    expect(fetchMock).toHaveBeenCalledWith(`${BASE}/api/v1/admin/categories`, {
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer tok' },
    })
  })

  it('short-circuits without a token instead of calling bare', async () => {
    localStorage.removeItem('accessToken')
    render(<CategoryGovernanceSection />)
    expect(await screen.findByRole('alert')).toHaveTextContent('Sign in required')
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('shows the API error and retries', async () => {
    fetchMock.mockResolvedValueOnce(res({ message: 'Server down' }, 500)).mockResolvedValueOnce(res({ data: [cat()] }))
    render(<CategoryGovernanceSection />)
    expect(await screen.findByRole('alert')).toHaveTextContent('Server down')
    fireEvent.click(screen.getByRole('button', { name: 'Retry' }))
    expect(await screen.findByText('Tithe')).toBeInTheDocument()
  })

  it('uses the error field of the error body', async () => {
    fetchMock.mockResolvedValueOnce(res({ error: 'Boom' }, 500))
    render(<CategoryGovernanceSection />)
    expect(await screen.findByRole('alert')).toHaveTextContent('Boom')
  })

  it('falls back to the status message for unreadable error bodies', async () => {
    fetchMock.mockResolvedValueOnce({ ok: false, status: 502, json: vi.fn().mockRejectedValue(new Error('bad')) })
    render(<CategoryGovernanceSection />)
    expect(await screen.findByRole('alert')).toHaveTextContent('Request failed (502)')
  })

  it('shows the denied message on 403', async () => {
    fetchMock.mockResolvedValueOnce(res({ message: 'nope' }, 403))
    render(<CategoryGovernanceSection />)
    expect(await screen.findByRole('alert')).toHaveTextContent('Access denied. Category governance requires a church admin role.')
  })

  it('shows the generic error when the request throws', async () => {
    fetchMock.mockRejectedValueOnce(new Error('network'))
    render(<CategoryGovernanceSection />)
    expect(await screen.findByRole('alert')).toHaveTextContent('common.error')
  })

  it('focuses the name input when the form opens', async () => {
    fetchMock.mockResolvedValue(res({ data: [] }))
    await openForm()
    expect(screen.getByLabelText(/Name/)).toHaveFocus()
  })

  it('closes the form on Escape, ignoring other keys and a missing name field', async () => {
    fetchMock.mockResolvedValue(res({ data: [] }))
    const spy = vi.spyOn(document, 'getElementById').mockReturnValueOnce(null)
    await openForm()
    spy.mockRestore()
    fireEvent.keyDown(document, { key: 'a' })
    expect(screen.getByRole('dialog')).toBeInTheDocument()
    fireEvent.keyDown(document, { key: 'Escape' })
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
  })

  it('closes on overlay click but not on dialog click', async () => {
    fetchMock.mockResolvedValue(res({ data: [] }))
    const user = await openForm()
    await user.click(screen.getByRole('dialog'))
    expect(screen.getByRole('dialog')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('dialog').parentElement!)
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
  })

  it('updates type and currency selects and cancels', async () => {
    fetchMock.mockResolvedValue(res({ data: [] }))
    const user = await openForm()
    await user.selectOptions(screen.getByLabelText('contributions.type'), 'offering')
    await user.selectOptions(screen.getByLabelText('contributions.currency'), 'USD')
    expect(screen.getByLabelText('contributions.type')).toHaveValue('offering')
    expect(screen.getByLabelText('contributions.currency')).toHaveValue('USD')
    await user.click(screen.getByRole('button', { name: 'common.cancel' }))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('rejects names outside 2-100 characters', async () => {
    fetchMock.mockResolvedValue(res({ data: [] }))
    await openForm()
    const name = screen.getByLabelText(/Name/)
    fireEvent.change(name, { target: { value: 'a' } })
    submitForm()
    expect(showErrorToast).toHaveBeenLastCalledWith('Name must be 2-100 characters')
    fireEvent.change(name, { target: { value: 'x'.repeat(101) } })
    submitForm()
    expect(showErrorToast).toHaveBeenCalledTimes(2)
  })

  it('creates a category, shows the saving state, and reloads', async () => {
    fetchMock.mockResolvedValueOnce(res({ data: [] }))
    let resolveCreate!: (v: unknown) => void
    fetchMock.mockReturnValueOnce(new Promise((r) => { resolveCreate = r }))
    fetchMock.mockResolvedValueOnce(res({ data: [cat()] }))
    const user = await openForm()
    await user.type(screen.getByLabelText(/Name/), 'Tithe')
    submitForm()
    expect(await screen.findByRole('button', { name: 'common.loading' })).toBeDisabled()
    await act(async () => { resolveCreate(res({ data: {} })) })
    await waitFor(() => expect(showSuccessToast).toHaveBeenCalledWith('contributions.createSuccess'))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(await screen.findByText('Tithe')).toBeInTheDocument()
    const post = fetchMock.mock.calls.find(([, init]) => init?.method === 'POST')!
    expect(post[0]).toBe(`${BASE}/api/v1/admin/categories`)
    expect(JSON.parse(post[1].body)).toEqual({ name: 'Tithe', type: 'tithe', currency: 'NGN' })
  })

  it('shows denied when creation is forbidden', async () => {
    fetchMock.mockResolvedValueOnce(res({ data: [] })).mockResolvedValueOnce(res({ message: 'no' }, 403))
    const user = await openForm()
    await user.type(screen.getByLabelText(/Name/), 'Tithe')
    submitForm()
    expect(await screen.findByRole('alert')).toHaveTextContent('Access denied')
  })

  it('shows an error toast when creation fails', async () => {
    fetchMock.mockResolvedValueOnce(res({ data: [] })).mockResolvedValueOnce(res({ message: 'Duplicate' }, 409))
    const user = await openForm()
    await user.type(screen.getByLabelText(/Name/), 'Tithe')
    submitForm()
    await waitFor(() => expect(showErrorToast).toHaveBeenCalledWith('Duplicate'))
  })

  it('activates and deactivates a category', async () => {
    fetchMock
      .mockResolvedValueOnce(res({ data: [cat({ active: false })] }))
      .mockResolvedValueOnce(res({ data: {} }))
      .mockResolvedValueOnce(res({ data: [cat()] }))
      .mockResolvedValueOnce({ ok: true, status: 204, json: vi.fn() })
      .mockResolvedValueOnce(res({ data: [cat({ active: false })] }))
    const user = userEvent.setup()
    render(<CategoryGovernanceSection />)
    await user.click(await screen.findByRole('button', { name: 'Activate' }))
    await waitFor(() => expect(showSuccessToast).toHaveBeenCalledTimes(1))
    await user.click(await screen.findByRole('button', { name: 'Deactivate' }))
    await waitFor(() => expect(showSuccessToast).toHaveBeenCalledTimes(2))
    const put = fetchMock.mock.calls.find(([, init]) => init?.method === 'PUT')!
    expect(JSON.parse(put[1].body)).toEqual({ name: 'Tithe', type: 'tithe', currency: 'NGN', active: true })
    expect(fetchMock.mock.calls.find(([, init]) => init?.method === 'DELETE')![0]).toBe(`${BASE}/api/v1/admin/categories/c1`)
  })

  it('encodes category ids in activate/deactivate paths', async () => {
    fetchMock
      .mockResolvedValueOnce(res({ data: [cat({ id: 'a/b c', active: false })] }))
      .mockResolvedValueOnce(res({ data: {} }))
      .mockResolvedValueOnce(res({ data: [] }))
    const user = userEvent.setup()
    render(<CategoryGovernanceSection />)
    await user.click(await screen.findByRole('button', { name: 'Activate' }))
    await waitFor(() => expect(showSuccessToast).toHaveBeenCalled())
    const put = fetchMock.mock.calls.find(([, init]) => init?.method === 'PUT')!
    expect(put[0]).toBe(`${BASE}/api/v1/admin/categories/${encodeURIComponent('a/b c')}`)
  })

  it('shows denied when activation is forbidden', async () => {
    fetchMock.mockResolvedValueOnce(res({ data: [cat({ active: false })] })).mockResolvedValueOnce(res({ message: 'no' }, 403))
    const user = userEvent.setup()
    render(<CategoryGovernanceSection />)
    await user.click(await screen.findByRole('button', { name: 'Activate' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Access denied')
  })

  it('shows an error toast when activation fails', async () => {
    fetchMock.mockResolvedValueOnce(res({ data: [cat({ active: false })] })).mockResolvedValueOnce(res({ message: 'Nope' }, 500))
    const user = userEvent.setup()
    render(<CategoryGovernanceSection />)
    await user.click(await screen.findByRole('button', { name: 'Activate' }))
    await waitFor(() => expect(showErrorToast).toHaveBeenCalledWith('Nope'))
  })
})
