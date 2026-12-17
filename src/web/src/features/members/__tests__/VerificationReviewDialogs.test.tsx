import { afterEach, describe, expect, it, vi } from 'vitest'
import { fireEvent, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import {
  ReviewDialogActions,
  ReviewDialogShell,
  ReviewDecisionMeta,
  ReviewServerError,
} from '../components/VerificationReviewDialogParts'
import {
  VERIFICATION_REASON_MAX_LENGTH,
  VERIFICATION_REASON_MIN_LENGTH,
  createReviewIdempotencyKey,
  toRejectDecision,
  validateVerificationReason,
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

afterEach(() => {
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
})

describe('verificationReviewDecisions', () => {
  it('requires a non-blank reason', () => {
    expect(validateVerificationReason('')).toBe('Enter a reason for this decision.')
    expect(validateVerificationReason('    ')).toBe('Enter a reason for this decision.')
  })

  it('enforces the minimum trimmed length', () => {
    expect(validateVerificationReason('short')).toMatch(/at least 10/i)
    expect(validateVerificationReason('a'.repeat(VERIFICATION_REASON_MIN_LENGTH - 1))).toMatch(
      /at least 10/i,
    )
    expect(validateVerificationReason('a'.repeat(VERIFICATION_REASON_MIN_LENGTH))).toBeNull()
  })

  it('enforces the maximum trimmed length and ignores padding', () => {
    expect(validateVerificationReason('a'.repeat(VERIFICATION_REASON_MAX_LENGTH))).toBeNull()
    expect(validateVerificationReason(`  ${'a'.repeat(VERIFICATION_REASON_MAX_LENGTH)}  `)).toBeNull()
    expect(validateVerificationReason('a'.repeat(VERIFICATION_REASON_MAX_LENGTH + 1))).toMatch(
      /at most 500/i,
    )
  })

  it('accepts a padded valid reason', () => {
    expect(validateVerificationReason('  valid rejection reason here  ')).toBeNull()
  })

  it('builds a trimmed reject decision with a reasons array', () => {
    const decision = toRejectDecision(target({ submissionId: 's-9', version: 7 }), 'key-1', '  needs correction details  ')
    expect(decision).toEqual({
      submissionId: 's-9',
      version: 7,
      idempotencyKey: 'key-1',
      reason: 'needs correction details',
      reasons: ['needs correction details'],
    })
  })

  it('prefers crypto.randomUUID for idempotency keys', () => {
    const uuid = 'uuid-key-123'
    vi.stubGlobal('crypto', { randomUUID: vi.fn(() => uuid) } as unknown as Crypto)
    expect(createReviewIdempotencyKey()).toBe(uuid)
  })

  it('falls back to getRandomValues hex when randomUUID is missing', () => {
    vi.stubGlobal('crypto', {
      getRandomValues: (arr: Uint8Array) => {
        arr.set([0, 1, 15, 255, 16, 32, 48, 64, 80, 96, 112, 128, 144, 160, 176, 192])
        return arr
      },
    } as unknown as Crypto)
    expect(createReviewIdempotencyKey()).toBe('00010fff102030405060708090a0b0c0')
  })

  it('falls back to a timestamp key when no crypto helper exists', () => {
    vi.stubGlobal('crypto', {} as unknown as Crypto)
    const key = createReviewIdempotencyKey()
    expect(key.startsWith('review-')).toBe(true)
  })

  it('falls back to a timestamp key when crypto is undefined', () => {
    vi.stubGlobal('crypto', undefined as unknown as Crypto)
    expect(createReviewIdempotencyKey().startsWith('review-')).toBe(true)
  })
})

describe('ReviewDialogShell', () => {
  it('renders nothing when closed', () => {
    const { container } = render(
      <ReviewDialogShell open={false} title="Hidden" testId="shell" onClose={() => {}}>
        <span>body</span>
      </ReviewDialogShell>,
    )
    expect(container).toBeEmptyDOMElement()
  })

  it('renders the title and closes on overlay click but not inner click', () => {
    const onClose = vi.fn()
    render(
      <ReviewDialogShell open title="Hello" testId="shell" onClose={onClose}>
        <span>inner-body</span>
      </ReviewDialogShell>,
    )
    expect(screen.getByRole('dialog')).toBeInTheDocument()
    expect(screen.getByText('Hello')).toBeInTheDocument()
    fireEvent.click(screen.getByText('inner-body'))
    expect(onClose).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole('dialog').parentElement!)
    expect(onClose).toHaveBeenCalledTimes(1)
  })

  it('closes on Escape and removes the listener on unmount', () => {
    const onClose = vi.fn()
    const { unmount } = render(
      <ReviewDialogShell open title="Esc" testId="shell" onClose={onClose}>
        <span>body</span>
      </ReviewDialogShell>,
    )
    fireEvent.keyDown(document, { key: 'Escape' })
    expect(onClose).toHaveBeenCalledTimes(1)
    unmount()
    fireEvent.keyDown(document, { key: 'Escape' })
    expect(onClose).toHaveBeenCalledTimes(1)
  })

  it('ignores non-Escape keys and focuses the autofocus target', () => {
    const onClose = vi.fn()
    render(
      <ReviewDialogShell open title="Focus" testId="shell" onClose={onClose}>
        <button type="button" data-autofocus>
          focused
        </button>
      </ReviewDialogShell>,
    )
    expect(screen.getByRole('button', { name: 'focused' })).toHaveFocus()
    fireEvent.keyDown(document, { key: 'Enter' })
    expect(onClose).not.toHaveBeenCalled()
  })
})

describe('ReviewDecisionMeta / ReviewServerError / ReviewDialogActions', () => {
  it('shows version and key and regenerates the key', async () => {
    const onRegenerate = vi.fn()
    const user = userEvent.setup()
    render(
      <ReviewDecisionMeta prefix="approve" version={5} idempotencyKey="key-abc" onRegenerateKey={onRegenerate} />,
    )
    expect(screen.getByTestId('approve-version')).toHaveTextContent('5')
    expect(screen.getByTestId('approve-idempotency-key')).toHaveTextContent('key-abc')
    await user.click(screen.getByTestId('approve-regenerate-key'))
    expect(onRegenerate).toHaveBeenCalledTimes(1)
  })

  it('hides the server error when empty and shows it as an alert', () => {
    const { rerender } = render(<ReviewServerError prefix="approve" message={null} />)
    expect(screen.queryByTestId('approve-error')).not.toBeInTheDocument()
    rerender(<ReviewServerError prefix="approve" message="boom" />)
    const alert = screen.getByTestId('approve-error')
    expect(alert).toHaveTextContent('boom')
    expect(alert).toHaveAttribute('role', 'alert')
  })

  it('renders idle labels and fires cancel/confirm', async () => {
    const onCancel = vi.fn()
    const onConfirm = vi.fn()
    const user = userEvent.setup()
    render(
      <ReviewDialogActions
        prefix="approve"
        pending={false}
        confirmLabel="Approve"
        pendingLabel="Approving…"
        onCancel={onCancel}
        onConfirm={onConfirm}
      />,
    )
    await user.click(screen.getByTestId('approve-confirm'))
    await user.click(screen.getByTestId('approve-cancel'))
    expect(onConfirm).toHaveBeenCalledTimes(1)
    expect(onCancel).toHaveBeenCalledTimes(1)
    expect(screen.getByTestId('approve-confirm')).toHaveTextContent('Approve')
  })

  it('disables actions and shows the pending label while pending', () => {
    render(
      <ReviewDialogActions
        prefix="reject"
        pending
        confirmLabel="Reject"
        pendingLabel="Rejecting…"
        danger
        onCancel={() => {}}
        onConfirm={() => {}}
      />,
    )
    expect(screen.getByTestId('reject-confirm')).toBeDisabled()
    expect(screen.getByTestId('reject-cancel')).toBeDisabled()
    expect(screen.getByTestId('reject-confirm')).toHaveTextContent('Rejecting…')
    expect(screen.getByTestId('reject-confirm').className).toMatch(/danger|red/i)
  })

  it('marks the cancel button as the autofocus target when requested', () => {
    render(
      <ReviewDialogActions
        prefix="approve"
        pending={false}
        autofocusCancel
        confirmLabel="Approve"
        pendingLabel="Approving…"
        onCancel={() => {}}
        onConfirm={() => {}}
      />,
    )
    expect(screen.getByTestId('approve-cancel')).toHaveAttribute('data-autofocus')
  })
})
