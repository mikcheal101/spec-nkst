import toast from 'react-hot-toast'
import { getMemberApiErrorCode, type MemberCreateResponse, type OneTimeCredential, type Person } from '../../../services/api'
import type { CreationOutcome, CreationOutcomeKind, MemberFieldErrors, MemberFormData } from '../types'
import { findExistingMemberByPhone } from '../api/memberLookup'
import { reportCreateError } from './memberEditFlow'
import {
  creationKindFromStatus, focusFirstInvalid, hasHiddenByActiveFilters, looksLikeTimedOutCreate,
  BAPTISM_REQUIRED_MESSAGES,
} from './memberUtils'
import { buildContactPayload, validateCreateWithContact } from '../validation/memberContactSubmit'

/** Filter snapshot used to decide whether a recovered member is hidden. */
export interface SubmitFilterState {
  query: string
  position: string
  genderFilter: string
  statusFilter: string
  sort: string
  page: number
}

/** State setters and service callbacks owned by the `useMemberSubmit` hook. */
export interface CreateFlowHandlers {
  setShowForm: (v: boolean) => void
  setFieldErrors: (v: MemberFieldErrors) => void
  setFormSummary: (v: string | null) => void
  setChurchError: (v: string | null) => void
  setCredential: (v: OneTimeCredential | null) => void
  setRetryFeedback: (v: CreationOutcomeKind | null) => void
  setOutcome: (v: CreationOutcome | null) => void
  setHiddenMemberName: (v: string | null) => void
  setSubmitting: (v: boolean) => void
  refetch: (() => void) | undefined
  t: (key: string, opts?: Record<string, unknown>) => string
}

/** Show a timed-out create as a pending member without a second POST. */
function recoverTimedOutMember(
  existing: Person,
  filterState: SubmitFilterState,
  handlers: CreateFlowHandlers,
): void {
  const name = [existing.firstName, existing.lastName].filter(Boolean).join(' ')
    || handlers.t('members.outcome.unnamedMember')
  const recovered = { ...existing, credentialStatus: 'PENDING' } as CreationOutcome['member']
  handlers.setShowForm(false)
  handlers.setFieldErrors({})
  handlers.setFormSummary(null)
  handlers.setChurchError(null)
  handlers.setCredential(null)
  handlers.setRetryFeedback(null)
  handlers.setOutcome({ member: recovered, name, kind: 'PENDING' })
  handlers.setHiddenMemberName(hasHiddenByActiveFilters(filterState) ? name : null)
  void handlers.refetch?.()
}

/** Validate the create form and surface field errors. True when valid. */
export function validateForCreate(
  form: MemberFormData,
  handlers: Pick<CreateFlowHandlers, 'setFieldErrors' | 'setFormSummary' | 'setChurchError' | 't'>,
): boolean {
  const errors = validateCreateWithContact(form, {
    ...BAPTISM_REQUIRED_MESSAGES,
    firstNameRequired: handlers.t('members.outcome.firstNameRequired'),
    lastNameRequired: handlers.t('members.outcome.lastNameRequired'),
    phoneRequired: handlers.t('members.outcome.phoneRequired'),
    phoneInvalid: handlers.t('members.outcome.phoneInvalid'),
    churchRequired: handlers.t('members.churchRequired'),
  })
  handlers.setFieldErrors(errors)
  handlers.setFormSummary(Object.keys(errors).length ? handlers.t('members.outcome.validationSummary') : null)
  handlers.setChurchError(errors.churchId ?? null)
  if (Object.keys(errors).length) focusFirstInvalid(errors)
  return Object.keys(errors).length === 0
}

export interface RunCreateArgs {
  form: MemberFormData
  filterState: SubmitFilterState
  guard: React.MutableRefObject<boolean>
  reconcileBeforeRetryRef: React.MutableRefObject<boolean>
  create: (data: Partial<Person>) => Promise<MemberCreateResponse>
  handlers: CreateFlowHandlers
}

/** POST the create payload, reconciling first when a prior attempt timed out. */
async function submitCreateFlow(args: RunCreateArgs): Promise<void> {
  const { form, filterState, reconcileBeforeRetryRef, create, handlers } = args
  if (reconcileBeforeRetryRef.current) {
    const existing = await findExistingMemberByPhone(form.tel.trim(), form.churchId)
    reconcileBeforeRetryRef.current = false
    if (existing) {
      recoverTimedOutMember(existing, filterState, handlers)
      return
    }
  }
  const created = await create(buildContactPayload(form) as Partial<Person>)
  const name = [created.firstName, created.lastName].filter(Boolean).join(' ')
    || handlers.t('members.outcome.unnamedMember')
  const kind = creationKindFromStatus(created.credentialStatus)
  handlers.setShowForm(false)
  handlers.setFieldErrors({})
  handlers.setFormSummary(null)
  handlers.setChurchError(null)
  handlers.setRetryFeedback(null)
  if (kind === 'ISSUED' && created.credential) {
    handlers.setCredential(created.credential)
    handlers.setOutcome({ member: created, name, kind })
    toast.success(handlers.t('members.outcome.successIssued', { name }), { duration: 8000 })
  } else {
    handlers.setCredential(null)
    handlers.setOutcome({ member: created, name, kind })
  }
  await handlers.refetch?.()
  handlers.setHiddenMemberName(hasHiddenByActiveFilters(filterState) ? name : null)
}

/** Guarded create with timeout reconciliation and mapped error reporting. */
export async function runCreateGuardedFlow(args: RunCreateArgs): Promise<void> {
  const { guard, form, filterState, reconcileBeforeRetryRef, handlers } = args
  guard.current = true
  handlers.setSubmitting(true)
  try {
    await submitCreateFlow(args)
  } catch (err) {
    if (looksLikeTimedOutCreate(err)) {
      const existing = await findExistingMemberByPhone(form.tel.trim(), form.churchId)
      if (existing) {
        reconcileBeforeRetryRef.current = false
        recoverTimedOutMember(existing, filterState, handlers)
        return
      }
      reconcileBeforeRetryRef.current = true
      toast.error(handlers.t('members.outcome.timedOut'))
      return
    }
    reportCreateError(err, { setChurchError: handlers.setChurchError, t: (key: string) => handlers.t(key) })
  } finally {
    guard.current = false
    handlers.setSubmitting(false)
  }
}

export interface RetryFlowArgs {
  outcome: CreationOutcome | null
  retry: (id: string | number) => Promise<{ credentialStatus: MemberCreateResponse['credentialStatus'] }>
  setRetryFeedback: (v: CreationOutcomeKind | null) => void
  setOutcome: (v: CreationOutcome) => void
  t: (key: string) => string
}

/** Re-invoke provisioning for the saved member and refresh outcome state. */
export async function retryCredentialFlow(args: RetryFlowArgs): Promise<void> {
  const { outcome, retry, setRetryFeedback, setOutcome, t } = args
  if (!outcome) return
  try {
    const status = await retry(outcome.member.id)
    const kind = creationKindFromStatus(status.credentialStatus)
    setRetryFeedback(kind)
    setOutcome({ ...outcome, kind })
  } catch (err) {
    const code = getMemberApiErrorCode(err)
    if (code === 'USERNAME_ALREADY_EXISTS') toast.error(t('members.outcome.usernameConflict'))
    else toast.error(t('members.outcome.retryFailed'))
  }
}
