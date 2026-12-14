import type { MemberCreateResponse, Person } from '../../services/api'
import type { MemberFormData } from './memberTypes'
import { submitMemberEdit } from './memberEditFlow'
import {
  runCreateGuardedFlow, validateForCreate,
  type CreateFlowHandlers, type SubmitFilterState,
} from './memberSubmitCreate'

export type { SubmitFilterState }

/** Full context needed to build the submit actions outside the hook body. */
export interface SubmitActionContext {
  form: MemberFormData
  editing: Person | null
  guard: React.MutableRefObject<boolean>
  filterState: SubmitFilterState
  refetch: (() => void) | undefined
  clearFilters: () => void
  create: (data: Partial<Person>) => Promise<MemberCreateResponse>
  update: (id: Person['id'], data: Partial<Person>) => Promise<unknown>
  retry: (id: string | number) => Promise<{ credentialStatus: MemberCreateResponse['credentialStatus'] }>
  reconcileBeforeRetryRef: React.MutableRefObject<boolean>
  handlers: CreateFlowHandlers
}

/** Edit-submit flow shared by the hook. Thin wrapper over `submitMemberEdit`. */
export async function submitEditFlow(ctx: SubmitActionContext): Promise<void> {
  await submitMemberEdit({
    editing: ctx.editing,
    form: ctx.form,
    guard: ctx.guard,
    setSubmitting: ctx.handlers.setSubmitting,
    setShowForm: ctx.handlers.setShowForm,
    setFieldErrors: ctx.handlers.setFieldErrors,
    setFormSummary: ctx.handlers.setFormSummary,
    setChurchError: ctx.handlers.setChurchError,
    update: ctx.update,
    t: (key: string) => ctx.handlers.t(key),
  })
}

/** Top-level submit entry: guard, edit shortcut, validate, then guarded create. */
export async function handleSubmitFlow(ctx: SubmitActionContext, e: { preventDefault: () => void }): Promise<void> {
  e.preventDefault()
  if (ctx.guard.current) return
  if (ctx.editing) {
    await submitEditFlow(ctx)
    return
  }
  if (!validateForCreate(ctx.form, ctx.handlers)) return
  await runCreateGuardedFlow({
    form: ctx.form,
    filterState: ctx.filterState,
    guard: ctx.guard,
    reconcileBeforeRetryRef: ctx.reconcileBeforeRetryRef,
    create: ctx.create,
    handlers: ctx.handlers,
  })
}

/** Clear outcome and retry feedback. */
export function dismissOutcomeFlow(ctx: Pick<SubmitActionContext, 'handlers'>): void {
  ctx.handlers.setOutcome(null)
  ctx.handlers.setRetryFeedback(null)
}

/** Clear filters and refetch to reveal a hidden created member. */
export function revealHiddenMemberFlow(ctx: Pick<SubmitActionContext, 'clearFilters' | 'refetch' | 'handlers'>): void {
  ctx.clearFilters()
  ctx.handlers.setHiddenMemberName(null)
  void ctx.refetch?.()
}
