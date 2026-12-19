import { afterEach, describe, expect, it, vi } from 'vitest'
import { act, fireEvent, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { VerificationRejectDialog } from '../components/VerificationReviewDialogs'
import {
  VERIFICATION_REASON_MAX_LENGTH,
  type VerificationReviewTarget,
} from '../logic/verificationReviewDecisions'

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

describe('VerificationRejectDialog', () => {
  function renderReject(overrides: Partial<React.ComponentProps<typeof VerificationRejectDialog>> = {}) {
    const onConfirm = vi.fn()
    const utils = render(
      <VerificationRejectDialog
        submission={target()}
        pending={false}
        serverError={null}
        idempotencyKey="key-9"
        onRegenerateKey={() => {}}
        onClose={() => {}}
        onConfirm={onConfirm}
        {...overrides}
      />,
    )
    return { onConfirm, ...utils }
  }

  it('renders nothing without a submission', () => {
    const { container } = render(
      <VerificationRejectDialog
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

  it('requires a reason before confirming', async () => {
    const { onConfirm } = renderReject()
    const user = userEvent.setup()
    await user.click(screen.getByTestId('reject-confirm'))
    expect(onConfirm).not.toHaveBeenCalled()
    expect(screen.getByTestId('reject-reason-error')).toHaveTextContent(/enter a reason/i)
  })

  it('rejects short and over-long reasons', async () => {
    renderReject()
    const user = userEvent.setup()
    const field = screen.getByTestId('reject-reason')
    await user.clear(field)
    await user.type(field, 'too short')
    await user.click(screen.getByTestId('reject-confirm'))
    expect(screen.getByTestId('reject-reason-error')).toHaveTextContent(/at least 10/i)

    await user.clear(field)
    await user.type(field, 'a'.repeat(VERIFICATION_REASON_MAX_LENGTH + 1).slice(0, 501))
    fireEvent.change(field, { target: { value: 'a'.repeat(VERIFICATION_REASON_MAX_LENGTH + 10) } })
    await user.click(screen.getByTestId('reject-confirm'))
    expect(screen.getByTestId('reject-reason-error')).toHaveTextContent(/at most 500/i)
  })

  it('revalidates live after an error is shown', async () => {
    renderReject()
    const user = userEvent.setup()
    await user.click(screen.getByTestId('reject-confirm'))
    expect(screen.getByTestId('reject-reason-error')).toBeInTheDocument()
    await user.type(screen.getByTestId('reject-reason'), 'now this reason is long enough')
    expect(screen.queryByTestId('reject-reason-error')).not.toBeInTheDocument()
  })

  it('confirms with the trimmed reason and updates the counter', async () => {
    const { onConfirm } = renderReject()
    const user = userEvent.setup()
    await user.type(screen.getByTestId('reject-reason'), '  records do not match the parish register  ')
    expect(screen.getByTestId('reject-reason-count')).toHaveTextContent(
      `${'records do not match the parish register'.length} / ${VERIFICATION_REASON_MAX_LENGTH} characters`,
    )
    await user.click(screen.getByTestId('reject-confirm'))
    expect(onConfirm).toHaveBeenCalledWith({
      submissionId: 'sub-1',
      version: 3,
      idempotencyKey: 'key-9',
      reason: 'records do not match the parish register',
      reasons: ['records do not match the parish register'],
    })
  })

  it('resets the reason when switching submissions', async () => {
    const { rerender } = renderReject()
    const user = userEvent.setup()
    await user.type(screen.getByTestId('reject-reason'), 'records do not match at all here')
    expect(screen.getByTestId('reject-reason')).toHaveValue('records do not match at all here')
    rerender(
      <VerificationRejectDialog
        submission={target({ submissionId: 'sub-2', memberName: 'Emeka Nwosu' })}
        pending={false}
        serverError={null}
        idempotencyKey="key-9"
        onRegenerateKey={() => {}}
        onClose={() => {}}
        onConfirm={() => {}}
      />,
    )
    expect(screen.getByTestId('reject-reason')).toHaveValue('')
    expect(screen.queryByTestId('reject-reason-error')).not.toBeInTheDocument()
  })

  it('disables input and blocks submit while pending, and shows server errors', async () => {
    const onConfirm = vi.fn()
    const user = userEvent.setup()
    render(
      <VerificationRejectDialog
        submission={target()}
        pending
        serverError="queue busy"
        idempotencyKey="key-9"
        onRegenerateKey={() => {}}
        onClose={() => {}}
        onConfirm={onConfirm}
      />,
    )
    expect(screen.getByTestId('reject-reason')).toBeDisabled()
    await user.click(screen.getByTestId('reject-confirm'))
    expect(onConfirm).not.toHaveBeenCalled()
    // A dispatched click still reaches the guard, which must return early.
    invokeDisabledConfirm('reject-confirm')
    expect(onConfirm).not.toHaveBeenCalled()
    expect(screen.getByTestId('reject-error')).toHaveTextContent('queue busy')
    expect(screen.getByTestId('reject-confirm')).toHaveTextContent('Rejecting…')
  })

  it('closes via cancel and regenerates the key', async () => {
    const onClose = vi.fn()
    const onRegenerate = vi.fn()
    const user = userEvent.setup()
    render(
      <VerificationRejectDialog
        submission={target()}
        pending={false}
        serverError={null}
        idempotencyKey="key-9"
        onRegenerateKey={onRegenerate}
        onClose={onClose}
        onConfirm={() => {}}
      />,
    )
    await user.click(screen.getByTestId('reject-regenerate-key'))
    expect(onRegenerate).toHaveBeenCalledTimes(1)
    await user.click(screen.getByTestId('reject-cancel'))
    expect(onClose).toHaveBeenCalledTimes(1)
  })
})
