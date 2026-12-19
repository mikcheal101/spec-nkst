import { useId, type ReactNode } from 'react'
import { cx } from '../../shared/ui/cx'
import { fieldBase, labelBase } from '../../shared/ui/primitives'

/** Accessibility attributes the field owns and the control must spread. */
interface FormFieldControlProps {
  id: string
  required: boolean | undefined
  'aria-invalid': boolean | undefined
  'aria-describedby': string | undefined
}

export interface FormFieldProps {
  /** Visible label. It also names the control. */
  label: string
  /** Help text shown below the control. */
  hint?: string
  /** Error text. It marks the control invalid. Assistive technology announces it. */
  error?: string
  required?: boolean
  className?: string
  /** Receives the generated ids and ARIA state for the child control. */
  children: (control: FormFieldControlProps) => ReactNode
}

/**
 * Owns the label, hint, error, and ARIA wiring for one control. The child
 * render function spreads the returned props, so input, select, and textarea
 * all share the same predictable contract.
 */
export function FormField({ label, hint, error, required, className, children }: FormFieldProps) {
  const id = useId()
  const hintId = `${id}-hint`
  const errorId = `${id}-error`
  const describedBy = [hint && hintId, error && errorId].filter(Boolean).join(' ') || undefined

  return (
    <div className={cx(fieldBase, 'min-w-0 max-w-full', className)}>
      <label htmlFor={id} className={labelBase}>
        {label}
        {required && <span className="font-normal text-ink-secondary"> (required)</span>}
      </label>
      {children({
        id,
        required,
        'aria-invalid': error ? true : undefined,
        'aria-describedby': describedBy,
      })}
      {hint && (
        <p id={hintId} className="min-w-0 break-words text-xs leading-relaxed text-ink-secondary">
          {hint}
        </p>
      )}
      {error && (
        <p id={errorId} role="alert" className="min-w-0 break-words text-xs font-medium text-danger">
          {error}
        </p>
      )}
    </div>
  )
}
