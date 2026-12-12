import { useEffect, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { showSuccessToast, showErrorToast } from '../shared/utils/swal'
import { ApiError } from '../shared/utils/error'
import { useContributionsList, useRecordContribution } from '../hooks/useContributions'
import DataTable from '../shared/components/DataTable'
import ContributionsGiveDialog from './ContributionsGiveDialog'

const contributionTypes = ['tithe', 'offering', 'firstFruit', 'thanksgiving', 'buildingFund', 'mission', 'other']
const currencies = ['NGN', 'USD']
const contributionBase = import.meta.env.VITE_CONTRIBUTION_API_URL || import.meta.env.VITE_API_BASE_URL || ''
const CHECKOUT_TIMEOUT_MS = 15000
interface ContributionCategory { id: string; name: string; currency: string; minAmountMinor?: number | null; maxAmountMinor?: number | null }
function codedMessage(err: unknown): string {
  const base = err instanceof Error ? err.message : 'Request failed'
  return err instanceof ApiError && err.code ? `${err.code}: ${base}` : base
}
async function fetchCategories(): Promise<ContributionCategory[]> {
  const token = localStorage.getItem('accessToken')
  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), CHECKOUT_TIMEOUT_MS)
  try {
    const res = await fetch(`${contributionBase}/api/v1/contributions/categories`, { headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) }, signal: controller.signal })
    const text = await res.text()
    const parsed = text ? (JSON.parse(text) as unknown) : {}
    if (!res.ok) throw new ApiError('Request failed', { status: res.status })
    return (((parsed as Record<string, unknown>)?.data ?? parsed) as ContributionCategory[])
  } finally { clearTimeout(timer) }
}
export default function Contributions() {
  const { t } = useTranslation()
  const { data: records = [], isLoading } = useContributionsList()
  const recordMut = useRecordContribution()
  const [showForm, setShowForm] = useState(false)
  const [showGive, setShowGive] = useState(false)
  const [categories, setCategories] = useState<ContributionCategory[]>([])
  const [catLoading, setCatLoading] = useState(false)
  const [catError, setCatError] = useState<string | null>(null)
  const [online, setOnline] = useState(typeof navigator === 'undefined' || navigator.onLine)
  const [form, setForm] = useState({ amount: '', currency: 'NGN', type: 'tithe', notes: '', contributorName: '' })
  useEffect(() => {
    const update = () => setOnline(navigator.onLine)
    window.addEventListener('online', update); window.addEventListener('offline', update)
    return () => { window.removeEventListener('online', update); window.removeEventListener('offline', update) }
  }, [])
  function loadCategories() {
    if (!contributionBase) return
    if (typeof navigator !== 'undefined' && !navigator.onLine) { setCatError('OFFLINE: You are offline. Reconnect and retry; no duplicate will be created.'); return }
    setCatLoading(true); setCatError(null)
    fetchCategories().then((d) => setCategories(d ?? [])).catch((err) => setCatError(codedMessage(err))).finally(() => setCatLoading(false))
  }
  useEffect(() => { loadCategories() }, [])
  async function handleSubmit(e: FormEvent) {
    e.preventDefault()
    if (!form.amount || !form.contributorName.trim()) { showErrorToast(t('validation.requiredFields')); return }
    try {
      await recordMut.mutateAsync({ amount: parseFloat(form.amount), currency: form.currency, type: form.type, notes: form.notes, contributorName: form.contributorName })
      showSuccessToast(t('contributions.createSuccess')); setShowForm(false); setForm({ amount: '', currency: 'NGN', type: 'tithe', notes: '', contributorName: '' })
    } catch (err) { showErrorToast(err instanceof Error ? err.message : 'Record failed') }
  }
  const columns = [
    { key: 'contributorName', header: t('contributions.member') },
    { key: 'amount', header: t('contributions.amount'), render: (r: any) => `${r.currency} ${r.amount?.toLocaleString()}` },
    { key: 'type', header: t('contributions.type'), render: (r: any) => t(`contributions.${r.type}`) },
    { key: 'createdAt', header: t('contributions.date'), render: (r: any) => new Date(r.createdAt).toLocaleDateString() },
    { key: 'notes', header: t('contributions.notes') },
  ]
  return (
    <div className="page space-y-6">
      <div className="page-header flex flex-wrap items-start justify-between gap-4">
        <div><h1 className="page-title text-2xl font-semibold tracking-tight text-ink">{t('contributions.title')}</h1><p className="mt-1 text-sm text-ink-secondary page-subtitle">{t('contributions.description')}</p></div>
        <div className="flex flex-wrap gap-2">
          <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" onClick={() => setShowGive(true)}>{t('contributions.give', 'Give')}</button>
          <button className="inline-flex items-center justify-center gap-1.5 rounded-md border px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={() => setShowForm(true)}>{t('contributions.newContribution')}</button>
        </div>
      </div>
      {!online && <p role="alert" className="rounded-md border border-line bg-surface px-4 py-2.5 text-sm text-ink">{t('contributions.offline', 'You are offline. Checkout is paused; no duplicate will be created.')}</p>}
      <DataTable columns={columns as any} data={records as any} loading={isLoading} />
      {showGive && <ContributionsGiveDialog categories={categories} catLoading={catLoading} catError={catError} online={online} onRetryCategories={loadCategories} onClose={() => setShowGive(false)} />}
      {showForm && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink/50 p-4 dialog-overlay" onClick={() => setShowForm(false)}>
          <div className="w-full rounded-card border border-line bg-surface p-6 shadow-overlay max-w-3xl" role="dialog" aria-modal="true" aria-label={t('contributions.newContribution')} onClick={(e) => e.stopPropagation()}>
            <h3>{t('contributions.newContribution')}</h3>
            <form onSubmit={handleSubmit} className="space-y-4">
              <div className="grid gap-4 sm:grid-cols-2">
                <div className="flex flex-col gap-1.5"><label>{t('contributions.member')} <span className="text-danger">*</span></label><input value={form.contributorName} onChange={(e) => setForm({ ...form, contributorName: e.target.value })} /></div>
                <div className="flex flex-col gap-1.5"><label>{t('contributions.amount')} <span className="text-danger">*</span></label><input type="number" step="0.01" min="0" value={form.amount} onChange={(e) => setForm({ ...form, amount: e.target.value })} /></div>
              </div>
              <div className="grid gap-4 sm:grid-cols-2">
                <div className="flex flex-col gap-1.5"><label>{t('contributions.currency')}</label><select value={form.currency} onChange={(e) => setForm({ ...form, currency: e.target.value })}>{currencies.map((c) => <option key={c} value={c}>{t(`contributions.${c.toLowerCase()}`)}</option>)}</select></div>
                <div className="flex flex-col gap-1.5"><label>{t('contributions.type')}</label><select value={form.type} onChange={(e) => setForm({ ...form, type: e.target.value })}>{contributionTypes.map((ct) => <option key={ct} value={ct}>{t(`contributions.${ct}`)}</option>)}</select></div>
              </div>
              <div className="flex flex-col gap-1.5"><label>{t('contributions.notes')}</label><textarea value={form.notes} onChange={(e) => setForm({ ...form, notes: e.target.value })} rows={3} /></div>
              <div className="mt-6 flex justify-end gap-2">
                <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={() => setShowForm(false)}>{t('common.cancel')}</button>
                <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" disabled={recordMut.isPending}>{recordMut.isPending ? t('common.loading') : t('common.save')}</button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  )
}
