import { PlusIcon } from '../../../components/icons'
import type { MemberFieldErrors } from '../types'
import type { PersonEditFormState } from '../logic/personEdit'

export interface PersonDetailEditBaptismProps {
  editForm: PersonEditFormState
  setEditForm: (form: PersonEditFormState) => void
  fieldErrors: MemberFieldErrors
}

const inputCls = 'w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input'

interface EditFieldProps {
  id: string
  label: string
  error?: string
  children: React.ReactNode
}

function EditField({ id, label, error, children }: EditFieldProps) {
  return (
    <div className="flex flex-col gap-1.5 mf-field">
      <label className="text-sm font-medium text-ink mf-label" htmlFor={id}>{label} <span className="text-danger">*</span></label>
      {children}
      {error && <p id={`${id}-error`} role="alert" className="text-xs font-medium text-danger">{error}</p>}
    </div>
  )
}

function BaptismFields({ editForm, setEditForm, fieldErrors }: PersonDetailEditBaptismProps) {
  const set = (patch: Partial<PersonEditFormState>) => setEditForm({ ...editForm, ...patch })
  const describedBy = (field: keyof MemberFieldErrors, id: string) => fieldErrors[field] ? `${id}-error` : undefined
  return (
    <div className="grid gap-4 sm:grid-cols-2">
      <EditField id="member-serial-number" label="Serial Number" error={fieldErrors.serialNumber}>
        <input id="member-serial-number" className={inputCls} type="number" value={editForm.serialNumber}
          aria-invalid={fieldErrors.serialNumber ? 'true' : undefined} aria-describedby={describedBy('serialNumber', 'member-serial-number')}
          onChange={(e) => set({ serialNumber: e.target.value })} />
      </EditField>
      <EditField id="member-baptism-date" label="Date of Baptism" error={fieldErrors.dateOfBaptism}>
        <input id="member-baptism-date" className={inputCls} type="date" value={editForm.dateOfBaptism}
          aria-invalid={fieldErrors.dateOfBaptism ? 'true' : undefined} aria-describedby={describedBy('dateOfBaptism', 'member-baptism-date')}
          onChange={(e) => set({ dateOfBaptism: e.target.value })} />
      </EditField>
      <EditField id="member-worship-center" label="Worship Center" error={fieldErrors.worshipCenter}>
        <input id="member-worship-center" className={inputCls} value={editForm.worshipCenter}
          aria-invalid={fieldErrors.worshipCenter ? 'true' : undefined} aria-describedby={describedBy('worshipCenter', 'member-worship-center')}
          onChange={(e) => set({ worshipCenter: e.target.value })} />
      </EditField>
      <EditField id="member-bible-verse" label="Bible Verse" error={fieldErrors.bibleVerse}>
        <input id="member-bible-verse" className={inputCls} value={editForm.bibleVerse}
          aria-invalid={fieldErrors.bibleVerse ? 'true' : undefined} aria-describedby={describedBy('bibleVerse', 'member-bible-verse')}
          onChange={(e) => set({ bibleVerse: e.target.value })} />
      </EditField>
      <EditField id="member-baptised-by" label="Baptised By" error={fieldErrors.baptisedBy}>
        <input id="member-baptised-by" className={inputCls} value={editForm.baptisedBy}
          aria-invalid={fieldErrors.baptisedBy ? 'true' : undefined} aria-describedby={describedBy('baptisedBy', 'member-baptised-by')}
          onChange={(e) => set({ baptisedBy: e.target.value })} />
      </EditField>
      <div className="flex flex-col gap-1.5 mf-field sm:col-span-2">
        <label className="text-sm font-medium text-ink mf-label" htmlFor="member-baptism-remark">Remark</label>
        <textarea id="member-baptism-remark" className={inputCls} rows={2} value={editForm.remark} onChange={(e) => set({ remark: e.target.value })} />
      </div>
    </div>
  )
}

/** Baptism toggle and detail fields of the person-detail edit dialog. */
export function PersonDetailEditBaptism(props: PersonDetailEditBaptismProps) {
  const { editForm, setEditForm } = props
  return (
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
        <>
          <h4 className="text-base font-semibold text-ink text-caption!">Baptism Details</h4>
          <BaptismFields {...props} />
        </>
      )}
    </div>
  )
}
