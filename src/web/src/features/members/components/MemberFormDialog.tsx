import type { FormEvent, RefObject } from 'react'
import { CheckIcon, UserIcon, XIcon } from '../../../components/icons'
import type { Church, MemberFieldErrors, MemberFormData, Person } from '../types'
import { MemberBaptismFields } from './MemberBaptismFields'
import { MemberChurchFields } from './MemberChurchFields'
import { MemberIdentityFields } from './MemberIdentityFields'

export interface MemberFormDialogProps {
  editing: Person | null
  form: MemberFormData
  fieldErrors: MemberFieldErrors
  formSummary: string | null
  churchError: string | null
  selectedChurch: Church | null
  canMakeAdmin: boolean
  submitting: boolean
  createPending: boolean
  updatePending: boolean
  dialogRef: RefObject<HTMLDivElement | null>
  dialogTitleId: string
  setForm: React.Dispatch<React.SetStateAction<MemberFormData>>
  setSelectedChurch: (c: Church | null) => void
  setChurchError: (v: string | null) => void
  clearFieldError: (field: keyof MemberFormData) => void
  onSubmit: (e: FormEvent) => void
  onClose: () => void
  onPromoteEditing: () => void
  onChurchCleared: () => void
  onDialogFocus: (e: React.FocusEvent<HTMLDivElement>) => void
  t: (key: string) => string
}

/** Add/edit member dialog shell composing the form sections. */
export function MemberFormDialog(props: MemberFormDialogProps) {
  const busy = props.submitting || props.createPending || props.updatePending
  return (
    <div className="fixed inset-0 z-50 flex justify-center overflow-y-auto bg-ink/60 p-4 backdrop-blur-sm mf-overlay" onClick={props.onClose}>
      <div
        ref={props.dialogRef}
        className="my-auto flex max-h-dialog w-full min-w-0 max-w-3xl shrink-0 flex-col overflow-hidden rounded-card border border-line bg-surface shadow-overlay mf-dialog"
        role="dialog"
        aria-modal="true"
        aria-labelledby={props.dialogTitleId}
        onClick={(e) => e.stopPropagation()}
        onFocusCapture={props.onDialogFocus}
      >
        <div className="flex items-start justify-between gap-4 border-b border-line px-6 py-4 mf-header">
          <div className="flex h-10 w-10 items-center justify-center rounded-lg bg-accent/10 text-accent-strong"><UserIcon size={14} /></div>
          <div className="text-sm text-ink-secondary">
            <h3 className="text-lg font-semibold text-ink" id={props.dialogTitleId}>{props.editing ? props.t('members.editMember') : props.t('members.addMember')}</h3>
            <p className="text-xs text-ink-muted">{props.editing ? 'Update member information' : 'Add a new member to the church'}</p>
          </div>
          <button type="button" className="inline-flex h-8 w-8 items-center justify-center rounded-md text-ink-muted hover:bg-surface-muted hover:text-ink mf-close" onClick={props.onClose} aria-label={props.t('common.close')}><XIcon size={16} /></button>
        </div>
        <form className="mf-form flex min-h-0 flex-1 flex-col space-y-5" onSubmit={props.onSubmit} noValidate>
          <div className="mf-body min-w-0 flex-1 overflow-y-auto px-6 py-5">
            {props.formSummary && (
              <div className="form-error text-xs font-medium text-danger mb-3!" role="status" aria-live="polite" >
                {props.formSummary}
              </div>
            )}
            <MemberIdentityFields form={props.form} fieldErrors={props.fieldErrors} setForm={props.setForm} clearFieldError={props.clearFieldError} t={props.t} />
            <MemberChurchFields
              form={props.form} churchError={props.churchError} selectedChurch={props.selectedChurch}
              editing={props.editing} canMakeAdmin={props.canMakeAdmin} setForm={props.setForm}
              setSelectedChurch={props.setSelectedChurch} setChurchError={props.setChurchError}
              onPromoteEditing={props.onPromoteEditing} onChurchCleared={props.onChurchCleared}
            />
            <MemberBaptismFields form={props.form} fieldErrors={props.fieldErrors} setForm={props.setForm} clearFieldError={props.clearFieldError} t={props.t} />
          </div>
          <div className="flex items-center justify-end gap-2 border-t border-line px-6 py-4 mf-footer">
            <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium mf-btn border-line-strong bg-surface text-ink-secondary hover:bg-surface-muted mf-btn-cancel" onClick={props.onClose}><XIcon size={13} /> {props.t('common.cancel')}</button>
            <button
              type="submit"
              className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium mf-btn bg-accent text-on-accent hover:bg-accent-hover mf-btn-save"
              disabled={busy}
              aria-busy={busy || undefined}
            >
              {busy && <span className="inline-block h-4 w-4 animate-spin rounded-full border-2 border-current border-t-transparent mf-spinner" />}
              {busy ? 'Saving...' : <><CheckIcon size={14} /> {props.t('common.save')}</>}
            </button>
          </div>
        </form>
      </div>
    </div>
  )
}
