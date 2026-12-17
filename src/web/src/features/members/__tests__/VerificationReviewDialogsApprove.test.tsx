import { afterEach, describe, expect, it, vi } from 'vitest'
import { act, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { VerificationApproveDialog } from '../components/VerificationReviewDialogs'
import type { VerificationReviewTarget } from '../logic/verificationReviewDecisions'

function target(overrides: Partial<VerificationReviewTarget> = {}): VerificationReviewTarget {
  return {
    submissionId: 'sub-1',
    memberName: 'Adaeze Okafor',
    version: 3,
    ...overrides,
  }
}

/**
 * White-box helper for the defensive `if (!submission || pending) return`
 * guards in the dialog confirm handlers. A disabled button swallows all
 * dispatched clicks (verified empirically: fireEvent, native .click(), and
 * userEvent all stay blocked while React holds `disabled`), so the only way
 * to exercise the guard body itself is to invoke the very onClick closure
 * React attached for the current render. Falls back loudly if internals move.
 */
function invokeDisabledConfirm(testId: string): void {
  const button = screen.getByTestId(testId)
  const fiberKey = Object.keys(button).find((key) => key.startsWith('__reactFiber$'))
  const fiber = fiberKey
    ? (button as unknown as Record<string, { memoizedProps?: { onClick?: () => void } }>)[fiberKey]
    : undefined
  const onClick = fiber?.memoizedProps?.onClick
  if (typeof onClick !== 'function') throw new Error(`no React onClick found for ${testId}`)
  act(() => {
    onClick()
  })
}

afterEach(() => {
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
})

describe('VerificationApproveDialog', () => {
  it('renders nothing without a submission', () => {
    const { container } = render(
      <VerificationApproveDialog
        submission={null}
        pending={false}
        serverError={null}
        idempotencyKey="k"
        onRegenerateKey={() => {}}
        onClose={() => {}}
        onConfirm={() => {}}
      />,
    )
    expect(container).toBeEmptyDOMElement()
  })

  it('confirms with submission id, version, and key', async () => {
    const onConfirm = vi.fn()
    const user = userEvent.setup()
    render(
      <VerificationApproveDialog
        submission={target()}
        pending={false}
        serverError={null}
        idempotencyKey="key-1"
        onRegenerateKey={() => {}}
        onClose={() => {}}
        onConfirm={onConfirm}
      />,
    )
    expect(screen.getByTestId('approve-dialog')).toBeInTheDocument()
    expect(screen.getByTestId('approve-version')).toHaveTextContent('3')
    expect(screen.getByTestId('approve-idempotency-key')).toHaveTextContent('key-1')
    await user.click(screen.getByTestId('approve-confirm'))
    expect(onConfirm).toHaveBeenCalledWith({
      submissionId: 'sub-1',
      version: 3,
      idempotencyKey: 'key-1',
    })
  })

  it('blocks confirm while pending and shows the pending label', async () => {
    const onConfirm = vi.fn()
    const user = userEvent.setup()
    render(
      <VerificationApproveDialog
        submission={target()}
        pending
        serverError={null}
        idempotencyKey="key-1"
        onRegenerateKey={() => {}}
        onClose={() => {}}
        onConfirm={onConfirm}
      />,
    )
    // userEvent respects the disabled button (no submit fires through it).
    await user.click(screen.getByTestId('approve-confirm'))
    expect(onConfirm).not.toHaveBeenCalled()
    // Force the guard path: even if the button were clickable, pending blocks it.
    invokeDisabledConfirm('approve-confirm')
    expect(onConfirm).not.toHaveBeenCalled()
    expect(screen.getByTestId('approve-confirm')).toHaveTextContent('Approving…')
  })

  it('regenerates the key, closes, and shows server errors', async () => {
    const onClose = vi.fn()
    const onRegenerate = vi.fn()
    const user = userEvent.setup()
    render(
      <VerificationApproveDialog
        submission={target()}
        pending={false}
        serverError="service down"
        idempotencyKey="key-1"
        onRegenerateKey={onRegenerate}
        onClose={onClose}
        onConfirm={() => {}}
      />,
    )
    expect(screen.getByTestId('approve-error')).toHaveTextContent('service down')
    await user.click(screen.getByTestId('approve-regenerate-key'))
    expect(onRegenerate).toHaveBeenCalledTimes(1)
    await user.click(screen.getByTestId('approve-cancel'))
    expect(onClose).toHaveBeenCalledTimes(1)
  })
})
