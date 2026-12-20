import type { Church, MemberCreateResponse, OneTimeCredential, Person } from '../../services/api'

export type { Church, OneTimeCredential, Person }

export interface MemberFormData {
  firstName: string
  lastName: string
  middleName: string
  emailAddress: string
  tel: string
  gender: string
  address: string
  isBaptised: boolean
  churchId: string
  serialNumber: string
  dateOfBaptism: string
  worshipCenter: string
  bibleVerse: string
  baptisedBy: string
  remark: string
}

export const emptyMemberForm: MemberFormData = {
  firstName: '',
  lastName: '',
  middleName: '',
  emailAddress: '',
  tel: '',
  gender: 'Female',
  address: '',
  isBaptised: false,
  churchId: '',
  serialNumber: '',
  dateOfBaptism: '',
  worshipCenter: '',
  bibleVerse: '',
  baptisedBy: '',
  remark: '',
}

export type CreationOutcomeKind = 'ISSUED' | 'PENDING' | 'FAILED'

export interface CreationOutcome {
  member: MemberCreateResponse
  name: string
  kind: CreationOutcomeKind
}

export type MemberFieldErrors = Partial<Record<keyof MemberFormData, string>>

export const MEMBER_PAGE_SIZE = 12

export const FIELD_ORDER: Array<keyof MemberFormData> = [
  'firstName', 'lastName', 'tel', 'churchId',
  'serialNumber', 'dateOfBaptism', 'worshipCenter', 'bibleVerse', 'baptisedBy',
]

export const FIELD_ELEMENT_IDS: Partial<Record<keyof MemberFormData, string>> = {
  firstName: 'member-first-name',
  lastName: 'member-last-name',
  tel: 'member-phone',
  churchId: 'member-church-combobox',
  serialNumber: 'member-serial-number',
  dateOfBaptism: 'member-baptism-date',
  worshipCenter: 'member-worship-center',
  bibleVerse: 'member-bible-verse',
  baptisedBy: 'member-baptised-by',
}

export const FOCUSABLE_SELECTOR =
  'button:not([disabled]), a[href], input:not([disabled]), select:not([disabled]), ' +
  'textarea:not([disabled]), [tabindex]:not([tabindex="-1"])'

export const MEMBER_CHURCH_INPUT_ID = 'member-church-combobox'

export const NARROW_VIEWPORT_QUERY = '(max-width: 599px)'

export const GENDERS = ['', 'Male', 'Female'] as const
export const STATUSES = ['', 'Communicant', 'Non-communicant'] as const

export const SORTS: Array<{ value: string; label: string }> = [
  { value: '', label: 'Default' },
  { value: 'firstName,asc', label: 'Name A–Z' },
  { value: 'firstName,desc', label: 'Name Z–A' },
  { value: 'dateOfBirth,asc', label: 'Age ↑' },
  { value: 'dateOfBirth,desc', label: 'Age ↓' },
]

export const MEMBER_POSITIONS = ['', 'Pastor', 'Elder', 'Deacon']
