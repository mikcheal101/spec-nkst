// Shared announcement dialog frame. Overlay, card, heading, close.
import type { ReactNode } from 'react'
import { MegaphoneIcon, XIcon } from '../components/icons'

interface AnnouncementDialogShellProps {
  label: string
  title: string
  subtitle: string
  onClose: () => void
  children: ReactNode
}

export default function AnnouncementDialogShell({
  label,
  title,
  subtitle,
  onClose,
  children,
}: AnnouncementDialogShellProps) {
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center overflow-y-auto bg-ink/50 p-4 dialog-overlay" onClick={onClose}>
      <div className="announcement-dialog w-full min-w-0 max-w-4xl rounded-card border border-line bg-surface p-6 shadow-overlay" role="dialog" aria-modal="true" aria-label={label} onClick={(e) => e.stopPropagation()}>
        <div className="flex min-w-0 items-start justify-between gap-4 border-b border-line px-6 py-4">
          <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-accent/10 text-accent-strong">
            <MegaphoneIcon size={15} />
          </div>
          <div className="min-w-0 flex-1 text-sm text-ink-secondary">
            <h3>{title}</h3>
            <p className="text-xs text-ink-muted">{subtitle}</p>
          </div>
          <button type="button" className="inline-flex h-8 w-8 shrink-0 items-center justify-center rounded-md text-ink-muted hover:bg-surface-muted hover:text-ink" onClick={onClose} aria-label="Close"><XIcon size={16} /></button>
        </div>
        <div className="min-w-0 w-full">{children}</div>
      </div>
    </div>
  )
}
