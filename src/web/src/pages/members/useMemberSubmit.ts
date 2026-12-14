import { useRef, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import toast from 'react-hot-toast'
import { useCreatePerson, useRetryMemberCredential, useUpdatePerson } from '../../hooks/usePeople'
import { getMemberApiErrorCode, type OneTimeCredential, type Person } from '../../services/api'
import type { CreationOutcome, CreationOutcomeKind, MemberFieldErrors, MemberFormData } from './memberTypes'
import { findExistingMemberByPhone } from './memberLookup'
import { reportCreateError, submitMemberEdit } from './memberEditFlow'
import {
  creationKindFromStatus, focusFirstInvalid, hasHiddenByActiveFilters, looksLikeTimedOutCreate,
} from './memberUtils'
import { buildContactPayload, validateCreateWithContact } from './memberContactSubmit'

export interface SubmitDeps {
  form: MemberFormData
  editing: Person | null
  submitGuardRef: React.MutableRefObject<boolean>
  setSubmitting: (v: boolean) => void
  setShowForm: (v: boolean) => void
  setFieldErrors: (v: MemberFieldErrors) => void
  setFormSummary: (v: string | null) => void
  setChurchError: (v: string | null) => void
  filterState: { query: string; position: string; genderFilter: string; statusFilter: string; sort: string; page: number }
  refetch: (() => void) | undefined
  clearFilters: () => void
}

export interface MemberSubmit {
  outcome: CreationOutcome | null
  credential: OneTimeCredential | null
  retryFeedback: CreationOutcomeKind | null
  hiddenMemberName: string | null
  createPending: boolean
  updatePending: boolean
  retryPending: boolean
  setCredential: (v: OneTimeCredential | null) => void
  handleSubmit: (e: FormEvent) => Promise<void>
  handleRetryCredential: () => Promise<void>
  dismissOutcome: () => void
  revealHiddenMember: () => void
}

/** Create/update submit, timeout reconciliation, retry, delete, and admin flows. */
export function useMemberSubmit(deps: SubmitDeps): MemberSubmit {
  const { t } = useTranslation()
  const [outcome, setOutcome] = useState<CreationOutcome | null>(null)
  const [credential, setCredential] = useState<OneTimeCredential | null>(null)
  const [retryFeedback, setRetryFeedback] = useState<CreationOutcomeKind | null>(null)
  const [hiddenMemberName, setHiddenMemberName] = useState<string | null>(null)
  const reconcileBeforeRetryRef = useRef(false)

  const createMut = useCreatePerson()
  const updateMut = useUpdatePerson()
  const retryMut = useRetryMemberCredential()

  function recoverTimedOutMember(existing: Person) {
    const name = [existing.firstName, existing.lastName].filter(Boolean).join(' ')
      || t('members.outcome.unnamedMember')
    const recovered = { ...existing, credentialStatus: 'PENDING' } as CreationOutcome['member']
    deps.setShowForm(false)
    deps.setFieldErrors({})
    deps.setFormSummary(null)
    deps.setChurchError(null)
    setCredential(null)
    setRetryFeedback(null)
    setOutcome({ member: recovered, name, kind: 'PENDING' })
    setHiddenMemberName(hasHiddenByActiveFilters(deps.filterState) ? name : null)
    void deps.refetch?.()
  }

  async function submitEdit(): Promise<void> {
    await submitMemberEdit({
      editing: deps.editing,
      form: deps.form,
      guard: deps.submitGuardRef,
      setSubmitting: deps.setSubmitting,
      setShowForm: deps.setShowForm,
      setChurchError: deps.setChurchError,
      update: (id, data) => updateMut.mutateAsync({ id, data }),
      t: (key: string) => t(key),
    })
  }

  async function submitCreate(): Promise<void> {
    if (reconcileBeforeRetryRef.current) {
      const existing = await findExistingMemberByPhone(deps.form.tel, deps.form.churchId)
      reconcileBeforeRetryRef.current = false
      if (existing) {
        recoverTimedOutMember(existing)
        return
      }
    }
    const created = await createMut.mutateAsync(buildContactPayload(deps.form) as Partial<Person>)
    const name = [created.firstName, created.lastName].filter(Boolean).join(' ')
      || t('members.outcome.unnamedMember')
    const kind = creationKindFromStatus(created.credentialStatus)
    deps.setShowForm(false)
    deps.setFieldErrors({})
    deps.setFormSummary(null)
    deps.setChurchError(null)
    setRetryFeedback(null)
    if (kind === 'ISSUED' && created.credential) {
      setCredential(created.credential)
      setOutcome({ member: created, name, kind })
      toast.success(t('members.outcome.successIssued', { name }), { duration: 8000 })
    } else {
      setCredential(null)
      setOutcome({ member: created, name, kind })
    }
    await deps.refetch?.()
    setHiddenMemberName(hasHiddenByActiveFilters(deps.filterState) ? name : null)
  }

  function validateForCreate(): boolean {
    const errors = validateCreateWithContact(deps.form, {
      firstNameRequired: t('members.outcome.firstNameRequired'),
      lastNameRequired: t('members.outcome.lastNameRequired'),
      phoneRequired: t('members.outcome.phoneRequired'),
      phoneInvalid: t('members.outcome.phoneInvalid'),
      churchRequired: t('members.churchRequired'),
    })
    deps.setFieldErrors(errors)
    deps.setFormSummary(Object.keys(errors).length ? t('members.outcome.validationSummary') : null)
    deps.setChurchError(errors.churchId ?? null)
    if (Object.keys(errors).length) focusFirstInvalid(errors)
    return Object.keys(errors).length === 0
  }

  async function runCreateGuarded(): Promise<void> {
    deps.submitGuardRef.current = true
    deps.setSubmitting(true)
    try {
      await submitCreate()
    } catch (err) {
      if (looksLikeTimedOutCreate(err)) {
        const existing = await findExistingMemberByPhone(deps.form.tel, deps.form.churchId)
        if (existing) {
          reconcileBeforeRetryRef.current = false
          recoverTimedOutMember(existing)
          return
        }
        reconcileBeforeRetryRef.current = true
        toast.error(t('members.outcome.timedOut'))
        return
      }
      reportCreateError(err, { setChurchError: deps.setChurchError, t: (key: string) => t(key) })
    } finally {
      deps.submitGuardRef.current = false
      deps.setSubmitting(false)
    }
  }

  async function handleSubmit(e: FormEvent): Promise<void> {
    e.preventDefault()
    if (deps.submitGuardRef.current) return
    if (deps.editing) {
      await submitEdit()
      return
    }
    if (!validateForCreate()) return
    await runCreateGuarded()
  }

  async function handleRetryCredential(): Promise<void> {
    if (!outcome) return
    try {
      const status = await retryMut.mutateAsync(outcome.member.id)
      const kind = creationKindFromStatus(status.credentialStatus)
      setRetryFeedback(kind)
      setOutcome({ ...outcome, kind })
    } catch (err) {
      const code = getMemberApiErrorCode(err)
      if (code === 'USERNAME_ALREADY_EXISTS') toast.error(t('members.outcome.usernameConflict'))
      else toast.error(t('members.outcome.retryFailed'))
    }
  }

  function dismissOutcome() {
    setOutcome(null)
    setRetryFeedback(null)
  }

  function revealHiddenMember() {
    deps.clearFilters()
    setHiddenMemberName(null)
    void deps.refetch?.()
  }

  return {
    outcome, credential, retryFeedback, hiddenMemberName,
    createPending: createMut.isPending,
    updatePending: updateMut.isPending,
    retryPending: retryMut.isPending,
    setCredential,
    handleSubmit, handleRetryCredential, dismissOutcome, revealHiddenMember,
  }
}
