import { describe, expect, it } from 'vitest'
import { BAPTISM_REQUIRED_MESSAGES, validateBaptismFields } from '../logic/memberUtils'
import { emptyMemberForm, type MemberFormData } from '../types'

const baptised: MemberFormData = {
  ...emptyMemberForm,
  isBaptised: true,
  serialNumber: '1',
  dateOfBaptism: '2020-01-01',
  worshipCenter: 'Hall',
  bibleVerse: 'John 3:16',
  baptisedBy: 'Pastor',
}

describe('validateBaptismFields', () => {
  it('requires nothing when the member is not baptised', () => {
    expect(validateBaptismFields({ ...emptyMemberForm, isBaptised: false }, BAPTISM_REQUIRED_MESSAGES)).toEqual({})
  })

  it('accepts a complete baptism record', () => {
    expect(validateBaptismFields(baptised, BAPTISM_REQUIRED_MESSAGES)).toEqual({})
  })

  it.each([
    ['serialNumber', BAPTISM_REQUIRED_MESSAGES.serialNumberRequired],
    ['dateOfBaptism', BAPTISM_REQUIRED_MESSAGES.dateOfBaptismRequired],
    ['worshipCenter', BAPTISM_REQUIRED_MESSAGES.worshipCenterRequired],
    ['bibleVerse', BAPTISM_REQUIRED_MESSAGES.bibleVerseRequired],
    ['baptisedBy', BAPTISM_REQUIRED_MESSAGES.baptisedByRequired],
  ] as const)('flags %s when blank', (field, message) => {
    expect(validateBaptismFields({ ...baptised, [field]: '' }, BAPTISM_REQUIRED_MESSAGES)[field]).toBe(message)
  })

  it('treats whitespace as blank', () => {
    const errors = validateBaptismFields({ ...baptised, worshipCenter: '   ' }, BAPTISM_REQUIRED_MESSAGES)
    expect(errors.worshipCenter).toBe(BAPTISM_REQUIRED_MESSAGES.worshipCenterRequired)
  })
})
