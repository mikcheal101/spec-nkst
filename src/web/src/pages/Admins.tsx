import { useState, useMemo, useEffect, useId, useRef, type FormEvent } from 'react'
import toast from 'react-hot-toast'
import { usePeopleList } from '../hooks/usePeople'
import { useUsers, useAssignRole, useRevokeRole, useRegister } from '../hooks/useAuth'
import { useBodyScrollLock } from '../hooks/useBodyScrollLock'
import { useAuth } from '../context/AuthContext'
import { useTranslation } from 'react-i18next'
import Skeleton from '../shared/components/Skeleton'
import CredentialReveal from '../components/CredentialReveal'
import type { ManagedUser } from '../services/api'
import {
  SearchIcon,
  XIcon,
  ShieldIcon,
  UserPlusIcon,
} from '../components/icons'

/** Tier-driven directory breakpoint: the tablet token (600px) shows the table,
 * the phone tier below 600px stacks label-value cards. A JS media query at the
 * same tablet token keeps a single directory variant in the DOM per viewport
 * instead of duplicating every row for assistive technology; stacking and
 * overflow guards are pure tier CSS. */
const TIER_TABLET_QUERY = '(min-width: 600px)'

function useTierTabletLayout() {
  const [isTabletUp, setIsTabletUp] = useState<boolean>(() =>
    typeof window !== 'undefined' && typeof window.matchMedia === 'function'
      ? window.matchMedia(TIER_TABLET_QUERY).matches
      : true,
  )
  useEffect(() => {
    if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return
    const list = window.matchMedia(TIER_TABLET_QUERY)
    setIsTabletUp(list.matches)
    const onChange = (event: MediaQueryListEvent) => setIsTabletUp(event.matches)
    list.addEventListener('change', onChange)
    return () => list.removeEventListener('change', onChange)
  }, [])
  return isTabletUp
}

const ADMIN_ROLE = 'CHURCH_ADMIN'

/** Directory-level invite entry: opens the provisioning dialog without a member row. */
const DIRECTORY_INVITE = -1

export default function Admins() {
  const { t } = useTranslation()
  const { user } = useAuth()
  const isSuperAdmin = (user?.roles ?? []).some((role) =>
    ['SUPER_ADMIN', 'ROLE_SUPER_ADMIN'].includes(role))
  const isChurchAdmin = (user?.roles ?? []).some((role) =>
    ['CHURCH_ADMIN', 'ROLE_CHURCH_ADMIN'].includes(role))
  const [query, setQuery] = useState('')
  const [showCreate, setShowCreate] = useState<number | null>(null)
  const [newUsername, setNewUsername] = useState('')
  const [revealedCredential, setRevealedCredential] = useState<{
    username: string
    temporaryPassword: string
    expiresAt: string
  } | null>(null)
  const dialogRef = useRef<HTMLDivElement>(null)
  const dialogTitleId = useId()
  const dialogBodyId = useId()
  const dialogOpenerRef = useRef<HTMLElement | null>(null)
  useBodyScrollLock(showCreate !== null)
  const isTabletUp = useTierTabletLayout()

  const { data: pageResponse, isLoading } = usePeopleList({
    search: query || undefined,
    size: 200,
  })
  const members = pageResponse?.content ?? []
  const totalElements = pageResponse?.totalElements ?? members.length

  const { data: managedUsers = [], isLoading: usersLoading } = useUsers()
  // The auth governance list intentionally returns nothing to a church-scoped
  // administrator. That is not a licence to treat every member as accountless.
  const governanceUnavailable = !usersLoading && !isSuperAdmin && isChurchAdmin
    && managedUsers.length === 0
  const assignMut = useAssignRole()
  const revokeMut = useRevokeRole()
  const registerMut = useRegister()

  const userMap = useMemo(() => {
    const map = new Map<string, string[]>()
    for (const u of managedUsers) {
      map.set(u.id, u.roles)
    }
    return map
  }, [managedUsers])

  const inviteTarget = showCreate !== null && showCreate !== DIRECTORY_INVITE
    ? members.find((m) => m.id === showCreate) ?? null
    : null
  const inviteTargetName = inviteTarget
    ? [inviteTarget.firstName, inviteTarget.middleName, inviteTarget.lastName].filter(Boolean).join(' ')
    : ''

  function getMemberStatus(member: typeof members[0]) {
    const uid = member.userId
    if (!uid || !userMap.has(uid)) return { hasAccount: false, isAdmin: false }
    const roles = userMap.get(uid)!
    return { hasAccount: true, isAdmin: roles.includes(ADMIN_ROLE) }
  }

  async function handleAssign(_memberId: number, userId: string) {
    try {
      await assignMut.mutateAsync({ userId, roleId: ADMIN_ROLE })
      toast.success('Admin role assigned')
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Failed to assign admin role')
    }
  }

  async function handleRevoke(_memberId: number, userId: string) {
    try {
      await revokeMut.mutateAsync({ userId, roleId: ADMIN_ROLE })
      toast.success('Admin role removed')
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Failed to remove admin role')
    }
  }

  async function handleCreateAccount(e: FormEvent) {
    e.preventDefault()
    if (!showCreate || !newUsername.trim()) return
    try {
      const created = await registerMut.mutateAsync({ username: newUsername.trim() }) as ManagedUser
      if (created?.oneTimePassword) {
        setRevealedCredential({
          username: created.username || newUsername.trim(),
          temporaryPassword: created.oneTimePassword,
          expiresAt: created.credentialExpiresAt || '',
        })
      }
      toast.success('Account created. Now assign the admin role.')
      setShowCreate(null)
      setNewUsername('')
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Failed to create account')
    }
  }

  function renderMemberActions(m: (typeof members)[number]) {
    const { hasAccount, isAdmin } = getMemberStatus(m)
    if (governanceUnavailable) {
      return <span className="text-ink-muted">—</span>
    }
    if (!hasAccount) {
      return (
        <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={(e) => { dialogOpenerRef.current = e.currentTarget; setShowCreate(m.id) }}>
          <UserPlusIcon size={14} /> Create Account
        </button>
      )
    }
    if (!isAdmin) {
      return (
        <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" onClick={() => handleAssign(m.id, m.userId!)} disabled={assignMut.isPending}>
          Make Admin
        </button>
      )
    }
    return (
      <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted text-danger!"  onClick={() => handleRevoke(m.id, m.userId!)} disabled={revokeMut.isPending}>
        Remove Admin
      </button>
    )
  }

  // Invite dialog shell: focus management mirrors ConfirmDialog (initial focus,
  // ESC-to-cancel, Tab trap, focus-in guard, opener focus restore). All cancel
  // paths only close the dialog; provisioning happens solely on form submit.
  useEffect(() => {
    if (showCreate === null) return
    if (!dialogOpenerRef.current) {
      dialogOpenerRef.current = document.activeElement as HTMLElement | null
    }
    document.getElementById('admin-invite-username')?.focus()

    function focusableElements(): HTMLElement[] {
      const dialog = dialogRef.current
      if (!dialog) return []
      return Array.from(dialog.querySelectorAll<HTMLElement>(
        'button:not([disabled]), a[href], input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])',
      ))
    }

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === 'Escape') {
        event.preventDefault()
        setShowCreate(null)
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
      const opener = dialogOpenerRef.current
      dialogOpenerRef.current = null
      if (opener && opener !== document.body && typeof opener.focus === 'function') opener.focus()
    }
  }, [showCreate])

  // Keep the panel inside the viewport when an ancestor is CSS-zoomed (the
  // locale/zoom suite zooms `document.body` to 200%, which doubles lengths
  // like `90vh` so flex centering pushes the top edge off-viewport). The
  // overlay is viewport-locked via `position: fixed`, so its rendered-vs-layout
  // height ratio measures the effective zoom; applying the inverse to the
  // panel restores the designed box with its internal scroll region intact.
  // At normal zoom the ratio is 1 and no style is applied.
  useEffect(() => {
    if (showCreate === null) return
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
    window.addEventListener('resize', compensateZoom)
    return () => {
      observer.disconnect()
      window.removeEventListener('resize', compensateZoom)
      if (dialogRef.current) dialogRef.current.style.zoom = ''
    }
  }, [showCreate])

  const loading = isLoading || usersLoading

  return (
    <div className="page space-y-6 min-w-0 max-w-full overflow-x-clip">
      <div className="page-header flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="page-title text-2xl font-semibold tracking-tight text-ink">Church Admins</h1>
          <p className="mt-1 text-sm text-ink-secondary page-subtitle">Manage which members have church admin access</p>
        </div>
        <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-accent bg-accent text-on-accent shadow-sm hover:bg-accent-hover" onClick={(e) => { dialogOpenerRef.current = e.currentTarget; setShowCreate(DIRECTORY_INVITE) }}><UserPlusIcon size={14} /> Invite admin</button>
      </div>

      <div className="flex items-center gap-2.5 mb-4 flex-wrap admins-toolbar min-w-0 max-w-full">
        <div className="relative min-w-0 max-w-xs grow basis-24 max-sm:basis-full">
          <span className="absolute left-2.5 top-1/2 -translate-y-1/2 text-ink-muted pointer-events-none flex">
            <SearchIcon size={15} />
          </span>
          <input
            type="text"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Search members..." className="w-full pt-1.75 pr-8 pb-1.75 pl-8 border border-line rounded-sm bg-surface text-ink text-caption outline-none font-inherit transition-colors duration-150" onFocus={(e) => e.currentTarget.style.borderColor = 'var(--color-accent-strong)'}
            onBlur={(e) => e.currentTarget.style.borderColor = 'var(--color-line)'}
          />
          {query && (
            <button aria-label="Clear search" className="absolute right-1.5 top-1/2 -translate-y-1/2 flex items-center justify-center w-4.5 h-4.5 border-0 rounded-full bg-page text-ink-muted cursor-pointer p-0 search-clear" onClick={() => setQuery('')}
            >
              <XIcon size={13} />
            </button>
          )}
        </div>
        <div className="flex items-center gap-1 ml-auto">
          {members.length > 0 && (
            <span className="text-xs text-ink-muted whitespace-nowrap ml-1" aria-live="polite">
              {members.length} of {totalElements}
            </span>
          )}
        </div>
      </div>

      {governanceUnavailable && (
        <div
          role="status"
          aria-live="polite" className="mb-4 px-4 py-3 border border-line rounded-md bg-surface text-ink-secondary text-caption">
          {t('scoping.governanceUnavailable')}
        </div>
      )}

      {loading && (
        <div className="pb-4">
          <Skeleton.Table rows={5} cols={5} />
        </div>
      )}

      {!loading && members.length === 0 && (
        <div role="status" aria-live="polite" className="text-center px-4 py-16 text-ink-muted text-sm">
          <div className="w-12 h-12 rounded-full bg-page mx-auto mt-0 mb-3 flex items-center justify-center">
            <ShieldIcon size={14} />
          </div>
          {query ? 'No members match your search' : 'No members found'}
        </div>
      )}

      {!loading && members.length > 0 && isTabletUp && (
        <div className="overflow-x-auto settings-table-wrap min-w-0 max-w-full">
        <table className="w-full border-collapse text-sm settings-table">
          <thead>
            <tr>
              <th>Name</th>
              <th>Phone</th>
              <th>Church</th>
              <th>Auth Account</th>
              <th>Admin Status</th>
              <th className="text-right settings-th-actions">Actions</th>
            </tr>
          </thead>
          <tbody>
            {members.map((m) => {
              const { hasAccount, isAdmin } = getMemberStatus(m)
              const fullName = [m.firstName, m.middleName, m.lastName].filter(Boolean).join(' ')
              return (
                <tr key={m.id}>
                  <td className="font-semibold">{fullName}</td>
                  <td>{m.tel || m.phoneNumber || '-'}</td>
                  <td>{m.church?.name || '-'}</td>
                  <td>
                    <span className={`inline-flex items-center gap-1 rounded-pill px-2.5 py-0.5 text-xs font-semibold whitespace-nowrap ${hasAccount ? ' bg-success-surface text-success' : ' border border-line bg-surface-muted text-ink-secondary'}`}>
                      {governanceUnavailable ? 'Unavailable' : hasAccount ? 'Yes' : 'No'}
                    </span>
                  </td>
                  <td>
                    {governanceUnavailable ? (
                      <span className="inline-flex items-center gap-1 rounded-pill px-2.5 py-0.5 text-xs font-semibold whitespace-nowrap border border-line bg-surface-muted text-ink-secondary">Unavailable</span>
                    ) : hasAccount ? (
                      <span className={`inline-flex items-center gap-1 rounded-pill px-2.5 py-0.5 text-xs font-semibold whitespace-nowrap ${isAdmin ? ' bg-accent/10 text-accent-strong' : ' border border-line bg-surface-muted text-ink-secondary'}`}>
                        {isAdmin ? 'Church Admin' : 'Member'}
                      </span>
                    ) : (
                      <span className="inline-flex items-center gap-1 rounded-pill px-2.5 py-0.5 text-xs font-semibold whitespace-nowrap border border-line bg-surface-muted text-ink-secondary">N/A</span>
                    )}
                  </td>
                  <td className="text-right settings-td-actions">
                    <div className="flex items-center gap-1 justify-end">
                      {renderMemberActions(m)}
                    </div>
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
        </div>
      )}

      {!loading && members.length > 0 && !isTabletUp && (
        <div className="grid gap-3 admins-cards min-w-0 max-w-full overflow-x-clip">
          {members.map((m) => {
            const { hasAccount, isAdmin } = getMemberStatus(m)
            const fullName = [m.firstName, m.middleName, m.lastName].filter(Boolean).join(' ')
            return (
              <article key={m.id} className="admin-card min-w-0 max-w-full overflow-hidden rounded-card border border-line bg-surface p-4 shadow-card">
                <div className="min-w-0">
                  <div className="font-semibold text-sm break-words">{fullName}</div>
                </div>
                <dl className="mt-3 space-y-1.5 text-xs min-w-0">
                  <div className="flex items-start justify-between gap-3">
                    <dt className="shrink-0 text-ink-muted">Phone</dt>
                    <dd className="min-w-0 break-words text-right text-ink-secondary">{m.tel || m.phoneNumber || '—'}</dd>
                  </div>
                  <div className="flex items-start justify-between gap-3">
                    <dt className="shrink-0 text-ink-muted">Church</dt>
                    <dd className="min-w-0 break-words text-right text-ink-secondary">{m.church?.name || '—'}</dd>
                  </div>
                  <div className="flex items-start justify-between gap-3">
                    <dt className="shrink-0 text-ink-muted">Auth Account</dt>
                    <dd className="min-w-0 text-right">
                      <span className={`inline-flex items-center gap-1 rounded-pill px-2.5 py-0.5 text-xs font-semibold whitespace-nowrap ${hasAccount ? ' bg-success-surface text-success' : ' border border-line bg-surface-muted text-ink-secondary'}`}>
                        {governanceUnavailable ? 'Unavailable' : hasAccount ? 'Yes' : 'No'}
                      </span>
                    </dd>
                  </div>
                  <div className="flex items-start justify-between gap-3">
                    <dt className="shrink-0 text-ink-muted">Admin Status</dt>
                    <dd className="min-w-0 text-right">
                      {governanceUnavailable ? (
                        <span className="inline-flex items-center gap-1 rounded-pill px-2.5 py-0.5 text-xs font-semibold whitespace-nowrap border border-line bg-surface-muted text-ink-secondary">Unavailable</span>
                      ) : hasAccount ? (
                        <span className={`inline-flex items-center gap-1 rounded-pill px-2.5 py-0.5 text-xs font-semibold whitespace-nowrap ${isAdmin ? ' bg-accent/10 text-accent-strong' : ' border border-line bg-surface-muted text-ink-secondary'}`}>
                          {isAdmin ? 'Church Admin' : 'Member'}
                        </span>
                      ) : (
                        <span className="inline-flex items-center gap-1 rounded-pill px-2.5 py-0.5 text-xs font-semibold whitespace-nowrap border border-line bg-surface-muted text-ink-secondary">N/A</span>
                      )}
                    </dd>
                  </div>
                </dl>
                <div className="mt-3 flex items-center gap-2 flex-wrap border-t border-line pt-3">
                  {renderMemberActions(m)}
                </div>
              </article>
            )
          })}
        </div>
      )}

      {showCreate && (
        <div className="fixed inset-0 z-50 flex justify-center overflow-y-auto bg-ink/60 p-4 backdrop-blur-sm mf-overlay" onClick={() => setShowCreate(null)}>
          <div
            ref={dialogRef}
            className="my-auto flex max-h-dialog w-full min-w-0 max-w-3xl shrink-0 flex-col overflow-hidden rounded-card border border-line bg-surface shadow-overlay mf-dialog dialog-narrow!"
            role="dialog"
            aria-modal="true"
            aria-labelledby={dialogTitleId}
            aria-describedby={dialogBodyId}
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-start justify-between gap-4 border-b border-line px-6 py-4 mf-header">
              <div className="flex h-10 w-10 items-center justify-center rounded-lg bg-accent/10 text-accent-strong"><UserPlusIcon size={14} /></div>
              <div className="text-sm text-ink-secondary">
                <h3 className="text-lg font-semibold text-ink" id={dialogTitleId}>Invite admin</h3>
                <p className="text-xs text-ink-muted">
                  {inviteTargetName ? `Create a login account for ${inviteTargetName}` : 'Create a login account for a new administrator'}
                </p>
              </div>
              <button aria-label="Close" className="inline-flex h-8 w-8 items-center justify-center rounded-md text-ink-muted hover:bg-surface-muted hover:text-ink mf-close" onClick={() => setShowCreate(null)}><XIcon size={16} /></button>
            </div>
            <form className="mf-form flex min-h-0 flex-1 flex-col" onSubmit={handleCreateAccount}>
              <div className="mf-body min-w-0 flex-1 overflow-y-auto px-6 py-5" id={dialogBodyId}>
                <div className="grid gap-4 sm:grid-cols-2">
                  <div className="flex flex-col gap-1.5 mf-field sm:col-span-2">
                    <label className="text-sm font-medium text-ink mf-label" htmlFor="admin-invite-username">Username <span className="text-danger">*</span></label>
                    <input id="admin-invite-username" className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input" value={newUsername} onChange={(e) => setNewUsername(e.target.value)} required autoFocus />
                  </div>
                  <div className="flex flex-col gap-1.5 mf-field sm:col-span-2">
                    <p className="text-xs text-ink-muted">A one-time temporary password is generated automatically and shown once after creation.</p>
                    <p className="text-xs text-ink-muted">
                      {inviteTargetName
                        ? `${inviteTargetName} will use this username to sign in and receives login access. After creation, use Make Admin to grant the Church Admin role.`
                        : 'The person who signs in with this username receives login access. After creation, use Make Admin on their directory row to grant the Church Admin role.'}
                    </p>
                    <p className="text-xs text-ink-muted">You can cancel at any time — closing this dialog creates nothing.</p>
                  </div>
                </div>
              </div>
              <div className="flex items-center justify-end gap-2 border-t border-line px-6 py-4 mf-footer">
                <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium mf-btn border-line-strong bg-surface text-ink-secondary hover:bg-surface-muted mf-btn-cancel" onClick={() => setShowCreate(null)}><XIcon size={13} /> Cancel</button>
                <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium mf-btn bg-accent text-on-accent hover:bg-accent-hover mf-btn-save" disabled={registerMut.isPending}>
                  {registerMut.isPending ? 'Creating...' : 'Create Account'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {revealedCredential && (
        <CredentialReveal
          open
          username={revealedCredential.username}
          temporaryPassword={revealedCredential.temporaryPassword}
          expiresAt={revealedCredential.expiresAt}
          onDismiss={() => setRevealedCredential(null)}
        />
      )}
    </div>
  )
}
