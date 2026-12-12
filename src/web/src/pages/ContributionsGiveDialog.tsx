import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { showSuccessToast, showErrorToast } from '../shared/utils/swal'
import {
  codedMessage,
  formatMinor,
  isMismatchHold,
  newIdempotencyKey,
  resolveAmountMinor,
  useContributionReceipt,
  useInitiateBankTransfer,
  useSubmitContribution,
  type CheckoutChannel,
} from '../hooks/useContributions'

const checkoutCurrencies = ['NGN', 'USD', 'GBP']

interface GiveCategory {
  id: string
  name: string
  currency: string
  minAmountMinor?: number | null
  maxAmountMinor?: number | null
}

interface Props {
  categories: GiveCategory[]
  catLoading: boolean
  catError: string | null
  online: boolean
  onRetryCategories: () => void
  onClose: () => void
}

export default function ContributionsGiveDialog({ categories, catLoading, catError, online, onRetryCategories, onClose }: Props) {
  const { t } = useTranslation()
  const [giveForm, setGiveForm] = useState({ categoryId: '', amount: '', currency: 'NGN', channel: 'paystack' as CheckoutChannel })
  // Fresh Idempotency-Key per dialog open; retries reuse it so no duplicate
  // checkout is created, and reopening mints a new one.
  const [giveKey, setGiveKey] = useState(() => newIdempotencyKey())
  const [receiptId, setReceiptId] = useState<string | null>(null)
  const [submitError, setSubmitError] = useState<string | null>(null)
  const paystackMut = useSubmitContribution()
  const bankMut = useInitiateBankTransfer()
  const receiptQuery = useContributionReceipt(receiptId)
  const receipt = receiptQuery.data ?? null
  const bankAccount = bankMut.data ?? null
  const submitting = paystackMut.isPending || bankMut.isPending
  const selected = categories.find((c) => c.id === giveForm.categoryId) ?? null

  function close() {
    setReceiptId(null)
    setSubmitError(null)
    setGiveKey(newIdempotencyKey())
    paystackMut.reset()
    bankMut.reset()
    onClose()
  }

  async function handleGiveSubmit(e: FormEvent) {
    e.preventDefault()
    setSubmitError(null)
    if (!online) {
      const msg = 'OFFLINE: You are offline. Reconnect and retry; no duplicate will be created.'
      setSubmitError(msg); showErrorToast(msg); return
    }
    // Numeric validation uses Number(): parseFloat would accept trailing junk.
    const major = Number(giveForm.amount)
    if (!giveForm.categoryId || !Number.isFinite(major) || major <= 0) {
      const msg = t('contributions.enterAmount', 'Enter a category and a valid amount.')
      setSubmitError(msg)
      showErrorToast(msg)
      return
    }
    if (giveForm.currency !== 'NGN' && giveForm.currency !== 'USD') {
      const msg = `UNSUPPORTED_CURRENCY: Unsupported currency ${giveForm.currency}. Use NGN or USD.`
      setSubmitError(msg)
      showErrorToast(msg)
      return
    }
    // Single conversion point: minor units are integers greater than zero.
    const minor = Math.round(major * 100)
    if (!Number.isInteger(minor) || minor <= 0) {
      const msg = t('contributions.enterAmount', 'Enter a category and a valid amount.')
      setSubmitError(msg)
      showErrorToast(msg)
      return
    }
    if (selected?.minAmountMinor != null && minor < selected.minAmountMinor) {
      const msg = `AMOUNT_OUT_OF_RANGE: Amount is below the minimum of ${formatMinor(selected.minAmountMinor, selected.currency)} for this category.`
      setSubmitError(msg)
      showErrorToast(msg)
      return
    }
    if (selected?.maxAmountMinor != null && minor > selected.maxAmountMinor) {
      const msg = `AMOUNT_OUT_OF_RANGE: Amount is above the maximum of ${formatMinor(selected.maxAmountMinor, selected.currency)} for this category.`
      setSubmitError(msg)
      showErrorToast(msg)
      return
    }
    const category = selected ? { id: selected.id, name: selected.name, type: '', currency: selected.currency, active: true, minAmountMinor: selected.minAmountMinor, maxAmountMinor: selected.maxAmountMinor } : null
    try {
      if (giveForm.channel === 'bank-transfer') {
        const initiated = await bankMut.mutateAsync({ categoryId: giveForm.categoryId, amountMinor: minor, currency: giveForm.currency, category, idempotencyKey: giveKey })
        setReceiptId(initiated.id)
        showSuccessToast(t('contributions.accountIssued', 'Virtual account issued. Transfer the exact amount.'))
      } else {
        const created = await paystackMut.mutateAsync({ categoryId: giveForm.categoryId, amountMinor: minor, currency: giveForm.currency, category, channel: 'paystack', idempotencyKey: giveKey })
        setReceiptId(created.id)
        showSuccessToast(t('contributions.checkoutStarted', 'Checkout started. Waiting for gateway confirmation.'))
      }
    } catch (err) {
      const msg = codedMessage(err)
      setSubmitError(msg)
      showErrorToast(msg)
    }
  }

  const receiptError = receiptQuery.isError ? codedMessage(receiptQuery.error) : null
  const hold = isMismatchHold(receipt as never)
  const accountAmount = bankAccount ? (resolveAmountMinor(bankAccount) ?? null) : null

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink/50 p-4 dialog-overlay" onClick={close}>
      <div className="w-full max-w-lg rounded-card border border-line bg-surface p-6 shadow-overlay" role="dialog" aria-modal="true" aria-label={t('contributions.give', 'Give')} onClick={(e) => e.stopPropagation()}>
        <h3>{t('contributions.give', 'Give')}</h3>
        {receiptId ? (
          <div aria-live="polite" className="space-y-4">
            {receiptQuery.isLoading ? <p>{t('common.loading')}</p>
            : receiptError ? (<div className="space-y-2"><p role="alert">{receiptError}</p><button type="button" onClick={() => receiptQuery.refetch()}>{t('common.retry')}</button></div>)
            : (
              <div className="space-y-4">
                {bankAccount && (
                  <dl className="space-y-1 rounded-md border border-line bg-surface-muted p-4">
                    <div><dt>{t('contributions.accountNumber', 'Account number')}</dt><dd className="text-lg font-semibold tracking-wide">{bankAccount.accountNumber}</dd></div>
                    <div><dt>{t('contributions.bank', 'Bank')}</dt><dd>{bankAccount.bankName}</dd></div>
                    {accountAmount != null && <div><dt>{t('contributions.amount')}</dt><dd>{formatMinor(accountAmount, bankAccount.currency)}</dd></div>}
                    <div><dt>{t('contributions.reference', 'Reference')}</dt><dd className="break-all">{bankAccount.reference}</dd></div>
                    <p className="pt-1 text-sm text-ink-secondary">{t('contributions.bankTransferExpiry', 'This virtual account expires in 24 hours. Pay the exact amount shown.')}</p>
                  </dl>
                )}
                {hold ? (
                  <p role="alert" className="rounded-md border border-line bg-surface-muted px-4 py-2.5 text-sm">{t('contributions.mismatchHold', 'The amount received does not match. Funds are on hold pending review — contact support with your reference.')}</p>
                ) : receipt?.status === 'pending' ? (
                  <div className="space-y-2"><p><strong>{t('contributions.pending', 'Pending')}</strong> {t('contributions.waitingGateway', 'Waiting for gateway confirmation. Refreshing automatically.')}</p><button type="button" onClick={() => receiptQuery.refetch()}>{t('common.retry')}</button></div>
                ) : receipt?.status === 'failed' ? (
                  <div className="space-y-2"><p role="alert"><strong>{t('contributions.failed', 'Failed')}</strong> {t('contributions.transferFailed', 'The transfer expired or was not confirmed. Please try again.')}</p><button type="button" onClick={() => receiptQuery.refetch()}>{t('common.retry')}</button></div>
                ) : receipt ? (
                  <dl className="space-y-1">
                    <div><dt>{t('contributions.status', 'Status')}</dt><dd>{receipt.status}</dd></div>
                    {receipt.amountMinor != null && <div><dt>{t('contributions.amount')}</dt><dd>{formatMinor(receipt.amountMinor, receipt.currency)}</dd></div>}
                    {receipt.category_id && <div><dt>{t('contributions.category', 'Category')}</dt><dd>{receipt.category_id}</dd></div>}
                    {receipt.gateway_reference && <div><dt>{t('contributions.reference', 'Reference')}</dt><dd className="break-all">{receipt.gateway_reference}</dd></div>}
                  </dl>
                ) : null}
              </div>
            )}
            <div className="mt-6 flex justify-end"><button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" onClick={close}>{t('common.close')}</button></div>
          </div>
        ) : (
          <form onSubmit={handleGiveSubmit} className="space-y-4">
            {catLoading ? <p>{t('common.loading')}</p>
            : catError ? (<div className="space-y-2"><p role="alert">{catError}</p><button type="button" onClick={onRetryCategories}>{t('common.retry')}</button></div>)
            : categories.length === 0 ? <p>{t('contributions.noCategories', 'No active categories available.')}</p>
            : (<div className="flex flex-col gap-1.5"><label htmlFor="give-category">{t('contributions.category', 'Category')} <span className="text-danger">*</span></label><select id="give-category" value={giveForm.categoryId} onChange={(e) => setGiveForm({ ...giveForm, categoryId: e.target.value })}><option value="">{t('contributions.selectCategory', 'Select a category')}</option>{categories.map((c) => <option key={c.id} value={c.id}>{c.name} ({c.currency})</option>)}</select>{selected && (selected.minAmountMinor != null || selected.maxAmountMinor != null) && (<p className="text-sm text-ink-secondary">{t('contributions.amountRange', 'Allowed range')}: {selected.minAmountMinor != null ? formatMinor(selected.minAmountMinor, selected.currency) : '…'} – {selected.maxAmountMinor != null ? formatMinor(selected.maxAmountMinor, selected.currency) : '…'}</p>)}</div>)}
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
            <div className="mt-6 flex justify-end gap-2">
              <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={close}>{t('common.cancel')}</button>
              <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" disabled={submitting}>{submitting ? t('common.loading') : giveForm.channel === 'bank-transfer' ? t('contributions.getAccount', 'Get account') : t('contributions.pay', 'Pay')}</button>
            </div>
          </form>
        )}
      </div>
    </div>
  )
}
