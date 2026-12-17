import type { FormEvent, ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import DataTable from '../../../shared/components/DataTable'
import { useCategoryGovernance } from '../hooks/useCategoryGovernance'
import type { AdminCategory } from '../logic/contributionsAdmin'
import { RecordsSection, TotalsSection } from './ContributionsAdminSections'
import { ReviewQueueSection } from './ReviewQueueSection'

/** T036: admin category governance. T042: Records + Totals composed below. */
export type { AdminCategory }

const TYPES: AdminCategory['type'][] = ['tithe', 'offering', 'custom-other']
const CURRENCIES: AdminCategory['currency'][] = ['NGN', 'USD']

type CategoryFormState = { name: string; type: AdminCategory['type']; currency: AdminCategory['currency'] }

function CategoryTypeCurrencyRow({ form, setForm }: { form: CategoryFormState; setForm: (f: CategoryFormState) => void }) {
  const { t } = useTranslation()
  return (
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
  )
}

function CategoryFormDialog({ form, setForm, saving, onClose, onSubmit }: {
  form: CategoryFormState
  setForm: (f: CategoryFormState) => void
  saving: boolean
  onClose: () => void
  onSubmit: (e: FormEvent) => void
}) {
  const { t } = useTranslation()
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink/50 p-4" onClick={onClose}>
      <div role="dialog" aria-modal="true" aria-label="New category" className="w-full max-w-lg rounded-card border border-line bg-surface p-6" onClick={(e) => e.stopPropagation()}>
        <h3 className="text-lg font-semibold">New category</h3>
        <form onSubmit={(e) => void onSubmit(e)} className="mt-4 space-y-4">
          <div className="flex flex-col gap-1.5">
            <label htmlFor="admin-category-name">Name <span aria-hidden="true">*</span></label>
            <input id="admin-category-name" value={form.name} minLength={2} maxLength={100} required onChange={(e) => setForm({ ...form, name: e.target.value })} />
          </div>
          <CategoryTypeCurrencyRow form={form} setForm={setForm} />
          <div className="flex justify-end gap-2">
            <button type="button" className="rounded-md border border-line-strong px-4 py-2 text-sm" onClick={onClose}>{t('common.cancel')}</button>
            <button type="submit" className="rounded-md bg-accent px-4 py-2 text-sm font-medium text-on-accent" disabled={saving}>{saving ? t('common.loading') : t('common.save')}</button>
          </div>
        </form>
      </div>
    </div>
  )
}

/** Category list + create + activate/deactivate. Extension point for T042. */
export function CategoryGovernanceSection() {
  const { t } = useTranslation()
  const { items, loading, error, denied, showForm, setShowForm, saving, actingId, form, setForm, load, handleCreate, setActive } = useCategoryGovernance()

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
      {showForm && <CategoryFormDialog form={form} setForm={setForm} saving={saving} onClose={() => setShowForm(false)} onSubmit={handleCreate} />}
    </section>
  )
}

export default function ContributionsAdmin({ auditTrail }: { auditTrail?: ReactNode }) {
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
      {auditTrail}
    </div>
  )
}
