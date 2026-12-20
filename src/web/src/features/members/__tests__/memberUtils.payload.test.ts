import { describe, expect, it } from 'vitest'
import { buildMemberPayload } from '../logic/memberUtils'
import { emptyMemberForm, type MemberFormData } from '../types'

const BAPTISM_KEYS = ['serialNumber', 'dateOfBaptism', 'worshipCenter', 'bibleVerse', 'baptisedBy', 'remark']

function form(overrides: Partial<MemberFormData> = {}): MemberFormData {
  return { ...emptyMemberForm, firstName: 'Test', lastName: 'Person', tel: '08012345678', churchId: '1', ...overrides }
}

describe('buildMemberPayload baptism keys', () => {
  it('omits baptism keys when baptism is unchecked, even with stale field values', async () => {
    const payload = buildMemberPayload(form({ isBaptised: false, serialNumber: '101', dateOfBaptism: '2020-01-01' }))
    for (const key of BAPTISM_KEYS) expect(payload).not.toHaveProperty(key)
    expect(payload.isBaptised).toBe(false)
  })

  it('sends explicit nulls only when an edit clears baptism', async () => {
    const payload = buildMemberPayload(form({ isBaptised: false }), { clearBaptism: true })
    for (const key of BAPTISM_KEYS) expect(payload[key]).toBeNull()
  })

  it('sends nulls for empty baptism fields when baptised', async () => {
    const payload = buildMemberPayload(form({ isBaptised: true }))
    expect(payload.serialNumber).toBeNull()
    expect(payload.dateOfBaptism).toBeNull()
  })

  it('sends entered baptism values when baptised', async () => {
    const payload = buildMemberPayload(form({ isBaptised: true, serialNumber: '999', worshipCenter: 'Hall' }))
    expect(payload.serialNumber).toBe(999)
    expect(payload.worshipCenter).toBe('Hall')
  })
})
