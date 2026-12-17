import { render, screen, fireEvent } from '@testing-library/react'

const mocks = vi.hoisted(() => ({
  receiptQuery: { data: null as any, isLoading: false, isError: false, error: null as any, refetch: vi.fn() },
  paystackMut: { mutateAsync: vi.fn(), isPending: false, reset: vi.fn() },
  bankMut: { mutateAsync: vi.fn(), isPending: false, reset: vi.fn(), data: null as any },
}))

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string, fallback?: string) => fallback ?? key }),
}))
vi.mock('../../../shared/utils/swal', () => ({ showSuccessToast: vi.fn(), showErrorToast: vi.fn() }))
vi.mock('../hooks/useContributions', async () => {
  const actual = await vi.importActual<any>('../hooks/useContributions')
  return {
    ...actual,
    useSubmitContribution: () => mocks.paystackMut,
    useInitiateBankTransfer: () => mocks.bankMut,
    useContributionReceipt: () => mocks.receiptQuery,
  }
})

import ContributionsGiveDialog from '../components/ContributionsGiveDialog'
import { showErrorToast, showSuccessToast } from '../../../shared/utils/swal'
import { ApiError } from '../../../shared/utils/error'

const categories = [
  { id: 'cat1', name: 'Tithe', currency: 'NGN', minAmountMinor: 1000, maxAmountMinor: 500000 },
  { id: 'cat2', name: 'Offering', currency: 'USD', minAmountMinor: 500 },
  { id: 'cat3', name: 'Seed', currency: 'NGN', maxAmountMinor: 100000 },
  { id: 'cat4', name: 'Other', currency: 'NGN' },
]

type Props = React.ComponentProps<typeof ContributionsGiveDialog>
const dialog = (overrides: Partial<Props> = {}) => (
  <ContributionsGiveDialog categories={categories} catLoading={false} catError={null} online onRetryCategories={vi.fn()} onClose={vi.fn()} {...overrides} />
)
const submit = () => fireEvent.submit(document.querySelector('form')!)
function fillForm(category = 'cat1', amount = '10', currency = '') {
  if (category) fireEvent.change(screen.getByLabelText(/Category/), { target: { value: category } })
  fireEvent.change(screen.getByLabelText(/contributions.amount/), { target: { value: amount } })
  if (currency) fireEvent.change(screen.getByLabelText(/contributions.currency/), { target: { value: currency } })
}
async function submitPaystack(overrides: Partial<Props> = {}, form: [string, string, string?] = ['cat1', '10']) {
  const onClose = vi.fn()
  render(dialog({ onClose, ...overrides }))
  fillForm(...form)
  submit()
  await screen.findByRole('button', { name: 'common.close' })
  return { onClose }
}
async function submitBank(data: any) {
  mocks.bankMut.data = data
  render(dialog())
  fireEvent.click(screen.getByLabelText('Bank transfer'))
  fillForm()
  submit()
  await screen.findByRole('button', { name: 'common.close' })
}

beforeEach(() => {
  vi.clearAllMocks()
  Object.assign(mocks.receiptQuery, { data: null, isLoading: false, isError: false, error: null })
  Object.assign(mocks.paystackMut, { isPending: false })
  Object.assign(mocks.bankMut, { isPending: false, data: null })
  mocks.paystackMut.mutateAsync.mockResolvedValue({ id: 'rcpt1' })
  mocks.bankMut.mutateAsync.mockResolvedValue({ id: 'bank1' })
})
afterEach(() => vi.unstubAllGlobals())

describe('ContributionsGiveDialog', () => {
  it('renders category loading, error with retry, and empty states', () => {
    const onRetryCategories = vi.fn()
    const view = render(dialog({ catLoading: true, onRetryCategories }))
    expect(screen.getByText('common.loading')).toBeInTheDocument()
    view.rerender(dialog({ catError: 'Categories failed', onRetryCategories }))
    expect(screen.getByRole('alert')).toHaveTextContent('Categories failed')
    fireEvent.click(screen.getByRole('button', { name: 'common.retry' }))
    expect(onRetryCategories).toHaveBeenCalledTimes(1)
    view.rerender(dialog({ categories: [] }))
    expect(screen.getByText('No active categories available.')).toBeInTheDocument()
  })

  it('shows the allowed range hint for every min/max combination', () => {
    render(dialog())
    const select = screen.getByLabelText(/Category/)
    fireEvent.change(select, { target: { value: 'cat1' } })
    expect(screen.getByText(/Allowed range: NGN 10\.00 – NGN 5,000\.00/)).toBeInTheDocument()
    fireEvent.change(select, { target: { value: 'cat2' } })
    expect(screen.getByText(/Allowed range: USD 5\.00 – …/)).toBeInTheDocument()
    fireEvent.change(select, { target: { value: 'cat3' } })
    expect(screen.getByText(/Allowed range: … – NGN 1,000\.00/)).toBeInTheDocument()
    fireEvent.change(select, { target: { value: 'cat4' } })
    expect(screen.queryByText(/Allowed range/)).not.toBeInTheDocument()
  })

  it('validates missing category, non-numeric amount and zero amount', () => {
    render(dialog())
    submit()
    expect(screen.getByRole('alert')).toHaveTextContent('Enter a category and a valid amount.')
    expect(showErrorToast).toHaveBeenCalledWith('Enter a category and a valid amount.')
    fillForm('cat1', 'abc')
    submit()
    expect(screen.getByRole('alert')).toHaveTextContent('Enter a category and a valid amount.')
    fillForm('cat1', '0')
    submit()
    expect(screen.getByRole('alert')).toHaveTextContent('Enter a category and a valid amount.')
  })

  it('rejects unsupported currencies', () => {
    render(dialog())
    fillForm('cat1', '10', 'GBP')
    submit()
    expect(screen.getByRole('alert')).toHaveTextContent('UNSUPPORTED_CURRENCY')
  })

  it('rejects amounts below the minimum and above the maximum', () => {
    render(dialog())
    fillForm('cat1', '5')
    submit()
    expect(screen.getByRole('alert')).toHaveTextContent(/below the minimum/)
    fillForm('cat1', '10000')
    submit()
    expect(screen.getByRole('alert')).toHaveTextContent(/above the maximum/)
  })

  it('rejects dust amounts that round to zero minor units', () => {
    render(dialog())
    fillForm('cat1', '0.001')
    submit()
    expect(screen.getByRole('alert')).toHaveTextContent('Enter a category and a valid amount.')
    expect(mocks.paystackMut.mutateAsync).not.toHaveBeenCalled()
  })

  it('rejects trailing-junk amounts that parseFloat would accept', () => {
    render(dialog())
    fillForm('cat1', '10abc')
    submit()
    expect(screen.getByRole('alert')).toHaveTextContent('Enter a category and a valid amount.')
    expect(mocks.paystackMut.mutateAsync).not.toHaveBeenCalled()
  })

  it('labels the money input for assistive tech', () => {
    render(dialog())
    const amount = screen.getByLabelText(/contributions.amount/)
    expect(amount).toHaveAttribute('inputmode', 'decimal')
    expect(amount).toHaveAttribute('aria-describedby', expect.stringContaining('give-amount-hint'))
    submit()
    expect(amount).toHaveAttribute('aria-invalid', 'true')
    expect(screen.getByRole('alert')).toHaveAttribute('id', 'give-form-error')
  })
  it('blocks submission while offline', () => {
    render(dialog({ online: false }))
    submit()
    expect(screen.getByRole('alert')).toHaveTextContent(/OFFLINE/)
    expect(showErrorToast).toHaveBeenCalledWith(expect.stringMatching(/^OFFLINE/))
  })

  it('switches payment channel notes and button labels', () => {
    render(dialog())
    expect(screen.getByText('Payment runs through Paystack checkout.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Pay' })).toBeInTheDocument()
    fireEvent.click(screen.getByLabelText('Bank transfer'))
    expect(screen.getByText('We will issue a virtual account. Transfer the exact amount within 24 hours.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Get account' })).toBeInTheDocument()
    fireEvent.click(screen.getByLabelText('Paystack checkout'))
    expect(screen.getByRole('button', { name: 'Pay' })).toBeInTheDocument()
  })

  it('submits paystack checkout, shows the pending receipt, retries and closes', async () => {
    mocks.receiptQuery.data = { id: 'rcpt1', status: 'pending', currency: 'NGN' }
    const { onClose } = await submitPaystack()
    expect(mocks.paystackMut.mutateAsync).toHaveBeenCalledWith(expect.objectContaining({
      categoryId: 'cat1', amountMinor: 1000, currency: 'NGN', channel: 'paystack', idempotencyKey: expect.any(String),
      category: expect.objectContaining({ id: 'cat1', name: 'Tithe', minAmountMinor: 1000, maxAmountMinor: 500000 }),
    }))
    expect(showSuccessToast).toHaveBeenCalledWith('Checkout started. Waiting for gateway confirmation.')
    expect(screen.getByText('Pending')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'common.retry' }))
    expect(mocks.receiptQuery.refetch).toHaveBeenCalledTimes(1)
    fireEvent.click(screen.getByRole('button', { name: 'common.close' }))
    expect(onClose).toHaveBeenCalledTimes(1)
    expect(mocks.paystackMut.reset).toHaveBeenCalled()
    expect(mocks.bankMut.reset).toHaveBeenCalled()
  })

  it('accepts USD for a category with only a minimum', async () => {
    await submitPaystack({}, ['cat2', '10', 'USD'])
    expect(mocks.paystackMut.mutateAsync).toHaveBeenCalledWith(expect.objectContaining({ currency: 'USD', amountMinor: 1000 }))
  })

  it('accepts a category with a maximum but no minimum', async () => {
    await submitPaystack({}, ['cat3', '10'])
    expect(mocks.paystackMut.mutateAsync).toHaveBeenCalledWith(expect.objectContaining({ categoryId: 'cat3', amountMinor: 1000 }))
  })

  it('shows a loading receipt', async () => {
    mocks.receiptQuery.isLoading = true
    await submitPaystack()
    expect(screen.getByText('common.loading')).toBeInTheDocument()
  })

  it('shows a coded receipt error and retries', async () => {
    mocks.receiptQuery.isError = true
    mocks.receiptQuery.error = new ApiError('Receipt failed', { code: 'NOT_FOUND' })
    await submitPaystack()
    expect(screen.getByRole('alert')).toHaveTextContent('NOT_FOUND: Receipt failed')
    fireEvent.click(screen.getByRole('button', { name: 'common.retry' }))
    expect(mocks.receiptQuery.refetch).toHaveBeenCalled()
  })

  it('shows the mismatch-hold receipt state', async () => {
    mocks.receiptQuery.data = { id: 'rcpt1', status: 'held', currency: 'NGN' }
    await submitPaystack()
    expect(screen.getByRole('alert')).toHaveTextContent(/amount received does not match/)
  })

  it('shows a failed receipt and retries', async () => {
    mocks.receiptQuery.data = { id: 'rcpt1', status: 'failed', currency: 'NGN' }
    await submitPaystack()
    expect(screen.getByRole('alert')).toHaveTextContent(/Failed/)
    fireEvent.click(screen.getByRole('button', { name: 'common.retry' }))
    expect(mocks.receiptQuery.refetch).toHaveBeenCalled()
  })

  it('renders a settled receipt with all optional fields', async () => {
    mocks.receiptQuery.data = { id: 'rcpt1', status: 'settled', amountMinor: 12345, currency: 'NGN', category_id: 'cat1', gateway_reference: 'gw-1' }
    await submitPaystack()
    expect(screen.getByText('settled')).toBeInTheDocument()
    expect(screen.getByText('NGN 123.45')).toBeInTheDocument()
    expect(screen.getByText('cat1')).toBeInTheDocument()
    expect(screen.getByText('gw-1')).toBeInTheDocument()
  })

  it('renders a settled receipt without optional fields', async () => {
    mocks.receiptQuery.data = { id: 'rcpt1', status: 'settled', currency: 'NGN' }
    await submitPaystack()
    expect(screen.getByText('settled')).toBeInTheDocument()
    expect(screen.queryByText('contributions.amount')).not.toBeInTheDocument()
    expect(screen.queryByText('Category')).not.toBeInTheDocument()
    expect(screen.queryByText('Reference')).not.toBeInTheDocument()
  })

  it('renders only the close button when receipt data is missing', async () => {
    await submitPaystack()
    expect(screen.getByRole('button', { name: 'common.close' })).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('shows a coded checkout error', async () => {
    mocks.paystackMut.mutateAsync.mockRejectedValueOnce(new ApiError('Card declined', { status: 402, code: 'PAYMENT_DECLINED' }))
    render(dialog())
    fillForm()
    submit()
    expect(await screen.findByRole('alert')).toHaveTextContent('PAYMENT_DECLINED: Card declined')
    expect(showErrorToast).toHaveBeenCalledWith('PAYMENT_DECLINED: Card declined')
  })

  it('initiates a bank transfer and shows the virtual account', async () => {
    const account = { accountNumber: '0123456789', bankName: 'GTBank', amountMinor: 2500, currency: 'NGN', reference: 'REF-1' }
    await submitBank(account)
    expect(mocks.bankMut.mutateAsync).toHaveBeenCalledWith(expect.objectContaining({ categoryId: 'cat1', amountMinor: 1000, idempotencyKey: expect.any(String) }))
    expect(showSuccessToast).toHaveBeenCalledWith('Virtual account issued. Transfer the exact amount.')
    expect(screen.getByText('0123456789')).toBeInTheDocument()
    expect(screen.getByText('GTBank')).toBeInTheDocument()
    expect(screen.getByText('NGN 25.00')).toBeInTheDocument()
    expect(screen.getByText('REF-1')).toBeInTheDocument()
    expect(screen.getByText(/expires in 24 hours/)).toBeInTheDocument()
  })

  it('derives the virtual-account amount from major units', async () => {
    await submitBank({ accountNumber: '1', bankName: 'Bank', amount: 12.34, currency: 'NGN', reference: 'R' })
    expect(screen.getByText('NGN 12.34')).toBeInTheDocument()
  })

  it('hides the virtual-account amount when absent', async () => {
    await submitBank({ accountNumber: '1', bankName: 'Bank', currency: 'NGN', reference: 'R' })
    expect(screen.queryByText('contributions.amount')).not.toBeInTheDocument()
  })

  it('disables the paystack submit while pending', () => {
    mocks.paystackMut.isPending = true
    render(dialog())
    expect(screen.getByRole('button', { name: 'common.loading' })).toBeDisabled()
  })

  it('disables the bank submit while pending', () => {
    mocks.bankMut.isPending = true
    render(dialog())
    fireEvent.click(screen.getByLabelText('Bank transfer'))
    expect(screen.getByRole('button', { name: 'common.loading' })).toBeDisabled()
  })

  it('closes from the overlay, ignores dialog clicks and closes from cancel', () => {
    const onClose = vi.fn()
    render(dialog({ onClose }))
    fireEvent.click(screen.getByRole('dialog'))
    expect(onClose).not.toHaveBeenCalled()
    fireEvent.click(document.querySelector('.dialog-overlay')!)
    expect(onClose).toHaveBeenCalledTimes(1)
    expect(mocks.paystackMut.reset).toHaveBeenCalled()
    expect(mocks.bankMut.reset).toHaveBeenCalled()
    fireEvent.click(screen.getByRole('button', { name: 'common.cancel' }))
    expect(onClose).toHaveBeenCalledTimes(2)
  })

  it('falls back to a generated key when crypto.randomUUID is unavailable', () => {
    render(dialog())
    vi.stubGlobal('crypto', {})
    fireEvent.click(screen.getByRole('button', { name: 'common.cancel' }))
    vi.stubGlobal('crypto', undefined)
    fireEvent.click(screen.getByRole('button', { name: 'common.cancel' }))
  })
})
