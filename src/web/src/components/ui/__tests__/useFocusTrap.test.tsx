import { fireEvent, renderHook } from '@testing-library/react'
import { createRef, type RefObject } from 'react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { useFocusTrap } from '../useFocusTrap'

function mountContainer(markup = ''): HTMLDivElement {
  const container = document.createElement('div')
  container.innerHTML = markup
  document.body.appendChild(container)
  return container
}

function renderTrap(
  ref: RefObject<HTMLElement | null>,
  active: boolean,
  onEscape: () => void = vi.fn(),
) {
  return renderHook(
    ({ isActive, callback }: { isActive: boolean; callback: () => void }) =>
      useFocusTrap(ref, isActive, callback),
    { initialProps: { isActive: active, callback: onEscape } },
  )
}

afterEach(() => {
  document.body.innerHTML = ''
})

describe('useFocusTrap', () => {
  it('stays idle while inactive and moves focus inside once active', () => {
    const container = mountContainer('<button>First</button>')
    const first = container.querySelector('button') as HTMLButtonElement
    const ref = { current: container }
    const { rerender } = renderTrap(ref, false)
    expect(document.activeElement).not.toBe(first)
    rerender({ isActive: true, callback: vi.fn() })
    expect(document.activeElement).toBe(first)
  })

  it('does nothing when the ref holds no element', () => {
    const ref = createRef<HTMLElement>()
    expect(() => renderTrap(ref, true)).not.toThrow()
  })

  it('focuses the container when it has no focusable children', () => {
    const container = mountContainer()
    container.tabIndex = -1
    renderTrap({ current: container }, true)
    expect(document.activeElement).toBe(container)
    fireEvent.keyDown(document, { key: 'Tab' })
    expect(document.activeElement).toBe(container)
  })

  it('cycles Tab at the last entry and Shift+Tab at the first', () => {
    const container = mountContainer('<button>First</button><button>Last</button>')
    const [first, last] = Array.from(container.querySelectorAll('button'))
    renderTrap({ current: container }, true)
    expect(document.activeElement).toBe(first)
    last.focus()
    fireEvent.keyDown(document, { key: 'Tab' })
    expect(document.activeElement).toBe(first)
    fireEvent.keyDown(document, { key: 'Tab', shiftKey: true })
    expect(document.activeElement).toBe(last)
    fireEvent.keyDown(document, { key: 'Tab', shiftKey: true })
    expect(document.activeElement).toBe(last)
    fireEvent.keyDown(document, { key: 'a' })
    expect(document.activeElement).toBe(last)
  })

  it('recovers when the focused entry is removed from the container', () => {
    const container = mountContainer('<button>First</button><button>Second</button>')
    const [first, second] = Array.from(container.querySelectorAll('button'))
    renderTrap({ current: container }, true)
    expect(document.activeElement).toBe(first)
    first.remove()
    expect(document.activeElement).toBe(document.body)
    fireEvent.keyDown(document, { key: 'Tab' })
    expect(document.activeElement).toBe(second)
  })

  it('pulls focus back when the active element escapes the container', () => {
    const container = mountContainer('<button>Inside</button>')
    const inside = container.querySelector('button') as HTMLButtonElement
    const outside = document.createElement('button')
    document.body.appendChild(outside)
    renderTrap({ current: container }, true)

    outside.focus()
    fireEvent.keyDown(document, { key: 'Tab' })
    expect(document.activeElement).toBe(inside)

    outside.focus()
    fireEvent.focusIn(outside)
    expect(document.activeElement).toBe(inside)

    fireEvent.focusOut(inside, { relatedTarget: inside })
    expect(document.activeElement).toBe(inside)

    outside.focus()
    fireEvent.focusOut(inside, { relatedTarget: outside })
    expect(document.activeElement).toBe(inside)

    outside.focus()
    fireEvent.focusOut(inside, { relatedTarget: null })
    expect(document.activeElement).toBe(inside)
  })

  it('calls the latest Escape handler and stops listening after unmount', () => {
    const container = mountContainer('<button>Inside</button>')
    const firstHandler = vi.fn()
    const secondHandler = vi.fn()
    const { rerender, unmount } = renderTrap({ current: container }, true, firstHandler)
    expect(fireEvent.keyDown(document, { key: 'Escape' })).toBe(false)
    expect(firstHandler).toHaveBeenCalledOnce()
    rerender({ isActive: true, callback: secondHandler })
    fireEvent.keyDown(document, { key: 'Escape' })
    expect(secondHandler).toHaveBeenCalledOnce()
    unmount()
    fireEvent.keyDown(document, { key: 'Escape' })
    expect(secondHandler).toHaveBeenCalledOnce()
  })

  it('restores the previously focused element on unmount', () => {
    const opener = document.createElement('button')
    document.body.appendChild(opener)
    opener.focus()
    const container = mountContainer('<button>Inside</button>')
    const { unmount } = renderTrap({ current: container }, true)
    expect(document.activeElement).toBe(container.querySelector('button'))
    unmount()
    expect(document.activeElement).toBe(opener)
  })
})
