import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import {
  codedMessage,
  formatMinor,
  isMismatchHold,
  newIdempotencyKey,
  resolveAmountMinor,
  useContributionReceipt,
  type CheckoutChannel,
} from '../hooks/useContributions'
import type { GiveCategory } from '../logic/contributionsAdmin'
import type { BankTransferInitiation } from '../logic/contributionPayloads'
import { GiveFormView, useGiveSubmit } from './ContributionsGiveForm'

interface Props {
  categories: GiveCategory[]
  catLoading: boolean
  catError: string | null
  online: boolean
  onRetryCategories: () => void
  onClose: () => void
}

function BankAccountCard({ account }: { account: BankTransferInitiation }) {
  const { t } = useTranslation()
  const accountAmount = resolveAmountMinor(account) ?? null
  return (
    <dl className="space-y-1 rounded-md border border-line bg-surface-muted p-4">
      <div><dt>{t('contributions.accountNumber', 'Account number')}</dt><dd className="text-lg font-semibold tracking-wide">{account.accountNumber}</dd></div>
      <div><dt>{t('contributions.bank', 'Bank')}</dt><dd>{account.bankName}</dd></div>
      {accountAmount != null && <div><dt>{t('contributions.amount')}</dt><dd>{formatMinor(accountAmount, account.currency)}</dd></div>}
      <div><dt>{t('contributions.reference', 'Reference')}</dt><dd className="break-all">{account.reference}</dd></div>
      <p className="pt-1 text-sm text-ink-secondary">{t('contributions.bankTransferExpiry', 'This virtual account expires in 24 hours. Pay the exact amount shown.')}</p>
    </dl>
  )
}

function ReceiptStatusBody({ receipt, onRetry }: { receipt: NonNullable<ReturnType<typeof useContributionReceipt>['data']>; onRetry: () => void }) {
  const { t } = useTranslation()
  if (isMismatchHold(receipt as never)) {
    return <p role="alert" className="rounded-md border border-line bg-surface-muted px-4 py-2.5 text-sm">{t('contributions.mismatchHold', 'The amount received does not match. Funds are on hold pending review — contact support with your reference.')}</p>
  }
  if (receipt.status === 'pending') {
    return <div className="space-y-2"><p><strong>{t('contributions.pending', 'Pending')}</strong> {t('contributions.waitingGateway', 'Waiting for gateway confirmation. Refreshing automatically.')}</p><button type="button" onClick={onRetry}>{t('common.retry')}</button></div>
  }
  if (receipt.status === 'failed') {
    return <div className="space-y-2"><p role="alert"><strong>{t('contributions.failed', 'Failed')}</strong> {t('contributions.transferFailed', 'The transfer expired or was not confirmed. Please try again.')}</p><button type="button" onClick={onRetry}>{t('common.retry')}</button></div>
  }
  return (
    <dl className="space-y-1">
      <div><dt>{t('contributions.status', 'Status')}</dt><dd>{receipt.status}</dd></div>
      {receipt.amountMinor != null && <div><dt>{t('contributions.amount')}</dt><dd>{formatMinor(receipt.amountMinor, receipt.currency)}</dd></div>}
      {receipt.category_id && <div><dt>{t('contributions.category', 'Category')}</dt><dd>{receipt.category_id}</dd></div>}
      {receipt.gateway_reference && <div><dt>{t('contributions.reference', 'Reference')}</dt><dd className="break-all">{receipt.gateway_reference}</dd></div>}
    </dl>
  )
}

function GiveReceiptPanel({ receiptId, bankAccount, onClose }: { receiptId: string; bankAccount: BankTransferInitiation | null; onClose: () => void }) {
  const { t } = useTranslation()
  const receiptQuery = useContributionReceipt(receiptId)
  const receipt = receiptQuery.data ?? null
  const receiptError = receiptQuery.isError ? codedMessage(receiptQuery.error) : null
  return (
    <div aria-live="polite" className="space-y-4">
      {receiptQuery.isLoading ? <p>{t('common.loading')}</p>
      : receiptError ? (<div className="space-y-2"><p role="alert">{receiptError}</p><button type="button" onClick={() => receiptQuery.refetch()}>{t('common.retry')}</button></div>)
      : (
        <div className="space-y-4">
          {bankAccount && <BankAccountCard account={bankAccount} />}
          {receipt && <ReceiptStatusBody receipt={receipt} onRetry={() => receiptQuery.refetch()} />}
        </div>
      )}
      <div className="mt-6 flex justify-end"><button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" onClick={onClose}>{t('common.close')}</button></div>
    </div>
  )
}

export default function ContributionsGiveDialog({ categories, catLoading, catError, online, onRetryCategories, onClose }: Props) {
  const { t } = useTranslation()
  const [giveForm, setGiveForm] = useState({ categoryId: '', amount: '', currency: 'NGN', channel: 'paystack' as CheckoutChannel })
  // Fresh Idempotency-Key per dialog open; retries reuse it so no duplicate
  // checkout is created, and reopening mints a new one.
  const [giveKey, setGiveKey] = useState(() => newIdempotencyKey())
  const [receiptId, setReceiptId] = useState<string | null>(null)
  const [bankAccount, setBankAccount] = useState<BankTransferInitiation | null>(null)
  const [submitError, setSubmitError] = useState<string | null>(null)
  const selected = categories.find((c) => c.id === giveForm.categoryId) ?? null
  const { paystackMut, bankMut, submitting, handleGiveSubmit } = useGiveSubmit({
    giveForm, selected, giveKey, online, onBankAccount: setBankAccount, onReceipt: setReceiptId, onError: setSubmitError,
  })

  function close() {
    setReceiptId(null)
    setBankAccount(null)
    setSubmitError(null)
    setGiveKey(newIdempotencyKey())
    paystackMut.reset()
    bankMut.reset()
    onClose()
  }

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink/50 p-4 dialog-overlay" onClick={close}>
      <div className="w-full max-w-lg rounded-card border border-line bg-surface p-6 shadow-overlay" role="dialog" aria-modal="true" aria-label={t('contributions.give', 'Give')} onClick={(e) => e.stopPropagation()}>
        <h3>{t('contributions.give', 'Give')}</h3>
        {receiptId ? (
          <GiveReceiptPanel receiptId={receiptId} bankAccount={bankAccount} onClose={close} />
        ) : (
          <GiveFormView giveForm={giveForm} setGiveForm={setGiveForm} categories={categories} catLoading={catLoading} catError={catError} selected={selected} submitError={submitError} submitting={submitting} onRetryCategories={onRetryCategories} onSubmit={(e) => void handleGiveSubmit(e)} onClose={close} />
        )}
      </div>
    </div>
  )
}
