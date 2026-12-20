import { normalizeEmailToNull } from '../../../shared/emailNormalize'
import { isValidPhone } from '../../../shared/phoneValidation'
import { buildMemberPayload, validateCreateForm, type CreateFormMessages } from '../logic/memberUtils'
import type { MemberFieldErrors, MemberFormData } from '../types'

export interface ContactFormMessages extends CreateFormMessages {
  phoneInvalid: string
}

/** Phone rule for create: required, then 7 to 15 digits with optional plus. */
export function contactPhoneError(
  form: MemberFormData,
  msg: Pick<ContactFormMessages, 'phoneRequired' | 'phoneInvalid'>,
): string | null {
  if (!form.tel.trim()) return msg.phoneRequired
  if (!isValidPhone(form.tel)) return msg.phoneInvalid
  return null
}

/** Create validation with the shared phone rule applied. */
export function validateCreateWithContact(
  form: MemberFormData,
  msg: ContactFormMessages,
): MemberFieldErrors {
  const errors = validateCreateForm(form, msg)
  const phoneError = contactPhoneError(form, msg)
  if (phoneError) errors.tel = phoneError
  return errors
}

/** Create payload with shared contact normalization. Blank email becomes null. */
export function buildContactPayload(
  form: MemberFormData,
  opts?: { clearBaptism?: boolean },
): Record<string, unknown> {
  const payload = buildMemberPayload({ ...form, tel: form.tel.trim() }, opts)
  payload.emailAddress = normalizeEmailToNull(form.emailAddress)
  return payload
}
