import type { ReactNode } from 'react'
import { cx } from '../../shared/ui/cx'
import { alertBase, alertVariants } from '../../shared/ui/primitives'

/** Tone set for section-level status and error messages. */
type StatusTone = 'info' | 'success' | 'warning' | 'error'

const TONE = {
  info: alertVariants.info,
  success: alertVariants.success,
  warning: alertVariants.warning,
  error: alertVariants.error,
} as const

export interface StatusStateProps {
  /** Short state name. It is the primary message. */
  title: string
  /** Optional detail. Use short, simple sentences. */
  message?: string
  tone?: StatusTone
  /** Optional recovery control, for example a Retry button. */
  action?: ReactNode
  className?: string
}

/**
 * One region for loading, empty, warning, and error states. Errors use
 * `role="alert"`. Every other tone is a polite live region. The layout wraps
 * at 375px and the colour pairings come from theme tokens.
 */
export function StatusState({ title, message, tone = 'info', action, className }: StatusStateProps) {
  const isError = tone === 'error'
  return (
    <div
      role={isError ? 'alert' : 'status'}
      aria-live={isError ? undefined : 'polite'}
      className={cx(
        alertBase,
        TONE[tone],
        'flex min-w-0 max-w-full flex-wrap items-start justify-between gap-3',
        className,
      )}
    >
      <div className="min-w-0">
        <p className="break-words font-semibold">{title}</p>
        {message && <p className="mt-1 break-words text-sm">{message}</p>}
      </div>
      {action && <div className="shrink-0">{action}</div>}
    </div>
  )
}
