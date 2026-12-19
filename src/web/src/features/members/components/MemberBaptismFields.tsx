import { PlusIcon } from '../../../components/icons'
import type { MemberFieldErrors, MemberFormData } from '../types'

export interface BaptismFieldsProps {
  form: MemberFormData
  setForm: React.Dispatch<React.SetStateAction<MemberFormData>>
  t: (key: string) => string
  fieldErrors?: MemberFieldErrors
  clearFieldError?: (field: keyof MemberFormData) => void
}

const inputCls = 'w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input'

interface BaptismFieldProps {
  id: string
  label: string
  value: string
  error?: string
  type?: string
  onChange: (value: string) => void
}

function BaptismField({ id, label, value, error, type, onChange }: BaptismFieldProps) {
  return (
    <div className="flex flex-col gap-1.5 mf-field">
      <label className="text-sm font-medium text-ink mf-label" htmlFor={id}>{label} <span className="text-danger">*</span></label>
      <input
        id={id}
        className={inputCls}
        type={type}
        value={value}
        aria-invalid={error ? 'true' : undefined}
        aria-describedby={error ? `${id}-error` : undefined}
        onChange={(e) => onChange(e.target.value)}
      />
      {error && <p id={`${id}-error`} role="alert" className="text-xs font-medium text-danger">{error}</p>}
    </div>
  )
}

interface BaptismDetailsProps {
  form: MemberFormData
  fieldErrors: MemberFieldErrors
  setField: (field: keyof MemberFormData, value: string) => void
}

function BaptismDetails({ form, fieldErrors, setField }: BaptismDetailsProps) {
  return (
    <div className="mt-4">
      <h4 className="text-base font-semibold text-ink text-caption!">Baptism Details</h4>
      <div className="grid gap-4 sm:grid-cols-2">
        <BaptismField id="member-serial-number" label="Serial Number" type="number" value={form.serialNumber} error={fieldErrors.serialNumber} onChange={(v) => setField('serialNumber', v)} />
        <BaptismField id="member-baptism-date" label="Date of Baptism" type="date" value={form.dateOfBaptism} error={fieldErrors.dateOfBaptism} onChange={(v) => setField('dateOfBaptism', v)} />
        <BaptismField id="member-worship-center" label="Worship Center" value={form.worshipCenter} error={fieldErrors.worshipCenter} onChange={(v) => setField('worshipCenter', v)} />
        <BaptismField id="member-bible-verse" label="Bible Verse" value={form.bibleVerse} error={fieldErrors.bibleVerse} onChange={(v) => setField('bibleVerse', v)} />
        <BaptismField id="member-baptised-by" label="Baptised By" value={form.baptisedBy} error={fieldErrors.baptisedBy} onChange={(v) => setField('baptisedBy', v)} />
        <div className="flex flex-col gap-1.5 mf-field sm:col-span-2">
          <label className="text-sm font-medium text-ink mf-label" htmlFor="member-remark">Remark</label>
          <textarea id="member-remark" className={inputCls} rows={2} value={form.remark} onChange={(e) => setField('remark', e.target.value)} />
        </div>
      </div>
    </div>
  )
}

/** Baptism toggle and conditional baptism-detail fields. */
export function MemberBaptismFields({ form, setForm, t, fieldErrors = {}, clearFieldError }: BaptismFieldsProps) {
  const setField = (field: keyof MemberFormData, value: string) => {
    setForm({ ...form, [field]: value })
    clearFieldError?.(field)
  }
  return (
    <div className="space-y-4 rounded-card border border-line bg-surface p-5 shadow-card">
      <h4 className="text-base font-semibold text-ink"><PlusIcon size={14} /> Baptism</h4>
      <label className="flex min-h-[44px] cursor-pointer items-center gap-3">
        <button type="button" role="switch" aria-checked={form.isBaptised} aria-label={t('members.baptised')} onClick={() => setForm({ ...form, isBaptised: !form.isBaptised })} className={`inline-flex h-6 w-11 shrink-0 items-center rounded-pill px-1 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 ${form.isBaptised ? 'bg-accent' : 'bg-line-strong'}`}>
          <span aria-hidden="true" className={`inline-block h-4 w-4 rounded-full bg-white transition-transform ${form.isBaptised ? 'translate-x-5' : 'translate-x-0'}`} />
        </button>
        <span className="flex min-w-0 flex-col">
          <span className="text-sm font-medium text-ink">Baptised</span>
          <span className="text-xs text-ink">{form.isBaptised ? 'Communicant Member' : 'Non-Communicant Member'}</span>
        </span>
      </label>
      {form.isBaptised && <BaptismDetails form={form} fieldErrors={fieldErrors} setField={setField} />}
    </div>
  )
}
