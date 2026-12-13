import { useState } from 'react'
import { showSuccessToast, showErrorToast } from '../shared/utils/swal'
import { useModalFocus, type PositionKey } from './useChurchDetail'
import { CollapsibleCard, SearchableTable, type Column, type Action } from './ChurchDetailAdminTable'
import { inputCls, primaryBtn, ghostBtn } from './ChurchDetailAssignModal'
import { CheckIcon, EditIcon, EyeIcon, ShieldIcon, TrashIcon } from '../components/icons'
import type { Church, Person, PositionHolder } from '../services/api'

// Workspace summary header. Borderless by design: the outer
// workspace carries no container border, inner cards keep theirs.
export default function ChurchDetailSummary({ church, adminName, memberCount, subCount }: { church: Church; adminName: string | null; memberCount: number; subCount: number }) {
  const parent = church.parentChurch ? church.parentChurch.name : church.parentChurchId ? `#${church.parentChurchId}` : '—'
  return (
    <div className="w-full min-w-0 max-w-full rounded-card bg-surface p-6 shadow-card cd-hero cd-summary">
      <div className="flex flex-wrap items-start justify-between gap-4 cd-hero-top">
        <h1 className="text-xl font-semibold text-ink cd-hero-title">{church.name}</h1>
        <span className="inline-flex items-center rounded-pill bg-info-surface px-2.5 py-0.5 text-xs font-semibold text-info cd-hero-badge">#{church.id}</span>
        {adminName && (
          <span className="inline-flex items-center rounded-pill bg-warning-surface px-2.5 py-0.5 text-xs font-semibold text-warning cd-hero-admin-badge">
            <ShieldIcon filled size={11} />
            Admin: {adminName}
          </span>
        )}
      </div>
      <p className="text-sm text-ink-secondary cd-hero-address">{church.address}</p>
      <div className="mt-4 grid min-w-0 max-w-full gap-3 sm:grid-cols-2 lg:grid-cols-4 cd-hero-meta">
        <div className="flex flex-col gap-1 rounded-md bg-surface-muted px-3 py-2 cd-hero-meta-item">
          <span className="text-label font-semibold uppercase tracking-wide text-ink-muted cd-hero-meta-label">Parent Church</span>
          <span className="text-sm font-medium text-ink cd-hero-meta-value">{parent}</span>
        </div>
        <div className="flex flex-col gap-1 rounded-md bg-surface-muted px-3 py-2 cd-hero-meta-item">
          <span className="text-label font-semibold uppercase tracking-wide text-ink-muted cd-hero-meta-label">Members</span>
          <span className="text-sm font-medium text-ink cd-hero-meta-value">{memberCount}</span>
        </div>
        <div className="flex flex-col gap-1 rounded-md bg-surface-muted px-3 py-2 cd-hero-meta-item">
          <span className="text-label font-semibold uppercase tracking-wide text-ink-muted cd-hero-meta-label">Sub Churches</span>
          <span className="text-sm font-medium text-ink cd-hero-meta-value">{subCount}</span>
        </div>
      </div>
    </div>
  )
}
export const positionCols: Column<PositionHolder>[] = [
  { key: 'name', header: 'Name' },
  { key: 'phoneNumber', header: 'Phone' },
  { key: 'email', header: 'Email' },
]
export function positionActions(onEdit: (h: PositionHolder) => void, onRemove: (h: PositionHolder) => void): Action<PositionHolder>[] {
  return [
    { label: 'Edit', icon: <EditIcon size={15} />, onClick: onEdit },
    { label: 'Remove', icon: <TrashIcon size={15} />, onClick: onRemove },
  ]
}
export function PositionTables({ church, visible, onAdd, onEdit, onRemove }: {
  church: Church
  visible: readonly PositionKey[]
  onAdd: (key: PositionKey) => void
  onEdit: (key: PositionKey, holder: PositionHolder) => void
  onRemove: (key: PositionKey, holder: PositionHolder) => void
}) {
  return (
    <>
      {visible.map((key) => (
        <CollapsibleCard key={key} title={key.charAt(0).toUpperCase() + key.slice(1)} count={church[key]?.length ?? 0} onAdd={() => onAdd(key)}>
          <SearchableTable
            data={church[key] ?? []}
            columns={positionCols}
            searchKeys={['name', 'phoneNumber', 'email']}
            searchPlaceholder={`Search ${key}…`}
            emptyMessage={`No ${key.slice(0, -1)} assigned`}
            actions={positionActions((h) => onEdit(key, h), (h) => onRemove(key, h))}
          />
        </CollapsibleCard>
      ))}
    </>
  )
}
export function SubChurchesCard({ churches, onView }: { churches: Church[]; onView: (c: Church) => void }) {  return (
    <CollapsibleCard title="Sub Churches" count={churches.length}>
      <SearchableTable
        data={churches}
        columns={[{ key: 'id', header: '#' }, { key: 'name', header: 'Name' }, { key: 'address', header: 'Address' }]}
        searchKeys={['name', 'address']}
        searchPlaceholder="Search sub churches…"
        emptyMessage="No sub churches"
        actions={[{ label: 'View', icon: <EyeIcon size={16} />, onClick: onView }]}
      />
    </CollapsibleCard>
  )
}
export function MembersCard({ members, onView }: { members: Person[]; onView: (p: Person) => void }) {
  return (
    <CollapsibleCard title="Members" count={members.length}>
      <SearchableTable
        data={members}
        columns={[
          { key: 'name', header: 'Name', render: (p: Person) => (<span className="inline-flex items-center gap-2 font-medium"><span className="flex h-8 w-8 items-center justify-center rounded-full bg-accent/10 text-xs font-bold text-accent-strong">{p.firstName?.charAt(0)}{p.lastName?.charAt(0)}</span>{p.firstName} {p.lastName}</span>) },
          { key: 'emailAddress', header: 'Email', render: (p: Person) => p.emailAddress || '—' },
          { key: 'tel', header: 'Phone', render: (p: Person) => p.tel || '—' },
          { key: 'gender', header: 'Gender', render: (p: Person) => (<span className="text-xs text-ink-secondary">{p.gender}</span>) },
          { key: 'status', header: 'Status', render: (p: Person) => (<span className={`inline-flex items-center rounded-pill px-2.5 py-0.5 text-xs font-semibold ${(p.isBaptised ?? p.baptised) ? ' bg-success-surface text-success' : ' bg-surface-muted text-ink-muted'}`}>{(p.isBaptised ?? p.baptised) ? 'Communicant Member' : 'Non Communicant Member'}</span>) },
        ]}
        searchKeys={['firstName', 'lastName', 'emailAddress', 'tel']}
        searchPlaceholder="Search members…"
        emptyMessage="No members in this church"
        pageSize={10}
        actions={[{ label: 'View', icon: <EyeIcon size={16} />, onClick: onView }]}
      />
    </CollapsibleCard>
  )
}
function EditFields({ name, phone, email, onName, onPhone, onEmail }: { name: string; phone: string; email: string; onName: (v: string) => void; onPhone: (v: string) => void; onEmail: (v: string) => void }) {
  return (
    <>
      <div className={inputCls}>
        <label>Name <span className="text-danger">*</span></label>
        <input value={name} onChange={(e) => onName(e.target.value)} />
      </div>
      <div className={inputCls}>
        <label>Phone</label>
        <input type="tel" value={phone} onChange={(e) => onPhone(e.target.value)} />
      </div>
      <div className={inputCls}>
        <label>Email</label>
        <input type="email" value={email} onChange={(e) => onEmail(e.target.value)} />
      </div>
    </>
  )
}
async function submitEdit(holder: PositionHolder, name: string, phone: string, email: string, onSave: (u: PositionHolder) => Promise<void>, onClose: () => void, setSaving: (v: boolean) => void) {
  if (!name.trim()) {
    showErrorToast('Name is required')
    return
  }
  setSaving(true)
  try {
    await onSave({ ...holder, name: name.trim(), phoneNumber: phone || undefined, email: email || undefined })
    showSuccessToast('Updated')
    onClose()
  } catch (err) {
    showErrorToast(err instanceof Error ? err.message : 'Failed to update')
  } finally {
    setSaving(false)
  }
}
export function EditPositionModal({ holder, onSave, onClose }: { holder: PositionHolder; onSave: (updated: PositionHolder) => Promise<void>; onClose: () => void }) {
  const [name, setName] = useState(holder.name)
  const [phone, setPhone] = useState(holder.phoneNumber ?? '')
  const [email, setEmail] = useState(holder.email ?? '')
  const [saving, setSaving] = useState(false)
  const dialogRef = useModalFocus(onClose)
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink/50 p-4 dialog-overlay" onClick={onClose}>
      <div className="w-full max-w-lg rounded-card border border-line bg-surface p-6 shadow-overlay" role="dialog" aria-modal="true" aria-label={`Edit ${holder.name}`} tabIndex={-1} ref={dialogRef} onClick={(e) => e.stopPropagation()}>
        <h3>Edit {holder.name}</h3>
        <form onSubmit={(e) => { e.preventDefault(); submitEdit(holder, name, phone, email, onSave, onClose, setSaving) }} className="space-y-4">
          <EditFields name={name} phone={phone} email={email} onName={setName} onPhone={setPhone} onEmail={setEmail} />
          <div className="mt-6 flex justify-end gap-2">
            <button type="button" className={ghostBtn} onClick={onClose}>Cancel</button>
            <button type="submit" className={primaryBtn} disabled={saving}>
              {saving ? '…' : <><CheckIcon size={15} /> Save</>}
            </button>
          </div>
        </form>
      </div>
    </div>
  )
}
