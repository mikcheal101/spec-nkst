export const buttonBase =
  'inline-flex min-w-0 max-w-full items-center justify-center gap-1.5 whitespace-normal break-words rounded-md border border-transparent px-4 py-2.5 text-center text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55'

export const buttonVariants = {
  // US1 (contracts/button-surface.md): the primary foreground MUST stay pure
  // white (#FFFFFF via text-ink-inverse) on the solid brand fill in default,
  // hover, active, focus-visible, and disabled (reduced-opacity) states.
  // text-ink-inverse is used instead of text-on-accent so the token cannot
  // drift back to a blue-on-blue pairing; focus ring + disabled treatment
  // come from buttonBase.
  primary: 'bg-accent text-ink-inverse hover:bg-accent-hover active:bg-accent-strong',
  secondary: 'border-line-strong bg-surface text-ink-secondary hover:bg-surface-muted',
  outline: 'border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted',
  danger: 'bg-danger-solid text-ink-inverse hover:bg-danger-solid/90',
  ghost: 'bg-transparent text-ink-secondary hover:bg-surface-muted',
} as const

export const buttonSizes = {
  sm: 'px-3 py-1.5 text-xs',
  md: 'px-4 py-2.5 text-sm',
  // icon-only: no text content, so fixed h-8 w-8 cannot clip translated text.
  // Text buttons (sm/md) use padding sizing only — no fixed heights.
  icon: 'h-8 w-8 p-0',
} as const

export const fieldBase = 'flex flex-col gap-1.5'

export const labelBase = 'min-w-0 max-w-full whitespace-normal break-words text-sm font-medium leading-normal text-ink'

// T015 (FR-013) wrap-first overflow: labels and buttons wrap to multiple
// lines first. Ellipsis tokens below apply only when wrapping still fails,
// and callers MUST pair them with a tooltip (title/aria-label) or an
// expansion disclosure so full content stays reachable. Never pair these
// tokens with a fixed height (h-*/max-h-*); padding plus min-h only, so
// translated (40% expansion) strings are never clipped.
export const labelWrap = 'min-w-0 max-w-full whitespace-normal break-words'

export const buttonWrap = 'min-w-0 max-w-full whitespace-normal break-words text-center'

// Second-stage fallback only: single-line ellipsis. Requires title tooltip
// or expansion disclosure at the call site. Do not use as the default.
export const textOverflowEllipsis = 'min-w-0 max-w-full overflow-hidden text-ellipsis whitespace-nowrap'

export const inputBase =
  'w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted transition-colors focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 disabled:cursor-not-allowed disabled:bg-surface-muted'

export const cardBase = 'rounded-card border border-line bg-surface shadow-card'

export const badgeBase =
  'inline-flex items-center gap-1 rounded-pill px-2.5 py-0.5 text-xs font-semibold whitespace-nowrap'

export const badgeVariants = {
  neutral: 'bg-surface-muted text-ink-secondary border border-line',
  success: 'bg-success-surface text-success',
  warning: 'bg-warning-surface text-warning',
  danger: 'bg-danger-surface text-danger',
  info: 'bg-info-surface text-info',
} as const

export const tableWrapper = 'overflow-x-auto rounded-card border border-line bg-surface shadow-card'

export const tableBase = 'w-full border-collapse text-sm'

export const tableHead = 'bg-surface-muted text-left text-xs font-semibold uppercase tracking-wide text-ink-muted'

export const tableHeadCell = 'whitespace-nowrap border-b border-line px-4 py-3'

export const tableBodyCell = 'border-b border-line px-4 py-3 align-middle'

export const alertBase = 'rounded-md border px-4 py-3 text-sm leading-relaxed'

export const alertVariants = {
  error: 'border-danger/25 bg-danger-surface text-danger',
  success: 'border-success/25 bg-success-surface text-success',
  warning: 'border-warning/25 bg-warning-surface text-warning',
  info: 'border-info/25 bg-info-surface text-info',
} as const

export const pageTitle = 'text-2xl font-semibold tracking-tight text-ink'
export const pageSubtitle = 'mt-1 text-sm text-ink-secondary'
export const pageHeader = 'flex flex-wrap items-start justify-between gap-4'
