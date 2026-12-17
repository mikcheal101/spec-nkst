import { StarIcon } from '../../../components/icons'
import { getBaptised, memberFullName, memberInitials } from '../logic/memberUtils'
import { MemberRowButtons, rowCapabilities } from './MemberRowButtons'
import type { DirectoryTableProps } from './MembersTable'

/** Stacked cards rendered below 600px instead of the table. */
export function MembersCards(props: DirectoryTableProps) {
  return (
    <div className="members-cards grid min-w-0 max-w-full grid-cols-1 gap-3">
      {props.members.map((p) => {
        const baptised = getBaptised(p)
        const caps = rowCapabilities(p, props.currentUserId, props.canUpdate, props.canDelete, props.canMakeAdmin, props.churchHasAdmin, props.adminPending)
        return (
          <article key={p.id} className="members-card min-w-0 max-w-full overflow-hidden rounded-card border border-line bg-surface p-4 shadow-card">
            <div className="flex items-center gap-3">
              <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full text-xs font-bold text-white" style={{
                background: caps.isAdmin
                  ? 'linear-gradient(135deg, var(--color-accent), #b45309)'
                  : 'linear-gradient(135deg, var(--color-accent-strong), var(--color-nav))',
              }}>
                {memberInitials(p.firstName, p.lastName)}
              </div>
              <div className="min-w-0 flex-1">
                <div className="members-name flex items-center gap-1.5 text-[15px] font-semibold leading-snug text-ink">
                  <span className="overflow-hidden text-ellipsis whitespace-nowrap">{memberFullName(p)}</span>
                  {caps.isAdmin && (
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
                <dd className="min-w-0 break-words text-right text-ink-secondary">{p.church?.name || '—'}</dd>
              </div>
              <div className="flex min-w-0 items-center justify-between gap-2">
                <dt className="shrink-0 text-ink-muted">Status</dt>
                <dd className="min-w-0 break-words text-right font-semibold" style={{ color: baptised ? 'var(--color-success)' : 'var(--color-ink-muted)' }}>
                  {baptised ? 'Communicant' : 'Non-communicant'}
                </dd>
              </div>
            </dl>
            <div className="mt-3 flex min-w-0 max-w-full flex-wrap items-center gap-2 border-t border-line pt-3">
              <MemberRowButtons
                {...caps} touch
                canMakeAdminRow={caps.canMakeAdminRow && !!p.church?.id}
                onView={() => props.onView(p)}
                onEdit={(e) => props.onEdit(p, e.currentTarget)}
                onAdmin={() => props.onAdmin(p)}
                onDelete={() => props.onDelete(p)}
              />
            </div>
          </article>
        )
      })}
    </div>
  )
}
