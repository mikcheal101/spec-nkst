import { act, fireEvent, render, renderHook, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { Dropdown } from '../Dropdown'
import { useDropdownMenu, type DropdownItem } from '../useDropdown'

function item(label: string, extra: Partial<DropdownItem> = {}): DropdownItem {
  return { id: label, label, onSelect: vi.fn(), ...extra }
}

describe('useDropdownMenu keyboard navigation', () => {
  it('jumps with Home and End and wraps ArrowUp from the first entry', async () => {
    const user = userEvent.setup()
    render(<Dropdown label="Actions" items={[item('One'), item('Two'), item('Three')]} />)
    await user.click(screen.getByRole('button', { name: 'Actions' }))
    const entries = within(screen.getByRole('menu')).getAllByRole('menuitem')
    await waitFor(() => expect(entries[0]).toHaveFocus())

    await user.keyboard('{End}')
    expect(entries[2]).toHaveFocus()
    await user.keyboard('{Home}')
    expect(entries[0]).toHaveFocus()
    await user.keyboard('{ArrowUp}')
    expect(entries[2]).toHaveFocus()

    const notCancelled = entries[2].dispatchEvent(
      new KeyboardEvent('keydown', { key: 'a', bubbles: true, cancelable: true }),
    )
    expect(notCancelled).toBe(true)
    const cancelled = entries[2].dispatchEvent(
      new KeyboardEvent('keydown', { key: 'Home', bubbles: true, cancelable: true }),
    )
    expect(cancelled).toBe(false)
    expect(entries[0]).toHaveFocus()
  })
})

describe('useDropdownMenu trigger and dismissal', () => {
  it('opens first or last from the trigger and closes on Tab', async () => {
    const user = userEvent.setup()
    render(<Dropdown label="Actions" items={[item('One'), item('Two')]} />)
    const trigger = screen.getByRole('button', { name: 'Actions' })
    trigger.focus()
    await user.keyboard('{ArrowUp}')
    expect(within(screen.getByRole('menu')).getAllByRole('menuitem')[1]).toHaveFocus()

    await user.keyboard('{Escape}')
    expect(screen.queryByRole('menu')).not.toBeInTheDocument()
    await user.keyboard('{ArrowDown}')
    expect(within(screen.getByRole('menu')).getAllByRole('menuitem')[0]).toHaveFocus()

    await user.keyboard('{Tab}')
    expect(screen.queryByRole('menu')).not.toBeInTheDocument()
  })

  it('ignores non-arrow keys on the trigger', async () => {
    const user = userEvent.setup()
    render(<Dropdown label="Actions" items={[item('One')]} />)
    screen.getByRole('button', { name: 'Actions' }).focus()
    await user.keyboard('a')
    expect(screen.queryByRole('menu')).not.toBeInTheDocument()
  })

  it('toggles closed and dismisses only on an outside pointer press', async () => {
    const user = userEvent.setup()
    render(<Dropdown label="Actions" items={[item('One')]} />)
    const trigger = screen.getByRole('button', { name: 'Actions' })
    await user.click(trigger)
    await user.click(trigger)
    expect(screen.queryByRole('menu')).not.toBeInTheDocument()

    await user.click(trigger)
    fireEvent.pointerDown(screen.getByRole('menu'))
    expect(screen.getByRole('menu')).toBeInTheDocument()
    fireEvent.pointerDown(trigger)
    expect(screen.getByRole('menu')).toBeInTheDocument()
    fireEvent.pointerDown(document.body)
    expect(screen.queryByRole('menu')).not.toBeInTheDocument()
  })
})

describe('useDropdownMenu headless edge cases', () => {
  it('ignores a disabled entry and stays open', () => {
    const { result } = renderHook(() => useDropdownMenu())
    act(() => result.current.toggle())
    const onSelect = vi.fn()
    act(() => result.current.select({ id: 'x', label: 'X', onSelect, disabled: true }))
    expect(onSelect).not.toHaveBeenCalled()
    expect(result.current.open).toBe(true)
  })

  it('does not prevent navigation keys when the menu has no enabled entries', () => {
    const { result } = renderHook(() => useDropdownMenu())
    act(() => result.current.toggle())
    const event = { key: 'ArrowDown', preventDefault: vi.fn() }
    act(() => result.current.onMenuKeyDown(event as never))
    expect(event.preventDefault).not.toHaveBeenCalled()
  })

  it('closes on Escape without restoring focus when there is no trigger', () => {
    const { result } = renderHook(() => useDropdownMenu())
    act(() => result.current.toggle())
    const event = { key: 'Escape', preventDefault: vi.fn(), stopPropagation: vi.fn() }
    act(() => result.current.onMenuKeyDown(event as never))
    expect(event.preventDefault).toHaveBeenCalledOnce()
    expect(result.current.open).toBe(false)
  })
})
