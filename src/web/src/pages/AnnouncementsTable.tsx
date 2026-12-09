import { EyeIcon, EditIcon, TrashIcon, MegaphoneIcon } from '../components/icons'

export interface Announcement {
  id: string
  title: string
  content: string
  priority: string
  expiresAt: string
  rolesAllowed: string[]
  audience?: string
}

export function formatDate(value?: string) {
  if (!value) return '—'
  const d = new Date(value)
  return isNaN(d.getTime()) ? value : d.toLocaleDateString()
}

export function AnnouncementPriorityBadge({ priority }: { priority: string }) {
  return (
    <span className={`inline-flex items-center gap-1 rounded-pill px-2.5 py-0.5 text-xs font-semibold whitespace-nowrap ${priority === 'HIGH' || priority === 'URGENT' ? ' bg-warning-surface text-warning' : ' border border-line bg-surface-muted text-ink-secondary'}`}>{priority}</span>
  )
}

interface AnnouncementsTableProps {
  announcements: Announcement[]
  canView: boolean
  canUpdate: boolean
  canDelete: boolean
  onView: (announcement: Announcement) => void
  onEdit: (announcement: Announcement) => void
  onDelete: (announcement: Announcement) => void
}

export default function AnnouncementsTable({
  announcements,
  canView,
  canUpdate,
  canDelete,
  onView,
  onEdit,
  onDelete,
}: AnnouncementsTableProps) {
  return (
    <div className="overflow-x-auto settings-table-wrap overflow-x-auto!" tabIndex={0} role="region" aria-label="Announcements">
      <table className="w-full border-collapse text-sm settings-table">
        <thead>
          <tr>
            <th>Title</th>
            <th>Content</th>
            <th>Priority</th>
            <th>Expires</th>
            <th className="text-right settings-th-actions">Actions</th>
          </tr>
        </thead>
        <tbody>
          {announcements.map((a) => (
            <tr key={a.id}>
              <td>
                <div className="flex items-center gap-2.5">
                  <div className="flex items-center justify-center w-8.5 h-8.5 rounded-full bg-avatar-ember text-white shrink-0">
                    <MegaphoneIcon size={15} />
                  </div>
                  <div className="font-semibold text-sm">{a.title}</div>
                </div>
              </td>
              <td className="text-caption text-ink-secondary">
                <span className="max-w-64 truncate max-w-85!"  title={a.content}>
                  {a.content.length > 80 ? a.content.slice(0, 80) + '…' : a.content}
                </span>
              </td>
              <td className="text-caption"><AnnouncementPriorityBadge priority={a.priority} /></td>
              <td className="text-caption text-ink-secondary whitespace-nowrap">{formatDate(a.expiresAt)}</td>
              <td className="text-right settings-td-actions">
                <div className="flex items-center gap-1">
                  {canView && (
                    <button className="inline-flex h-8 w-8 items-center justify-center rounded-md border border-line bg-surface text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink" data-tooltip="View" aria-label="View" onClick={() => onView(a)}>
                      <EyeIcon size={15} />
                    </button>
                  )}
                  {canUpdate && (
                    <button className="inline-flex h-8 w-8 items-center justify-center rounded-md border border-line bg-surface text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink" data-tooltip="Edit" aria-label="Edit" onClick={() => onEdit(a)}>
                      <EditIcon size={14} />
                    </button>
                  )}
                  {canDelete && (
                    <button className="inline-flex h-8 w-8 items-center justify-center rounded-md border border-line bg-surface text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink border-danger/30 text-danger hover:bg-danger-surface" data-tooltip="Delete" aria-label="Delete" onClick={() => onDelete(a)}>
                      <TrashIcon size={14} />
                    </button>
                  )}
                </div>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
