import type { ReactNode } from 'react'
import { ClearIcon } from '../components/icons'

// Shared icon input wrapper for profile forms.
export function InputWrap({ icon, children }: { icon: ReactNode; children: ReactNode }) {
  return (
    <div className="relative flex items-center">
      <span className="pointer-events-none absolute left-3 top-1/2 flex -translate-y-1/2 text-ink-muted">{icon}</span>
      {children}
    </div>
  )
}

// Inline trailing clear button for text inputs (FR-006). It sits inside the
// right edge of the input with a 36px hit target. Pair it with extra right
// input padding (for example `pr-9`) so text never slides under the button.
// It replaces centered Clear text links below fields. Renders null when the
// field holds no value.
export function ClearFieldButton({ fieldName, hasValue, onClear, disabled }: {
  fieldName: string
  hasValue: boolean
  onClear: () => void
  disabled?: boolean
}) {
  if (!hasValue) return null
  return (
    <button
      type="button"
      aria-label={`Clear ${fieldName}`}
      onClick={onClear}
      disabled={disabled}
      className="absolute right-2 top-1/2 flex h-9 w-9 -translate-y-1/2 items-center justify-center rounded-full text-ink-muted hover:bg-surface-muted hover:text-ink"
    >
      <ClearIcon size={14} />
    </button>
  )
}
