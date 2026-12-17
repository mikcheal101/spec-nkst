import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { showSuccessToast, showErrorToast } from '../../../shared/utils/swal'
import { ApiError } from '../../../shared/utils/error'
import { codedMessage, formatMinor, newIdempotencyKey, resolveAmountMinor, useContributionsList, useRecordContribution } from '../hooks/useContributions'
import { useGiveCategories } from '../hooks/useGiveCategories'
import { validateLegacyRecord } from '../logic/contributionValidation'
import DataTable from '../../../shared/components/DataTable'
import ContributionsGiveDialog from './ContributionsGiveDialog'

const contributionTypes = ['tithe', 'offering', 'firstFruit', 'thanksgiving', 'buildingFund', 'mission', 'other']
const currencies = ['NGN', 'USD']

function useLegacyRecordSubmit(formKey: string | null, onDone: () => void) {
  const { t } = useTranslation()
  const recordMut = useRecordContribution()
  const [formError, setFormError] = useState<string | null>(null)
  const [form, setForm] = useState({ amount: '', currency: 'NGN', type: 'tithe', notes: '', contributorName: '' })
  async function handleSubmit(e: FormEvent) {
    e.preventDefault()
    setFormError(null)
    const validated = validateLegacyRecord(form, (k) => t(k))
    if (!validated.ok) { setFormError(validated.error); showErrorToast(validated.error); return }
    try {
      await recordMut.mutateAsync({ amountMinor: validated.minor, currency: form.currency, type: form.type, notes: form.notes, contributorName: form.contributorName, idempotencyKey: formKey ?? newIdempotencyKey() })
      showSuccessToast(t('contributions.createSuccess')); onDone()
    } catch (err) { const m = err instanceof Error ? err.message : 'Record failed'; setFormError(m); showErrorToast(m) }
  }
  return { form, setForm, formError, handleSubmit, pending: recordMut.isPending }
}

function LegacyRecordForm({ formKey, onDone, onClose }: { formKey: string | null; onDone: () => void; onClose: () => void }) {
  const { t } = useTranslation()
  const { form, setForm, formError, handleSubmit, pending } = useLegacyRecordSubmit(formKey, onDone)
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink/50 p-4 dialog-overlay" onClick={onClose}>
      <div className="w-full rounded-card border border-line bg-surface p-6 shadow-overlay max-w-3xl" role="dialog" aria-modal="true" aria-label={t('contributions.newContribution')} onClick={(e) => e.stopPropagation()}>
        <h3>{t('contributions.newContribution')}</h3>
        {formError && <p role="alert" id="legacy-form-error" className="text-sm text-danger">{formError}</p>}
        <form onSubmit={handleSubmit} className="space-y-4">
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="flex flex-col gap-1.5"><label htmlFor="legacy-member">{t('contributions.member')} <span className="text-danger">*</span></label><input id="legacy-member" value={form.contributorName} onChange={(e) => setForm({ ...form, contributorName: e.target.value })} aria-describedby={formError ? 'legacy-form-error' : undefined} aria-invalid={formError != null} /></div>
            <div className="flex flex-col gap-1.5"><label htmlFor="legacy-amount">{t('contributions.amount')} <span className="text-danger">*</span></label><input id="legacy-amount" type="number" step="0.01" min="0" inputMode="decimal" value={form.amount} onChange={(e) => setForm({ ...form, amount: e.target.value })} aria-describedby="legacy-amount-hint legacy-form-error" aria-invalid={formError != null} /><p id="legacy-amount-hint" className="text-sm text-ink-secondary">{t('contributions.amountHint', 'Enter the amount in major units, e.g. 5000.00.')}</p></div>
          </div>
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="flex flex-col gap-1.5"><label htmlFor="legacy-currency">{t('contributions.currency')}</label><select id="legacy-currency" value={form.currency} onChange={(e) => setForm({ ...form, currency: e.target.value })}>{currencies.map((c) => <option key={c} value={c}>{t(`contributions.${c.toLowerCase()}`)}</option>)}</select></div>
            <div className="flex flex-col gap-1.5"><label htmlFor="legacy-type">{t('contributions.type')}</label><select id="legacy-type" value={form.type} onChange={(e) => setForm({ ...form, type: e.target.value })}>{contributionTypes.map((ct) => <option key={ct} value={ct}>{t(`contributions.${ct}`)}</option>)}</select></div>
          </div>
          <div className="flex flex-col gap-1.5"><label htmlFor="legacy-notes">{t('contributions.notes')}</label><textarea id="legacy-notes" value={form.notes} onChange={(e) => setForm({ ...form, notes: e.target.value })} rows={3} /></div>
          <div className="mt-6 flex justify-end gap-2">
            <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={onClose}>{t('common.cancel')}</button>
            <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" disabled={pending}>{pending ? t('common.loading') : t('common.save')}</button>
          </div>
        </form>
      </div>
    </div>
  )
}

function ContributionsHeader({ onGive, onNew }: { onGive: () => void; onNew: () => void }) {
  const { t } = useTranslation()
  return (
    <div className="page-header flex flex-wrap items-start justify-between gap-4">
      <div><h1 className="page-title text-2xl font-semibold tracking-tight text-ink">{t('contributions.title')}</h1><p className="mt-1 text-sm text-ink-secondary page-subtitle">{t('contributions.description')}</p></div>
      <div className="flex flex-wrap gap-2">
        <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" onClick={onGive}>{t('contributions.give', 'Give')}</button>
        <button className="inline-flex items-center justify-center gap-1.5 rounded-md border px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={onNew}>{t('contributions.newContribution')}</button>
      </div>
    </div>
  )
}

function ContributionsAlerts({ online, listQuery }: { online: boolean; listQuery: ReturnType<typeof useContributionsList> }) {
  const { t } = useTranslation()
  const listDenied = listQuery.error instanceof ApiError && listQuery.error.status === 403
  return (
    <>
      {!online && <p role="alert" className="rounded-md border border-line bg-surface px-4 py-2.5 text-sm text-ink">{t('contributions.offline', 'You are offline. Checkout is paused; no duplicate will be created.')}</p>}
      {listQuery.isError && (
        listDenied
          ? <p role="alert" className="rounded-md border border-line bg-surface px-4 py-2.5 text-sm text-ink">{t('contributions.accessDenied', 'Access denied. Records require a church admin role.')}</p>
          : <div role="alert" className="rounded-md border border-line bg-surface px-4 py-2.5 text-sm text-ink">{codedMessage(listQuery.error)} <button className="ml-2 underline" onClick={() => void listQuery.refetch()}>{t('common.retry')}</button></div>
      )}
    </>
  )
}

export default function Contributions() {
  const { t } = useTranslation()
  const listQuery = useContributionsList()
  const records = listQuery.data ?? []
  const [showForm, setShowForm] = useState(false)
  const [formKey, setFormKey] = useState<string | null>(null)
  const [showGive, setShowGive] = useState(false)
  const { categories, catLoading, catError, online, loadCategories } = useGiveCategories()
  function openForm() {
    // Fresh Idempotency-Key per form open; retries reuse it so no duplicate
    // is created, and a new open mints a new one.
    setFormKey(newIdempotencyKey())
    setShowForm(true)
  }
  function closeForm() {
    setShowForm(false)
    setFormKey(null)
  }
  const columns = [
    { key: 'contributorName', header: t('contributions.member') },
    { key: 'amount', header: t('contributions.amount'), render: (r: any) => { const minor = resolveAmountMinor(r); return minor == null ? '' : formatMinor(minor, r.currency ?? 'NGN') } },
    { key: 'type', header: t('contributions.type'), render: (r: any) => t(`contributions.${r.type}`) },
    { key: 'createdAt', header: t('contributions.date'), render: (r: any) => new Date(r.createdAt).toLocaleDateString() },
    { key: 'notes', header: t('contributions.notes') },
  ]
  return (
    <div className="page space-y-6">
      <ContributionsHeader onGive={() => setShowGive(true)} onNew={openForm} />
      <ContributionsAlerts online={online} listQuery={listQuery} />
      <DataTable columns={columns as any} data={records as any} loading={listQuery.isLoading} />
      {showGive && <ContributionsGiveDialog categories={categories} catLoading={catLoading} catError={catError} online={online} onRetryCategories={loadCategories} onClose={() => setShowGive(false)} />}
      {showForm && <LegacyRecordForm formKey={formKey} onDone={closeForm} onClose={closeForm} />}
    </div>
  )
}
