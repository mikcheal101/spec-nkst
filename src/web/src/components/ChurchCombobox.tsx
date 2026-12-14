import type { Church } from '../services/api'
import { ChurchComboboxMenu } from './ChurchComboboxMenu'
import { ChurchComboboxTop } from './ChurchComboboxTop'
import { useComboboxController } from './churchComboboxProps'

export interface ChurchComboboxProps {
  /** Canonical selected church id, owned by the caller. */
  value: number | null
  /** The selected church object; kept outside the result list so it survives queries. */
  selectedChurch?: Church | null
  onChange: (church: Church | null) => void
  label?: string
  required?: boolean
  error?: string | null
  disabled?: boolean
  id?: string
}

/**
 * Accessible ARIA 1.2 combobox backed by the authorization-scoped, paged
 * church search. The selected church is rendered outside the result list, so
 * it is never lost while the query or page changes.
 */
export default function ChurchCombobox(props: ChurchComboboxProps) {
  const { ui, topProps, menuProps, showEndOfResultsSr, endOfResultsText } = useComboboxController(props)
  return (
    <div ref={ui.containerRef} className="relative relative!" data-focused={ui.focused ? 'true' : 'false'} data-disabled={props.disabled ? 'true' : 'false'}>
      <ChurchComboboxTop {...topProps} />
      {menuProps && <ChurchComboboxMenu {...menuProps} />}
      {showEndOfResultsSr && (
        <div role="status" aria-live="polite" className="sr-only">
          {endOfResultsText}
        </div>
      )}
    </div>
  )
}
