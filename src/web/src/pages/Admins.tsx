import { useState, useMemo, type FormEvent } from 'react'
import toast from 'react-hot-toast'
import { usePeopleList } from '../hooks/usePeople'
import { useUsers, useAssignRole, useRevokeRole, useRegister } from '../hooks/useAuth'
import { useAuth } from '../context/AuthContext'
import { useTranslation } from 'react-i18next'
import Skeleton from '../shared/components/Skeleton'
import CredentialReveal from '../components/CredentialReveal'
import type { ManagedUser } from '../services/api'

const ADMIN_ROLE = 'CHURCH_ADMIN'

const IconSearch = () => (
  <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><circle cx="11" cy="11" r="8"/><line x1="21" y1="21" x2="16.65" y2="16.65"/></svg>
)
const IconX = () => (
  <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round"><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg>
)
const IconShield = () => (
  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/></svg>
)
const IconUserPlus = () => (
  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M16 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2"/><circle cx="8.5" cy="7" r="4"/><line x1="20" y1="8" x2="20" y2="14"/><line x1="23" y1="11" x2="17" y2="11"/></svg>
)
const IconClose = () => (
  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round"><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg>
)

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

  const { data: pageResponse, isLoading } = usePeopleList({
    search: query || undefined,
    size: 200,
  })
  const members = pageResponse?.content ?? []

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

  const loading = isLoading || usersLoading

  return (
    <div className="page space-y-6">
      <div className="page-header flex flex-wrap items-start justify-between gap-4">
        <div>
          <h2 className="page-title text-2xl font-semibold tracking-tight text-ink">Church Admins</h2>
          <p className="mt-1 text-sm text-ink-secondary page-subtitle">Manage which members have church admin access</p>
        </div>
      </div>

      <div className="relative max-w-[320px] mb-4">
        <span className="absolute left-2.5 top-1/2 -translate-y-1/2 text-ink-muted pointer-events-none flex">
          <IconSearch />
        </span>
        <input
          type="text"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder="Search members..." className="w-full pt-1.75 pr-8 pb-1.75 pl-8 border border-line rounded-[6px] bg-surface text-ink text-[0.8125rem] outline-none font-[inherit] transition-colors duration-150"/>
        {query && (
          <button aria-label="Clear search" className="absolute right-1.5 top-1/2 -translate-y-1/2 flex items-center justify-center w-4.5 h-4.5 border-0 rounded-full bg-page text-ink-muted cursor-pointer p-0 search-clear"onClick={() => setQuery('')}
          >
            <IconX />
          </button>
        )}
      </div>

      {governanceUnavailable && (
        <div
          role="status"
          aria-live="polite" className="mb-4 px-4 py-3 border border-line rounded-[8px] bg-surface text-ink-secondary text-[0.8125rem]">
          {t('scoping.governanceUnavailable')}
        </div>
      )}

      {loading && (
        <Skeleton.Table rows={5} cols={5} />
      )}

      {!loading && members.length === 0 && (
        <div className="text-center px-4 py-16 text-ink-muted">
          <div className="w-[48px] h-[48px] rounded-full bg-page mx-auto mt-0 mb-3 flex items-center justify-center">
            <IconShield />
          </div>
          {query ? 'No members match your search' : 'No members found'}
        </div>
      )}

      {!loading && members.length > 0 && (
        <div className="overflow-x-auto">
        <table className="w-full border-collapse text-sm">
          <thead>
            <tr>
              <th>Name</th>
              <th>Phone</th>
              <th>Church</th>
              <th>Auth Account</th>
              <th>Admin Status</th>
              <th>Actions</th>
            </tr>
          </thead>
          <tbody>
            {members.map((m) => {
              const { hasAccount, isAdmin } = getMemberStatus(m)
              const fullName = [m.firstName, m.middleName, m.lastName].filter(Boolean).join(' ')
              return (
                <tr key={m.id}>
                  <td className="font-medium">{fullName}</td>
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
                  <td className="flex items-center gap-1">
                    {governanceUnavailable ? (
                      <span className="text-ink-muted">—</span>
                    ) : null}
                    {!governanceUnavailable && !hasAccount && (
                      <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={() => setShowCreate(m.id)}>
                        <IconUserPlus /> Create Account
                      </button>
                    )}
                    {!governanceUnavailable && hasAccount && !isAdmin && (
                      <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" onClick={() => handleAssign(m.id, m.userId!)} disabled={assignMut.isPending}>
                        Make Admin
                      </button>
                    )}
                    {!governanceUnavailable && hasAccount && isAdmin && (
                      <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted text-danger!"  onClick={() => handleRevoke(m.id, m.userId!)} disabled={revokeMut.isPending}>
                        Remove Admin
                      </button>
                    )}
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
        </div>
      )}

      {showCreate && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink/60 p-4 backdrop-blur-sm mf-overlay" onClick={() => setShowCreate(null)}>
          <div className="flex max-h-[90vh] w-full min-w-0 max-w-3xl flex-col overflow-hidden rounded-card border border-line bg-surface shadow-overlay mf-dialog max-w-[420px]!" onClick={(e) => e.stopPropagation()} >
            <div className="flex items-start justify-between gap-4 border-b border-line px-6 py-4 mf-header">
              <div className="flex h-10 w-10 items-center justify-center rounded-lg bg-accent/10 text-accent-strong"><IconUserPlus /></div>
              <div className="text-sm text-ink-secondary">
                <h3 className="text-lg font-semibold text-ink">Create Auth Account</h3>
                <p className="text-xs text-ink-muted">Create a login account for this member</p>
              </div>
              <button className="inline-flex h-8 w-8 items-center justify-center rounded-md text-ink-muted hover:bg-surface-muted hover:text-ink mf-close" onClick={() => setShowCreate(null)}><IconClose /></button>
            </div>
            <form className="mf-form flex min-h-0 flex-1 flex-col" onSubmit={handleCreateAccount}>
              <div className="mf-body min-w-0 flex-1 overflow-y-auto px-6 py-5">
                <div className="grid gap-4 sm:grid-cols-2">
                  <div className="flex flex-col gap-1.5 mf-field sm:col-span-2">
                    <label className="text-sm font-medium text-ink mf-label">Username <span className="text-danger">*</span></label>
                    <input className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input" value={newUsername} onChange={(e) => setNewUsername(e.target.value)} required autoFocus />
                  </div>
                  <div className="flex flex-col gap-1.5 mf-field sm:col-span-2">
                    <p className="text-xs text-ink-muted">A one-time temporary password is generated automatically and shown once after creation.</p>
                  </div>
                </div>
              </div>
              <div className="flex items-center justify-end gap-2 border-t border-line px-6 py-4 mf-footer">
                <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium mf-btn border-line-strong bg-surface text-ink-secondary hover:bg-surface-muted mf-btn-cancel" onClick={() => setShowCreate(null)}><IconX /> Cancel</button>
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
