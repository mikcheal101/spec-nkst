import { fireEvent, render, screen } from '@testing-library/react'
import { MemberOutcomePanel } from './members/MemberOutcomePanels'
import { SelectFilter } from './members/MembersToolbar'
import type { CreationOutcome, CreationOutcomeKind } from './members/memberTypes'

function panelProps(feedback: CreationOutcomeKind) {
  return {
    outcome: { member: { id: 99 } as CreationOutcome['member'], name: 'New Member', kind: 'FAILED' as const },
    retryFeedback: feedback,
    retryBusy: false,
    title: 'Outcome',
    pendingMessage: 'pending',
    failedMessage: 'failed',
    notReadyMessage: 'not ready',
    retryIssued: 'credential ready',
    retryFailed: 'retry failed',
    retryPendingLabel: 'still pending',
    retryLabel: 'Retry',
    retryingLabel: 'Retrying',
    dismissLabel: 'Dismiss',
    onRetry: vi.fn(),
    onDismiss: vi.fn(),
  }
}

const feedbackCases: Array<[CreationOutcomeKind, string]> = [
  ['ISSUED', 'credential ready'],
  ['FAILED', 'retry failed'],
  ['PENDING', 'still pending'],
]

describe('MemberOutcomePanel retry feedback', () => {
  it.each(feedbackCases)('shows the %s message after a retry', (feedback, message) => {
    render(<MemberOutcomePanel {...panelProps(feedback)} />)
    expect(screen.getByText(message)).toBeInTheDocument()
  })

  it('retries and dismisses from the outcome panel', () => {
    const props = panelProps('ISSUED')
    render(<MemberOutcomePanel {...props} />)
    fireEvent.click(screen.getByRole('button', { name: 'Retry' }))
    expect(props.onRetry).toHaveBeenCalledTimes(1)
    fireEvent.click(screen.getByRole('button', { name: 'Dismiss' }))
    expect(props.onDismiss).toHaveBeenCalledTimes(1)
  })

  it('disables retry while a retry is in flight', () => {
    render(<MemberOutcomePanel {...panelProps('PENDING')} retryBusy />)
    expect(screen.getByRole('button', { name: 'Retrying' })).toBeDisabled()
  })
})

describe('SelectFilter fallbacks', () => {
  it('labels an empty value All when no placeholder is given', () => {
    render(<SelectFilter value="" onChange={() => {}} options={['']} />)
    expect(screen.getByLabelText('Filter')).toBeInTheDocument()
    expect(screen.getByRole('option', { name: 'All' })).toBeInTheDocument()
  })

  it('ignores keyboard navigation when no options exist', () => {
    const onChange = vi.fn()
    render(<SelectFilter value="" onChange={onChange} options={[]} placeholder="Empty" />)
    const select = screen.getByLabelText('Empty')
    for (const key of ['ArrowDown', 'ArrowUp', 'Home', 'End']) {
      fireEvent.keyDown(select, { key })
    }
    expect(onChange).not.toHaveBeenCalled()
  })

  it('steps through string options with placeholder labels', () => {
    const onChange = vi.fn()
    render(<SelectFilter value="" onChange={onChange} options={['', 'Male']} placeholder="Gender" />)
    const select = screen.getByLabelText('Gender')
    fireEvent.keyDown(select, { key: 'ArrowDown' })
    expect(onChange).toHaveBeenCalledTimes(1)
    expect(onChange).toHaveBeenLastCalledWith('Male')
    fireEvent.keyDown(select, { key: 'ArrowUp' })
    expect(onChange).toHaveBeenCalledTimes(1)
    fireEvent.keyDown(select, { key: 'End' })
    expect(onChange).toHaveBeenCalledTimes(2)
  })
})
