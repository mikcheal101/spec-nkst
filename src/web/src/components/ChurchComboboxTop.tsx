import type { RefObject } from 'react'
import type { TFunction } from 'i18next'
import type { Church } from '../services/api'
import { ClearIcon } from './icons'

export interface SelectedBadgeProps {
  church: Church
  disabled: boolean
  selectedLabel: string
  clearLabel: string
  onClear: () => void
}

/** The selected-church pill rendered outside the result list. */
export function SelectedChurchBadge({ church, disabled, selectedLabel, clearLabel, onClear }: SelectedBadgeProps) {
  return (
    <div
      className="inline-flex items-center gap-1 rounded-pill bg-accent/10 px-2 py-0.5 text-xs text-accent-strong inline-flex! items-center! gap-1.5! mb-1.5! px-2! py-1! rounded-full! bg-tint-accent-strong-10! border! border-edge-accent-strong-30! text-xs! font-semibold!"
      aria-label={`${selectedLabel}: ${church.name}`}

    >
      <span>{church.name}</span>
      <button
        type="button"
        aria-label={clearLabel}
        onClick={onClear}
        disabled={disabled} className="border-0 bg-transparent cursor-pointer leading-none p-0">
        <ClearIcon size={12} />
      </button>
    </div>
  )
}

export interface ComboboxInputProps {
  inputRef: RefObject<HTMLInputElement | null>
  inputId: string
  displayValue: string
  open: boolean
  listboxId: string
  activeOptionId: string | undefined
  error: string | null
  required: boolean
  disabled: boolean
  placeholder: string
  onQueryChange: (next: string) => void
  onFocusInput: () => void
  onBlurInput: () => void
  onKeyDown: (event: React.KeyboardEvent<HTMLInputElement>) => void
}

/** The combobox text input with its ARIA wiring and error message. */
export function ComboboxInput(props: ComboboxInputProps) {
  const { inputRef, inputId } = props
  return (
    <>
      <input
        ref={inputRef}
        id={inputId}
        type="text"
        role="combobox"
        className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input w-full!"

        aria-autocomplete="list"
        aria-expanded={props.open}
        aria-controls={props.listboxId}
        aria-activedescendant={props.activeOptionId}
        aria-invalid={props.error ? 'true' : undefined}
        aria-describedby={props.error ? `${inputId}-error` : undefined}
        aria-required={props.required || undefined}
        required={props.required}
        disabled={props.disabled}
        autoComplete="off"
        placeholder={props.placeholder}
        value={props.displayValue}
        onChange={(event) => props.onQueryChange(event.target.value)}
        onFocus={props.onFocusInput}
        onBlur={props.onBlurInput}
        onKeyDown={props.onKeyDown}
      />
      {props.error && (
        <div className="form-error text-xs font-medium text-danger" id={`${inputId}-error`} role="alert">
          {props.error}
        </div>
      )}
    </>
  )
}

export interface ComboboxTopProps {
  inputId: string
  label: string
  required: boolean
  selectedChurch: Church | null | undefined
  disabled: boolean
  t: TFunction
  onClear: () => void
  inputProps: Omit<ComboboxInputProps, 'inputId'>
}

/** Label, selected badge, input, and error above the dropdown. */
export function ChurchComboboxTop({ inputId, label, required, selectedChurch, disabled, t, onClear, inputProps }: ComboboxTopProps) {
  return (
    <>
      <label className="text-sm font-medium text-ink mf-label" htmlFor={inputId}>
        {label}
        {required && <span className="text-danger"> *</span>}
      </label>
      {selectedChurch && (
        <SelectedChurchBadge
          church={selectedChurch}
          disabled={disabled}
          selectedLabel={t('members.churchSearch.selected')}
          clearLabel={t('members.churchSearch.clear')}
          onClear={onClear}
        />
      )}
      <ComboboxInput inputId={inputId} {...inputProps} />
    </>
  )
}
