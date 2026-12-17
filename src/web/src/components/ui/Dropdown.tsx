import type { KeyboardEvent, RefObject } from 'react'
import { buttonBase, buttonSizes, buttonVariants } from '../../shared/ui/primitives'
import { cx } from '../../shared/ui/cx'
import { Icon } from './Icon'
import { useDropdownMenu, type DropdownItem } from './useDropdown'

export interface DropdownProps {
  /** Trigger text. It also names the menu when menuLabel is absent. */
  label: string
  items: DropdownItem[]
  /** Accessible name for the menu panel. */
  menuLabel?: string
  align?: 'start' | 'end'
  className?: string
}

const ALIGN = { start: 'left-0', end: 'right-0' } as const

function MenuEntry({
  item,
  onSelect,
}: {
  item: DropdownItem
  onSelect: (item: DropdownItem) => void
}) {
  return (
    <button
      type="button"
      role="menuitem"
      disabled={item.disabled}
      onClick={() => onSelect(item)}
      className={cx(
        'block w-full rounded-sm px-3 py-2.5 text-left text-sm transition-colors hover:bg-surface-muted focus-visible:bg-surface-muted focus-visible:outline-none disabled:cursor-not-allowed disabled:opacity-55',
        item.danger ? 'text-danger' : 'text-ink',
      )}
    >
      {item.label}
    </button>
  )
}

interface MenuPanelProps {
  id: string
  label: string
  align: 'start' | 'end'
  items: DropdownItem[]
  menuRef: RefObject<HTMLDivElement | null>
  onKeyDown: (event: KeyboardEvent<HTMLDivElement>) => void
  onSelect: (item: DropdownItem) => void
}

function MenuPanel({ id, label, align, items, menuRef, onKeyDown, onSelect }: MenuPanelProps) {
  return (
    <div
      ref={menuRef}
      id={id}
      role="menu"
      aria-label={label}
      onKeyDown={onKeyDown}
      className={cx(
        'absolute top-dropdown z-30 max-h-menu w-56 max-w-[calc(100vw-2rem)] overflow-y-auto rounded-md border border-line bg-surface p-1 shadow-overlay',
        ALIGN[align],
      )}
    >
      {items.map((item) => (
        <MenuEntry key={item.id} item={item} onSelect={onSelect} />
      ))}
    </div>
  )
}

/**
 * Menu button with a labelled trigger. Arrow keys open the menu and move
 * through the entries. Home and End jump to the first and last entry. Escape
 * closes the menu and returns focus to the trigger. A pointer press outside
 * dismisses the panel.
 */
export function Dropdown({ label, items, menuLabel, align = 'start', className }: DropdownProps) {
  const menu = useDropdownMenu()
  return (
    <div className={cx('relative inline-block min-w-0 max-w-full text-left', className)}>
      <button
        ref={menu.triggerRef}
        type="button"
        aria-haspopup="menu"
        aria-expanded={menu.open}
        aria-controls={menu.open ? menu.menuId : undefined}
        onClick={menu.toggle}
        onKeyDown={menu.onTriggerKeyDown}
        className={`${buttonBase} ${buttonVariants.secondary} ${buttonSizes.md}`}
      >
        {label}
        <Icon
          name="chevron-down"
          size={14}
          className={menu.open ? 'rotate-180 transition-transform' : 'transition-transform'}
        />
      </button>
      {menu.open && (
        <MenuPanel
          id={menu.menuId}
          label={menuLabel ?? label}
          align={align}
          items={items}
          menuRef={menu.menuRef}
          onKeyDown={menu.onMenuKeyDown}
          onSelect={menu.select}
        />
      )}
    </div>
  )
}
