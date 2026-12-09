import { PlusIcon } from '../components/icons'

interface AnnouncementsHeaderProps {
  canCreate: boolean
  onCreate: () => void
}

export default function AnnouncementsHeader({ canCreate, onCreate }: AnnouncementsHeaderProps) {
  return (
    <div className="page-header flex flex-wrap items-start justify-between gap-4">
      <div>
        <h1 className="page-title text-2xl font-semibold tracking-tight text-ink">Announcements</h1>
        <p className="mt-1 text-sm text-ink-secondary page-subtitle">Manage church announcements</p>
      </div>
      {canCreate && (
        <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-accent bg-accent text-on-accent shadow-sm hover:bg-accent-hover" onClick={onCreate}>
          <PlusIcon size={14} />
          <span>New Announcement</span>
        </button>
      )}
    </div>
  )
}
