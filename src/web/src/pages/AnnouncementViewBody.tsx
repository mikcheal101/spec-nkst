// Read-only body for the announcement view dialog.
import { AnnouncementPriorityBadge, formatDate, type Announcement } from './AnnouncementsTable'

export default function AnnouncementViewBody({ announcement: viewing }: { announcement: Announcement }) {
  return (
    <div className="space-y-4 px-6 py-5">
      <div className="text-xs text-ink-muted"><AnnouncementPriorityBadge priority={viewing.priority} /></div>
      <div className="space-y-2">
        <span className="text-sm font-medium text-ink">Content</span>
        <p className="whitespace-pre-wrap text-sm text-ink-secondary">{viewing.content}</p>
      </div>
      <div className="space-y-2">
        <span className="text-sm font-medium text-ink">Expires</span>
        <p className="whitespace-pre-wrap text-sm text-ink-secondary">{formatDate(viewing.expiresAt)}</p>
      </div>
      <div className="space-y-2">
        <span className="text-sm font-medium text-ink">Visible to Roles</span>
        {viewing.rolesAllowed?.length ? (
          <div className="flex flex-wrap items-center gap-2">
            {viewing.rolesAllowed.map((r) => <span key={r} className="inline-flex items-center rounded-pill bg-surface-muted px-2.5 py-0.5 text-xs font-medium text-ink-secondary">{r}</span>)}
          </div>
        ) : (
          <p className="text-xs text-ink-muted">All roles</p>
        )}
      </div>
    </div>
  )
}
