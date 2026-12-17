import {
  CheckIcon, FacebookBrandIcon, MailIcon, PhoneIcon, PlusIcon, UserIcon, XIcon,
} from '../../../components/icons'
import type { Church } from '../../../services/api'
import type { PersonEditFormState } from '../hooks/usePersonDetail'

export interface PersonDetailEditDialogProps {
  entityLabel: string
  editForm: PersonEditFormState
  setEditForm: (form: PersonEditFormState) => void
  churches: Church[]
  canPromoteToAdmin: boolean
  updatePending: boolean
  makeAdminPending: boolean
  onClose: () => void
  onSubmit: (e: React.FormEvent) => Promise<void>
  onMakeAdmin: () => Promise<void>
}

export function PersonDetailEditDialog(props: PersonDetailEditDialogProps) {
  const { entityLabel, editForm, setEditForm } = props
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink/60 p-4 backdrop-blur-sm mf-overlay" onClick={props.onClose}>
      <div className="flex max-h-dialog w-full min-w-0 max-w-3xl flex-col overflow-hidden rounded-card border border-line bg-surface shadow-overlay mf-dialog" role="dialog" aria-modal="true" aria-label={`Edit ${entityLabel}`} onClick={(e) => e.stopPropagation()}>
        <div className="flex items-start justify-between gap-4 border-b border-line px-6 py-4 mf-header">
          <div className="flex h-10 w-10 items-center justify-center rounded-lg bg-accent/10 text-accent-strong"><UserIcon size={14} /></div>
          <div className="text-sm text-ink-secondary">
            <h3 className="text-lg font-semibold text-ink">Edit {entityLabel}</h3>
            <p className="text-xs text-ink-muted">Update {entityLabel.toLowerCase()} information</p>
          </div>
          <button aria-label="Close" className="inline-flex h-8 w-8 items-center justify-center rounded-md text-ink-muted hover:bg-surface-muted hover:text-ink mf-close" onClick={props.onClose}><XIcon size={16} /></button>
        </div>
        <form className="mf-form flex min-h-0 flex-1 flex-col" onSubmit={props.onSubmit}>
          <div className="mf-body min-w-0 flex-1 overflow-y-auto px-6 py-5">
            <div className="space-y-4 rounded-card border border-line bg-surface p-5 shadow-card">
              <h4 className="text-base font-semibold text-ink"><UserIcon size={14} /> Personal Information</h4>
              <div className="grid gap-4 sm:grid-cols-2">
                <div className="flex flex-col gap-1.5 mf-field">
                  <label className="text-sm font-medium text-ink mf-label">First Name <span className="text-danger">*</span></label>
                  <div className="relative">
                    <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><UserIcon size={14} /></span>
                    <input className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!"  value={editForm.firstName} onChange={(e) => setEditForm({ ...editForm, firstName: e.target.value })} required />
                  </div>
                </div>
                <div className="flex flex-col gap-1.5 mf-field">
                  <label className="text-sm font-medium text-ink mf-label">Last Name <span className="text-danger">*</span></label>
                  <div className="relative">
                    <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><UserIcon size={14} /></span>
                    <input className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!"  value={editForm.lastName} onChange={(e) => setEditForm({ ...editForm, lastName: e.target.value })} required />
                  </div>
                </div>
                <div className="flex flex-col gap-1.5 mf-field">
                  <label className="text-sm font-medium text-ink mf-label">Gender</label>
                  <div className="relative">
                    <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><UserIcon size={14} /></span>
                    <select className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!"  value={editForm.gender} onChange={(e) => setEditForm({ ...editForm, gender: e.target.value })}>
                      <option value="Male">Male</option>
                      <option value="Female">Female</option>
                    </select>
                  </div>
                </div>
              </div>
            </div>
            <div className="space-y-4 rounded-card border border-line bg-surface p-5 shadow-card">
              <h4 className="text-base font-semibold text-ink"><MailIcon size={14} /> Contact</h4>
              <div className="grid gap-4 sm:grid-cols-2">
                <div className="flex flex-col gap-1.5 mf-field">
                  <label className="text-sm font-medium text-ink mf-label">Email</label>
                  <div className="relative">
                    <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><MailIcon size={14} /></span>
                    <input className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!"  type="email" value={editForm.emailAddress} disabled />
                  </div>
                </div>
                <div className="flex flex-col gap-1.5 mf-field">
                  <label className="text-sm font-medium text-ink mf-label">Phone <span className="text-danger">*</span></label>
                  <div className="relative">
                    <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><PhoneIcon size={14} /></span>
                    <input className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!"  type="tel" value={editForm.tel} disabled />
                  </div>
                </div>
                <div className="flex flex-col gap-1.5 mf-field sm:col-span-2">
                </div>
              </div>
            </div>
            <div className="space-y-4 rounded-card border border-line bg-surface p-5 shadow-card">
              <h4 className="text-base font-semibold text-ink"><FacebookBrandIcon size={14} /> Church</h4>
              <div className="grid gap-4 sm:grid-cols-2">
                <div className="flex flex-col gap-1.5 mf-field sm:col-span-2">
                  <label className="text-sm font-medium text-ink mf-label">Church</label>
                  <div className="relative">
                    <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><FacebookBrandIcon size={14} /></span>
                    <select className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!"  value={editForm.churchId} onChange={(e) => setEditForm({ ...editForm, churchId: e.target.value })}>
                      <option value="">Select a church</option>
                      {props.churches.map((c) => (
                        <option key={c.id} value={c.id}>{c.name}</option>
                      ))}
                    </select>
                  </div>
                </div>
                {props.canPromoteToAdmin && (
                  <div className="flex flex-col gap-1.5 mf-field sm:col-span-2">
                    <button
                      type="button"
                      className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted px-3 py-1.5 text-xs w-full! justify-center!"

                      disabled={props.makeAdminPending}
                      onClick={props.onMakeAdmin}
                    >
                      {props.makeAdminPending ? 'Setting admin...' : 'Make Church Admin'}
                    </button>
                  </div>
                )}
              </div>
            </div>
            <div className="space-y-4 rounded-card border border-line bg-surface p-5 shadow-card">
              <h4 className="text-base font-semibold text-ink"><PlusIcon size={14} /> Baptism</h4>
              <div className="flex items-start justify-between gap-4">
                <label className="relative inline-flex h-6 w-11 shrink-0 items-center rounded-pill bg-line-strong">
                  <input type="checkbox" checked={editForm.isBaptised} onChange={(e) => setEditForm({ ...editForm, isBaptised: e.target.checked })} />
                  <span className="mf-toggle-slider inline-block h-4 w-4 translate-x-1 rounded-full bg-white transition-transform" />
                </label>
                <span className="text-sm font-medium text-ink">Baptised</span>
                <span className="text-xs text-ink-muted">{editForm.isBaptised ? 'Communicant Member' : 'Non-Communicant Member'}</span>
              </div>
              {editForm.isBaptised && (
                <div className="mt-4">
                  <h4 className="text-base font-semibold text-ink text-caption!" >Baptism Details</h4>
                  <div className="grid gap-4 sm:grid-cols-2">
                    <div className="flex flex-col gap-1.5 mf-field">
                      <label className="text-sm font-medium text-ink mf-label">Serial Number <span className="text-danger">*</span></label>
                      <input className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input" type="number" value={editForm.serialNumber} onChange={(e) => setEditForm({ ...editForm, serialNumber: e.target.value })} />
                    </div>
                    <div className="flex flex-col gap-1.5 mf-field">
                      <label className="text-sm font-medium text-ink mf-label">Date of Baptism <span className="text-danger">*</span></label>
                      <input className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input" type="date" value={editForm.dateOfBaptism} onChange={(e) => setEditForm({ ...editForm, dateOfBaptism: e.target.value })} />
                    </div>
                    <div className="flex flex-col gap-1.5 mf-field">
                      <label className="text-sm font-medium text-ink mf-label">Worship Center <span className="text-danger">*</span></label>
                      <input className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input" value={editForm.worshipCenter} onChange={(e) => setEditForm({ ...editForm, worshipCenter: e.target.value })} />
                    </div>
                    <div className="flex flex-col gap-1.5 mf-field">
                      <label className="text-sm font-medium text-ink mf-label">Bible Verse <span className="text-danger">*</span></label>
                      <input className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input" value={editForm.bibleVerse} onChange={(e) => setEditForm({ ...editForm, bibleVerse: e.target.value })} />
                    </div>
                    <div className="flex flex-col gap-1.5 mf-field">
                      <label className="text-sm font-medium text-ink mf-label">Baptised By <span className="text-danger">*</span></label>
                      <input className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input" value={editForm.baptisedBy} onChange={(e) => setEditForm({ ...editForm, baptisedBy: e.target.value })} />
                    </div>
                    <div className="flex flex-col gap-1.5 mf-field sm:col-span-2">
                      <label className="text-sm font-medium text-ink mf-label">Remark</label>
                      <textarea className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input" rows={2} value={editForm.remark} onChange={(e) => setEditForm({ ...editForm, remark: e.target.value })} />
                    </div>
                  </div>
                </div>
              )}
            </div>
          </div>
          <div className="flex items-center justify-end gap-2 border-t border-line px-6 py-4 mf-footer">
            <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium mf-btn border-line-strong bg-surface text-ink-secondary hover:bg-surface-muted mf-btn-cancel" onClick={props.onClose}><XIcon size={13} /> Cancel</button>
            <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium mf-btn bg-accent text-on-accent hover:bg-accent-hover mf-btn-save" disabled={props.updatePending}>
              {props.updatePending && <span className="inline-block h-4 w-4 animate-spin rounded-full border-2 border-current border-t-transparent mf-spinner" />}
              {props.updatePending ? 'Saving...' : <><CheckIcon size={14} /> Save Changes</>}
            </button>
          </div>
        </form>
      </div>
    </div>
  )
}
