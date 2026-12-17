import type { ReactNode } from 'react'
import { cx } from '../../shared/ui/cx'
import { badgeBase, badgeVariants } from '../../shared/ui/primitives'

/** Every badge tone resolves to a WCAG AA text-on-surface pairing. */
export type BadgeTone = keyof typeof badgeVariants

export interface BadgeProps {
  /** Short status word or phrase. It is the source of meaning. */
  children: ReactNode
  tone?: BadgeTone
  /** Adds a colour dot. The dot is decorative. The text still carries meaning. */
  dot?: boolean
  className?: string
}

export function Badge({ children, tone = 'neutral', dot, className }: BadgeProps) {
  return (
    <span className={cx(badgeBase, badgeVariants[tone], 'max-w-full', className)}>
      {dot && <span aria-hidden="true" className="h-1.5 w-1.5 shrink-0 rounded-full bg-current" />}
      {children}
    </span>
  )
}
