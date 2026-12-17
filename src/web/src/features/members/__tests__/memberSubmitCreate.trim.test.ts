import { beforeEach, describe, expect, it, vi } from 'vitest'

import { emptyMemberForm } from '../types'
import { runCreateGuardedFlow, type SubmitFilterState } from '../logic/memberSubmitCreate'
import { findExistingMemberByPhone } from '../api/memberLookup'

vi.mock('react-hot-toast', () => ({ default: { success: vi.fn(), error: vi.fn() } }))
vi.mock('../api/memberLookup', () => ({ findExistingMemberByPhone: vi.fn().mockResolvedValue(null) }))

const lookup = vi.mocked(findExistingMemberByPhone)

function filterState(): SubmitFilterState {
  return { query: '', position: '', genderFilter: '', statusFilter: '', sort: '', page: 0 }
}

function handlers() {
  return {
    setShowForm: vi.fn(),
    setFieldErrors: vi.fn(),
    setFormSummary: vi.fn(),
    setChurchError: vi.fn(),
    setCredential: vi.fn(),
    setRetryFeedback: vi.fn(),
    setOutcome: vi.fn(),
    setHiddenMemberName: vi.fn(),
    setSubmitting: vi.fn(),
    refetch: undefined,
    t: (key: string) => key,
  }
}

describe('member submit phone trimming before lookup', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('trims the phone before the timed-out-create reconcile lookup', async () => {
    const create = vi.fn().mockRejectedValue(new Error('request timeout'))
    await runCreateGuardedFlow({
      form: { ...emptyMemberForm, tel: '  08012345678  ', churchId: '1' },
      filterState: filterState(),
      guard: { current: false },
      reconcileBeforeRetryRef: { current: false },
      create,
      handlers: handlers(),
    })
    expect(lookup).toHaveBeenCalledWith('08012345678', '1')
  })

  it('trims the phone before the pre-retry reconcile lookup', async () => {
    const create = vi.fn().mockResolvedValue({ firstName: 'Ada', lastName: 'L', credentialStatus: 'PENDING' })
    await runCreateGuardedFlow({
      form: { ...emptyMemberForm, tel: '\t08012345678\n', churchId: '1' },
      filterState: filterState(),
      guard: { current: false },
      reconcileBeforeRetryRef: { current: true },
      create,
      handlers: handlers(),
    })
    expect(lookup).toHaveBeenCalledWith('08012345678', '1')
    expect(create).toHaveBeenCalled()
  })
})
