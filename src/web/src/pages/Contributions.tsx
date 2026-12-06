import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { showSuccessToast, showErrorToast } from '../shared/utils/swal'
import { useContributionsList, useRecordContribution } from '../hooks/useContributions'
import DataTable from '../shared/components/DataTable'

const contributionTypes = ['tithe', 'offering', 'firstFruit', 'thanksgiving', 'buildingFund', 'mission', 'other']
const currencies = ['NGN', 'USD']

export default function Contributions() {
  const { t } = useTranslation()
  const { data: records = [], isLoading } = useContributionsList()
  const recordMut = useRecordContribution()
  const [showForm, setShowForm] = useState(false)
  const [form, setForm] = useState({ amount: '', currency: 'NGN', type: 'tithe', notes: '', contributorName: '' })

  async function handleSubmit(e: FormEvent) {
    e.preventDefault()
    if (!form.amount || !form.contributorName.trim()) {
      showErrorToast(t('validation.requiredFields'))
      return
    }
    try {
      await recordMut.mutateAsync({
        amount: parseFloat(form.amount),
        currency: form.currency,
        type: form.type,
        notes: form.notes,
        contributorName: form.contributorName,
      })
      showSuccessToast(t('contributions.createSuccess'))
      setShowForm(false)
      setForm({ amount: '', currency: 'NGN', type: 'tithe', notes: '', contributorName: '' })
    } catch (err) {
      showErrorToast(err instanceof Error ? err.message : 'Record failed')
    }
  }

  const columns = [
    { key: 'contributorName', header: t('contributions.member') },
    {
      key: 'amount', header: t('contributions.amount'),
      render: (r: any) => `${r.currency} ${r.amount?.toLocaleString()}`,
    },
    { key: 'type', header: t('contributions.type'), render: (r: any) => t(`contributions.${r.type}`) },
    { key: 'createdAt', header: t('contributions.date'), render: (r: any) => new Date(r.createdAt).toLocaleDateString() },
    { key: 'notes', header: t('contributions.notes') },
  ]

  return (
    <div className="page space-y-6">
      <div className="page-header flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="page-title text-2xl font-semibold tracking-tight text-ink">{t('contributions.title')}</h1>
          <p className="mt-1 text-sm text-ink-secondary page-subtitle">{t('contributions.description')}</p>
        </div>
        <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" onClick={() => setShowForm(true)}>{t('contributions.newContribution')}</button>
      </div>

      <DataTable columns={columns as any} data={records as any} loading={isLoading} />

      {showForm && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink/50 p-4 dialog-overlay" onClick={() => setShowForm(false)}>
          <div className="w-full max-w-lg rounded-card border border-line bg-surface p-6 shadow-overlay max-w-3xl" role="dialog" aria-modal="true" aria-label={t('contributions.newContribution')} onClick={(e) => e.stopPropagation()}>
            <h3>{t('contributions.newContribution')}</h3>
            <form onSubmit={handleSubmit} className="space-y-4">
              <div className="grid gap-4 sm:grid-cols-2">
                <div className="flex flex-col gap-1.5">
                  <label>{t('contributions.member')} <span className="text-danger">*</span></label>
                  <input value={form.contributorName} onChange={(e) => setForm({ ...form, contributorName: e.target.value })} />
                </div>
                <div className="flex flex-col gap-1.5">
                  <label>{t('contributions.amount')} <span className="text-danger">*</span></label>
                  <input type="number" step="0.01" min="0" value={form.amount} onChange={(e) => setForm({ ...form, amount: e.target.value })} />
                </div>
              </div>
              <div className="grid gap-4 sm:grid-cols-2">
                <div className="flex flex-col gap-1.5">
                  <label>{t('contributions.currency')}</label>
                  <select value={form.currency} onChange={(e) => setForm({ ...form, currency: e.target.value })}>
                    {currencies.map((c) => <option key={c} value={c}>{t(`contributions.${c.toLowerCase()}`)}</option>)}
                  </select>
                </div>
                <div className="flex flex-col gap-1.5">
                  <label>{t('contributions.type')}</label>
                  <select value={form.type} onChange={(e) => setForm({ ...form, type: e.target.value })}>
                    {contributionTypes.map((ct) => <option key={ct} value={ct}>{t(`contributions.${ct}`)}</option>)}
                  </select>
                </div>
              </div>
              <div className="flex flex-col gap-1.5">
                <label>{t('contributions.notes')}</label>
                <textarea value={form.notes} onChange={(e) => setForm({ ...form, notes: e.target.value })} rows={3} />
              </div>
              <div className="mt-6 flex justify-end gap-2">
                <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={() => setShowForm(false)}>{t('common.cancel')}</button>
                <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" disabled={recordMut.isPending}>
                  {recordMut.isPending ? t('common.loading') : t('common.save')}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  )
}
