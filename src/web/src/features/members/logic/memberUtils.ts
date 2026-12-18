import type { MemberCreateResponse, Person } from '../../../services/api'
import type { CreationOutcomeKind, MemberFieldErrors, MemberFormData } from '../types'
import { FIELD_ELEMENT_IDS, FIELD_ORDER } from '../types'

export function canonicalDigits(value: string | undefined): string {
  return (value ?? '').replace(/\D/g, '')
}

/** A lost/timed-out create must be reconciled before a retry can send another request. */
export function looksLikeTimedOutCreate(err: unknown): boolean {
  if (!err || typeof err !== 'object') return false
  const status = (err as { status?: number }).status
  const message = err instanceof Error ? err.message : String((err as { message?: unknown }).message ?? '')
  return status === undefined && /timeout|timed out|network|failed to fetch|abort|socket/i.test(message)
}

export function getBaptised(p: Person): boolean {
  return p.baptised ?? p.isBaptised ?? false
}

export function memberFullName(p: Pick<Person, 'firstName' | 'middleName' | 'lastName'>): string {
  return [p.firstName, p.middleName, p.lastName].filter(Boolean).join(' ')
}

export function memberInitials(firstName: string, lastName: string): string {
  return `${(firstName || '')[0] || ''}${(lastName || '')[0] || ''}`.toUpperCase()
}

export function creationKindFromStatus(status: MemberCreateResponse['credentialStatus']): CreationOutcomeKind {
  if (status === 'ISSUED') return 'ISSUED'
  return status === 'FAILED' ? 'FAILED' : 'PENDING'
}

export interface BaptismFormMessages {
  serialNumberRequired: string
  dateOfBaptismRequired: string
  worshipCenterRequired: string
  bibleVerseRequired: string
  baptisedByRequired: string
}

/** English fallbacks for the required baptism fields until translations land. */
export const BAPTISM_REQUIRED_MESSAGES: BaptismFormMessages = {
  serialNumberRequired: 'Serial number is required.',
  dateOfBaptismRequired: 'Date of baptism is required.',
  worshipCenterRequired: 'Worship center is required.',
  bibleVerseRequired: 'Bible verse is required.',
  baptisedByRequired: 'Baptised by is required.',
}

export type BaptismFields = Pick<MemberFormData,
  'isBaptised' | 'serialNumber' | 'dateOfBaptism' | 'worshipCenter' | 'bibleVerse' | 'baptisedBy'>

/** Required baptism details, checked only while the baptism switch is on. */
export function validateBaptismFields(form: BaptismFields, msg: BaptismFormMessages): MemberFieldErrors {
  const errors: MemberFieldErrors = {}
  if (!form.isBaptised) return errors
  if (!form.serialNumber.trim()) errors.serialNumber = msg.serialNumberRequired
  if (!form.dateOfBaptism) errors.dateOfBaptism = msg.dateOfBaptismRequired
  if (!form.worshipCenter.trim()) errors.worshipCenter = msg.worshipCenterRequired
  if (!form.bibleVerse.trim()) errors.bibleVerse = msg.bibleVerseRequired
  if (!form.baptisedBy.trim()) errors.baptisedBy = msg.baptisedByRequired
  return errors
}

export interface CreateFormMessages extends BaptismFormMessages {
  firstNameRequired: string
  lastNameRequired: string
  phoneRequired: string
  churchRequired: string
}

export function validateCreateForm(form: MemberFormData, msg: CreateFormMessages): MemberFieldErrors {
  const errors: MemberFieldErrors = {}
  if (!form.firstName.trim()) errors.firstName = msg.firstNameRequired
  if (!form.lastName.trim()) errors.lastName = msg.lastNameRequired
  if (!form.tel.trim()) errors.tel = msg.phoneRequired
  if (!form.churchId) errors.churchId = msg.churchRequired
  Object.assign(errors, validateBaptismFields(form, msg))
  return errors
}

export function buildMemberPayload(form: MemberFormData, opts?: { clearBaptism?: boolean }): Record<string, unknown> {
  const payload: Record<string, unknown> = {
    firstName: form.firstName,
    lastName: form.lastName,
    middleName: form.middleName || null,
    emailAddress: form.emailAddress,
    tel: form.tel,
    gender: form.gender,
    address: form.address,
    isBaptised: form.isBaptised,
    churchId: form.churchId ? Number(form.churchId) : null,
  }
  if (form.isBaptised) {
    payload.serialNumber = form.serialNumber ? Number(form.serialNumber) : null
    payload.dateOfBaptism = form.dateOfBaptism || null
    payload.worshipCenter = form.worshipCenter || null
    payload.bibleVerse = form.bibleVerse || null
    payload.baptisedBy = form.baptisedBy || null
    payload.remark = form.remark || null
  } else if (opts?.clearBaptism) {
    payload.serialNumber = null
    payload.dateOfBaptism = null
    payload.worshipCenter = null
    payload.bibleVerse = null
    payload.baptisedBy = null
    payload.remark = null
  }
  return payload
}

export function formFromPerson(p: Person): MemberFormData {
  const rec = p.baptismRecord
  return {
    firstName: p.firstName,
    lastName: p.lastName,
    middleName: p.middleName || '',
    emailAddress: p.emailAddress || '',
    tel: p.tel || '',
    gender: p.gender,
    address: p.address || '',
    isBaptised: getBaptised(p),
    churchId: p.church?.id ? String(p.church.id) : '',
    serialNumber: rec?.serialNumber ? String(rec.serialNumber) : '',
    dateOfBaptism: rec?.dateOfBaptism || '',
    worshipCenter: rec?.worshipCenter || '',
    bibleVerse: rec?.bibleVerse || '',
    baptisedBy: rec?.baptizedBy || '',
    remark: rec?.remark || '',
  }
}

export function focusFirstInvalid(errors: MemberFieldErrors): void {
  const field = FIELD_ORDER.find((candidate) => errors[candidate])
  if (!field) return
  const element = document.getElementById(FIELD_ELEMENT_IDS[field] ?? '')
  if (!element) return
  element.focus()
  element.scrollIntoView?.({ block: 'nearest' })
}

export function hasHiddenByActiveFilters(state: {
  query: string
  position: string
  genderFilter: string
  statusFilter: string
  sort: string
  page: number
}): boolean {
  return !!(state.query || state.position || state.genderFilter || state.statusFilter || state.sort || state.page > 0)
}

export function applyClientFilters(
  items: Person[],
  genderFilter: string,
  statusFilter: string,
): Person[] {
  let result = items
  if (genderFilter) {
    result = result.filter((p) => p.gender?.toLowerCase() === genderFilter.toLowerCase())
  }
  if (statusFilter) {
    const wantCommunicant = statusFilter === 'Communicant'
    result = result.filter((p) => (wantCommunicant ? getBaptised(p) : !getBaptised(p)))
  }
  return result
}

export function buildChurchAdminMap(items: Person[]): Map<number, boolean> {
  const map = new Map<number, boolean>()
  for (const p of items) {
    if (p.admin && p.church?.id) map.set(p.church.id, true)
  }
  return map
}
