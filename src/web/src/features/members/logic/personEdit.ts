import type { Person } from '../../../services/api'
import type { MemberFieldErrors } from '../types'
import { BAPTISM_REQUIRED_MESSAGES, validateBaptismFields } from './memberUtils'

export interface PersonEditFormState {
  firstName: string
  lastName: string
  middleName: string
  gender: string
  emailAddress: string
  tel: string
  isBaptised: boolean
  churchId: string
  serialNumber: string
  dateOfBaptism: string
  worshipCenter: string
  bibleVerse: string
  baptisedBy: string
  remark: string
}

export const emptyPersonEditForm: PersonEditFormState = {
  firstName: '', lastName: '', middleName: '', gender: 'Male',
  emailAddress: '', tel: '',
  isBaptised: false, churchId: '',
  serialNumber: '', dateOfBaptism: '', worshipCenter: '',
  bibleVerse: '', baptisedBy: '', remark: '',
}

/** Prefill the edit dialog from a person and its baptism record. */
export function editFormFromPerson(person: Person): PersonEditFormState {
  const rec = person.baptismRecord
  return {
    firstName: person.firstName,
    lastName: person.lastName,
    middleName: person.middleName || '',
    gender: person.gender || 'Male',
    emailAddress: person.emailAddress || person.email || '',
    tel: person.tel || person.phoneNumber || '',
    isBaptised: person.baptised ?? person.isBaptised ?? false,
    churchId: person.church?.id ? String(person.church.id) : '',
    serialNumber: rec?.serialNumber ? String(rec.serialNumber) : '',
    dateOfBaptism: rec?.dateOfBaptism || '',
    worshipCenter: rec?.worshipCenter || '',
    bibleVerse: rec?.bibleVerse || '',
    baptisedBy: rec?.baptizedBy || '',
    remark: rec?.remark || '',
  }
}

/** Required baptism details for the person-detail edit submit. */
export function validatePersonEdit(form: PersonEditFormState): MemberFieldErrors {
  return validateBaptismFields(form, BAPTISM_REQUIRED_MESSAGES)
}

/** Update payload; baptism details travel only while baptism is on. */
export function buildPersonEditPayload(form: PersonEditFormState): Record<string, unknown> {
  const payload: Record<string, unknown> = {
    firstName: form.firstName, lastName: form.lastName,
    middleName: form.middleName || null,
    gender: form.gender, isBaptised: form.isBaptised,
    churchId: form.churchId ? Number(form.churchId) : null,
  }
  if (form.isBaptised) {
    payload.serialNumber = form.serialNumber ? Number(form.serialNumber) : null
    payload.dateOfBaptism = form.dateOfBaptism || null
    payload.worshipCenter = form.worshipCenter || null
    payload.bibleVerse = form.bibleVerse || null
    payload.baptisedBy = form.baptisedBy || null
    payload.remark = form.remark || null
  }
  return payload
}
