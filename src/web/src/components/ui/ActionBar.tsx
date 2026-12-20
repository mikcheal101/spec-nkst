import type { ReactNode } from 'react'
import { cx } from '../../shared/ui/cx'

export interface ActionBarProps {
  /** Accessible name for the group. It keeps each bar unique. */
  label: string
  children: ReactNode
  align?: 'start' | 'end' | 'between'
  /** Pins the bar to the bottom of its scroll container. */
  sticky?: boolean
  className?: string
}

const ALIGN = {
  start: 'justify-start',
  end: 'justify-end',
  between: 'justify-between',
} as const

/**
 * Groups related actions in one labelled region. The bar wraps at 375px so
 * no control leaves the viewport.
 */
export function ActionBar({ label, children, align = 'end', sticky, className }: ActionBarProps) {
  return (
    <div
      role="group"
      aria-label={label}
      className={cx(
        'flex min-w-0 max-w-full flex-wrap items-center gap-2',
        ALIGN[align],
        sticky && 'sticky bottom-0 z-10 border-t border-line bg-surface px-4 py-3',
        className,
      )}
    >
      {children}
    </div>
  )
}
