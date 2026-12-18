import type { FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { showErrorToast, showSuccessToast } from '../../../shared/utils/swal'
import {
  codedMessage,
  formatMinor,
  useInitiateBankTransfer,
  useSubmitContribution,
  type CheckoutChannel,
} from '../hooks/useContributions'
import { validateGiveInput } from '../logic/contributionValidation'
import type { GiveCategory } from '../logic/contributionsAdmin'
import type { BankTransferInitiation } from '../logic/contributionPayloads'

const checkoutCurrencies = ['NGN', 'USD', 'GBP']

function CategoryPicker({ categories, catLoading, catError, value, selected, onChange, onRetry }: {
  categories: GiveCategory[]
  catLoading: boolean
  catError: string | null
  value: string
  selected: GiveCategory | null
  onChange: (id: string) => void
  onRetry: () => void
}) {
  const { t } = useTranslation()
  if (catLoading) return <p>{t('common.loading')}</p>
  if (catError) return <div className="space-y-2"><p role="alert">{catError}</p><button type="button" onClick={onRetry}>{t('common.retry')}</button></div>
  if (categories.length === 0) return <p>{t('contributions.noCategories', 'No active categories available.')}</p>
  return (
    <div className="flex flex-col gap-1.5"><label htmlFor="give-category">{t('contributions.category', 'Category')} <span className="text-danger">*</span></label><select id="give-category" value={value} onChange={(e) => onChange(e.target.value)}><option value="">{t('contributions.selectCategory', 'Select a category')}</option>{categories.map((c) => <option key={c.id} value={c.id}>{c.name} ({c.currency})</option>)}</select>{selected && (selected.minAmountMinor != null || selected.maxAmountMinor != null) && (<p className="text-sm text-ink-secondary">{t('contributions.amountRange', 'Allowed range')}: {selected.minAmountMinor != null ? formatMinor(selected.minAmountMinor, selected.currency) : '…'} – {selected.maxAmountMinor != null ? formatMinor(selected.maxAmountMinor, selected.currency) : '…'}</p>)}</div>
  )
}

type GiveCheckoutCategory = { id: string; name: string; type: string; currency: string; active: boolean; minAmountMinor?: number | null; maxAmountMinor?: number | null } | null

/** Post-validation checkout: bank-transfer issues an account, else Paystack. */
async function runGiveCheckout(args: {
  t: (key: string, fallback: string) => string
  channel: CheckoutChannel
  categoryId: string
  amountMinor: number
  currency: string
  category: GiveCheckoutCategory
  giveKey: string
  bankMut: ReturnType<typeof useInitiateBankTransfer>
  paystackMut: ReturnType<typeof useSubmitContribution>
  onBankAccount: (account: BankTransferInitiation) => void
  onReceipt: (id: string) => void
  onError: (msg: string | null) => void
}): Promise<void> {
  const { t, channel, categoryId, amountMinor, currency, category, giveKey, bankMut, paystackMut, onBankAccount, onReceipt, onError } = args
  try {
    if (channel === 'bank-transfer') {
      const initiated = await bankMut.mutateAsync({ categoryId, amountMinor, currency, category, idempotencyKey: giveKey })
      onBankAccount(initiated)
      onReceipt(initiated.id)
      showSuccessToast(t('contributions.accountIssued', 'Virtual account issued. Transfer the exact amount.'))
    } else {
      const created = await paystackMut.mutateAsync({ categoryId, amountMinor, currency, category, channel: 'paystack', idempotencyKey: giveKey })
      onReceipt(created.id)
      showSuccessToast(t('contributions.checkoutStarted', 'Checkout started. Waiting for gateway confirmation.'))
    }
  } catch (err) {
    const msg = codedMessage(err)
    onError(msg)
    showErrorToast(msg)
  }
}

export function useGiveSubmit({ giveForm, selected, giveKey, online, onBankAccount, onReceipt, onError }: {
  giveForm: { categoryId: string; amount: string; currency: string; channel: CheckoutChannel }
  selected: GiveCategory | null
  giveKey: string
  online: boolean
  onBankAccount: (account: BankTransferInitiation) => void
  onReceipt: (id: string) => void
  onError: (msg: string | null) => void
}) {
  const { t } = useTranslation()
  const paystackMut = useSubmitContribution()
  const bankMut = useInitiateBankTransfer()

  function handleGiveSubmit(e: FormEvent) {
    e.preventDefault()
    onError(null)
    const validated = validateGiveInput(giveForm, selected, online, formatMinor, (k, f) => t(k, f as string))
    if (!validated.ok) {
      onError(validated.error)
      showErrorToast(validated.error)
      return
    }
    const category = selected ? { id: selected.id, name: selected.name, type: '', currency: selected.currency, active: true, minAmountMinor: selected.minAmountMinor, maxAmountMinor: selected.maxAmountMinor } : null
    void runGiveCheckout({
      t, channel: giveForm.channel, categoryId: giveForm.categoryId, amountMinor: validated.minor,
      currency: giveForm.currency, category, giveKey, bankMut, paystackMut, onBankAccount, onReceipt, onError,
    })
  }

  return { paystackMut, bankMut, submitting: paystackMut.isPending || bankMut.isPending, handleGiveSubmit }
}

function GiveFormActions({ channel, submitting, onClose }: {
  channel: CheckoutChannel
  submitting: boolean
  onClose: () => void
}) {
  const { t } = useTranslation()
  return (
    <div className="mt-6 flex justify-end gap-2">
      <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={onClose}>{t('common.cancel')}</button>
      <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" disabled={submitting}>{submitting ? t('common.loading') : channel === 'bank-transfer' ? t('contributions.getAccount', 'Get account') : t('contributions.pay', 'Pay')}</button>
    </div>
  )
}

export function GiveFormView({ giveForm, setGiveForm, categories, catLoading, catError, selected, submitError, submitting, onRetryCategories, onSubmit, onClose }: {
  giveForm: { categoryId: string; amount: string; currency: string; channel: CheckoutChannel }
  setGiveForm: (f: { categoryId: string; amount: string; currency: string; channel: CheckoutChannel }) => void
  categories: GiveCategory[]
  catLoading: boolean
  catError: string | null
  selected: GiveCategory | null
  submitError: string | null
  submitting: boolean
  onRetryCategories: () => void
  onSubmit: (e: FormEvent) => void
  onClose: () => void
}) {
  const { t } = useTranslation()
  return (
    <form onSubmit={onSubmit} className="space-y-4">
      <CategoryPicker categories={categories} catLoading={catLoading} catError={catError} value={giveForm.categoryId} selected={selected} onChange={(categoryId) => setGiveForm({ ...giveForm, categoryId })} onRetry={onRetryCategories} />
      <div className="grid gap-4 sm:grid-cols-2">
        <div className="flex flex-col gap-1.5"><label htmlFor="give-amount">{t('contributions.amount')} <span className="text-danger">*</span></label><input id="give-amount" type="number" step="0.01" min="0" inputMode="decimal" value={giveForm.amount} onChange={(e) => setGiveForm({ ...giveForm, amount: e.target.value })} aria-describedby="give-amount-hint give-form-error" aria-invalid={submitError != null} /><p id="give-amount-hint" className="text-sm text-ink-secondary">{t('contributions.amountHint', 'Enter the amount in major units, e.g. 5000.00.')}</p></div>
        <div className="flex flex-col gap-1.5"><label htmlFor="give-currency">{t('contributions.currency')}</label><select id="give-currency" value={giveForm.currency} onChange={(e) => setGiveForm({ ...giveForm, currency: e.target.value })}>{checkoutCurrencies.map((c) => <option key={c} value={c}>{c}</option>)}</select></div>
      </div>
      <fieldset className="space-y-2">
        <legend className="text-sm font-medium">{t('contributions.channel', 'Payment method')}</legend>
        <label className="flex items-center gap-2 text-sm"><input type="radio" name="give-channel" value="paystack" checked={giveForm.channel === 'paystack'} onChange={() => setGiveForm({ ...giveForm, channel: 'paystack' })} />{t('contributions.channelPaystack', 'Paystack checkout')}</label>
        <label className="flex items-center gap-2 text-sm"><input type="radio" name="give-channel" value="bank-transfer" checked={giveForm.channel === 'bank-transfer'} onChange={() => setGiveForm({ ...giveForm, channel: 'bank-transfer' })} />{t('contributions.channelBankTransfer', 'Bank transfer')}</label>
      </fieldset>
      {submitError && <p role="alert" id="give-form-error" className="text-sm text-danger">{submitError}</p>}
      {giveForm.channel === 'paystack'
        ? <p className="text-sm text-ink-secondary">{t('contributions.paystackNote', 'Payment runs through Paystack checkout.')}</p>
        : <p className="text-sm text-ink-secondary">{t('contributions.bankTransferNote', 'We will issue a virtual account. Transfer the exact amount within 24 hours.')}</p>}
      <GiveFormActions channel={giveForm.channel} submitting={submitting} onClose={onClose} />
    </form>
  )
}

