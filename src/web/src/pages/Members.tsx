import { useEffect, useId, useRef, useState, useMemo, type FocusEvent as ReactFocusEvent, type FormEvent, type KeyboardEvent as ReactKeyboardEvent } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import toast from 'react-hot-toast'
import {
  usePeopleList, useCreatePerson, useUpdatePerson, useDeletePerson, useMakeChurchAdmin,
  useRetryMemberCredential,
} from '../hooks/usePeople'
import { useChurch, useChurches } from '../hooks/useChurches'
import { useBodyScrollLock } from '../hooks/useBodyScrollLock'
import { useAuth } from '../context/AuthContext'
import ConfirmDialog from '../shared/components/ConfirmDialog'
import Skeleton from '../shared/components/Skeleton'
import ChurchCombobox from '../components/ChurchCombobox'
import CredentialReveal from '../components/CredentialReveal'
import {
  getMemberApiErrorCode, getMemberChurchError, peopleApi,
  type Church, type Person, type MemberCreateResponse, type OneTimeCredential,
} from '../services/api'
import {
  SearchIcon,
  XIcon,
  CheckIcon,
  EyeIcon,
  EditIcon,
  TrashIcon,
  ShieldIcon,
  ChevronDownIcon,
  PlusIcon,
  MapPinIcon,
  MailIcon,
  PhoneIcon,
  UserIcon,
  FacebookBrandIcon,
  StarIcon,
  PagingFirstIcon,
  PagingPrevIcon,
  PagingNextIcon,
  PagingLastIcon,
} from '../components/icons'

const PAGE_SIZE = 12

interface FormData {
  firstName: string; lastName: string; middleName: string; emailAddress: string; tel: string
  gender: string; address: string; isBaptised: boolean; churchId: string
  serialNumber: string; dateOfBaptism: string; worshipCenter: string
  bibleVerse: string; baptisedBy: string; remark: string
}
const emptyForm: FormData = {
  firstName: '', lastName: '', middleName: '', emailAddress: '', tel: '',
  gender: 'Female', address: '', isBaptised: false, churchId: '',
  serialNumber: '', dateOfBaptism: '', worshipCenter: '',
  bibleVerse: '', baptisedBy: '', remark: '',
}

type CreationOutcomeKind = 'ISSUED' | 'PENDING' | 'FAILED'

interface CreationOutcome {
  member: MemberCreateResponse
  name: string
  kind: CreationOutcomeKind
}

type FieldErrors = Partial<Record<keyof FormData, string>>

const FIELD_ORDER: Array<keyof FormData> = ['firstName', 'lastName', 'tel', 'churchId']
const FIELD_ELEMENT_IDS: Partial<Record<keyof FormData, string>> = {
  firstName: 'member-first-name',
  lastName: 'member-last-name',
  tel: 'member-phone',
  churchId: 'member-church-combobox',
}

const FOCUSABLE_SELECTOR =
  'button:not([disabled]), a[href], input:not([disabled]), select:not([disabled]), ' +
  'textarea:not([disabled]), [tabindex]:not([tabindex="-1"])'

function canonicalDigits(value: string | undefined): string {
  return (value ?? '').replace(/\D/g, '')
}

/** A lost/timed-out create must be reconciled before a retry can send another request. */
function looksLikeTimedOutCreate(err: unknown): boolean {
  if (!err || typeof err !== 'object') return false
  const status = (err as { status?: number }).status
  const message = err instanceof Error ? err.message : String((err as { message?: unknown }).message ?? '')
  return status === undefined && /timeout|timed out|network|failed to fetch|abort|socket/i.test(message)
}

function getBaptised(p: Person) {
  return p.baptised ?? p.isBaptised ?? false
}

/** Below 600px the directory renders stacked cards; tablet/desktop keep the table.
 * The 600px boundary is the phone-tier edge from the viewport layout contract
 * (`--breakpoint-tablet: 600px` / `--tier-phone-max: 599px` in theme.css). */
const NARROW_VIEWPORT_QUERY = '(max-width: 599px)'

function useNarrowViewport() {
  const [isNarrow, setIsNarrow] = useState(() =>
    typeof window !== 'undefined' && typeof window.matchMedia === 'function'
      ? window.matchMedia(NARROW_VIEWPORT_QUERY).matches
      : false,
  )
  useEffect(() => {
    if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return
    const query = window.matchMedia(NARROW_VIEWPORT_QUERY)
    const update = () => setIsNarrow(query.matches)
    update()
    query.addEventListener('change', update)
    return () => query.removeEventListener('change', update)
  }, [])
  return isNarrow
}

const GENDERS = ['', 'Male', 'Female'] as const
const STATUSES = ['', 'Communicant', 'Non-communicant'] as const
const SORTS = [
  { value: '', label: 'Default' },
  { value: 'firstName,asc', label: 'Name A\u2013Z' },
  { value: 'firstName,desc', label: 'Name Z\u2013A' },
  { value: 'dateOfBirth,asc', label: 'Age \u2191' },
  { value: 'dateOfBirth,desc', label: 'Age \u2193' },
]

function SelectFilter({ value, onChange, options, placeholder }: {
  value: string; onChange: (v: string) => void
  options: readonly string[] | { value: string; label: string }[]
  placeholder?: string
}) {
  const items = typeof options[0] === 'string'
    ? (options as unknown as readonly string[]).map((o) => ({ value: o, label: o || placeholder || 'All' }))
    : (options as { value: string; label: string }[])

  // Keyboard commit for the filter/sort selects. A closed native dropdown does not
  // commit ArrowUp/ArrowDown/Home/End portably: headless Chromium/Firefox/WebKit
  // deliver keydown but never translate it into a selection change, and WebKit opens
  // the popup instead of committing. Committing the neighbouring option
  // synchronously keeps one keypress === one filter/sort change everywhere, with
  // focus staying on the select so the focus ring never drops.
  function commitOptionIndex(next: number) {
    if (items.length === 0) return
    const clamped = Math.max(0, Math.min(items.length - 1, next))
    const nextValue = items[clamped].value
    if (nextValue !== value) onChange(nextValue)
  }

  function handleSelectKeyDown(event: ReactKeyboardEvent<HTMLSelectElement>) {
    const current = items.findIndex((opt) => opt.value === value)
    switch (event.key) {
      case 'ArrowDown':
        event.preventDefault()
        commitOptionIndex((current === -1 ? -1 : current) + 1)
        break
      case 'ArrowUp':
        event.preventDefault()
        commitOptionIndex((current === -1 ? items.length : current) - 1)
        break
      case 'Home':
        event.preventDefault()
        commitOptionIndex(0)
        break
      case 'End':
        event.preventDefault()
        commitOptionIndex(items.length - 1)
        break
      default:
        break
    }
  }

  return (
    <div className="relative">
      <select
        value={value}
        onChange={(e) => onChange(e.target.value)}
        onKeyDown={handleSelectKeyDown}
        aria-label={placeholder ?? 'Filter'}
        className="w-27.5 max-w-full cursor-pointer appearance-none rounded-sm border border-line bg-surface py-1.5 pl-2.5 pr-7 text-xs font-medium outline-none font-inherit transition-colors duration-150"
        style={{
          color: value ? 'var(--color-ink)' : 'var(--color-ink-muted)',
        }}
        onFocus={(e) => e.currentTarget.style.borderColor = 'var(--color-accent-strong)'}
        onBlur={(e) => e.currentTarget.style.borderColor = 'var(--color-line)'}
      >
        {items.map((opt) => (
          <option key={opt.value} value={opt.value}>{opt.label}</option>
        ))}
      </select>
      <span className="absolute right-1.5 top-1/2 -translate-y-1/2 text-ink-muted pointer-events-none flex">
        <ChevronDownIcon size={11} />
      </span>
    </div>
  )
}

export default function Members() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const { hasPermission, user } = useAuth()
  const [searchParams, setSearchParams] = useSearchParams()
  const canCreate = hasPermission(['MEMBERS:CREATE'])
  const canUpdate = hasPermission(['MEMBERS:UPDATE'])
  const canDelete = hasPermission(['MEMBERS:DELETE'])
  const canMakeAdmin = hasPermission(['CHURCHES:UPDATE','CHURCH:UPDATE']) && hasPermission(['MEMBERS:UPDATE'])

  const [query, setQuery] = useState(() => searchParams.get('q') ?? '')
  const [page, setPage] = useState(() => {
    const parsed = Number(searchParams.get('page') ?? '0')
    return Number.isFinite(parsed) && parsed >= 0 ? parsed : 0
  })
  const [position, setPosition] = useState(() => searchParams.get('position') ?? '')
  const [genderFilter, setGenderFilter] = useState(() => searchParams.get('gender') ?? '')
  const [statusFilter, setStatusFilter] = useState(() => searchParams.get('status') ?? '')
  const [sort, setSort] = useState(() => searchParams.get('sort') ?? '')
  const isNarrowViewport = useNarrowViewport()

  // Keep list state in the URL so returning from a detail restores the same view.
  useEffect(() => {
    const next = new URLSearchParams()
    if (query) next.set('q', query)
    if (page > 0) next.set('page', String(page))
    if (position) next.set('position', position)
    if (genderFilter) next.set('gender', genderFilter)
    if (statusFilter) next.set('status', statusFilter)
    if (sort) next.set('sort', sort)
    setSearchParams(next, { replace: true })
  }, [query, page, position, genderFilter, statusFilter, sort, setSearchParams])

  // A single-church probe distinguishes "no members in my managed scope" from "I have no
  // managed scope at all". The members response itself cannot express that distinction.
  const { data: scopeProbe } = useChurches(0, 1)
  const hasNoManagedScope = !!scopeProbe && scopeProbe.totalElements === 0

  const { data: pageResponse, isLoading, refetch } = usePeopleList({
    search: query || undefined,
    position: position || undefined,
    sort: sort || undefined,
    baptised: statusFilter === 'Communicant' ? 'true'
      : statusFilter === 'Non-communicant' ? 'false'
      : undefined,
    page,
    size: PAGE_SIZE,
  })

  const serverData = pageResponse?.content ?? []
  const totalPages = pageResponse?.totalPages ?? 1
  const totalElements = pageResponse?.totalElements ?? 0

  const filtered = useMemo(() => {
    let items = serverData
    if (genderFilter) {
      items = items.filter((p) => p.gender?.toLowerCase() === genderFilter.toLowerCase())
    }
    if (statusFilter) {
      const wantCommunicant = statusFilter === 'Communicant'
      items = items.filter((p) => {
        const b = getBaptised(p)
        return wantCommunicant ? b : !b
      })
    }
    return items
  }, [serverData, genderFilter, statusFilter])

  const churchHasAdmin = useMemo(() => {
    const map = new Map<number, boolean>()
    for (const p of serverData) {
      if (p.admin && p.church?.id) map.set(p.church.id, true)
    }
    return map
  }, [serverData])

  const createMut = useCreatePerson()
  const updateMut = useUpdatePerson()
  const deleteMut = useDeletePerson()
  const makeAdminMut = useMakeChurchAdmin()
  const retryMut = useRetryMemberCredential()

  const [showForm, setShowForm] = useState(false)
  const [editing, setEditing] = useState<Person | null>(null)
  const [form, setForm] = useState<FormData>(emptyForm)
  const [selectedChurch, setSelectedChurch] = useState<Church | null>(null)
  const [churchError, setChurchError] = useState<string | null>(null)
  const [deleteTarget, setDeleteTarget] = useState<Person | null>(null)
  const [adminTarget, setAdminTarget] = useState<Person | null>(null)

  // Authoritative creation outcome. A credential object exists only for the single render
  // following an ISSUED response; it is never stored or re-fetched.
  const [outcome, setOutcome] = useState<CreationOutcome | null>(null)
  const [credential, setCredential] = useState<OneTimeCredential | null>(null)
  const [retryFeedback, setRetryFeedback] = useState<CreationOutcomeKind | null>(null)
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({})
  const [formSummary, setFormSummary] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [hiddenMemberName, setHiddenMemberName] = useState<string | null>(null)
  const submitGuardRef = useRef(false)
  // Set after a lost/timeout create; the next submit looks the member up by phone first instead
  // of blindly creating a duplicate.
  const reconcileBeforeRetryRef = useRef(false)

  // Add-member dialog shell: focus management, scroll lock, and discard protection.
  const dialogRef = useRef<HTMLDivElement>(null)
  const dialogTitleId = useId()
  const dialogOpenerRef = useRef<HTMLElement | null>(null)
  const cleanBaselineRef = useRef('')
  const requestCloseRef = useRef<() => void>(() => {})
  const [discardOpen, setDiscardOpen] = useState(false)
  useBodyScrollLock(showForm)

  const CHURCH_INPUT_ID = 'member-church-combobox'
  // Load the saved church by id when editing so a church outside the first
  // search page still renders as the named selected value before searching.
  const { data: fetchedChurch } = useChurch(editing?.church?.id ?? null)

  useEffect(() => {
    if (fetchedChurch && form.churchId && String(fetchedChurch.id) === form.churchId) {
      setSelectedChurch(fetchedChurch)
    }
  }, [fetchedChurch, form.churchId])

  useEffect(() => {
    if (churchError && showForm) {
      document.getElementById(CHURCH_INPUT_ID)?.focus()
    }
  }, [churchError, showForm])

  function openCreate(opener?: HTMLElement | null) {
    dialogOpenerRef.current = opener ?? null
    setEditing(null)
    setForm(emptyForm)
    setSelectedChurch(null)
    setChurchError(null)
    setFieldErrors({})
    setFormSummary(null)
    cleanBaselineRef.current = JSON.stringify(emptyForm)
    setShowForm(true)
  }
  function openEdit(p: Person, opener?: HTMLElement | null) {
    dialogOpenerRef.current = opener ?? null
    const rec = p.baptismRecord
    const nextForm: FormData = {
      firstName: p.firstName, lastName: p.lastName, middleName: p.middleName || '',
      emailAddress: p.emailAddress || '', tel: p.tel || '',
      gender: p.gender, address: p.address || '',
      isBaptised: getBaptised(p), churchId: p.church?.id ? String(p.church.id) : '',
      serialNumber: rec?.serialNumber ? String(rec.serialNumber) : '',
      dateOfBaptism: rec?.dateOfBaptism || '',
      worshipCenter: rec?.worshipCenter || '',
      bibleVerse: rec?.bibleVerse || '',
      baptisedBy: rec?.baptizedBy || '',
      remark: rec?.remark || '',
    }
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
    setCredential(null)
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
  requestCloseRef.current = requestClose

  function discardAndClose() {
    setDiscardOpen(false)
    closeForm()
  }

  // Remember what opened the dialog, focus the first editable control, and return focus to the
  // invoker on close so keyboard/screen-reader users never lose their place on the page.
  useEffect(() => {
    if (!showForm) return
    // Dialogs opened from a click pass their trigger explicitly: WebKit does not focus buttons on
    // click, so `document.activeElement` alone would restore focus to <body> on close.
    if (!dialogOpenerRef.current) {
      dialogOpenerRef.current = document.activeElement as HTMLElement | null
    }
    const firstField = document.getElementById('member-first-name')
    if (firstField) {
      firstField.focus()
    } else {
      dialogRef.current?.querySelector<HTMLElement>(FOCUSABLE_SELECTOR)?.focus()
    }
    return () => {
      const opener = dialogOpenerRef.current
      dialogOpenerRef.current = null
      if (opener && opener !== document.body && typeof opener.focus === 'function') opener.focus()
    }
  }, [showForm])

  // Trap Tab/Shift+Tab inside the dialog, pull escaped focus back, and translate Escape into the
  // same guarded close used by the close button and the overlay. The trap stays dormant while the
  // discard confirmation owns focus, so the two modal layers never fight over it.
  useEffect(() => {
    if (!showForm || discardOpen) return

    function focusableElements(): HTMLElement[] {
      const dialog = dialogRef.current
      if (!dialog) return []
      return Array.from(dialog.querySelectorAll<HTMLElement>(FOCUSABLE_SELECTOR))
    }

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === 'Escape') {
        event.preventDefault()
        requestCloseRef.current()
        return
      }
      if (event.key !== 'Tab') return
      const elements = focusableElements()
      if (elements.length === 0) return
      const first = elements[0]
      const last = elements[elements.length - 1]
      const active = document.activeElement
      const inside = !!dialogRef.current?.contains(active)
      const index = elements.indexOf(active as HTMLElement)
      // Drive the cycle explicitly rather than only correcting at the boundaries: WebKit can
      // hand focus to the browser chrome on the final Tab without matching our selector order.
      if (event.shiftKey) {
        event.preventDefault()
        if (!inside || index <= 0) last.focus()
        else elements[index - 1].focus()
        return
      }
      event.preventDefault()
      if (!inside || index === -1 || index >= elements.length - 1) first.focus()
      else elements[index + 1].focus()
    }

    function handleFocusIn(event: FocusEvent) {
      const dialog = dialogRef.current
      if (!dialog) return
      if (event.target instanceof Node && dialog.contains(event.target)) return
      focusableElements()[0]?.focus()
    }

    document.addEventListener('keydown', handleKeyDown)
    document.addEventListener('focusin', handleFocusIn)
    return () => {
      document.removeEventListener('keydown', handleKeyDown)
      document.removeEventListener('focusin', handleFocusIn)
    }
  }, [showForm, discardOpen])

  // Keep the panel inside the viewport when an ancestor is CSS-zoomed (the
  // locale/zoom suite zooms `document.body` to 200%, which doubles lengths
  // like `90vh` so flex centering pushes the top edge off-viewport). The
  // overlay is viewport-locked via `position: fixed`, so its rendered-vs-layout
  // height ratio measures the effective zoom; applying the inverse to the
  // panel restores the designed box with its internal scroll region intact.
  // At normal zoom the ratio is 1 and no style is applied.
  // The body-attribute MutationObserver alone is not a prompt trigger: in
  // Firefox its delivery of a body `zoom` change lags by seconds, so the
  // panel stays uncompensated past the containment assert while a
  // ResizeObserver on the viewport-locked overlay fires in ~50ms (body zoom
  // always changes the overlay's rendered box). Setting the panel zoom never
  // resizes the overlay itself, so the observer cannot loop on its own
  // correction and the compensation stays idempotent.
  useEffect(() => {
    if (!showForm) return
    function compensateZoom() {
      const panel = dialogRef.current
      const scope = panel?.parentElement
      if (!panel || !scope) return
      const layoutHeight = scope.offsetHeight
      const renderedHeight = scope.getBoundingClientRect().height
      if (!layoutHeight || !renderedHeight) return
      const effectiveZoom = renderedHeight / layoutHeight
      if (!Number.isFinite(effectiveZoom) || effectiveZoom <= 0) return
      if (Math.abs(effectiveZoom - 1) < 0.02) {
        if (panel.style.zoom) panel.style.zoom = ''
        return
      }
      const next = String(1 / effectiveZoom)
      if (panel.style.zoom !== next) panel.style.zoom = next
    }

    compensateZoom()
    const observer = new MutationObserver(compensateZoom)
    observer.observe(document.body, { attributes: true, attributeFilter: ['style', 'class'] })
    let overlayObserver: ResizeObserver | null = null
    const overlay = dialogRef.current?.parentElement
    if (overlay && typeof ResizeObserver !== 'undefined') {
      overlayObserver = new ResizeObserver(compensateZoom)
      overlayObserver.observe(overlay)
    }
    window.addEventListener('resize', compensateZoom)
    return () => {
      observer.disconnect()
      overlayObserver?.disconnect()
      window.removeEventListener('resize', compensateZoom)
      if (dialogRef.current) dialogRef.current.style.zoom = ''
    }
  }, [showForm])

  // Keep the focused field visible when the on-screen keyboard shrinks the viewport or validation
  // messages grow the scrollable body.
  function handleDialogFocus(event: ReactFocusEvent<HTMLDivElement>) {
    const target = event.target as HTMLElement
    target.scrollIntoView?.({ block: 'nearest' })
  }

  function clearFieldError(field: keyof FormData) {
    setFieldErrors((current) => {
      if (!current[field]) return current
      const next = { ...current }
      delete next[field]
      return next
    })
    if (formSummary) setFormSummary(null)
  }

  function buildPayload(): Record<string, unknown> {
    const payload: Record<string, unknown> = {
      firstName: form.firstName, lastName: form.lastName, middleName: form.middleName || null,
      emailAddress: form.emailAddress, tel: form.tel, gender: form.gender,
      address: form.address, isBaptised: form.isBaptised,
      churchId: form.churchId ? Number(form.churchId) : null,
    }
    if (form.isBaptised) {
      payload.serialNumber = form.serialNumber ? Number(form.serialNumber) : null
      payload.dateOfBaptism = form.dateOfBaptism || null
      payload.worshipCenter = form.worshipCenter || null
      payload.bibleVerse = form.bibleVerse || null
      payload.baptisedBy = form.baptisedBy || null
      payload.remark = form.remark || null
    }
    return payload
  }

  function validateCreateForm(): FieldErrors {
    const errors: FieldErrors = {}
    if (!form.firstName.trim()) errors.firstName = t('members.outcome.firstNameRequired')
    if (!form.lastName.trim()) errors.lastName = t('members.outcome.lastNameRequired')
    if (!form.tel.trim()) errors.tel = t('members.outcome.phoneRequired')
    if (!form.churchId) errors.churchId = t('members.churchRequired')
    return errors
  }

  function focusFirstInvalid(errors: FieldErrors) {
    const field = FIELD_ORDER.find((candidate) => errors[candidate])
    if (!field) return
    const element = document.getElementById(FIELD_ELEMENT_IDS[field] ?? '')
    if (!element) return
    element.focus()
    element.scrollIntoView?.({ block: 'nearest' })
  }

  function isHiddenByActiveFilters() {
    return !!(query || position || genderFilter || statusFilter || sort || page > 0)
  }

  async function findExistingMemberByPhone(tel: string): Promise<Person | null> {
    const digits = canonicalDigits(tel)
    if (!digits) return null
    try {
      // The stored `tel` is canonical (digits only), so a formatted `+234 801 …` term would
      // never LIKE-match it. Search with the same canonical digits we compare against.
      const res = await peopleApi.list({ search: digits, size: 5 })
      if (res.error) return null
      return res.data?.content?.find((candidate) => canonicalDigits(candidate.tel) === digits) ?? null
    } catch {
      return null
    }
  }

  function recoverTimedOutMember(existing: Person) {
    const name = [existing.firstName, existing.lastName].filter(Boolean).join(' ')
      || t('members.outcome.unnamedMember')
    // The member exists, but the lost response means credential state is unknown. Treat it as
    // pending so the operator retries provisioning instead of creating a second member.
    const recovered = { ...existing, credentialStatus: 'PENDING' } as MemberCreateResponse
    setShowForm(false)
    setFieldErrors({})
    setFormSummary(null)
    setChurchError(null)
    setCredential(null)
    setRetryFeedback(null)
    setOutcome({ member: recovered, name, kind: 'PENDING' })
    setHiddenMemberName(isHiddenByActiveFilters() ? name : null)
    void refetch?.()
  }

  async function handleSubmit(e: FormEvent) {
    e.preventDefault()
    // Synchronous guard: repeated clicks or submits before React re-renders must never send a
    // second create request.
    if (submitGuardRef.current) return

    if (editing) {
      // FR-017: an edit must keep a church; clearing the selection blocks the save.
      if (!form.churchId) {
        setChurchError(t('members.churchRequired'))
        document.getElementById(CHURCH_INPUT_ID)?.focus()
        return
      }
      submitGuardRef.current = true
      setSubmitting(true)
      try {
        await updateMut.mutateAsync({ id: editing.id, data: buildPayload() as Partial<Person> })
        toast.success(t('members.updateSuccess'))
        setShowForm(false)
      } catch (err) {
        const churchFailure = getMemberChurchError(err)
        if (churchFailure) {
          setChurchError(t(churchFailure === 'INACTIVE' ? 'members.churchInactive' : 'members.churchRequired'))
          return
        }
        toast.error(err instanceof Error ? err.message : 'Operation failed')
      } finally {
        submitGuardRef.current = false
        setSubmitting(false)
      }
      return
    }

    const errors = validateCreateForm()
    setFieldErrors(errors)
    setFormSummary(Object.keys(errors).length ? t('members.outcome.validationSummary') : null)
    setChurchError(errors.churchId ?? null)
    if (Object.keys(errors).length) {
      focusFirstInvalid(errors)
      return
    }

    submitGuardRef.current = true
    setSubmitting(true)
    try {
      // A previous attempt timed out. Resolve the ambiguity by phone before sending another
      // create request, so a member that already committed is never duplicated.
      if (reconcileBeforeRetryRef.current) {
        const existing = await findExistingMemberByPhone(form.tel)
        reconcileBeforeRetryRef.current = false
        if (existing) {
          recoverTimedOutMember(existing)
          return
        }
      }

      const created = await createMut.mutateAsync(buildPayload() as Partial<Person>)
      const name = [created.firstName, created.lastName].filter(Boolean).join(' ') || t('members.outcome.unnamedMember')
      const kind: CreationOutcomeKind = created.credentialStatus === 'ISSUED'
        ? 'ISSUED'
        : created.credentialStatus === 'FAILED' ? 'FAILED' : 'PENDING'

      setShowForm(false)
      setFieldErrors({})
      setFormSummary(null)
      setChurchError(null)
      setRetryFeedback(null)

      if (kind === 'ISSUED' && created.credential) {
        // Plaintext is held in memory for this one render only; it is never stored.
        setCredential(created.credential)
        setOutcome({ member: created, name, kind })
        // Keep the single success notification visible for longer than the default 4s so it
        // remains readable (FR-020) while never being emitted twice for one attempt.
        toast.success(t('members.outcome.successIssued', { name }), { duration: 8000 })
      } else {
        setCredential(null)
        setOutcome({ member: created, name, kind })
      }

      // The creat hook already invalidates the cache; refetching here makes the new row visible
      // without a manual reload even when the current page/filter would not include it.
      await refetch?.()

      if (isHiddenByActiveFilters()) {
        setHiddenMemberName(name)
      } else {
        setHiddenMemberName(null)
      }
    } catch (err) {
      if (looksLikeTimedOutCreate(err)) {
        const existing = await findExistingMemberByPhone(form.tel)
        if (existing) {
          reconcileBeforeRetryRef.current = false
          recoverTimedOutMember(existing)
          return
        }
        reconcileBeforeRetryRef.current = true
        toast.error(t('members.outcome.timedOut'))
        return
      }
      const code = getMemberApiErrorCode(err)
      const churchFailure = getMemberChurchError(err)
      if (churchFailure || code === 'MEMBER_CHURCH_REQUIRED') {
        setChurchError(t(churchFailure === 'INACTIVE' ? 'members.churchInactive' : 'members.churchRequired'))
        return
      }
      if (code === 'MEMBER_PHONE_CONFLICT') {
        toast.error(t('members.outcome.phoneConflict'))
      } else if (code === 'USERNAME_ALREADY_EXISTS') {
        toast.error(t('members.outcome.usernameConflict'))
      } else if (code === 'AUTH_SECURITY_STATE_REQUIRED') {
        toast.error(t('members.outcome.securityStateRequired'))
      } else if (code === 'CREDENTIAL_PROVISIONING_FAILED') {
        toast.error(t('members.outcome.credentialProvisioningFailed'))
      } else if ((err as { status?: number } | null)?.status === 403) {
        toast.error(t('members.outcome.notAuthorized'))
      } else {
        toast.error(t('members.outcome.unexpected'))
      }
    } finally {
      submitGuardRef.current = false
      setSubmitting(false)
    }
  }

  async function handleRetryCredential() {
    if (!outcome) return
    try {
      const status = await retryMut.mutateAsync(outcome.member.id)
      const kind: CreationOutcomeKind = status.credentialStatus === 'ISSUED'
        ? 'ISSUED'
        : status.credentialStatus === 'FAILED' ? 'FAILED' : 'PENDING'
      setRetryFeedback(kind)
      setOutcome({ ...outcome, kind })
    } catch (err) {
      const code = getMemberApiErrorCode(err)
      if (code === 'USERNAME_ALREADY_EXISTS') {
        toast.error(t('members.outcome.usernameConflict'))
      } else {
        toast.error(t('members.outcome.retryFailed'))
      }
    }
  }

  function dismissOutcome() {
    setOutcome(null)
    setRetryFeedback(null)
  }

  function revealHiddenMember() {
    setQuery('')
    setPosition('')
    setGenderFilter('')
    setStatusFilter('')
    setSort('')
    setPage(0)
    setHiddenMemberName(null)
    void refetch?.()
  }

  async function handleDelete() {
    if (!deleteTarget) return
    try {
      await deleteMut.mutateAsync(deleteTarget.id)
      toast.success(t('members.deleteSuccess'))
      setDeleteTarget(null)
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Delete failed')
    }
  }

  async function handleMakeAdmin() {
    if (!adminTarget) return
    const name = [adminTarget.firstName, adminTarget.lastName].filter(Boolean).join(' ')
    try {
      await makeAdminMut.mutateAsync(adminTarget.id)
      toast.success(`${name} is now church admin`)
      setAdminTarget(null)
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Failed')
    }
  }

  function handleSearch(val: string) {
    setQuery(val)
    setPage(0)
  }

  const safePage = Math.min(page, totalPages - 1)
  const hasServerFilters = !!(query || position)
  const hasClientFilters = !!(genderFilter || statusFilter)
  const hasAnyFilter = hasServerFilters || hasClientFilters

  return (
    <div className="page members-page min-w-0 max-w-full space-y-6 overflow-x-clip">
      <div className="page-header flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="page-title text-2xl font-semibold tracking-tight text-ink">{t('members.title')}</h1>
          <p className="mt-1 text-sm text-ink-secondary">{t('members.description')}</p>
        </div>
        {canCreate && (
          <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-accent-strong bg-accent-strong text-on-accent shadow-sm hover:bg-accent-strong" onClick={(e) => openCreate(e.currentTarget)}><PlusIcon size={14} /> {t('members.addMember')}</button>
        )}
      </div>

      <div role="toolbar" aria-label="Member filters and actions" className="members-toolbar flex min-w-0 max-w-full flex-wrap items-center gap-3 rounded-card border border-line bg-surface p-4 shadow-card">
        <div className="members-filter-group flex min-w-full flex-1 flex-wrap items-center gap-2.5 sm:min-w-0">
        <div className="relative min-w-0 max-w-xs grow basis-24 max-sm:basis-full">
          <span className="absolute left-2.5 top-1/2 -translate-y-1/2 text-ink-muted pointer-events-none flex">
            <SearchIcon size={15} />
          </span>
          <input
            type="text"
            value={query}
            onChange={(e) => handleSearch(e.target.value)}
            placeholder="Search by name, email or phone" className="w-full pt-1.75 pr-8 pb-1.75 pl-8 border border-line rounded-sm bg-surface text-ink text-caption outline-none font-inherit transition-colors duration-150"onFocus={(e) => e.currentTarget.style.borderColor = 'var(--color-accent-strong)'}
            onBlur={(e) => e.currentTarget.style.borderColor = 'var(--color-line)'}
          />
          {query && (
            <button
              aria-label="Clear search" className="absolute right-1.5 top-1/2 -translate-y-1/2 flex items-center justify-center w-4.5 h-4.5 border-0 rounded-full bg-page text-ink-muted cursor-pointer p-0"onClick={() => handleSearch('')}
            >
              <XIcon size={13} />
            </button>
          )}
        </div>
        <SelectFilter value={position} onChange={(v) => { setPosition(v); setPage(0) }} options={['', 'Pastor', 'Elder', 'Deacon']} placeholder="Position" />
        <SelectFilter value={genderFilter} onChange={setGenderFilter} options={GENDERS} placeholder="Gender" />
        <SelectFilter value={statusFilter} onChange={setStatusFilter} options={STATUSES} placeholder="Status" />
        </div>
        <div className="members-sort-group flex min-w-0 max-w-full flex-wrap items-center gap-2 ml-auto">
          {hasAnyFilter && (
            <button className="inline-flex items-center gap-1 px-2.5 py-1.5 text-xs font-medium border border-line rounded-sm bg-surface text-ink-secondary cursor-pointer font-inherit transition-colors duration-120"onMouseEnter={(e) => e.currentTarget.style.background = 'var(--color-page)'}
              onMouseLeave={(e) => e.currentTarget.style.background = 'var(--color-surface)'}
              onClick={() => { setPosition(''); setGenderFilter(''); setStatusFilter(''); setQuery(''); setPage(0) }}
            >
              <XIcon size={13} /> Clear
            </button>
          )}
          <SelectFilter value={sort} onChange={(v) => { setSort(v); setPage(0) }} options={SORTS} placeholder="Sort" />
          {totalElements > 0 && (
            <span className="text-xs text-ink-muted whitespace-nowrap ml-1">
              {filtered.length} of {totalElements}
            </span>
          )}
        </div>
      </div>

      {isLoading && (
        <div className="pb-4">
          <Skeleton.Table rows={5} cols={5} />
        </div>
      )}

      {!isLoading && filtered.length === 0 && (
        <div
          role="status"
          aria-live="polite" className="text-center px-4 py-16 text-ink-muted text-sm">
          <div className="w-12 h-12 rounded-full bg-page mx-auto mt-0 mb-3 flex items-center justify-center text-ink-muted">
            <UserIcon size={14} />
          </div>
          {!hasAnyFilter && totalElements === 0 && hasNoManagedScope
            ? t('scoping.noAccessEmptyState')
            : hasAnyFilter ? 'No members match your filters' : 'No members found'}
        </div>
      )}

      {!isLoading && filtered.length > 0 && (
        <>
          {!isNarrowViewport && (
          <div className="members-table-card overflow-hidden rounded-card border border-line bg-surface shadow-card">
          <div className="members-table-wrap settings-table-wrap overflow-x-auto" >
            <table className="members-table w-full border-collapse text-sm settings-table">
              <thead>
                <tr>
                  <th scope="col" className="members-col px-3 lg:px-5 py-3.5 text-left text-xs font-semibold uppercase tracking-wide text-ink-muted">Member</th>
                  <th scope="col" className="members-col px-3 lg:px-5 py-3.5 text-left text-xs font-semibold uppercase tracking-wide text-ink-muted">Phone</th>
                  <th scope="col" className="members-col px-3 lg:px-5 py-3.5 text-left text-xs font-semibold uppercase tracking-wide text-ink-muted">Church</th>
                  <th scope="col" className="members-col px-3 lg:px-5 py-3.5 text-left text-xs font-semibold uppercase tracking-wide text-ink-muted">Status</th>
                  <th scope="col" className="members-col px-3 lg:px-5 py-3.5 text-right text-xs font-semibold uppercase tracking-wide text-ink-muted settings-th-actions">Actions</th>
                </tr>
              </thead>
              <tbody>
                {filtered.map((p) => {
                  const baptised = getBaptised(p)
                  const initials = `${(p.firstName || '')[0] || ''}${(p.lastName || '')[0] || ''}`.toUpperCase()
                  const fullName = [p.firstName, p.middleName, p.lastName].filter(Boolean).join(' ')
                  const churchName = p.church?.name
                  const isAdmin = p.admin === true
                  const isSelf = user?.userId !== undefined
                    && p.userId !== undefined && String(p.userId) === String(user.userId)
                  const canEditRow = canUpdate && !isSelf
                  const canDeleteRow = canDelete && !isSelf
                  const canMakeAdminRow = canMakeAdmin && !isSelf
                  const churchAlreadyHasAdmin = !isAdmin && !!p.church?.id && churchHasAdmin.get(p.church.id)
                  return (
                    <tr key={p.id} className="members-row cursor-pointer"onClick={() => navigate(`/members/${p.id}`)}>
                      <td className="members-cell px-3 lg:px-5 py-4">
                        <div className="flex items-center gap-2.5">
                          <div className="flex h-8.5 w-8.5 shrink-0 items-center justify-center rounded-full text-xs font-bold text-white" style={{
                            background: isAdmin
                              ? 'linear-gradient(135deg, var(--color-accent), #b45309)'
                              : 'linear-gradient(135deg, var(--color-accent-strong), var(--color-nav))',
                            boxShadow: isAdmin ? '0 0 0 2px var(--color-surface), 0 0 0 3.5px var(--color-accent)' : undefined,
                          }}>
                            {initials}
                          </div>
                          <div className="min-w-0">
                            <div className="members-name flex items-center gap-1.5 text-[15px] font-semibold leading-snug text-ink">
                              <span className="overflow-hidden text-ellipsis whitespace-nowrap">{fullName}</span>
                              {isAdmin && (
                                <span className="inline-flex items-center gap-0.75 px-1.75 py-px rounded-full text-mini font-bold uppercase tracking-badge bg-tint-accent-12 text-accent shrink-0">
                                  <StarIcon size={8} />
                                  Admin
                                </span>
                              )}
                            </div>
                            {p.emailAddress && <div className="members-meta text-xs text-ink-muted overflow-hidden text-ellipsis whitespace-nowrap">{p.emailAddress}</div>}
                          </div>
                        </div>
                      </td>
                      <td className="members-cell px-3 lg:px-5 py-4 text-caption text-ink-secondary">{p.tel || '—'}</td>
                      <td className="members-cell px-3 lg:px-5 py-4 text-caption">{churchName || <span className="text-ink-muted">—</span>}</td>
                      <td className="members-cell px-3 lg:px-5 py-4">
                        <span className="inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-label font-semibold" style={{
                          background: baptised
                            ? 'color-mix(in srgb, var(--color-success) 12%, transparent)'
                            : 'color-mix(in srgb, var(--color-ink-muted) 10%, transparent)',
                          color: baptised ? 'var(--color-success)' : 'var(--color-ink-muted)',
                        }}>
                          <span className="inline-block h-1 w-1 rounded-full" style={{
                            background: baptised ? 'var(--color-success)' : 'var(--color-ink-muted)',
                          }} />
                          {baptised ? 'Communicant' : 'Non-communicant'}
                        </span>
                      </td>
                      <td className="members-cell px-3 lg:px-5 py-4 text-right settings-td-actions">
                        <div className="flex items-center gap-1">
                          <button tabIndex={0} className="inline-flex h-8 w-8 items-center justify-center rounded-md border border-line bg-surface text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink btn-icon" data-tooltip="View" aria-label="View" onClick={(e) => { e.stopPropagation(); navigate(`/members/${p.id}`) }}>
                            <EyeIcon size={15} />
                          </button>
                          {canEditRow && (
                            <button tabIndex={0} className="inline-flex h-8 w-8 items-center justify-center rounded-md border border-line bg-surface text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink btn-icon" data-tooltip="Edit" aria-label="Edit" onClick={(e) => { e.stopPropagation(); openEdit(p, e.currentTarget) }}>
                              <EditIcon size={14} />
                            </button>
                          )}
                          {canMakeAdminRow && p.church?.id && (
                            <button
                              tabIndex={0}
                              className="inline-flex h-8 w-8 items-center justify-center rounded-md border border-line bg-surface text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink btn-icon"
                              data-tooltip={isAdmin ? 'Church admin' : 'Make admin'} aria-label={isAdmin ? 'Church admin' : 'Make admin'}
                              style={{
                                color: isAdmin
                                  ? 'var(--color-success)'
                                  : churchAlreadyHasAdmin
                                    ? 'var(--color-accent)'
                                    : 'var(--color-accent)',
                              }}
                              disabled={isAdmin || makeAdminMut.isPending}
                              onClick={(e) => {
                                e.stopPropagation()
                                setAdminTarget(p)
                              }}
                            >
                              <ShieldIcon filled={isAdmin} size={13} />
                            </button>
                          )}
                          {canDeleteRow && (
                            <button
                              tabIndex={0}
                              className="inline-flex h-8 w-8 items-center justify-center rounded-md border border-line bg-surface text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink border-danger/30 text-danger hover:bg-danger-surface btn-icon"
                              data-tooltip="Delete" aria-label="Delete"
                              onClick={(e) => { e.stopPropagation(); setDeleteTarget(p) }}
                            >
                              <TrashIcon size={14} />
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
          </div>
          </div>
          )}

          {isNarrowViewport && (
          <div className="members-cards grid min-w-0 max-w-full grid-cols-1 gap-3">
            {filtered.map((p) => {
              const baptised = getBaptised(p)
              const initials = `${(p.firstName || '')[0] || ''}${(p.lastName || '')[0] || ''}`.toUpperCase()
              const fullName = [p.firstName, p.middleName, p.lastName].filter(Boolean).join(' ')
              const churchName = p.church?.name
              const isAdmin = p.admin === true
              const isSelf = user?.userId !== undefined
                && p.userId !== undefined && String(p.userId) === String(user.userId)
              const canEditRow = canUpdate && !isSelf
              const canDeleteRow = canDelete && !isSelf
              const canMakeAdminRow = canMakeAdmin && !isSelf
              const churchAlreadyHasAdmin = !isAdmin && !!p.church?.id && churchHasAdmin.get(p.church.id)
              return (
                <article key={p.id} className="members-card min-w-0 max-w-full overflow-hidden rounded-card border border-line bg-surface p-4 shadow-card">
                  <div className="flex items-center gap-3">
                    <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full text-xs font-bold text-white" style={{
                      background: isAdmin
                        ? 'linear-gradient(135deg, var(--color-accent), #b45309)'
                        : 'linear-gradient(135deg, var(--color-accent-strong), var(--color-nav))',
                    }}>
                      {initials}
                    </div>
                    <div className="min-w-0 flex-1">
                      <div className="members-name flex items-center gap-1.5 text-[15px] font-semibold leading-snug text-ink">
                        <span className="overflow-hidden text-ellipsis whitespace-nowrap">{fullName}</span>
                        {isAdmin && (
                          <span className="inline-flex items-center gap-0.75 px-1.75 py-px rounded-full text-mini font-bold uppercase tracking-badge bg-tint-accent-12 text-accent shrink-0">
                            <StarIcon size={8} />
                            Admin
                          </span>
                        )}
                      </div>
                      {p.emailAddress && <div className="members-meta overflow-hidden text-ellipsis whitespace-nowrap text-xs text-ink-muted">{p.emailAddress}</div>}
                    </div>
                  </div>
                  <dl className="mt-3 min-w-0 space-y-1.5 text-xs">
                    <div className="flex min-w-0 items-center justify-between gap-2">
                      <dt className="shrink-0 text-ink-muted">Phone</dt>
                      <dd className="min-w-0 break-words text-right text-ink-secondary">{p.tel || '—'}</dd>
                    </div>
                    <div className="flex min-w-0 items-center justify-between gap-2">
                      <dt className="shrink-0 text-ink-muted">Church</dt>
                      <dd className="min-w-0 break-words text-right text-ink-secondary">{churchName || '—'}</dd>
                    </div>
                    <div className="flex min-w-0 items-center justify-between gap-2">
                      <dt className="shrink-0 text-ink-muted">Status</dt>
                      <dd className="min-w-0 break-words text-right font-semibold" style={{ color: baptised ? 'var(--color-success)' : 'var(--color-ink-muted)' }}>
                        {baptised ? 'Communicant' : 'Non-communicant'}
                      </dd>
                    </div>
                  </dl>
                  <div className="mt-3 flex min-w-0 max-w-full flex-wrap items-center gap-2 border-t border-line pt-3">
                    <button tabIndex={0} className="btn-icon members-touch inline-flex min-h-[44px] min-w-[44px] items-center justify-center rounded-md border border-line bg-surface text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink" data-tooltip="View" aria-label="View" onClick={() => navigate(`/members/${p.id}`)}>
                      <EyeIcon size={15} />
                    </button>
                    {canEditRow && (
                      <button tabIndex={0} className="btn-icon members-touch inline-flex min-h-[44px] min-w-[44px] items-center justify-center rounded-md border border-line bg-surface text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink" data-tooltip="Edit" aria-label="Edit" onClick={(e) => openEdit(p, e.currentTarget)}>
                        <EditIcon size={14} />
                      </button>
                    )}
                    {canMakeAdminRow && p.church?.id && (
                      <button
                        tabIndex={0}
                        className="btn-icon members-touch inline-flex min-h-[44px] min-w-[44px] items-center justify-center rounded-md border border-line bg-surface text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink"
                        data-tooltip={isAdmin ? 'Church admin' : 'Make admin'} aria-label={isAdmin ? 'Church admin' : 'Make admin'}
                        style={{
                          color: isAdmin
                            ? 'var(--color-success)'
                            : churchAlreadyHasAdmin
                              ? 'var(--color-accent)'
                              : 'var(--color-accent)',
                        }}
                        disabled={isAdmin || makeAdminMut.isPending}
                        onClick={() => setAdminTarget(p)}
                      >
                        <ShieldIcon filled={isAdmin} size={13} />
                      </button>
                    )}
                    {canDeleteRow && (
                      <button
                        tabIndex={0}
                        className="btn-icon members-touch inline-flex min-h-[44px] min-w-[44px] items-center justify-center rounded-md border border-line bg-surface text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink border-danger/30 text-danger hover:bg-danger-surface"
                        data-tooltip="Delete" aria-label="Delete"
                        onClick={() => setDeleteTarget(p)}
                      >
                        <TrashIcon size={14} />
                      </button>
                    )}
                  </div>
                </article>
              )
            })}
          </div>
          )}

          <div className="flex flex-wrap items-center gap-1 pt-4 justify-end mt-5! pagination" >
            <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted btn btn-sm btn-outline" disabled={totalPages <= 1 || safePage === 0} onClick={() => setPage(0)} aria-label="First page"><PagingFirstIcon size={14} /></button>
            <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted btn btn-sm btn-outline" disabled={totalPages <= 1 || safePage === 0} onClick={() => setPage(safePage - 1)} aria-label="Previous page"><PagingPrevIcon size={14} /></button>
            {Array.from({ length: totalPages }, (_, i) => i)
              .filter((i) => totalPages <= 1 || i === 0 || i === totalPages - 1 || Math.abs(i - safePage) <= 1)
              .map((i, idx, arr) => (
                <span key={i} className="contents">
                  {totalPages > 1 && idx > 0 && arr[idx - 1] !== i - 1 && <span className="px-2 text-xs text-ink-muted pagination-ellipsis">…</span>}
                  <button className={`inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs btn btn-sm ${i === safePage ? 'bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong btn-primary' : 'bg-transparent text-ink-secondary border-line-strong btn-outline'}`} disabled={totalPages <= 1} onClick={() => setPage(i)}>{i + 1}</button>
                </span>
              ))}
            <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted btn btn-sm btn-outline" disabled={totalPages <= 1 || safePage >= totalPages - 1} onClick={() => setPage(safePage + 1)} aria-label="Next page"><PagingNextIcon size={14} /></button>
            <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted btn btn-sm btn-outline" disabled={totalPages <= 1 || safePage >= totalPages - 1} onClick={() => setPage(totalPages - 1)} aria-label="Last page"><PagingLastIcon size={14} /></button>
          </div>
        </>
      )}

      {hiddenMemberName && (
        <section
          role="status"
          aria-live="polite"
          aria-label={t('members.outcome.hiddenByFiltersLabel')} className="flex items-center justify-between gap-3 flex-wrap mb-4 px-4 py-3 border border-line rounded-md bg-surface text-ink-secondary text-caption">
          <span>{t('members.outcome.hiddenByFilters', { name: hiddenMemberName })}</span>
          <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={revealHiddenMember}>
            {t('members.outcome.revealMember', { name: hiddenMemberName })}
          </button>
        </section>
      )}

      {outcome && (outcome.kind === 'PENDING' || outcome.kind === 'FAILED') && (
        <section
          role="status"
          aria-live="polite"
          aria-label={t('members.outcome.savedCredentialOutcome')} className="mb-4 px-4 py-3.5 border border-edge-accent-35 rounded-md bg-tint-accent-surface-8 text-ink text-caption">
          <p className="m-0 font-semibold">
            {outcome.kind === 'FAILED'
              ? t('members.outcome.credentialFailed', { name: outcome.name })
              : t('members.outcome.credentialPending', { name: outcome.name })}
          </p>
          <p className="mt-1 text-ink-secondary">
            {t('members.outcome.notSignInReady')}
          </p>
          {retryFeedback && (
            <p className="mt-1 text-ink-secondary">
              {retryFeedback === 'ISSUED'
                ? t('members.outcome.retryIssued')
                : retryFeedback === 'FAILED'
                  ? t('members.outcome.retryFailed')
                  : t('members.outcome.retryPending')}
            </p>
          )}
          <div className="flex gap-2 mt-2.5 flex-wrap">
            <button
              type="button"
              className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted"
              disabled={retryMut.isPending}
              onClick={handleRetryCredential}
            >
              {retryMut.isPending && <span className="inline-block h-4 w-4 animate-spin rounded-full border-2 border-current border-t-transparent mf-spinner" />}
              {retryMut.isPending ? t('members.outcome.retryingCredential') : t('members.outcome.retryCredential')}
            </button>
            <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={dismissOutcome}>
              {t('members.outcome.dismiss')}
            </button>
          </div>
        </section>
      )}

      {credential && (
        <CredentialReveal
          open
          username={credential.username}
          temporaryPassword={credential.temporaryPassword}
          expiresAt={credential.expiresAt}
          onDismiss={() => setCredential(null)}
        />
      )}

      {showForm && (
        <div className="fixed inset-0 z-50 flex justify-center overflow-y-auto bg-ink/60 p-4 backdrop-blur-sm mf-overlay" onClick={requestClose}>
          <div
            ref={dialogRef}
            className="my-auto flex max-h-dialog w-full min-w-0 max-w-3xl shrink-0 flex-col overflow-hidden rounded-card border border-line bg-surface shadow-overlay mf-dialog"
            role="dialog"
            aria-modal="true"
            aria-labelledby={dialogTitleId}
            onClick={(e) => e.stopPropagation()}
            onFocusCapture={handleDialogFocus}
          >
            <div className="flex items-start justify-between gap-4 border-b border-line px-6 py-4 mf-header">
              <div className="flex h-10 w-10 items-center justify-center rounded-lg bg-accent/10 text-accent-strong"><UserIcon size={14} /></div>
              <div className="text-sm text-ink-secondary">
                <h3 className="text-lg font-semibold text-ink" id={dialogTitleId}>{editing ? t('members.editMember') : t('members.addMember')}</h3>
                <p className="text-xs text-ink-muted">{editing ? 'Update member information' : 'Add a new member to the church'}</p>
              </div>
              <button type="button" className="inline-flex h-8 w-8 items-center justify-center rounded-md text-ink-muted hover:bg-surface-muted hover:text-ink mf-close" onClick={requestClose} aria-label={t('common.close')}><XIcon size={16} /></button>
            </div>
            <form className="mf-form flex min-h-0 flex-1 flex-col space-y-5" onSubmit={handleSubmit} noValidate>
              <div className="mf-body min-w-0 flex-1 overflow-y-auto px-6 py-5">
                {formSummary && (
                  <div className="form-error text-xs font-medium text-danger mb-3!" role="status" aria-live="polite" >
                    {formSummary}
                  </div>
                )}
                <div className="space-y-4 rounded-card border border-line bg-surface p-5 shadow-card">
                  <h4 className="text-base font-semibold text-ink"><UserIcon size={14} /> Personal Information</h4>
                  <div className="grid gap-4 sm:grid-cols-2">
                    <div className="flex flex-col gap-1.5 mf-field">
                      <label className="text-sm font-medium text-ink mf-label" htmlFor="member-first-name">{t('members.firstName')} <span className="text-danger">*</span></label>
                      <div className="relative">
                        <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><UserIcon size={14} /></span>
                        <input
                          id="member-first-name"
                          className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!"
                          
                          value={form.firstName}
                          onChange={(e) => { setForm({ ...form, firstName: e.target.value }); clearFieldError('firstName') }}
                          aria-invalid={fieldErrors.firstName ? 'true' : undefined}
                          aria-describedby={fieldErrors.firstName ? 'member-first-name-error' : undefined}
                          required
                        />
                      </div>
                      {fieldErrors.firstName && <p className="form-error text-xs font-medium text-danger" id="member-first-name-error" role="alert">{fieldErrors.firstName}</p>}
                    </div>
                    <div className="flex flex-col gap-1.5 mf-field">
                      <label className="text-sm font-medium text-ink mf-label" htmlFor="member-last-name">{t('members.lastName')} <span className="text-danger">*</span></label>
                      <div className="relative">
                        <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><UserIcon size={14} /></span>
                        <input
                          id="member-last-name"
                          className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!"
                          
                          value={form.lastName}
                          onChange={(e) => { setForm({ ...form, lastName: e.target.value }); clearFieldError('lastName') }}
                          aria-invalid={fieldErrors.lastName ? 'true' : undefined}
                          aria-describedby={fieldErrors.lastName ? 'member-last-name-error' : undefined}
                          required
                        />
                      </div>
                      {fieldErrors.lastName && <p className="form-error text-xs font-medium text-danger" id="member-last-name-error" role="alert">{fieldErrors.lastName}</p>}
                    </div>
                    <div className="flex flex-col gap-1.5 mf-field">
                      <label className="text-sm font-medium text-ink mf-label" htmlFor="member-middle-name">Middle Name</label>
                      <div className="relative">
                        <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><UserIcon size={14} /></span>
                        <input id="member-middle-name" className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!"  value={form.middleName} onChange={(e) => setForm({ ...form, middleName: e.target.value })} />
                      </div>
                    </div>
                    <div className="flex flex-col gap-1.5 mf-field">
                      <label className="text-sm font-medium text-ink mf-label" htmlFor="member-gender">{t('members.gender')}</label>
                      <div className="relative">
                        <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><UserIcon size={14} /></span>
                        <select id="member-gender" className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!"  value={form.gender} onChange={(e) => setForm({ ...form, gender: e.target.value })}>
                          <option value="Male">Male</option>
                          <option value="Female">Female</option>
                        </select>
                      </div>
                    </div>
                    <div className="flex flex-col gap-1.5 mf-field sm:col-span-2">
                      <label className="text-sm font-medium text-ink mf-label" htmlFor="member-address">Address</label>
                      <div className="relative">
                        <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><MapPinIcon size={13} /></span>
                        <input id="member-address" className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!"  value={form.address} onChange={(e) => setForm({ ...form, address: e.target.value })} />
                      </div>
                    </div>
                  </div>
                </div>
                <div className="space-y-4 rounded-card border border-line bg-surface p-5 shadow-card">
                  <h4 className="text-base font-semibold text-ink"><MailIcon size={13} /> Contact</h4>
                  <div className="grid gap-4 sm:grid-cols-2">
                    <div className="flex flex-col gap-1.5 mf-field">
                      <label className="text-sm font-medium text-ink mf-label" htmlFor="member-email">{t('members.email')}</label>
                      <div className="relative">
                        <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><MailIcon size={13} /></span>
                        <input id="member-email" className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!"  type="email" value={form.emailAddress} onChange={(e) => setForm({ ...form, emailAddress: e.target.value })} />
                      </div>
                    </div>
                    <div className="flex flex-col gap-1.5 mf-field">
                      <label className="text-sm font-medium text-ink mf-label" htmlFor="member-phone">{t('members.phone')}</label>
                      <div className="relative">
                        <span className="absolute left-3 top-1/2 -translate-y-1/2 text-ink-muted flex pointer-events-none"><PhoneIcon size={13} /></span>
                        <input
                          id="member-phone"
                          className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input pl-9!"
                          
                          type="tel"
                          value={form.tel}
                          onChange={(e) => { setForm({ ...form, tel: e.target.value }); clearFieldError('tel') }}
                          aria-invalid={fieldErrors.tel ? 'true' : undefined}
                          aria-describedby={fieldErrors.tel ? 'member-phone-error' : undefined}
                          required
                        />
                      </div>
                      {fieldErrors.tel && <p className="form-error text-xs font-medium text-danger" id="member-phone-error" role="alert">{fieldErrors.tel}</p>}
                    </div>
                  </div>
                </div>
                <div className="space-y-4 rounded-card border border-line bg-surface p-5 shadow-card">
                  <h4 className="text-base font-semibold text-ink"><FacebookBrandIcon size={14} /> Church</h4>
                  <div className="grid gap-4 sm:grid-cols-2">
                    <div className="flex flex-col gap-1.5 mf-field sm:col-span-2">
                      <ChurchCombobox
                        id={CHURCH_INPUT_ID}
                        value={form.churchId ? Number(form.churchId) : null}
                        selectedChurch={selectedChurch}
                        required
                        error={churchError}
                        onChange={(church) => {
                          setForm((current) => ({ ...current, churchId: church ? String(church.id) : '' }))
                          setSelectedChurch(church)
                          setChurchError(null)
                          if (!church) setAdminTarget(null)
                        }}
                      />
                    </div>
                    {editing && canMakeAdmin && form.churchId && (
                      <div className="flex flex-col gap-1.5 mf-field sm:col-span-2">
                        {editing.admin ? (
                          <div className="flex items-center justify-center gap-2 px-4 py-2.5 rounded-control w-full bg-tint-success-8 border border-edge-success-20 text-success text-caption font-semibold">
                            <ShieldIcon filled size={13} />
                            Church Admin
                          </div>
                        ) : (
                          <button
                            type="button"
                            className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted px-3 py-1.5 text-xs w-full! justify-center! gap-2!"
                            
                            onClick={() => {
                              setShowForm(false)
                              setAdminTarget(editing)
                            }}
                          >
                            <ShieldIcon size={13} />
                            Make Church Admin
                          </button>
                        )}
                      </div>
                    )}
                  </div>
                </div>
                <div className="space-y-4 rounded-card border border-line bg-surface p-5 shadow-card">
                  <h4 className="text-base font-semibold text-ink"><PlusIcon size={14} /> Baptism</h4>
                  <label className="flex min-h-[44px] cursor-pointer items-center gap-3">
                    <input type="checkbox" className="peer sr-only" aria-label={t('members.baptised')} checked={form.isBaptised} onChange={(e) => setForm({ ...form, isBaptised: e.target.checked })} />
                    <span aria-hidden="true" className={`inline-flex h-6 w-11 shrink-0 items-center rounded-pill px-1 transition-colors peer-focus-visible:ring-2 peer-focus-visible:ring-accent peer-focus-visible:ring-offset-2 ${form.isBaptised ? 'bg-accent' : 'bg-line-strong'}`}>
                      <span className={`inline-block h-4 w-4 rounded-full bg-white transition-transform ${form.isBaptised ? 'translate-x-5' : 'translate-x-0'}`} />
                    </span>
                    <span className="flex min-w-0 flex-col">
                      <span className="text-sm font-medium text-ink">Baptised</span>
                      <span className="text-xs text-ink-muted">{form.isBaptised ? 'Communicant Member' : 'Non-Communicant Member'}</span>
                    </span>
                  </label>
                  {form.isBaptised && (
                    <div className="mt-4">
                      <h4 className="text-base font-semibold text-ink text-caption!" >Baptism Details</h4>
                      <div className="grid gap-4 sm:grid-cols-2">
                        <div className="flex flex-col gap-1.5 mf-field">
                          <label className="text-sm font-medium text-ink mf-label" htmlFor="member-serial-number">Serial Number <span className="text-danger">*</span></label>
                          <input id="member-serial-number" className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input" type="number" value={form.serialNumber} onChange={(e) => setForm({ ...form, serialNumber: e.target.value })} />
                        </div>
                        <div className="flex flex-col gap-1.5 mf-field">
                          <label className="text-sm font-medium text-ink mf-label" htmlFor="member-baptism-date">Date of Baptism <span className="text-danger">*</span></label>
                          <input id="member-baptism-date" className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input" type="date" value={form.dateOfBaptism} onChange={(e) => setForm({ ...form, dateOfBaptism: e.target.value })} />
                        </div>
                        <div className="flex flex-col gap-1.5 mf-field">
                          <label className="text-sm font-medium text-ink mf-label" htmlFor="member-worship-center">Worship Center <span className="text-danger">*</span></label>
                          <input id="member-worship-center" className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input" value={form.worshipCenter} onChange={(e) => setForm({ ...form, worshipCenter: e.target.value })} />
                        </div>
                        <div className="flex flex-col gap-1.5 mf-field">
                          <label className="text-sm font-medium text-ink mf-label" htmlFor="member-bible-verse">Bible Verse <span className="text-danger">*</span></label>
                          <input id="member-bible-verse" className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input" value={form.bibleVerse} onChange={(e) => setForm({ ...form, bibleVerse: e.target.value })} />
                        </div>
                        <div className="flex flex-col gap-1.5 mf-field">
                          <label className="text-sm font-medium text-ink mf-label" htmlFor="member-baptised-by">Baptised By <span className="text-danger">*</span></label>
                          <input id="member-baptised-by" className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input" value={form.baptisedBy} onChange={(e) => setForm({ ...form, baptisedBy: e.target.value })} />
                        </div>
                        <div className="flex flex-col gap-1.5 mf-field sm:col-span-2">
                          <label className="text-sm font-medium text-ink mf-label" htmlFor="member-remark">Remark</label>
                          <textarea id="member-remark" className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input" rows={2} value={form.remark} onChange={(e) => setForm({ ...form, remark: e.target.value })} />
                        </div>
                      </div>
                    </div>
                  )}
                </div>
              </div>
              <div className="flex items-center justify-end gap-2 border-t border-line px-6 py-4 mf-footer">
                <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium mf-btn border-line-strong bg-surface text-ink-secondary hover:bg-surface-muted mf-btn-cancel" onClick={requestClose}><XIcon size={13} /> {t('common.cancel')}</button>
                <button
                  type="submit"
                  className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium mf-btn bg-accent text-on-accent hover:bg-accent-hover mf-btn-save"
                  disabled={submitting || createMut.isPending || updateMut.isPending}
                  aria-busy={submitting || createMut.isPending || updateMut.isPending || undefined}
                >
                  {(submitting || createMut.isPending || updateMut.isPending) && <span className="inline-block h-4 w-4 animate-spin rounded-full border-2 border-current border-t-transparent mf-spinner" />}
                  {submitting || createMut.isPending || updateMut.isPending ? 'Saving...' : <><CheckIcon size={14} /> {t('common.save')}</>}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      <ConfirmDialog
        open={discardOpen}
        title={t('members.discardTitle')}
        message={t('members.discardMessage')}
        confirmLabel={t('members.discardConfirm')}
        cancelLabel={t('members.discardCancel')}
        onConfirm={discardAndClose}
        onCancel={() => setDiscardOpen(false)}
        danger
      />

      <ConfirmDialog
        open={!!deleteTarget}
        title={t('members.confirmDelete')}
        message={t('members.deleteWarning')}
        onConfirm={handleDelete}
        onCancel={() => setDeleteTarget(null)}
        danger
        loading={deleteMut.isPending}
      />

      <ConfirmDialog
        open={!!adminTarget}
        title="Make Church Admin"
        message={adminTarget
          ? adminTarget.admin
            ? `${[adminTarget.firstName, adminTarget.lastName].filter(Boolean).join(' ')} is already the admin of ${adminTarget.church?.name ?? 'their church'}.`
            : adminTarget.church?.id && churchHasAdmin.get(adminTarget.church.id)
              ? `${adminTarget.church?.name ?? 'This church'} already has an admin. This will replace the current admin with ${[adminTarget.firstName, adminTarget.lastName].filter(Boolean).join(' ')}.`
              : `Are you sure you want to make ${[adminTarget.firstName, adminTarget.lastName].filter(Boolean).join(' ')} the admin of ${adminTarget.church?.name ?? 'their church'}?`
          : ''}
        confirmLabel="Make Admin"
        onConfirm={handleMakeAdmin}
        onCancel={() => setAdminTarget(null)}
        loading={makeAdminMut.isPending}
      />
    </div>
  )
}
