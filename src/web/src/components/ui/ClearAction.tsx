import { cx } from '../../shared/ui/cx'
import { Icon } from './Icon'

export interface ClearActionProps {
  /** Runs when the user activates the clear control. */
  onClear: () => void
  /** Accessible name. Defaults to "Clear". */
  label?: string
  disabled?: boolean
  className?: string
}

/**
 * Icon-only clear or dismiss control. The visual glyph is decorative and the
 * accessible name comes from the button. The 44px minimum target keeps the
 * control usable on a 375px viewport.
 */
export function ClearAction({ onClear, label = 'Clear', disabled, className }: ClearActionProps) {
  return (
    <button
      type="button"
      onClick={onClear}
      disabled={disabled}
      aria-label={label}
      className={cx(
        'inline-flex min-h-11 min-w-11 shrink-0 items-center justify-center rounded-md text-ink-secondary transition-colors hover:bg-surface-muted hover:text-ink focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55',
        className,
      )}
    >
      <Icon name="close" size={14} />
    </button>
  )
}
