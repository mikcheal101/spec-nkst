import { useEffect, useRef, useState } from 'react'
import { showSuccessToast, showErrorToast } from '../shared/utils/swal'
import { getActionableErrorMessage } from '../shared/utils/error'
import { unwrap } from '../hooks/useApi'
import { useUpdateChurch, useAssignSubChurchAdmin, useChangeSubChurchAdmin, useRemoveSubChurchAdmin } from '../hooks/useChurches'
import { peopleApi, type Church, type ChurchRequest, type Person, type PositionHolder, type SubChurchAdminAssignmentResponse } from '../services/api'

export type PositionKey = 'pastors' | 'elders' | 'deacons'
export const PERSON_PAGE_SIZE = 6
export interface PersonFilters { name: string; email: string; phone: string }

// All focusable stops inside a dialog, in DOM order.
export function focusablesIn(root: HTMLElement | null): HTMLElement[] {
  if (!root) return []
  const sel = 'input:not([disabled]), button:not([disabled]), select:not([disabled]), textarea:not([disabled]), a[href], [tabindex]:not([tabindex="-1"])'
  return Array.from(root.querySelectorAll<HTMLElement>(sel))
}
// Wrap Tab inside the dialog and close on Escape.
function trapTab(e: KeyboardEvent, dialog: HTMLDivElement | null, close: () => void) {
  if (e.key === 'Escape') {
    e.preventDefault()
    e.stopPropagation()
    close()
    return
  }
  if (e.key !== 'Tab' || !dialog) return
  const items = focusablesIn(dialog)
  const active = document.activeElement
  if (items.length === 0 || !dialog.contains(active)) {
    e.preventDefault()
    ;(items[0] ?? dialog).focus()
  } else if (e.shiftKey && active === items[0]) {
    e.preventDefault()
    items[items.length - 1].focus()
  } else if (!e.shiftKey && active === items[items.length - 1]) {
    e.preventDefault()
    items[0].focus()
  }
}
// Pull focus back when it lands outside the open dialog.
function guardFocus(e: FocusEvent, dialog: HTMLDivElement | null) {
  if (!dialog) return
  const target = e.type === 'focusout' ? (e.relatedTarget as Node | null) : e.target
  if (target instanceof Node && dialog.contains(target)) return
  ;(focusablesIn(dialog)[0] ?? dialog).focus()
}
// Move initial focus into the dialog and keep it there.
export function useModalFocus(onClose: () => void) {
  const dialogRef = useRef<HTMLDivElement>(null)
  const closeRef = useRef(onClose)
  closeRef.current = onClose
  useEffect(() => {
    const dialog = dialogRef.current
    const prev = document.activeElement as HTMLElement | null
    ;(focusablesIn(dialog)[0] ?? dialog)?.focus()
    const onKey = (e: KeyboardEvent) => trapTab(e, dialog, () => closeRef.current())
    const onFocus = (e: FocusEvent) => guardFocus(e, dialog)
    document.addEventListener('keydown', onKey)
    document.addEventListener('focusin', onFocus)
    document.addEventListener('focusout', onFocus)
    return () => {
      document.removeEventListener('keydown', onKey)
      document.removeEventListener('focusin', onFocus)
      document.removeEventListener('focusout', onFocus)
      prev?.focus?.()
    }
  }, [])
  return dialogRef
}
// Linked user id, or null when the member has no usable link.
export function getLinkedAssigneeUserId(person: Person): number | null {
  const raw = (person as unknown as { userId?: unknown }).userId
  if (raw === undefined || raw === null || raw === '') return null
  const n = Number(raw)
  return Number.isFinite(n) && n > 0 ? n : null
}
export function buildUpdate(church: Church, overrides: Partial<ChurchRequest>): ChurchRequest {
  return {
    name: church.name,
    address: church.address,
    parentChurchId: church.parentChurch?.id ?? church.parentChurchId ?? null,
    pastors: church.pastors,
    elders: church.elders,
    deacons: church.deacons,
    ...overrides,
  }
}
function filterVisible(list: Person[], excludeIds: Set<number>, requireLinkedUser: boolean): Person[] {
  return list.filter((p) => {
    const uid = Number((p as unknown as { userId?: unknown }).userId)
    const key = requireLinkedUser && Number.isFinite(uid) && uid > 0 ? uid : Number(p.id)
    return !excludeIds.has(key)
  })
}
// Server-side person search with shared spacing for filters and pages.
export function usePersonSearch(excludeIds: Set<number>, requireLinkedUser = false) {
  const [filters, setFilters] = useState<PersonFilters>({ name: '', email: '', phone: '' })
  const [results, setResults] = useState<Person[]>([])
  const [searched, setSearched] = useState(false)
  const [searching, setSearching] = useState(false)
  const [page, setPage] = useState(0)
  const [pageCount, setPageCount] = useState(1)
  const [total, setTotal] = useState(0)
  const [activeSearch, setActiveSearch] = useState('')
  async function fetchPeople(next: number, search: string) {
    setSearching(true)
    try {
      const data = await unwrap(peopleApi.list({ search: search || undefined, page: next, size: PERSON_PAGE_SIZE }))
      const list = 'content' in data ? data.content : data
      const visible = filterVisible(list, excludeIds, requireLinkedUser)
      setResults(visible)
      setPage(next)
      setPageCount(Math.max(1, data.totalPages ?? 1))
      setTotal(data.totalElements ?? visible.length)
      setSearched(true)
    } catch (err) {
      showErrorToast(err instanceof Error ? err.message : 'Search failed')
    } finally {
      setSearching(false)
    }
  }
  function search(e?: React.FormEvent) {
    e?.preventDefault()
    const str = [filters.name.trim(), filters.email.trim(), filters.phone.trim()].filter(Boolean).join(' ')
    setActiveSearch(str)
    return fetchPeople(0, str)
  }
  return { filters, setFilters, results, searched, searching, page, pageCount, total, activeSearch, search, fetchPeople }
}
type Mut<T> = { mutateAsync: (a: T) => Promise<unknown> }
function requireLinkedId(person: Person): number {
  const id = getLinkedAssigneeUserId(person)
  if (!id) {
    showErrorToast('Selected member has no linked user account. Link a user before assigning admin access.')
    throw new Error('ASSIGNEE_USER_LINK_REQUIRED')
  }
  return id
}
async function runMut<T>(mut: Mut<T>, arg: T, ok: string, fail: string) {
  try {
    await mut.mutateAsync(arg)
    showSuccessToast(ok)
  } catch (err) {
    showErrorToast(getActionableErrorMessage(err, fail))
    throw err
  }
}
async function assignPositionRun(updateMut: Mut<{ id: number; data: ChurchRequest }>, church: Church, key: PositionKey, person: Person) {
  const holder: PositionHolder = { id: Number(person.id), name: `${person.firstName} ${person.lastName}`.trim(), phoneNumber: person.tel || person.phoneNumber, email: person.emailAddress || person.email }
  await updateMut.mutateAsync({ id: church.id, data: buildUpdate(church, { [key]: [...(church[key] ?? []), holder] }) })
}
async function assignAdminRun(assignMut: Mut<{ assigneeUserId: number; reason: string }>, person: Person, done: () => void) {
  const assigneeUserId = requireLinkedId(person)
  await runMut(assignMut, { assigneeUserId, reason: 'Assigned from ChurchDetail' }, 'Administrator assigned', 'Failed to assign administrator')
  done()
}
async function changeAdminRun(changeMut: Mut<{ assignmentId: number; data: { assigneeUserId: number; reason: string } }>, person: Person, target: SubChurchAdminAssignmentResponse, done: () => void) {
  const assigneeUserId = requireLinkedId(person)
  await runMut(changeMut, { assignmentId: target.assignmentId, data: { assigneeUserId, reason: 'Reassigned from ChurchDetail' } }, 'Administrator assignment updated', 'Failed to change assignment')
  done()
}
async function removeAdminRun(removeMut: Mut<number>, target: SubChurchAdminAssignmentResponse, done: () => void) {
  try {
    await removeMut.mutateAsync(target.assignmentId)
    showSuccessToast('Administrator assignment removed')
    done()
  } catch (err) {
    showErrorToast(getActionableErrorMessage(err, 'Failed to remove assignment'))
  }
}
async function editPositionRun(updateMut: Mut<{ id: number; data: ChurchRequest }>, church: Church, key: PositionKey, updated: PositionHolder) {
  const arr = [...(church[key] ?? [])]
  const idx = arr.findIndex((h) => h.id === updated.id)
  if (idx !== -1) arr[idx] = updated
  await updateMut.mutateAsync({ id: church.id, data: buildUpdate(church, { [key]: arr }) })
}
async function removePositionRun(updateMut: Mut<{ id: number; data: ChurchRequest }>, church: Church, key: PositionKey, holder: PositionHolder) {
  if (!window.confirm(`Remove ${holder.name} from ${key}?`)) return
  const arr = (church[key] ?? []).filter((h) => h.id !== holder.id)
  await updateMut.mutateAsync({ id: church.id, data: buildUpdate(church, { [key]: arr }) })
  showSuccessToast(`${holder.name} removed`)
}
// Church data mutations shared by the detail page.
export function useChurchActions(church: Church | null, churchId: number | null) {
  const updateMut = useUpdateChurch()
  const assignMut = useAssignSubChurchAdmin(churchId ?? 0)
  const changeMut = useChangeSubChurchAdmin(churchId ?? 0)
  const removeMut = useRemoveSubChurchAdmin(churchId ?? 0)
  return {
    removePending: removeMut.isPending,
    assignPosition: (key: PositionKey, person: Person) => (church ? assignPositionRun(updateMut, church, key, person) : Promise.resolve()),
    assignAdmin: (person: Person, done: () => void) => (churchId ? assignAdminRun(assignMut, person, done) : Promise.resolve()),
    changeAdmin: (person: Person, target: SubChurchAdminAssignmentResponse, done: () => void) => (churchId ? changeAdminRun(changeMut, person, target, done) : Promise.resolve()),
    removeAdmin: (target: SubChurchAdminAssignmentResponse, done: () => void) => (churchId ? removeAdminRun(removeMut, target, done) : Promise.resolve()),
    editPosition: (key: PositionKey, updated: PositionHolder) => (church ? editPositionRun(updateMut, church, key, updated) : Promise.resolve()),
    removePosition: (key: PositionKey, holder: PositionHolder) => (church ? removePositionRun(updateMut, church, key, holder) : Promise.resolve()),
  }
}
