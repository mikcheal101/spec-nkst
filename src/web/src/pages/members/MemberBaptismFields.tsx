import { PlusIcon } from '../../components/icons'
import type { MemberFormData } from './memberTypes'

export interface BaptismFieldsProps {
  form: MemberFormData
  setForm: React.Dispatch<React.SetStateAction<MemberFormData>>
  t: (key: string) => string
}

const inputCls = 'w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input'

/** Baptism toggle and conditional baptism-detail fields. */
export function MemberBaptismFields({ form, setForm, t }: BaptismFieldsProps) {
  return (
    <div className="space-y-4 rounded-card border border-line bg-surface p-5 shadow-card">
      <h4 className="text-base font-semibold text-ink"><PlusIcon size={14} /> Baptism</h4>
      <label className="flex min-h-[44px] cursor-pointer items-center gap-3">
        <input type="checkbox" className="peer sr-only" aria-label={t('members.baptised')} checked={form.isBaptised} onChange={(e) => setForm({ ...form, isBaptised: e.target.checked })} />
        <span aria-hidden="true" className={`inline-flex h-6 w-11 shrink-0 items-center rounded-pill px-1 transition-colors peer-focus-visible:ring-2 peer-focus-visible:ring-accent peer-focus-visible:ring-offset-2 ${form.isBaptised ? 'bg-accent' : 'bg-line-strong'}`}>
          <span className={`inline-block h-4 w-4 rounded-full bg-white transition-transform ${form.isBaptised ? 'translate-x-5' : 'translate-x-0'}`} />
        </span>
        <span className="flex min-w-0 flex-col">
          <span className="text-sm font-medium text-ink">Baptised</span>
          <span className="text-xs text-ink-muted">{form.isBaptised ? 'Communicant Member' : 'Non-Communicant Member'}</span>
        </span>
      </label>
      {form.isBaptised && (
        <div className="mt-4">
          <h4 className="text-base font-semibold text-ink text-caption!" >Baptism Details</h4>
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="flex flex-col gap-1.5 mf-field">
              <label className="text-sm font-medium text-ink mf-label" htmlFor="member-serial-number">Serial Number <span className="text-danger">*</span></label>
              <input id="member-serial-number" className={inputCls} type="number" value={form.serialNumber} onChange={(e) => setForm({ ...form, serialNumber: e.target.value })} />
            </div>
            <div className="flex flex-col gap-1.5 mf-field">
              <label className="text-sm font-medium text-ink mf-label" htmlFor="member-baptism-date">Date of Baptism <span className="text-danger">*</span></label>
              <input id="member-baptism-date" className={inputCls} type="date" value={form.dateOfBaptism} onChange={(e) => setForm({ ...form, dateOfBaptism: e.target.value })} />
            </div>
            <div className="flex flex-col gap-1.5 mf-field">
              <label className="text-sm font-medium text-ink mf-label" htmlFor="member-worship-center">Worship Center <span className="text-danger">*</span></label>
              <input id="member-worship-center" className={inputCls} value={form.worshipCenter} onChange={(e) => setForm({ ...form, worshipCenter: e.target.value })} />
            </div>
            <div className="flex flex-col gap-1.5 mf-field">
              <label className="text-sm font-medium text-ink mf-label" htmlFor="member-bible-verse">Bible Verse <span className="text-danger">*</span></label>
              <input id="member-bible-verse" className={inputCls} value={form.bibleVerse} onChange={(e) => setForm({ ...form, bibleVerse: e.target.value })} />
            </div>
            <div className="flex flex-col gap-1.5 mf-field">
              <label className="text-sm font-medium text-ink mf-label" htmlFor="member-baptised-by">Baptised By <span className="text-danger">*</span></label>
              <input id="member-baptised-by" className={inputCls} value={form.baptisedBy} onChange={(e) => setForm({ ...form, baptisedBy: e.target.value })} />
            </div>
            <div className="flex flex-col gap-1.5 mf-field sm:col-span-2">
              <label className="text-sm font-medium text-ink mf-label" htmlFor="member-remark">Remark</label>
              <textarea id="member-remark" className={inputCls} rows={2} value={form.remark} onChange={(e) => setForm({ ...form, remark: e.target.value })} />
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
