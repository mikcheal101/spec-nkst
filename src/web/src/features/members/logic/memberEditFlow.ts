import toast from 'react-hot-toast'
import { getMemberApiErrorCode, getMemberChurchError, type Person } from '../../../services/api'
import type { MemberFieldErrors, MemberFormData } from '../types'
import { focusFirstInvalid, getBaptised } from './memberUtils'
import { buildContactPayload, contactPhoneError } from '../validation/memberContactSubmit'

export interface EditFlowDeps {
  editing: Person | null
  form: MemberFormData
  guard: React.MutableRefObject<boolean>
  setSubmitting: (v: boolean) => void
  setShowForm: (v: boolean) => void
  setFieldErrors: (v: MemberFieldErrors) => void
  setFormSummary: (v: string | null) => void
  setChurchError: (v: string | null) => void
  update: (id: Person['id'], data: Partial<Person>) => Promise<unknown>
  t: (key: string) => string
}

/** Edit submit with church-required guard. Returns after save or error. */
export async function submitMemberEdit(deps: EditFlowDeps): Promise<void> {
  if (!deps.editing) return
  if (!deps.form.churchId) {
    deps.setChurchError(deps.t('members.churchRequired'))
    document.getElementById('member-church-combobox')?.focus()
    return
  }
  // Share the create path's contact rules: a rejected edit blocks the update
  // and surfaces the same inline error instead of sending raw input.
  const phoneError = contactPhoneError(deps.form, {
    phoneRequired: deps.t('members.outcome.phoneRequired'),
    phoneInvalid: deps.t('members.outcome.phoneInvalid'),
  })
  if (phoneError) {
    deps.setFieldErrors({ tel: phoneError })
    deps.setFormSummary(deps.t('members.outcome.validationSummary'))
    focusFirstInvalid({ tel: phoneError })
    return
  }
  deps.guard.current = true
  deps.setSubmitting(true)
  try {
    const clearBaptism = getBaptised(deps.editing) && !deps.form.isBaptised
    await deps.update(deps.editing.id, buildContactPayload(deps.form, { clearBaptism }) as Partial<Person>)
    toast.success(deps.t('members.updateSuccess'))
    deps.setShowForm(false)
  } catch (err) {
    const churchFailure = getMemberChurchError(err)
    if (churchFailure) {
      deps.setChurchError(deps.t(churchFailure === 'INACTIVE' ? 'members.churchInactive' : 'members.churchRequired'))
      return
    }
    toast.error(err instanceof Error ? err.message : 'Operation failed')
  } finally {
    deps.guard.current = false
    deps.setSubmitting(false)
  }
}

export interface CreateErrorDeps {
  setChurchError: (v: string | null) => void
  t: (key: string) => string
}

/** Maps create failure codes to church errors or toasts. */
export function reportCreateError(err: unknown, deps: CreateErrorDeps): void {
  const code = getMemberApiErrorCode(err)
  const churchFailure = getMemberChurchError(err)
  if (churchFailure || code === 'MEMBER_CHURCH_REQUIRED') {
    deps.setChurchError(deps.t(churchFailure === 'INACTIVE' ? 'members.churchInactive' : 'members.churchRequired'))
    return
  }
  if (code === 'MEMBER_PHONE_CONFLICT') toast.error(deps.t('members.outcome.phoneConflict'))
  else if (code === 'USERNAME_ALREADY_EXISTS') toast.error(deps.t('members.outcome.usernameConflict'))
  else if (code === 'AUTH_SECURITY_STATE_REQUIRED') toast.error(deps.t('members.outcome.securityStateRequired'))
  else if (code === 'CREDENTIAL_PROVISIONING_FAILED') toast.error(deps.t('members.outcome.credentialProvisioningFailed'))
  else if ((err as { status?: number } | null)?.status === 403) toast.error(deps.t('members.outcome.notAuthorized'))
  else toast.error(deps.t('members.outcome.unexpected'))
}
