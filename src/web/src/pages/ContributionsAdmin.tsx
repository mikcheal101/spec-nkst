import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { showErrorToast, showSuccessToast } from '../shared/utils/swal'
import DataTable from '../shared/components/DataTable'
import { RecordsSection, TotalsSection } from './ContributionsAdminSections'
import { AuditTrailSection } from './AuditTrailSection'
import { ReviewQueueSection } from './ReviewQueueSection'

/** T036: admin category governance. T042: Records + Totals composed below. */
export type AdminCategory = {
  id: string
  name: string
  type: 'tithe' | 'offering' | 'custom-other'
  currency: 'NGN' | 'USD'
  active: boolean
}
const BASE = import.meta.env.VITE_CONTRIBUTION_API_URL || ''
const TYPES: AdminCategory['type'][] = ['tithe', 'offering', 'custom-other']
const CURRENCIES: AdminCategory['currency'][] = ['NGN', 'USD']
async function adminFetch(path: string, init?: RequestInit) {
  const token = localStorage.getItem('accessToken')
  // No-token short-circuit: never issue a bare unauthenticated admin call.
  if (!token) return { data: null as unknown, error: 'Sign in required.', status: 401 }
  const res = await fetch(`${BASE}/api/v1${path}`, { ...init,
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` } })
  const body = res.status === 204 ? null : await res.json().catch(() => null)
  const data = (body as Record<string, unknown>)?.data ?? body
  if (res.ok) return { data: data as unknown, error: null as string | null, status: res.status }
  const msg = (body as Record<string, unknown>)?.message as string
    || (body as Record<string, unknown>)?.error as string || `Request failed (${res.status})`
  return { data: null as unknown, error: msg, status: res.status }
}

/** Category list + create + activate/deactivate. Extension point for T042. */
export function CategoryGovernanceSection() {
  const { t } = useTranslation()
  const [items, setItems] = useState<AdminCategory[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [denied, setDenied] = useState(false)
  const [showForm, setShowForm] = useState(false)
  const [saving, setSaving] = useState(false)
  const [actingId, setActingId] = useState<string | null>(null)
  const [form, setForm] = useState({ name: '', type: 'tithe' as AdminCategory['type'], currency: 'NGN' as AdminCategory['currency'] })

  const load = useCallback(async () => {
    setLoading(true); setError(null); setDenied(false)
    try {
      const res = await adminFetch('/admin/categories')
      if (res.error) { if (res.status === 403) setDenied(true); else setError(res.error); return }
      setItems(Array.isArray(res.data) ? (res.data as AdminCategory[]) : [])
    } catch { setError(t('common.error')) } finally { setLoading(false) }
  }, [t])

  useEffect(() => { void load() }, [load])
  useEffect(() => {
    if (!showForm) return
    document.getElementById('admin-category-name')?.focus()
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') setShowForm(false) }
    document.addEventListener('keydown', onKey)
    return () => document.removeEventListener('keydown', onKey)
  }, [showForm])

  async function handleCreate(e: FormEvent) {
    e.preventDefault()
    const name = form.name.trim()
    if (name.length < 2 || name.length > 100) {
      showErrorToast('Name must be 2-100 characters')
      return
    }
    setSaving(true)
    try {
      const res = await adminFetch('/admin/categories', { method: 'POST', body: JSON.stringify({ ...form, name }) })
      if (res.error) {
        if (res.status === 403) setDenied(true)
        else showErrorToast(res.error)
        return
      }
      showSuccessToast(t('contributions.createSuccess'))
      setShowForm(false)
      setForm({ name: '', type: 'tithe', currency: 'NGN' })
      void load()
    } finally {
      setSaving(false)
    }
  }

  async function setActive(cat: AdminCategory, active: boolean) {
    setActingId(cat.id)
    try {
      const res = active
        ? await adminFetch(`/admin/categories/${encodeURIComponent(cat.id)}`, { method: 'PUT', body: JSON.stringify({ name: cat.name, type: cat.type, currency: cat.currency, active: true }) })
        : await adminFetch(`/admin/categories/${encodeURIComponent(cat.id)}`, { method: 'DELETE' })
      if (res.error) {
        if (res.status === 403) setDenied(true)
        else showErrorToast(res.error)
        return
      }
      showSuccessToast(t('contributions.createSuccess'))
      void load()
    } finally {
      setActingId(null)
    }
  }

  if (denied) {
    return <div role="alert" className="rounded-card border border-line bg-surface p-8 text-center text-sm text-ink-secondary">Access denied. Category governance requires a church admin role.</div>
  }
  return (
    <section aria-label="Contribution categories" className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-lg font-semibold text-ink">Categories</h2>
        <button className="rounded-md bg-accent px-4 py-2 text-sm font-medium text-on-accent" onClick={() => setShowForm(true)}>New category</button>
      </div>
      {error && <div role="alert" className="rounded-md border border-line bg-surface p-4 text-sm text-ink-secondary">{error} <button className="ml-2 underline" onClick={() => void load()}>Retry</button></div>}
      <DataTable
        columns={[
          { key: 'name', header: 'Name' },
          { key: 'type', header: t('contributions.type') },
          { key: 'currency', header: t('contributions.currency') },
          { key: 'active', header: 'Status', render: (r: AdminCategory) => (r.active ? 'Active' : 'Inactive') },
          { key: 'actions', header: 'Actions', render: (r: AdminCategory) => (
            <button className="rounded-md border border-line-strong px-3 py-1 text-xs" disabled={actingId === r.id} onClick={() => void setActive(r, !r.active)}>
              {r.active ? 'Deactivate' : 'Activate'}
            </button>
          ) },
        ]}
        data={items}
        loading={loading}
        emptyMessage="No categories yet"
      />
      {showForm && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink/50 p-4" onClick={() => setShowForm(false)}>
          <div role="dialog" aria-modal="true" aria-label="New category" className="w-full max-w-lg rounded-card border border-line bg-surface p-6" onClick={(e) => e.stopPropagation()}>
            <h3 className="text-lg font-semibold">New category</h3>
            <form onSubmit={(e) => void handleCreate(e)} className="mt-4 space-y-4">
              <div className="flex flex-col gap-1.5">
                <label htmlFor="admin-category-name">Name <span aria-hidden="true">*</span></label>
                <input id="admin-category-name" value={form.name} minLength={2} maxLength={100} required onChange={(e) => setForm({ ...form, name: e.target.value })} />
              </div>
              <div className="grid gap-4 sm:grid-cols-2">
                <div className="flex flex-col gap-1.5">
                  <label htmlFor="admin-category-type">{t('contributions.type')}</label>
                  <select id="admin-category-type" value={form.type} onChange={(e) => setForm({ ...form, type: e.target.value as AdminCategory['type'] })}>
                    {TYPES.map((ct) => <option key={ct} value={ct}>{ct}</option>)}
                  </select>
                </div>
                <div className="flex flex-col gap-1.5">
                  <label htmlFor="admin-category-currency">{t('contributions.currency')}</label>
                  <select id="admin-category-currency" value={form.currency} onChange={(e) => setForm({ ...form, currency: e.target.value as AdminCategory['currency'] })}>
                    {CURRENCIES.map((c) => <option key={c} value={c}>{c}</option>)}
                  </select>
                </div>
              </div>
              <div className="flex justify-end gap-2">
                <button type="button" className="rounded-md border border-line-strong px-4 py-2 text-sm" onClick={() => setShowForm(false)}>{t('common.cancel')}</button>
                <button type="submit" className="rounded-md bg-accent px-4 py-2 text-sm font-medium text-on-accent" disabled={saving}>{saving ? t('common.loading') : t('common.save')}</button>
              </div>
            </form>
          </div>
        </div>
      )}
    </section>
  )
}

export default function ContributionsAdmin() {
  const { t } = useTranslation()
  return (
    <div className="page space-y-6">
      <div>
        <h1 className="page-title text-2xl font-semibold text-ink">{t('contributions.title')}</h1>
        <p className="page-subtitle mt-1 text-sm text-ink-secondary">Govern contribution categories</p>
      </div>
      <CategoryGovernanceSection />
      <RecordsSection />
      <TotalsSection />
      <ReviewQueueSection />
      <AuditTrailSection />
    </div>
  )
}
