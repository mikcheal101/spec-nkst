import {
  useCallback,
  useEffect,
  useId,
  useRef,
  useState,
  type KeyboardEvent,
  type RefObject,
} from 'react'

/** One selectable menu entry. */
export interface DropdownItem {
  id: string
  label: string
  onSelect: () => void
  disabled?: boolean
  /** Uses the danger text token. The label must still state the action. */
  danger?: boolean
}

const ITEM_SELECTOR = '[role="menuitem"]:not([disabled])'

function enabledItems(menu: HTMLElement | null): HTMLElement[] {
  return Array.from(menu?.querySelectorAll<HTMLElement>(ITEM_SELECTOR) ?? [])
}

function moveFocus(nodes: HTMLElement[], key: string) {
  const current = nodes.indexOf(document.activeElement as HTMLElement)
  if (key === 'Home' || key === 'End') {
    nodes[key === 'Home' ? 0 : nodes.length - 1]?.focus()
    return
  }
  const step = key === 'ArrowDown' ? 1 : -1
  nodes[(current + step + nodes.length) % nodes.length]?.focus()
}

function useOpenState() {
  const [open, setOpen] = useState(false)
  const pendingFocus = useRef<'first' | 'last' | null>(null)
  const openMenu = useCallback((position: 'first' | 'last') => {
    pendingFocus.current = position
    setOpen(true)
  }, [])
  const close = useCallback(() => setOpen(false), [])
  return { open, pendingFocus, openMenu, close }
}

function useOutsideDismiss(
  open: boolean,
  onDismiss: () => void,
  triggerRef: RefObject<HTMLButtonElement | null>,
  menuRef: RefObject<HTMLDivElement | null>,
) {
  useEffect(() => {
    if (!open) return
    function handlePointerDown(event: PointerEvent) {
      const target = event.target as Node
      if (menuRef.current?.contains(target) || triggerRef.current?.contains(target)) return
      onDismiss()
    }
    document.addEventListener('pointerdown', handlePointerDown)
    return () => document.removeEventListener('pointerdown', handlePointerDown)
  }, [menuRef, onDismiss, open, triggerRef])
}

function useInitialFocus(
  open: boolean,
  pending: RefObject<'first' | 'last' | null>,
  menuRef: RefObject<HTMLDivElement | null>,
) {
  useEffect(() => {
    if (!open || !pending.current) return
    const nodes = enabledItems(menuRef.current)
    const index = pending.current === 'last' ? nodes.length - 1 : 0
    nodes[index]?.focus()
    pending.current = null
  }, [menuRef, open, pending])
}

function useMenuKeyDown(menuRef: RefObject<HTMLDivElement | null>, onClose: () => void) {
  return useCallback(
    (event: KeyboardEvent<HTMLDivElement>) => {
      if (event.key === 'Escape') {
        event.preventDefault()
        event.stopPropagation()
        onClose()
        return
      }
      if (event.key === 'Tab') {
        onClose()
        return
      }
      const nodes = enabledItems(menuRef.current)
      if (nodes.length === 0) return
      if (['ArrowDown', 'ArrowUp', 'Home', 'End'].includes(event.key)) {
        event.preventDefault()
        moveFocus(nodes, event.key)
      }
    },
    [menuRef, onClose],
  )
}

/**
 * State, refs, and keyboard handlers for a WAI-ARIA menu button. The trigger
 * owns focus when the menu closes; the menu uses roving focus while open.
 */
export function useDropdownMenu() {
  const { open, pendingFocus, openMenu, close } = useOpenState()
  const triggerRef = useRef<HTMLButtonElement>(null)
  const menuRef = useRef<HTMLDivElement>(null)
  const menuId = `${useId()}-menu`
  const closeAndRestore = useCallback(() => {
    close()
    triggerRef.current?.focus()
  }, [close])

  useOutsideDismiss(open, close, triggerRef, menuRef)
  useInitialFocus(open, pendingFocus, menuRef)
  const onMenuKeyDown = useMenuKeyDown(menuRef, closeAndRestore)

  const toggle = () => (open ? close() : openMenu('first'))
  const onTriggerKeyDown = (event: KeyboardEvent<HTMLButtonElement>) => {
    if (event.key !== 'ArrowDown' && event.key !== 'ArrowUp') return
    event.preventDefault()
    openMenu(event.key === 'ArrowUp' ? 'last' : 'first')
  }
  const select = (item: DropdownItem) => {
    if (item.disabled) return
    closeAndRestore()
    item.onSelect()
  }

  return { open, menuId, triggerRef, menuRef, toggle, onTriggerKeyDown, onMenuKeyDown, select }
}
