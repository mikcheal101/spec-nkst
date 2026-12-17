import { useEffect, useRef, type RefObject } from 'react'

const FOCUSABLE =
  'button:not([disabled]), [href], input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])'

function focusable(container: HTMLElement | null): HTMLElement[] {
  return Array.from(container?.querySelectorAll<HTMLElement>(FOCUSABLE) ?? [])
}

function focusFirst(container: HTMLElement | null) {
  const target = focusable(container)[0] ?? container
  target?.focus()
}

function handleTab(event: KeyboardEvent, container: HTMLElement) {
  const nodes = focusable(container)
  if (nodes.length === 0) {
    event.preventDefault()
    container.focus()
    return
  }
  const first = nodes[0]
  const last = nodes[nodes.length - 1]
  if (!container.contains(document.activeElement)) {
    event.preventDefault()
    first.focus()
  } else if (event.shiftKey && document.activeElement === first) {
    event.preventDefault()
    last.focus()
  } else if (!event.shiftKey && document.activeElement === last) {
    event.preventDefault()
    first.focus()
  }
}

function guardFocus(event: FocusEvent, container: HTMLElement) {
  const target = event.type === 'focusin' ? event.target : event.relatedTarget
  if (target instanceof Node && container.contains(target)) return
  focusFirst(container)
}

/**
 * Keeps keyboard and programmatic focus inside an open dialog, closes on
 * Escape, and restores the previously focused element when the dialog closes.
 * The focusin and focusout guards cover WebKit, which can move focus to the
 * document body before a Tab keydown reaches the listener.
 */
export function useFocusTrap(
  ref: RefObject<HTMLElement | null>,
  active: boolean,
  onEscape: () => void,
) {
  const escapeRef = useRef(onEscape)
  escapeRef.current = onEscape

  useEffect(() => {
    if (!active) return
    const container = ref.current
    if (!container) return
    const previous = document.activeElement as HTMLElement | null
    focusFirst(container)

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === 'Escape') {
        event.preventDefault()
        escapeRef.current()
        return
      }
      if (event.key === 'Tab') handleTab(event, container as HTMLElement)
    }
    function handleFocus(event: FocusEvent) {
      guardFocus(event, container as HTMLElement)
    }

    document.addEventListener('keydown', handleKeyDown)
    document.addEventListener('focusin', handleFocus)
    document.addEventListener('focusout', handleFocus)
    return () => {
      document.removeEventListener('keydown', handleKeyDown)
      document.removeEventListener('focusin', handleFocus)
      document.removeEventListener('focusout', handleFocus)
      previous?.focus?.()
    }
  }, [active, ref])
}
