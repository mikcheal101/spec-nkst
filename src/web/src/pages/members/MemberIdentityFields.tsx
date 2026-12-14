import { MailIcon, MapPinIcon, PhoneIcon, UserIcon } from '../../components/icons'
import type { MemberFieldErrors, MemberFormData } from './memberTypes'

export interface IdentityFieldsProps {
  form: MemberFormData
  fieldErrors: MemberFieldErrors
  setForm: React.Dispatch<React.SetStateAction<MemberFormData>>
  clearFieldError: (field: keyof MemberFormData) => void
  t: (key: string) => string
}

interface FieldDeps {
  form: MemberFormData
  setForm: React.Dispatch<React.SetStateAction<MemberFormData>>
  clearFieldError: (field: keyof MemberFormData) => void
  t: (key: string) => string
}

const inputCls = 'w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!'

/** Required-field mark. Email omits this mark to show it stays optional. */
function RequiredMark() {
  return <span className="text-danger" aria-hidden="true">*</span>
}

function FieldError({ errorId, message }: { errorId: string; message?: string }) {
  if (!message) return null
  return <p className="form-error text-xs font-medium text-danger" id={errorId} role="alert">{message}</p>
}

function FirstNameField({ form, fieldErrors, setForm, clearFieldError, t }: FieldDeps & { fieldErrors: MemberFieldErrors }) {
  return (
    <div className="flex flex-col gap-1.5 mf-field">
      <label className="text-sm font-medium text-ink mf-label" htmlFor="member-first-name">{t('members.firstName')} <RequiredMark /></label>
      <div className="relative">
        <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><UserIcon size={14} /></span>
        <input
          id="member-first-name"
          className={inputCls}
          value={form.firstName}
          onChange={(e) => { setForm({ ...form, firstName: e.target.value }); clearFieldError('firstName') }}
          aria-invalid={fieldErrors.firstName ? 'true' : undefined}
          aria-describedby={fieldErrors.firstName ? 'member-first-name-error' : undefined}
          required
        />
      </div>
      <FieldError errorId="member-first-name-error" message={fieldErrors.firstName} />
    </div>
  )
}

function LastNameField({ form, fieldErrors, setForm, clearFieldError, t }: FieldDeps & { fieldErrors: MemberFieldErrors }) {
  return (
    <div className="flex flex-col gap-1.5 mf-field">
      <label className="text-sm font-medium text-ink mf-label" htmlFor="member-last-name">{t('members.lastName')} <RequiredMark /></label>
      <div className="relative">
        <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><UserIcon size={14} /></span>
        <input
          id="member-last-name"
          className={inputCls}
          value={form.lastName}
          onChange={(e) => { setForm({ ...form, lastName: e.target.value }); clearFieldError('lastName') }}
          aria-invalid={fieldErrors.lastName ? 'true' : undefined}
          aria-describedby={fieldErrors.lastName ? 'member-last-name-error' : undefined}
          required
        />
      </div>
      <FieldError errorId="member-last-name-error" message={fieldErrors.lastName} />
    </div>
  )
}

function DetailFields({ form, setForm, t }: Omit<FieldDeps, 'clearFieldError'>) {
  return (
    <>
      <div className="flex flex-col gap-1.5 mf-field">
        <label className="text-sm font-medium text-ink mf-label" htmlFor="member-middle-name">Middle Name</label>
        <div className="relative">
          <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><UserIcon size={14} /></span>
          <input id="member-middle-name" className={inputCls} value={form.middleName} onChange={(e) => setForm({ ...form, middleName: e.target.value })} />
        </div>
      </div>
      <div className="flex flex-col gap-1.5 mf-field">
        <label className="text-sm font-medium text-ink mf-label" htmlFor="member-gender">{t('members.gender')}</label>
        <div className="relative">
          <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><UserIcon size={14} /></span>
          <select id="member-gender" className={inputCls} value={form.gender} onChange={(e) => setForm({ ...form, gender: e.target.value })}>
            <option value="Male">Male</option>
            <option value="Female">Female</option>
          </select>
        </div>
      </div>
      <div className="flex flex-col gap-1.5 mf-field sm:col-span-2">
        <label className="text-sm font-medium text-ink mf-label" htmlFor="member-address">Address</label>
        <div className="relative">
          <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><MapPinIcon size={13} /></span>
          <input id="member-address" className={inputCls} value={form.address} onChange={(e) => setForm({ ...form, address: e.target.value })} />
        </div>
      </div>
    </>
  )
}

function EmailField({ form, setForm, t }: Omit<FieldDeps, 'clearFieldError'>) {
  return (
    <div className="flex flex-col gap-1.5 mf-field">
      <label className="text-sm font-medium text-ink mf-label" htmlFor="member-email">{t('members.email')}</label>
      <div className="relative">
        <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><MailIcon size={13} /></span>
        <input id="member-email" className={inputCls} type="email" value={form.emailAddress} onChange={(e) => setForm({ ...form, emailAddress: e.target.value })} />
      </div>
    </div>
  )
}

function PhoneField({ form, fieldErrors, setForm, clearFieldError, t }: FieldDeps & { fieldErrors: MemberFieldErrors }) {
  return (
    <div className="flex flex-col gap-1.5 mf-field">
      <label className="text-sm font-medium text-ink mf-label" htmlFor="member-phone">{t('members.phone')} <RequiredMark /></label>
      <div className="relative">
        <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><PhoneIcon size={13} /></span>
        <input
          id="member-phone"
          className={inputCls}
          type="tel"
          value={form.tel}
          onChange={(e) => { setForm({ ...form, tel: e.target.value }); clearFieldError('tel') }}
          aria-invalid={fieldErrors.tel ? 'true' : undefined}
          aria-describedby={fieldErrors.tel ? 'member-phone-error' : undefined}
          aria-required="true"
          required
        />
      </div>
      <FieldError errorId="member-phone-error" message={fieldErrors.tel} />
    </div>
  )
}

/** Personal and contact sections of the member form. */
export function MemberIdentityFields({ form, fieldErrors, setForm, clearFieldError, t }: IdentityFieldsProps) {
  return (
    <>
      <div className="space-y-4 rounded-card border border-line bg-surface p-5 shadow-card">
        <h4 className="text-base font-semibold text-ink"><UserIcon size={14} /> Personal Information</h4>
        <div className="grid gap-4 sm:grid-cols-2">
          <FirstNameField form={form} fieldErrors={fieldErrors} setForm={setForm} clearFieldError={clearFieldError} t={t} />
          <LastNameField form={form} fieldErrors={fieldErrors} setForm={setForm} clearFieldError={clearFieldError} t={t} />
          <DetailFields form={form} setForm={setForm} t={t} />
        </div>
      </div>
      <div className="space-y-4 rounded-card border border-line bg-surface p-5 shadow-card">
        <h4 className="text-base font-semibold text-ink"><MailIcon size={13} /> Contact</h4>
        <div className="grid gap-4 sm:grid-cols-2">
          <EmailField form={form} setForm={setForm} t={t} />
          <PhoneField form={form} fieldErrors={fieldErrors} setForm={setForm} clearFieldError={clearFieldError} t={t} />
        </div>
      </div>
    </>
  )
}
