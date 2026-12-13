import { useEffect, useRef, type FocusEvent as ReactFocusEvent, type RefObject } from 'react'
import { useBodyScrollLock } from '../../hooks/useBodyScrollLock'
import { FOCUSABLE_SELECTOR, MEMBER_CHURCH_INPUT_ID } from './memberTypes'

function focusableIn(dialog: HTMLDivElement | null): HTMLElement[] {
  if (!dialog) return []
  return Array.from(dialog.querySelectorAll<HTMLElement>(FOCUSABLE_SELECTOR))
}

function trapTab(event: KeyboardEvent, dialog: HTMLDivElement | null, onEscape: () => void): void {
  if (event.key === 'Escape') {
    event.preventDefault()
    onEscape()
    return
  }
  if (event.key !== 'Tab') return
  const elements = focusableIn(dialog)
  if (elements.length === 0) return
  const first = elements[0]
  const last = elements[elements.length - 1]
  const inside = !!dialog?.contains(document.activeElement)
  const index = elements.indexOf(document.activeElement as HTMLElement)
  event.preventDefault()
  if (event.shiftKey) {
    if (!inside || index <= 0) last.focus()
    else elements[index - 1].focus()
    return
  }
  if (!inside || index === -1 || index >= elements.length - 1) first.focus()
  else elements[index + 1].focus()
}

function compensateZoom(dialogRef: RefObject<HTMLDivElement | null>): void {
  const panel = dialogRef.current
  const scope = panel?.parentElement
  if (!panel || !scope) return
  const layoutHeight = scope.offsetHeight
  const renderedHeight = scope.getBoundingClientRect().height
  if (!layoutHeight || !renderedHeight) return
  const effectiveZoom = renderedHeight / layoutHeight
  if (!Number.isFinite(effectiveZoom) || effectiveZoom <= 0) return
  if (Math.abs(effectiveZoom - 1) < 0.02) {
    if (panel.style.zoom) panel.style.zoom = ''
    return
  }
  const next = String(1 / effectiveZoom)
  if (panel.style.zoom !== next) panel.style.zoom = next
}

export interface DialogA11y {
  handleDialogFocus: (event: ReactFocusEvent<HTMLDivElement>) => void
}

/** Focus restore, tab trap, zoom compensation, and scroll lock for the dialog. */
export function useMemberDialogA11y(
  showForm: boolean,
  discardOpen: boolean,
  dialogRef: RefObject<HTMLDivElement | null>,
  dialogOpenerRef: RefObject<HTMLElement | null>,
  churchError: string | null,
  requestClose: () => void,
): DialogA11y {
  useBodyScrollLock(showForm)
  const closeRef = useRef(requestClose)
  closeRef.current = requestClose

  useEffect(() => {
    if (churchError && showForm) {
      document.getElementById(MEMBER_CHURCH_INPUT_ID)?.focus()
    }
  }, [churchError, showForm])

  useEffect(() => {
    if (!showForm) return
    if (!dialogOpenerRef.current) {
      dialogOpenerRef.current = document.activeElement as HTMLElement | null
    }
    const firstField = document.getElementById('member-first-name')
    if (firstField) firstField.focus()
    else dialogRef.current?.querySelector<HTMLElement>(FOCUSABLE_SELECTOR)?.focus()
    return () => {
      const opener = dialogOpenerRef.current
      dialogOpenerRef.current = null
      if (opener && opener !== document.body && typeof opener.focus === 'function') opener.focus()
    }
  }, [showForm, dialogRef, dialogOpenerRef])

  useEffect(() => {
    if (!showForm || discardOpen) return
    function onKeyDown(event: KeyboardEvent) {
      trapTab(event, dialogRef.current, () => closeRef.current())
    }
    function onFocusIn(event: FocusEvent) {
      const dialog = dialogRef.current
      if (!dialog) return
      if (event.target instanceof Node && dialog.contains(event.target)) return
      focusableIn(dialog)[0]?.focus()
    }
    document.addEventListener('keydown', onKeyDown)
    document.addEventListener('focusin', onFocusIn)
    return () => {
      document.removeEventListener('keydown', onKeyDown)
      document.removeEventListener('focusin', onFocusIn)
    }
  }, [showForm, discardOpen, dialogRef])

  useEffect(() => {
    if (!showForm) return
    const run = () => compensateZoom(dialogRef)
    run()
    const observer = new MutationObserver(run)
    observer.observe(document.body, { attributes: true, attributeFilter: ['style', 'class'] })
    let overlayObserver: ResizeObserver | null = null
    const overlay = dialogRef.current?.parentElement
    if (overlay && typeof ResizeObserver !== 'undefined') {
      overlayObserver = new ResizeObserver(run)
      overlayObserver.observe(overlay)
    }
    window.addEventListener('resize', run)
    return () => {
      observer.disconnect()
      overlayObserver?.disconnect()
      window.removeEventListener('resize', run)
      if (dialogRef.current) dialogRef.current.style.zoom = ''
    }
  }, [showForm, dialogRef])

  function handleDialogFocus(event: ReactFocusEvent<HTMLDivElement>) {
    const target = event.target as HTMLElement
    target.scrollIntoView?.({ block: 'nearest' })
  }

  return { handleDialogFocus }
}
