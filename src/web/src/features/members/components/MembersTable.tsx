import { StarIcon } from '../../../components/icons'
import type { Person } from '../types'
import { getBaptised, memberFullName, memberInitials } from '../logic/memberUtils'
import { MemberRowButtons, rowCapabilities } from './MemberRowButtons'

export interface DirectoryTableProps {
  members: Person[]
  churchHasAdmin: Map<number, boolean>
  currentUserId: string | number | undefined
  canUpdate: boolean
  canDelete: boolean
  canMakeAdmin: boolean
  adminPending: boolean
  onView: (p: Person) => void
  onEdit: (p: Person, opener: HTMLElement | null) => void
  onAdmin: (p: Person) => void
  onDelete: (p: Person) => void
}

/** Desktop/tablet directory table. Cards take over below 600px. */
export function MembersTable(props: DirectoryTableProps) {
  return (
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
            {props.members.map((p) => {
              const baptised = getBaptised(p)
              const caps = rowCapabilities(p, props.currentUserId, props.canUpdate, props.canDelete, props.canMakeAdmin, props.churchHasAdmin, props.adminPending)
              return (
                <tr key={p.id} className="members-row cursor-pointer" onClick={() => props.onView(p)}>
                  <td className="members-cell px-3 lg:px-5 py-4">
                    <div className="flex items-center gap-2.5">
                      <div className="flex h-8.5 w-8.5 shrink-0 items-center justify-center rounded-full text-xs font-bold text-white" style={{
                        background: caps.isAdmin
                          ? 'linear-gradient(135deg, var(--color-accent), #b45309)'
                          : 'linear-gradient(135deg, var(--color-accent-strong), var(--color-nav))',
                        boxShadow: caps.isAdmin ? '0 0 0 2px var(--color-surface), 0 0 0 3.5px var(--color-accent)' : undefined,
                      }}>
                        {memberInitials(p.firstName, p.lastName)}
                      </div>
                      <div className="min-w-0">
                        <div className="members-name flex items-center gap-1.5 text-[15px] font-semibold leading-snug text-ink">
                          <span className="overflow-hidden text-ellipsis whitespace-nowrap">{memberFullName(p)}</span>
                          {caps.isAdmin && (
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
                  <td className="members-cell px-3 lg:px-5 py-4 text-caption">{p.church?.name || <span className="text-ink-muted">—</span>}</td>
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
                      <MemberRowButtons
                        {...caps} touch={false}
                        canMakeAdminRow={caps.canMakeAdminRow && !!p.church?.id}
                        onView={(e) => { e.stopPropagation(); props.onView(p) }}
                        onEdit={(e) => { e.stopPropagation(); props.onEdit(p, e.currentTarget) }}
                        onAdmin={(e) => { e.stopPropagation(); props.onAdmin(p) }}
                        onDelete={(e) => { e.stopPropagation(); props.onDelete(p) }}
                      />
                    </div>
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
      </div>
    </div>
  )
}
