import type { ReactNode, RefObject } from 'react'
import { cx } from '../../shared/ui/cx'
import { ClearAction } from './ClearAction'

const SIZE = {
  sm: 'max-w-sm',
  md: 'max-w-lg',
  lg: 'max-w-2xl',
} as const

function ModalHeader({
  titleId,
  title,
  closeLabel,
  onClose,
}: {
  titleId: string
  title: string
  closeLabel: string
  onClose: () => void
}) {
  return (
    <header className="flex min-w-0 items-start justify-between gap-3">
      <h2 id={titleId} className="min-w-0 break-words text-lg font-semibold leading-snug text-ink">
        {title}
      </h2>
      <ClearAction onClear={onClose} label={closeLabel} className="-mr-2 -mt-2" />
    </header>
  )
}

function ModalBody({
  descriptionId,
  description,
  children,
  footer,
}: {
  descriptionId: string
  description?: string
  children?: ReactNode
  footer?: ReactNode
}) {
  return (
    <>
      {description && (
        <p
          id={descriptionId}
          className="mt-2 min-w-0 break-words text-sm leading-relaxed text-ink-secondary"
        >
          {description}
        </p>
      )}
      {children && <div className="mt-4 min-w-0">{children}</div>}
      {footer && (
        <footer className="mt-6 flex min-w-0 max-w-full flex-wrap justify-end gap-2">
          {footer}
        </footer>
      )}
    </>
  )
}

export interface ModalPanelProps {
  dialogRef: RefObject<HTMLDivElement | null>
  titleId: string
  descriptionId: string
  title: string
  description?: string
  closeLabel: string
  footer?: ReactNode
  children?: ReactNode
  size: 'sm' | 'md' | 'lg'
  className?: string
  onClose: () => void
}

/** Dialog surface. It owns the panel semantics and the header and footer slots. */
export function ModalPanel({
  dialogRef,
  titleId,
  descriptionId,
  title,
  description,
  closeLabel,
  footer,
  children,
  size,
  className,
  onClose,
}: ModalPanelProps) {
  return (
    <div
      ref={dialogRef}
      role="dialog"
      aria-modal="true"
      aria-labelledby={titleId}
      aria-describedby={description ? descriptionId : undefined}
      tabIndex={-1}
      className={cx(
        'max-h-dialog w-full min-w-0 overflow-y-auto rounded-card border border-line bg-surface p-5 shadow-overlay sm:p-6',
        SIZE[size],
        className,
      )}
    >
      <ModalHeader titleId={titleId} title={title} closeLabel={closeLabel} onClose={onClose} />
      <ModalBody descriptionId={descriptionId} description={description} footer={footer}>
        {children}
      </ModalBody>
    </div>
  )
}
