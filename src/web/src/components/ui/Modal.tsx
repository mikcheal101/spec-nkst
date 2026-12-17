import { useId, useRef, type MouseEvent, type ReactNode } from 'react'
import { useFocusTrap } from './useFocusTrap'
import { ModalPanel } from './ModalPanel'

export interface ModalProps {
  open: boolean
  /** Dialog title. It names the dialog for assistive technology. */
  title: string
  onClose: () => void
  children?: ReactNode
  /** Optional detail tied to the dialog with aria-describedby. */
  description?: string
  footer?: ReactNode
  size?: 'sm' | 'md' | 'lg'
  /** Accessible name for the dismiss control. Defaults to "Close". */
  closeLabel?: string
  /** Closes the dialog on an overlay press. Defaults to true. */
  dismissOnOverlay?: boolean
  className?: string
}

function ModalShell({
  open,
  onClose,
  dismissOnOverlay,
  children,
}: {
  open: boolean
  onClose: () => void
  dismissOnOverlay: boolean
  children: ReactNode
}) {
  if (!open) return null
  function handleOverlayDown(event: MouseEvent<HTMLDivElement>) {
    if (event.target === event.currentTarget) onClose()
  }
  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center overflow-y-auto bg-ink/50 p-4"
      onMouseDown={dismissOnOverlay ? handleOverlayDown : undefined}
    >
      {children}
    </div>
  )
}

/**
 * Accessible modal dialog. Focus moves inside on open, stays trapped while
 * open, and returns to the opener on close. Escape always closes. The panel
 * caps at the viewport height and width, so it stays usable at 375px.
 */
export function Modal({
  open,
  title,
  onClose,
  children,
  description,
  footer,
  size = 'md',
  closeLabel = 'Close',
  dismissOnOverlay = true,
  className,
}: ModalProps) {
  const titleId = useId()
  const descriptionId = useId()
  const dialogRef = useRef<HTMLDivElement>(null)
  useFocusTrap(dialogRef, open, onClose)

  return (
    <ModalShell open={open} onClose={onClose} dismissOnOverlay={dismissOnOverlay}>
      <ModalPanel
        dialogRef={dialogRef}
        titleId={titleId}
        descriptionId={descriptionId}
        title={title}
        description={description}
        closeLabel={closeLabel}
        footer={footer}
        size={size}
        className={className}
        onClose={onClose}
      >
        {children}
      </ModalPanel>
    </ModalShell>
  )
}
