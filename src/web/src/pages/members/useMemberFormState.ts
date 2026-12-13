import { useRef, useState } from 'react'
import type { Church, MemberFieldErrors, MemberFormData, Person } from './memberTypes'
import { emptyMemberForm } from './memberTypes'
import { formFromPerson } from './memberUtils'

export interface MemberFormState {
  showForm: boolean
  editing: Person | null
  form: MemberFormData
  selectedChurch: Church | null
  churchError: string | null
  fieldErrors: MemberFieldErrors
  formSummary: string | null
  submitting: boolean
  setForm: React.Dispatch<React.SetStateAction<MemberFormData>>
  setSelectedChurch: React.Dispatch<React.SetStateAction<Church | null>>
  setChurchError: React.Dispatch<React.SetStateAction<string | null>>
  setFieldErrors: React.Dispatch<React.SetStateAction<MemberFieldErrors>>
  setFormSummary: React.Dispatch<React.SetStateAction<string | null>>
  setSubmitting: React.Dispatch<React.SetStateAction<boolean>>
  setShowForm: React.Dispatch<React.SetStateAction<boolean>>
  openCreate: (opener?: HTMLElement | null) => void
  openEdit: (p: Person, opener?: HTMLElement | null) => void
  closeForm: () => void
  requestClose: () => void
  discardAndClose: () => void
  discardOpen: boolean
  setDiscardOpen: React.Dispatch<React.SetStateAction<boolean>>
  isFormDirty: () => boolean
  clearFieldError: (field: keyof MemberFormData) => void
  dialogOpenerRef: React.MutableRefObject<HTMLElement | null>
  submitGuardRef: React.MutableRefObject<boolean>
  dialogRef: React.RefObject<HTMLDivElement | null>
  dialogTitleId: string
}

/** Form fields, dialog open/close, and discard protection. No submit logic. */
export function useMemberFormState(dialogRef: React.RefObject<HTMLDivElement | null>, dialogTitleId: string): MemberFormState {
  const [showForm, setShowForm] = useState(false)
  const [editing, setEditing] = useState<Person | null>(null)
  const [form, setForm] = useState<MemberFormData>(emptyMemberForm)
  const [selectedChurch, setSelectedChurch] = useState<Church | null>(null)
  const [churchError, setChurchError] = useState<string | null>(null)
  const [fieldErrors, setFieldErrors] = useState<MemberFieldErrors>({})
  const [formSummary, setFormSummary] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [discardOpen, setDiscardOpen] = useState(false)
  const dialogOpenerRef = useRef<HTMLElement | null>(null)
  const cleanBaselineRef = useRef(JSON.stringify(emptyMemberForm))
  const submitGuardRef = useRef(false)

  function openCreate(opener?: HTMLElement | null) {
    dialogOpenerRef.current = opener ?? null
    setEditing(null)
    setForm(emptyMemberForm)
    setSelectedChurch(null)
    setChurchError(null)
    setFieldErrors({})
    setFormSummary(null)
    cleanBaselineRef.current = JSON.stringify(emptyMemberForm)
    setShowForm(true)
  }

  function openEdit(p: Person, opener?: HTMLElement | null) {
    dialogOpenerRef.current = opener ?? null
    const nextForm = formFromPerson(p)
    setEditing(p)
    setSelectedChurch(p.church ?? null)
    setChurchError(null)
    setForm(nextForm)
    cleanBaselineRef.current = JSON.stringify(nextForm)
    setShowForm(true)
  }

  function closeForm() {
    setDiscardOpen(false)
    setShowForm(false)
    setFieldErrors({})
    setFormSummary(null)
  }

  function isFormDirty() {
    return JSON.stringify(form) !== cleanBaselineRef.current
  }

  function requestClose() {
    if (isFormDirty()) {
      setDiscardOpen(true)
      return
    }
    closeForm()
  }

  function discardAndClose() {
    setDiscardOpen(false)
    closeForm()
  }

  function clearFieldError(field: keyof MemberFormData) {
    setFieldErrors((current) => {
      if (!current[field]) return current
      const next = { ...current }
      delete next[field]
      return next
    })
    if (formSummary) setFormSummary(null)
  }

  return {
    showForm, editing, form, selectedChurch, churchError, fieldErrors,
    formSummary, submitting, setForm, setSelectedChurch, setChurchError,
    setFieldErrors, setFormSummary, setSubmitting, setShowForm,
    openCreate, openEdit, closeForm, requestClose, discardAndClose,
    discardOpen, setDiscardOpen, isFormDirty, clearFieldError,
    dialogOpenerRef, submitGuardRef, dialogRef, dialogTitleId,
  }
}
