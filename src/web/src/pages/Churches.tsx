import { useState, useMemo, useEffect, useRef, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { useQueryClient } from '@tanstack/react-query'
import toast from 'react-hot-toast'
import { useChurches, useCreateChurch, useUpdateChurch, useDeleteChurch, useAllChurches, useChurchesAdminStatus } from '../hooks/useChurches'
import { insertCreatedChurchIntoLookup, prependCreatedChurch } from '../hooks/queryInvalidation'
import { unwrap } from '../hooks/useApi'
import { useAuth } from '../context/AuthContext'
import { SearchableSelect } from '../shared/components'
import ConfirmDialog from '../shared/components/ConfirmDialog'
import Skeleton from '../shared/components/Skeleton'
import { ApiError, getActionableErrorMessage } from '../shared/utils/error'
import { churchApi, type Church, type ChurchRequest } from '../services/api'

const IconPlus = () => (
  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round"><line x1="12" y1="5" x2="12" y2="19"/><line x1="5" y1="12" x2="19" y2="12"/></svg>
)
const IconSearch = () => (
  <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><circle cx="11" cy="11" r="8"/><line x1="21" y1="21" x2="16.65" y2="16.65"/></svg>
)
const IconX = () => (
  <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round"><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg>
)
const IconEye = () => (
  <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"/><circle cx="12" cy="12" r="3"/></svg>
)
const IconEdit = () => (
  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M11 4H4a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-7"/><path d="M18.5 2.5a2.121 2.121 0 0 1 3 3L12 15l-4 1 1-4 9.5-9.5z"/></svg>
)
const IconTrash = () => (
  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><polyline points="3 6 5 6 21 6"/><path d="M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6m3 0V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2"/><line x1="10" y1="11" x2="10" y2="17"/><line x1="14" y1="11" x2="14" y2="17"/></svg>
)
const IconChurch = () => (
  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M18 2h-3a5 5 0 0 0-5 5v3H7v4h3v8h4v-8h3l1-4h-4V7a1 1 0 0 1 1-1h3z"/></svg>
)
const IconMapPin = () => (
  <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M21 10c0 7-9 13-9 13s-9-6-9-13a9 9 0 0 1 18 0z"/><circle cx="12" cy="10" r="3"/></svg>
)
const IconHierarchy = () => (
  <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/><path d="M23 21v-2a4 4 0 0 0-3-3.87"/><path d="M16 3.13a4 4 0 0 1 0 7.75"/></svg>
)
const IconClose = () => (
  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round"><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg>
)
const IconChevronDown = () => (
  <svg width="11" height="11" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round"><polyline points="6 9 12 15 18 9"/></svg>
)
const IconCheck = () => (
  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round"><polyline points="20 6 9 17 4 12"/></svg>
)
const IconShield = () => (
  <svg width="12" height="12" viewBox="0 0 24 24" fill="currentColor" stroke="none"><path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/></svg>
)

const FOCUSABLE_SELECTOR = 'input:not([disabled]), button:not([disabled]), textarea:not([disabled]), select:not([disabled]), a[href], [tabindex]:not([tabindex="-1"])'

/**
 * Modal focus management for the Create/Edit Church form: move initial focus
 * into the dialog, contain Tab/Shift+Tab, close on Escape and restore focus to
 * the invoking control afterwards.
 */
function useFormModalFocus(open: boolean, onClose: () => void) {
  const dialogRef = useRef<HTMLDivElement>(null)
  const onCloseRef = useRef(onClose)
  onCloseRef.current = onClose

  useEffect(() => {
    if (!open) return

    const previouslyFocused = document.activeElement as HTMLElement | null
    const focusableElements = () => Array.from(dialogRef.current?.querySelectorAll<HTMLElement>(FOCUSABLE_SELECTOR) ?? [])
    const firstFocusable = focusableElements()[0]
    if (firstFocusable) firstFocusable.focus()
    else dialogRef.current?.focus()

    function handleKeyDown(e: KeyboardEvent) {
      if (e.key === 'Escape') {
        e.preventDefault()
        e.stopPropagation()
        onCloseRef.current()
        return
      }
      if (e.key !== 'Tab') return

      const focusable = focusableElements()
      if (focusable.length === 0) {
        e.preventDefault()
        dialogRef.current?.focus()
        return
      }
      const first = focusable[0]
      const last = focusable[focusable.length - 1]
      if (!dialogRef.current?.contains(document.activeElement)) {
        e.preventDefault()
        first.focus()
      } else if (e.shiftKey && document.activeElement === first) {
        e.preventDefault()
        last.focus()
      } else if (!e.shiftKey && document.activeElement === last) {
        e.preventDefault()
        first.focus()
      }
    }

    // WebKit commits focus before the Tab keydown reaches the document
    // listener; a focusin guard brings focus straight back inside the modal.
    function handleFocusIn(e: FocusEvent) {
      const dialog = dialogRef.current
      if (!dialog || (e.target instanceof Node && dialog.contains(e.target))) return
      const focusable = focusableElements()
      ;(focusable[0] ?? dialog).focus()
    }

    // WebKit can also drop focus to <body> on Tab; focusout is the only
    // reliable signal in that case, so pull focus back into the modal.
    function handleFocusOut(e: FocusEvent) {
      const dialog = dialogRef.current
      if (!dialog) return
      const next = e.relatedTarget as Node | null
      if (next && dialog.contains(next)) return
      const focusable = focusableElements()
      ;(focusable[0] ?? dialog).focus()
    }

    document.addEventListener('keydown', handleKeyDown)
    document.addEventListener('focusin', handleFocusIn)
    document.addEventListener('focusout', handleFocusOut)
    return () => {
      document.removeEventListener('keydown', handleKeyDown)
      document.removeEventListener('focusin', handleFocusIn)
      document.removeEventListener('focusout', handleFocusOut)
      previouslyFocused?.focus?.()
    }
  }, [open])

  return dialogRef
}

const PAGE_SIZE = 12
const SORTS = [
  { value: '', label: 'Default' },
  { value: 'name,asc', label: 'Name A\u2013Z' },
  { value: 'name,desc', label: 'Name Z\u2013A' },
]

interface FormData {
  name: string
  address: string
  parentChurchId: number | null
}
interface FormErrors {
  name?: string
  address?: string
}
const emptyForm: FormData = { name: '', address: '', parentChurchId: null }

function SelectFilter({ value, onChange, options, ariaLabel }: {
  value: string; onChange: (v: string) => void
  options: { value: string; label: string }[]
  ariaLabel: string
}) {
  return (
    <div className="relative">
      <select
        value={value}
        aria-label={ariaLabel}
        onChange={(e) => onChange(e.target.value)}
        className="w-[110px] cursor-pointer appearance-none rounded-[6px] border border-line bg-surface py-1.5 pl-2.5 pr-7 text-xs font-medium outline-none font-[inherit] transition-colors duration-150"
        style={{
          color: value ? 'var(--color-ink)' : 'var(--color-ink-muted)',
        }}
        onFocus={(e) => e.currentTarget.style.borderColor = 'var(--color-accent-strong)'}
        onBlur={(e) => e.currentTarget.style.borderColor = 'var(--color-line)'}
      >
        {options.map((opt) => (
          <option key={opt.value} value={opt.value}>{opt.label}</option>
        ))}
      </select>
      <span className="absolute right-1.5 top-1/2 -translate-y-1/2 text-ink-muted pointer-events-none flex">
        <IconChevronDown />
      </span>
    </div>
  )
}

export default function Churches() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const { hasPermission } = useAuth()
  const canCreate = hasPermission(['CHURCHES:CREATE','CHURCH:CREATE'])
  const canUpdate = hasPermission(['CHURCHES:UPDATE','CHURCH:UPDATE'])
  const canDelete = hasPermission(['CHURCHES:DELETE','CHURCH:DELETE'])
  const canRead = hasPermission(['CHURCHES:READ','CHURCHES:VIEW','CHURCH:READ','CHURCH:VIEW'])
  const [page, setPage] = useState(0)
  const [query, setQuery] = useState('')
  const [sort, setSort] = useState('')

  const { data, isLoading } = useChurches(page, PAGE_SIZE, query || undefined, sort || undefined)
  const { data: allData } = useAllChurches()
  const createMut = useCreateChurch()
  const updateMut = useUpdateChurch()
  const deleteMut = useDeleteChurch()

  const [showForm, setShowForm] = useState(false)
  const [editTarget, setEditTarget] = useState<Church | null>(null)
  const [form, setForm] = useState<FormData>(emptyForm)
  const [formErrors, setFormErrors] = useState<FormErrors>({})
  const [deleteTarget, setDeleteTarget] = useState<Church | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [highlightedChurchId, setHighlightedChurchId] = useState<number | null>(null)
  // The created church is pinned to page 1 for the current list session. A
  // background refetch under the default sort could otherwise place it on a
  // later page and silently drop the confirmation the user just saw.
  const [pinnedChurch, setPinnedChurch] = useState<Church | null>(null)
  const [confirmation, setConfirmation] = useState<string | null>(null)
  const churchCardRefs = useRef(new Map<number, HTMLDivElement>())

  function closeForm() {
    setShowForm(false)
    setEditTarget(null)
    setForm(emptyForm)
    setFormErrors({})
  }

  const formDialogRef = useFormModalFocus(showForm, closeForm)

  const churches = data?.content ?? []
  const displayedChurches = useMemo(() => {
    if (!pinnedChurch) return churches
    const withoutPinned = churches.filter((church) => church.id !== pinnedChurch.id)
    return [pinnedChurch, ...withoutPinned]
  }, [churches, pinnedChurch])
  const totalElements = data?.totalElements ?? 0
  const totalPages = data?.totalPages ?? 0
  const allChurches = allData?.content ?? []

  const churchIds = useMemo(() => churches.map((c) => c.id), [churches])
  const adminStatusMap = useChurchesAdminStatus(churchIds)

  useEffect(() => {
    if (highlightedChurchId === null) return
    const node = churchCardRefs.current.get(highlightedChurchId)
    if (!node) return
    const reducedMotion = typeof window !== 'undefined'
      && typeof window.matchMedia === 'function'
      && window.matchMedia('(prefers-reduced-motion: reduce)').matches
    node.scrollIntoView({ behavior: reducedMotion ? 'auto' : 'smooth', block: 'center' })
  }, [highlightedChurchId, data])

  function changePage(nextPage: number) {
    setHighlightedChurchId(null)
    setPinnedChurch(null)
    setPage(nextPage)
  }

  async function finishCreatedChurch(created: Church) {
    setQuery('')
    setSort('')
    setPage(0)
    setShowForm(false)
    setEditTarget(null)
    setForm(emptyForm)
    setFormErrors({})
    const inserted = prependCreatedChurch(queryClient, created, PAGE_SIZE)
    if (!inserted) {
      await queryClient.refetchQueries({ queryKey: ['churches', 0, PAGE_SIZE, undefined, undefined] })
    }
    await insertCreatedChurchIntoLookup(queryClient, created)
    setPinnedChurch(created)
    setHighlightedChurchId(created.id)
    setConfirmation(t('churches.highlighted', { name: created.name }))
    toast.success(t('churches.createdToast', { name: created.name }))
  }

  /**
   * After an ambiguous network/timeout failure, check whether the mutation actually
   * persisted. Only an exact single match (same parent, normalized name, address when
   * supplied) is treated as success; everything else keeps the entered values.
   */
  async function findPersistedChurch(payload: ChurchRequest): Promise<Church | null> {
    const page = await unwrap(churchApi.list(0, 50, payload.name))
    const normalizedName = payload.name.trim().toUpperCase()
    const parentId = payload.parentChurchId ?? null
    const matches = page.content.filter((candidate) => {
      const candidateParentId = candidate.parentChurchId ?? candidate.parentChurch?.id ?? null
      const addressMatches = !payload.address
        || candidate.address?.trim().toLowerCase() === payload.address.trim().toLowerCase()
      return candidate.name.trim().toUpperCase() === normalizedName
        && candidateParentId === parentId
        && addressMatches
    })
    return matches.length === 1 ? matches[0] : null
  }

  function openCreate() {
    setEditTarget(null); setForm(emptyForm); setFormErrors({}); setShowForm(true)
  }

  function openEdit(church: Church) {
    setEditTarget(church)
    setForm({
      name: church.name,
      address: church.address,
      parentChurchId: church.parentChurch?.id ?? church.parentChurchId ?? null,
    })
    setFormErrors({})
    setShowForm(true)
  }

  async function handleSubmit(e: FormEvent) {
    e.preventDefault()
    if (submitting || createMut.isPending || updateMut.isPending) return
    const errors: FormErrors = {}
    if (!form.name.trim()) errors.name = t('validation.required')
    if (!form.address.trim()) errors.address = t('validation.required')
    setFormErrors(errors)
    if (Object.keys(errors).length > 0) {
      toast.error(t('validation.requiredFields'))
      return
    }
    const payload: ChurchRequest = {
      name: form.name.trim(),
      address: form.address.trim(),
      parentChurchId: form.parentChurchId,
    }
    setSubmitting(true)
    try {
      if (editTarget) {
        await updateMut.mutateAsync({ id: editTarget.id, data: payload })
        toast.success(t('common.success'))
        setShowForm(false)
      } else {
        const created = await createMut.mutateAsync(payload)
        await finishCreatedChurch(created)
      }
    } catch (err) {
      const ambiguousCreate = !editTarget
        && err instanceof ApiError
        && (err.status === undefined || err.status === 408 || err.status === 504
          || (typeof err.status === 'number' && err.status >= 500))
      if (ambiguousCreate) {
        try {
          const persisted = await findPersistedChurch(payload)
          if (persisted) {
            await finishCreatedChurch(persisted)
            return
          }
        } catch {
          // Fall through to the actionable error when reconciliation also fails.
        }
      }
      toast.error(getActionableErrorMessage(err, 'Operation failed'))
    } finally {
      setSubmitting(false)
    }
  }

  async function handleDelete() {
    if (!deleteTarget) return
    try {
      await deleteMut.mutateAsync(deleteTarget.id)
      toast.success(t('common.success'))
      setDeleteTarget(null)
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Delete failed')
    }
  }

  function handleSearch(val: string) {
    setHighlightedChurchId(null)
    setPinnedChurch(null)
    setQuery(val)
    setPage(0)
  }

  function parentName(church: Church): string {
    if (church.parentChurch) return church.parentChurch.name
    if (church.parentChurchId) {
      const parent = allChurches.find((c) => c.id === church.parentChurchId)
      if (parent) return parent.name
      return `#${church.parentChurchId}`
    }
    return ''
  }

  const safePage = Math.min(page, Math.max(totalPages - 1, 0))
  const hasFilters = !!query

  return (
    <div className="page space-y-6">
      <div
        role="status"
        aria-live="polite" className="absolute w-[1px] h-[1px] overflow-hidden [clip:rect(0_0_0_0)] whitespace-nowrap">
        {confirmation ?? ''}
      </div>
      <div className="page-header flex flex-wrap items-start justify-between gap-4">
        <div>
          <h2 className="page-title text-2xl font-semibold tracking-tight text-ink">{t('churches.title')}</h2>
          <p className="mt-1 text-sm text-ink-secondary">{t('churches.description')}</p>
        </div>
        {canCreate && (
          <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-accent bg-accent text-on-accent shadow-sm hover:bg-accent-hover" onClick={openCreate}>
            <IconPlus /> {t('churches.createChurch')}
          </button>
        )}
      </div>

      <div className="flex items-center gap-2.5 mb-4 flex-wrap">
        <div className="relative flex-1 min-w-[200px] max-w-[320px]">
          <span className="absolute left-2.5 top-1/2 -translate-y-1/2 text-ink-muted pointer-events-none flex">
            <IconSearch />
          </span>
          <input
            type="text"
            value={query}
            onChange={(e) => handleSearch(e.target.value)}
            placeholder="Search churches by name or address" className="w-full pt-1.75 pr-8 pb-1.75 pl-8 border border-line rounded-[6px] bg-surface text-ink text-[0.8125rem] outline-none font-[inherit] transition-colors duration-150"onFocus={(e) => e.currentTarget.style.borderColor = 'var(--color-accent-strong)'}
            onBlur={(e) => e.currentTarget.style.borderColor = 'var(--color-line)'}
          />
          {query && (
            <button aria-label="Clear search" className="absolute right-1.5 top-1/2 -translate-y-1/2 flex items-center justify-center w-4.5 h-4.5 border-0 rounded-full bg-page text-ink-muted cursor-pointer p-0 search-clear"onClick={() => handleSearch('')}
            >
              <IconX />
            </button>
          )}
        </div>
        <div className="flex items-center gap-1 ml-auto">
          {hasFilters && (
            <button className="inline-flex items-center gap-1 px-2.5 py-1.5 text-xs font-medium border border-line rounded-[6px] bg-surface text-ink-secondary cursor-pointer font-[inherit] transition-colors duration-[120ms]"onMouseEnter={(e) => e.currentTarget.style.background = 'var(--color-page)'}
              onMouseLeave={(e) => e.currentTarget.style.background = 'var(--color-surface)'}
              onClick={() => { setHighlightedChurchId(null); setPinnedChurch(null); setQuery(''); setPage(0) }}
            >
              <IconX /> Clear
            </button>
          )}
          <SelectFilter value={sort} onChange={(v) => { setHighlightedChurchId(null); setPinnedChurch(null); setSort(v); setPage(0) }} options={SORTS} ariaLabel={t('churches.sort')} />
          {totalElements > 0 && (
            <span className="text-xs text-ink-muted whitespace-nowrap ml-1">
              {totalElements} church{totalElements !== 1 ? 'es' : ''}
            </span>
          )}
        </div>
      </div>

      {isLoading && (
        <div className="grid grid-cols-[repeat(auto-fill,minmax(320px,1fr))] gap-3.5">
          {Array.from({ length: 6 }, (_, i) => <Skeleton.Card key={i} />)}
        </div>
      )}

      {!isLoading && churches.length === 0 && (
        <div className="text-center px-4 py-16 text-ink-muted text-sm">
          <div className="w-[48px] h-[48px] rounded-full bg-page mx-auto mt-0 mb-3 flex items-center justify-center text-ink-muted">
            <IconChurch />
          </div>
          {query ? 'No churches match your search' : 'No churches found'}
        </div>
      )}

      {!isLoading && churches.length > 0 && (
        <>
          <div className="grid grid-cols-[repeat(auto-fill,minmax(320px,1fr))] gap-3.5">
            {displayedChurches.map((church) => {
              const parent = parentName(church)
              const pastorCount = church.pastors?.length ?? 0
              const elderCount = church.elders?.length ?? 0
              const deaconCount = church.deacons?.length ?? 0
              return (
                <div
                  key={church.id}
                  ref={(node) => {
                    if (node) churchCardRefs.current.set(church.id, node)
                    else churchCardRefs.current.delete(church.id)
                  }}
                  className={`${church.id === highlightedChurchId ? 'church-card church-card--highlight' : 'church-card'} bg-surface border border-line rounded-[12px] px-4.5 py-4 cursor-pointer transition-[box-shadow,transform] duration-200`}
                  onMouseEnter={(e) => {
                    e.currentTarget.style.boxShadow = '0 4px 16px rgba(0,0,0,0.08)'
                    e.currentTarget.style.transform = 'translateY(-2px)'
                    e.currentTarget.style.borderColor = 'color-mix(in srgb, var(--color-accent-strong) 25%, var(--color-line))'
                  }}
                  onMouseLeave={(e) => {
                    e.currentTarget.style.boxShadow = 'none'
                    e.currentTarget.style.transform = 'none'
                    e.currentTarget.style.borderColor = 'var(--color-line)'
                  }}
                  onClick={() => navigate(`/churches/${church.id}`)}
                >
                  <div className="flex items-start gap-3">
                    <div className="flex items-center justify-center w-[44px] h-[44px] rounded-[10px] bg-[linear-gradient(135deg,var(--color-accent-strong),var(--color-nav))] text-white text-lg font-bold shrink-0">
                      {(church.name || '')[0] || '?'}
                    </div>
                    <div className="flex-1 min-w-0">
                      <div className="text-[0.9375rem] font-semibold text-ink mb-0.5 flex items-center gap-1.5">
                        <span className="overflow-hidden text-ellipsis whitespace-nowrap">{church.name}</span>
                        {adminStatusMap.get(church.id) && (
                          <span className="inline-flex items-center gap-0.75 px-1.5 py-[0.0625rem] rounded-full text-[0.5625rem] font-bold uppercase tracking-[0.03em] bg-[color-mix(in_srgb,var(--color-accent)_12%,transparent)] text-accent shrink-0">
                            <IconShield /> Admin
                          </span>
                        )}
                      </div>
                      {church.address && (
                        <div className="flex items-center gap-1 text-xs text-ink-secondary">
                          <IconMapPin /> {church.address}
                        </div>
                      )}
                      {parent && (
                        <div className="flex items-center gap-1 text-xs text-ink-muted mt-0.5">
                          <IconHierarchy /> Sub of {parent}
                        </div>
                      )}
                    </div>
                  </div>
                  <div className="flex items-center gap-2 mt-3 pt-3 border-t border-line">
                    {(pastorCount > 0 || elderCount > 0 || deaconCount > 0) ? (
                      <div className="flex gap-1 flex-wrap">
                        {pastorCount > 0 && (
                          <span className="px-1.75 py-0.5 rounded-full text-[0.625rem] font-semibold bg-[color-mix(in_srgb,var(--color-accent-strong)_8%,transparent)] text-accent-strong border border-[color:color-mix(in_srgb,var(--color-accent-strong)_15%,transparent)]">
                            {pastorCount} pastor{pastorCount !== 1 ? 's' : ''}
                          </span>
                        )}
                        {elderCount > 0 && (
                          <span className="px-1.75 py-0.5 rounded-full text-[0.625rem] font-semibold bg-[color-mix(in_srgb,var(--color-ink-muted)_10%,transparent)] text-ink-secondary border border-[color:color-mix(in_srgb,var(--color-ink-muted)_15%,transparent)]">
                            {elderCount} elder{elderCount !== 1 ? 's' : ''}
                          </span>
                        )}
                        {deaconCount > 0 && (
                          <span className="px-1.75 py-0.5 rounded-full text-[0.625rem] font-semibold bg-[color-mix(in_srgb,var(--color-success)_10%,transparent)] text-success border border-[color:color-mix(in_srgb,var(--color-success)_15%,transparent)]">
                            {deaconCount} deacon{deaconCount !== 1 ? 's' : ''}
                          </span>
                        )}
                      </div>
                    ) : (
                      <span className="text-[0.6875rem] text-ink-muted italic">
                        No leadership assigned
                      </span>
                    )}
                    <div className="ml-auto flex gap-0.5">
                      {canRead && (
                        <button className="flex items-center justify-center w-[28px] h-[28px] border-0 rounded-[6px] bg-transparent text-ink-muted cursor-pointer transition-colors duration-[120ms]"onMouseEnter={(e) => { e.currentTarget.style.background = 'var(--color-page)'; e.currentTarget.style.color = 'var(--color-ink)' }}
                          onMouseLeave={(e) => { e.currentTarget.style.background = 'transparent'; e.currentTarget.style.color = 'var(--color-ink-muted)' }}
                          onClick={(e) => { e.stopPropagation(); navigate(`/churches/${church.id}`) }}
                          title="View"
                        >
                          <IconEye />
                        </button>
                      )}
                      {canUpdate && (
                        <button className="flex items-center justify-center w-[28px] h-[28px] border-0 rounded-[6px] bg-transparent text-ink-muted cursor-pointer transition-colors duration-[120ms]"onMouseEnter={(e) => { e.currentTarget.style.background = 'var(--color-page)'; e.currentTarget.style.color = 'var(--color-ink)' }}
                          onMouseLeave={(e) => { e.currentTarget.style.background = 'transparent'; e.currentTarget.style.color = 'var(--color-ink-muted)' }}
                          onClick={(e) => { e.stopPropagation(); openEdit(church) }}
                          title="Edit"
                        >
                          <IconEdit />
                        </button>
                      )}
                      {canDelete && (
                        <button className="flex items-center justify-center w-[28px] h-[28px] border-0 rounded-[6px] bg-transparent text-ink-muted cursor-pointer transition-colors duration-[120ms]"onMouseEnter={(e) => { e.currentTarget.style.background = 'color-mix(in srgb, var(--color-danger) 10%, transparent)'; e.currentTarget.style.color = 'var(--color-danger)' }}
                          onMouseLeave={(e) => { e.currentTarget.style.background = 'transparent'; e.currentTarget.style.color = 'var(--color-ink-muted)' }}
                          onClick={(e) => { e.stopPropagation(); setDeleteTarget(church) }}
                          title="Delete"
                        >
                          <IconTrash />
                        </button>
                      )}
                    </div>
                  </div>
                </div>
              )
            })}
          </div>

          <div className="flex flex-wrap items-center gap-1 pt-4 justify-end mt-5! pagination" >
            <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted btn btn-sm btn-outline" disabled={totalPages <= 1 || safePage === 0} onClick={() => changePage(0)}>«</button>
            <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted btn btn-sm btn-outline" disabled={totalPages <= 1 || safePage === 0} onClick={() => changePage(safePage - 1)}>‹</button>
            {Array.from({ length: Math.max(totalPages, 1) }, (_, i) => i)
              .filter((i) => totalPages <= 1 || i === 0 || i === totalPages - 1 || Math.abs(i - safePage) <= 1)
              .map((i, idx, arr) => (
                <span key={i} className="contents">
                  {totalPages > 1 && idx > 0 && arr[idx - 1] !== i - 1 && <span className="px-2 text-xs text-ink-muted pagination-ellipsis">…</span>}
                  <button className={`inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs ${i === safePage ? 'btn btn-sm btn-primary' : 'btn btn-sm btn-outline'}`} disabled={totalPages <= 1} onClick={() => changePage(i)}>{i + 1}</button>
                </span>
              ))}
            <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted btn btn-sm btn-outline" disabled={totalPages <= 1 || safePage >= totalPages - 1} onClick={() => changePage(safePage + 1)}>›</button>
            <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted btn btn-sm btn-outline" disabled={totalPages <= 1 || safePage >= totalPages - 1} onClick={() => changePage(totalPages - 1)}>»</button>
          </div>
        </>
      )}

      {showForm && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink/60 p-4 backdrop-blur-sm mf-overlay" onClick={closeForm}>
          <div
            className="flex max-h-[90vh] w-full min-w-0 max-w-3xl flex-col overflow-hidden rounded-card border border-line bg-surface shadow-overlay mf-dialog"
            role="dialog"
            aria-modal="true"
            aria-label={editTarget ? 'Edit Church' : 'Create Church'}
            tabIndex={-1}
            ref={formDialogRef}
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-start justify-between gap-4 border-b border-line px-6 py-4 mf-header">
              <div className="flex h-10 w-10 items-center justify-center rounded-lg bg-accent/10 text-accent-strong"><IconChurch /></div>
              <div className="text-sm text-ink-secondary">
                <h3 className="text-lg font-semibold text-ink">{editTarget ? 'Edit Church' : t('churches.createChurch')}</h3>
                <p className="text-xs text-ink-muted">{editTarget ? 'Update church information' : 'Add a new church to the system'}</p>
              </div>
              <button className="inline-flex h-8 w-8 items-center justify-center rounded-md text-ink-muted hover:bg-surface-muted hover:text-ink mf-close" onClick={closeForm}><IconClose /></button>
            </div>
            <form className="mf-form flex min-h-0 flex-1 flex-col" onSubmit={handleSubmit} noValidate>
              <div className="mf-body min-w-0 flex-1 overflow-y-auto px-6 py-5">
                <div className="space-y-4 rounded-card border border-line bg-surface p-5 shadow-card">
                  <h4 className="text-base font-semibold text-ink"><IconChurch /> Church Details</h4>
                  <div className="grid gap-4 sm:grid-cols-2">
                    <div className="flex flex-col gap-1.5 mf-field">
                      <label className="text-sm font-medium text-ink mf-label" htmlFor="church-name-input">{t('churches.name')} <span className="text-danger">*</span></label>
                      <div className="relative">
                        <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><IconChurch /></span>
                        <input
                          id="church-name-input"
                          className={`w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9${formErrors.name ? ' mf-input-invalid' : ''}`}
                          value={form.name}
                          onChange={(e) => {
                            setForm((prev) => ({ ...prev, name: e.target.value }))
                            if (formErrors.name) setFormErrors((prev) => ({ ...prev, name: undefined }))
                          }}
                          aria-invalid={!!formErrors.name}
                          aria-describedby={formErrors.name ? 'church-name-error' : undefined}
                          required
                        />
                        {formErrors.name && (
                          <span id="church-name-error" className="mf-field-error text-xs font-medium text-danger block! mt-1! text-xs! text-danger!" role="alert" >
                            {formErrors.name}
                          </span>
                        )}
                      </div>
                    </div>
                    <div className="flex flex-col gap-1.5 mf-field sm:col-span-2">
                      <label className="text-sm font-medium text-ink mf-label" htmlFor="church-address-input">{t('churches.address')} <span className="text-danger">*</span></label>
                      <div className="relative">
                        <span className="absolute left-3 top-3 text-ink-muted flex pointer-events-none"><IconMapPin /></span>
                        <textarea
                          id="church-address-input"
                          className={`w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9 resize-y${formErrors.address ? ' mf-input-invalid' : ''}`}
                          value={form.address}
                          onChange={(e) => {
                            setForm((prev) => ({ ...prev, address: e.target.value }))
                            if (formErrors.address) setFormErrors((prev) => ({ ...prev, address: undefined }))
                          }}
                          aria-invalid={!!formErrors.address}
                          aria-describedby={formErrors.address ? 'church-address-error' : undefined}
                          rows={2}
                          required
                        />
                        {formErrors.address && (
                          <span id="church-address-error" className="mf-field-error text-xs font-medium text-danger block! mt-1! text-xs! text-danger!" role="alert" >
                            {formErrors.address}
                          </span>
                        )}
                      </div>
                    </div>
                    <div className="flex flex-col gap-1.5 mf-field sm:col-span-2">
                      <label className="text-sm font-medium text-ink mf-label">{t('churches.parentChurch')}</label>
                      <SearchableSelect
                        options={allChurches.map((c) => ({ id: c.id, label: c.name }))}
                        value={form.parentChurchId}
                        onChange={(id) => setForm((prev) => ({ ...prev, parentChurchId: id }))}
                        placeholder="Search parent church..."
                        excludeIds={editTarget ? new Set([editTarget.id]) : undefined}
                      />
                    </div>
                  </div>
                </div>
              </div>
              <div className="flex items-center justify-end gap-2 border-t border-line px-6 py-4 mf-footer">
                <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium mf-btn border-line-strong bg-surface text-ink-secondary hover:bg-surface-muted mf-btn-cancel" onClick={closeForm}><IconX /> {t('common.cancel')}</button>
                <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium mf-btn bg-accent text-on-accent hover:bg-accent-hover mf-btn-save" disabled={submitting || updateMut.isPending || createMut.isPending}>
                  {(submitting || updateMut.isPending || createMut.isPending) && <span className="inline-block h-4 w-4 animate-spin rounded-full border-2 border-current border-t-transparent mf-spinner" />}
                  {(submitting || updateMut.isPending || createMut.isPending) ? 'Saving...' : <><IconCheck /> {t('common.save')}</>}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      <ConfirmDialog
        open={!!deleteTarget}
        title={t('churches.confirmDelete')}
        message={t('churches.deleteWarning')}
        onConfirm={handleDelete}
        onCancel={() => setDeleteTarget(null)}
        danger
        loading={deleteMut.isPending}
      />
    </div>
  )
}
