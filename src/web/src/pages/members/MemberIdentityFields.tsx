import { MailIcon, MapPinIcon, PhoneIcon, UserIcon } from '../../components/icons'
import type { MemberFieldErrors, MemberFormData } from './memberTypes'

export interface IdentityFieldsProps {
  form: MemberFormData
  fieldErrors: MemberFieldErrors
  setForm: React.Dispatch<React.SetStateAction<MemberFormData>>
  clearFieldError: (field: keyof MemberFormData) => void
  t: (key: string) => string
}

const inputCls = 'w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!'

/** Personal and contact sections of the member form. */
export function MemberIdentityFields({ form, fieldErrors, setForm, clearFieldError, t }: IdentityFieldsProps) {
  return (
    <>
      <div className="space-y-4 rounded-card border border-line bg-surface p-5 shadow-card">
        <h4 className="text-base font-semibold text-ink"><UserIcon size={14} /> Personal Information</h4>
        <div className="grid gap-4 sm:grid-cols-2">
          <div className="flex flex-col gap-1.5 mf-field">
            <label className="text-sm font-medium text-ink mf-label" htmlFor="member-first-name">{t('members.firstName')} <span className="text-danger">*</span></label>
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
            {fieldErrors.firstName && <p className="form-error text-xs font-medium text-danger" id="member-first-name-error" role="alert">{fieldErrors.firstName}</p>}
          </div>
          <div className="flex flex-col gap-1.5 mf-field">
            <label className="text-sm font-medium text-ink mf-label" htmlFor="member-last-name">{t('members.lastName')} <span className="text-danger">*</span></label>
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
            {fieldErrors.lastName && <p className="form-error text-xs font-medium text-danger" id="member-last-name-error" role="alert">{fieldErrors.lastName}</p>}
          </div>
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
        </div>
      </div>
      <div className="space-y-4 rounded-card border border-line bg-surface p-5 shadow-card">
        <h4 className="text-base font-semibold text-ink"><MailIcon size={13} /> Contact</h4>
        <div className="grid gap-4 sm:grid-cols-2">
          <div className="flex flex-col gap-1.5 mf-field">
            <label className="text-sm font-medium text-ink mf-label" htmlFor="member-email">{t('members.email')}</label>
            <div className="relative">
              <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><MailIcon size={13} /></span>
              <input id="member-email" className={inputCls} type="email" value={form.emailAddress} onChange={(e) => setForm({ ...form, emailAddress: e.target.value })} />
            </div>
          </div>
          <div className="flex flex-col gap-1.5 mf-field">
            <label className="text-sm font-medium text-ink mf-label" htmlFor="member-phone">{t('members.phone')}</label>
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
                required
              />
            </div>
            {fieldErrors.tel && <p className="form-error text-xs font-medium text-danger" id="member-phone-error" role="alert">{fieldErrors.tel}</p>}
          </div>
        </div>
      </div>
    </>
  )
}
