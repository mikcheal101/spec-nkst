import { useRef, type RefObject } from 'react'
import { fireEvent, render, renderHook, screen } from '@testing-library/react'
import { useMemberDialogA11y } from './members/useMemberDialogA11y'

function Panel({ showForm, dialogRef, openerRef, onClose }: {
  showForm: boolean
  dialogRef: RefObject<HTMLDivElement | null>
  openerRef: RefObject<HTMLElement | null>
  onClose: () => void
}) {
  useMemberDialogA11y(showForm, false, dialogRef, openerRef, null, onClose)
  return (
    <div>
      <div ref={dialogRef} data-testid="panel"><button type="button">inner</button></div>
    </div>
  )
}

function NoDialog({ onClose }: { onClose: () => void }) {
  const dialogRef = useRef<HTMLDivElement | null>(null)
  const openerRef = useRef<HTMLElement | null>(null)
  useMemberDialogA11y(true, false, dialogRef, openerRef, null, onClose)
  return <p>plain</p>
}

function ZoomPanel({ onClose }: { onClose: () => void }) {
  const dialogRef = useRef<HTMLDivElement | null>(null)
  const openerRef = useRef<HTMLElement | null>(null)
  useMemberDialogA11y(true, false, dialogRef, openerRef, null, onClose)
  return (
    <div data-testid="scope">
      <div ref={dialogRef} data-testid="panel"><button type="button">inner</button></div>
    </div>
  )
}

function stubScopeHeight(scope: HTMLElement, layoutHeight: number, renderedHeight: number) {
  Object.defineProperty(scope, 'offsetHeight', { configurable: true, value: layoutHeight })
  vi.spyOn(scope, 'getBoundingClientRect').mockReturnValue({ height: renderedHeight } as unknown as DOMRect)
}

beforeEach(() => {
  vi.clearAllMocks()
})

describe('useMemberDialogA11y opener and cleanup', () => {
  it('captures the active element when no opener is set and skips focus for body', () => {
    const dialogRef = { current: null } as RefObject<HTMLDivElement | null>
    const openerRef = { current: null } as RefObject<HTMLElement | null>
    const { rerender } = renderHook(
      ({ show }: { show: boolean }) => useMemberDialogA11y(show, false, dialogRef, openerRef, null, () => {}),
      { initialProps: { show: true } },
    )
    expect(openerRef.current).toBe(document.body)
    rerender({ show: false })
    expect(document.activeElement).toBe(document.body)
  })

  it('clears panel zoom on close while the panel stays mounted', () => {
    const dialogRef = { current: null } as RefObject<HTMLDivElement | null>
    const openerRef = { current: document.body as unknown as HTMLElement } as RefObject<HTMLElement | null>
    const { rerender } = render(<Panel showForm dialogRef={dialogRef} openerRef={openerRef} onClose={() => {}} />)
    const panel = screen.getByTestId('panel')
    expect(dialogRef.current).toBe(panel)
    panel.style.zoom = '0.5'
    rerender(<Panel showForm={false} dialogRef={dialogRef} openerRef={openerRef} onClose={() => {}} />)
    expect(panel.style.zoom).toBe('')
  })

  it('ignores tab without a dialog node but still closes on escape', () => {
    const onClose = vi.fn()
    render(<NoDialog onClose={onClose} />)
    fireEvent.keyDown(document, { key: 'Tab' })
    expect(onClose).not.toHaveBeenCalled()
    expect(document.activeElement).toBe(document.body)
    fireEvent.keyDown(document, { key: 'Escape' })
    expect(onClose).toHaveBeenCalledTimes(1)
  })
})

describe('useMemberDialogA11y zoom compensation', () => {
  it('scales the panel against the overlay size', () => {
    render(<ZoomPanel onClose={() => {}} />)
    stubScopeHeight(screen.getByTestId('scope'), 100, 200)
    window.dispatchEvent(new Event('resize'))
    expect(screen.getByTestId('panel').style.zoom).toBe('0.5')
  })

  it('clears panel zoom when page zoom is near identity', () => {
    render(<ZoomPanel onClose={() => {}} />)
    const panel = screen.getByTestId('panel')
    panel.style.zoom = '0.5'
    stubScopeHeight(screen.getByTestId('scope'), 100, 101)
    window.dispatchEvent(new Event('resize'))
    expect(panel.style.zoom).toBe('')
    window.dispatchEvent(new Event('resize'))
    expect(panel.style.zoom).toBe('')
  })
})
