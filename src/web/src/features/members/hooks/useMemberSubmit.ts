import { useRef, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { useCreatePerson, useRetryMemberCredential, useUpdatePerson } from '../../../hooks/usePeople'
import type { OneTimeCredential, Person } from '../../../services/api'
import type { CreationOutcome, CreationOutcomeKind, MemberFieldErrors, MemberFormData } from '../types'
import {
  dismissOutcomeFlow, handleSubmitFlow, revealHiddenMemberFlow,
} from '../logic/memberSubmitActions'
import type { SubmitActionContext, SubmitFilterState } from '../logic/memberSubmitActions'
import { retryCredentialFlow } from '../logic/memberSubmitCreate'

export interface SubmitDeps {
  form: MemberFormData
  editing: Person | null
  submitGuardRef: React.MutableRefObject<boolean>
  setSubmitting: (v: boolean) => void
  setShowForm: (v: boolean) => void
  setFieldErrors: (v: MemberFieldErrors) => void
  setFormSummary: (v: string | null) => void
  setChurchError: (v: string | null) => void
  filterState: SubmitFilterState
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

interface MutFns {
  create: SubmitActionContext['create']
  update: SubmitActionContext['update']
  retry: SubmitActionContext['retry']
  createPending: boolean
  updatePending: boolean
  retryPending: boolean
}

interface StateFns {
  setOutcome: (v: CreationOutcome | null) => void
  setCredential: (v: OneTimeCredential | null) => void
  setRetryFeedback: (v: CreationOutcomeKind | null) => void
  setHidden: (v: string | null) => void
  t: (key: string, opts?: Record<string, unknown>) => string
}

/** Assembles the action context from hook-owned state and mutations. */
function toActionContext(deps: SubmitDeps, muts: MutFns, state: StateFns & {
  reconciled: React.MutableRefObject<boolean>
}): SubmitActionContext {
  const tr = (key: string, opts?: Record<string, unknown>) => state.t(key, opts)
  return {
    form: deps.form,
    editing: deps.editing,
    guard: deps.submitGuardRef,
    filterState: deps.filterState,
    refetch: deps.refetch,
    clearFilters: deps.clearFilters,
    create: muts.create,
    update: muts.update,
    retry: muts.retry,
    reconcileBeforeRetryRef: state.reconciled,
    handlers: {
      setShowForm: deps.setShowForm,
      setFieldErrors: deps.setFieldErrors,
      setFormSummary: deps.setFormSummary,
      setChurchError: deps.setChurchError,
      setCredential: state.setCredential,
      setRetryFeedback: state.setRetryFeedback,
      setOutcome: state.setOutcome,
      setHiddenMemberName: state.setHidden,
      setSubmitting: deps.setSubmitting,
      refetch: deps.refetch,
      t: tr,
    },
  }
}

/** Create/update submit, timeout reconciliation, retry, delete, and admin flows. */
export function useMemberSubmit(deps: SubmitDeps): MemberSubmit {
  const { t } = useTranslation()
  const [outcome, setOutcome] = useState<CreationOutcome | null>(null)
  const [credential, setCredential] = useState<OneTimeCredential | null>(null)
  const [retryFeedback, setRetryFeedback] = useState<CreationOutcomeKind | null>(null)
  const [hiddenMemberName, setHidden] = useState<string | null>(null)
  const reconciled = useRef(false)
  const createMut = useCreatePerson()
  const updateMut = useUpdatePerson()
  const retryMut = useRetryMemberCredential()
  const ctx = toActionContext(deps, {
    create: (d) => createMut.mutateAsync(d),
    update: (id, d) => updateMut.mutateAsync({ id, data: d }),
    retry: (id) => retryMut.mutateAsync(id),
    createPending: createMut.isPending,
    updatePending: updateMut.isPending,
    retryPending: retryMut.isPending,
  }, { setOutcome, setCredential, setRetryFeedback, setHidden, t, reconciled })
  return {
    outcome, credential, retryFeedback, hiddenMemberName,
    createPending: createMut.isPending,
    updatePending: updateMut.isPending,
    retryPending: retryMut.isPending,
    setCredential,
    handleSubmit: (e) => handleSubmitFlow(ctx, e),
    handleRetryCredential: () => retryCredentialFlow({
      outcome, retry: ctx.retry, setRetryFeedback,
      setOutcome: (v) => setOutcome(v), t: (k: string) => t(k),
    }),
    dismissOutcome: () => dismissOutcomeFlow(ctx),
    revealHiddenMember: () => revealHiddenMemberFlow(ctx),
  }
}
