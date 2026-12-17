import { describe, expect, it } from 'vitest'
import { render, screen } from '@testing-library/react'
import { MemberRestrictedNotice } from '../components/MemberRestrictedNotice'

describe('MemberRestrictedNotice', () => {
  it('renders pending copy with the feature label', () => {
    render(<MemberRestrictedNotice status="pending_verification" featureLabel="Offerings" />)
    const notice = screen.getByTestId('restricted-notice-pending')
    expect(notice).toHaveAttribute('role', 'status')
    expect(notice).toHaveAttribute('aria-live', 'polite')
    expect(notice).toHaveTextContent(/pending/i)
    expect(notice).toHaveTextContent(/Offerings/)
    expect(screen.queryByTestId('restricted-notice-rejected')).not.toBeInTheDocument()
  })

  it('renders rejected copy with the verbatim reason as an alert', () => {
    render(
      <MemberRestrictedNotice
        status="rejected"
        rejectionReason="Records do not match."
        featureLabel="Offerings"
      />,
    )
    const notice = screen.getByTestId('restricted-notice-rejected')
    expect(notice).toHaveAttribute('role', 'alert')
    expect(notice).toHaveTextContent(/denied/i)
    expect(screen.getByTestId('restricted-notice-reason')).toHaveTextContent('Records do not match.')
  })

  it('hides the reason block for rejected when the reason is blank', () => {
    const { rerender } = render(<MemberRestrictedNotice status="rejected" featureLabel="Offerings" />)
    expect(screen.queryByTestId('restricted-notice-reason')).not.toBeInTheDocument()
    rerender(<MemberRestrictedNotice status="rejected" rejectionReason="   " featureLabel="Offerings" />)
    expect(screen.queryByTestId('restricted-notice-reason')).not.toBeInTheDocument()
  })

  it('trims the rejected reason and escapes markup as text', () => {
    render(
      <MemberRestrictedNotice
        status="rejected"
        rejectionReason="  <script>alert(1)</script> fix details  "
        featureLabel="Offerings"
      />,
    )
    const reason = screen.getByTestId('restricted-notice-reason')
    expect(reason.textContent).toContain('<script>alert(1)</script> fix details')
    expect(reason.querySelector('script')).toBeNull()
  })

  it('ignores rejection reasons for non-rejected states', () => {
    render(
      <MemberRestrictedNotice
        status="pending_verification"
        rejectionReason="should not show"
        featureLabel="Offerings"
      />,
    )
    expect(screen.queryByTestId('restricted-notice-reason')).not.toBeInTheDocument()
    expect(screen.getByTestId('restricted-notice-pending')).toBeInTheDocument()
  })

  it('renders verified availability copy', () => {
    render(<MemberRestrictedNotice status="verified" featureLabel="Offerings" />)
    const notice = screen.getByTestId('restricted-notice-verified')
    expect(notice).toHaveAttribute('role', 'status')
    expect(notice).toHaveTextContent(/available|complete/i)
    expect(notice).toHaveTextContent(/Offerings/)
  })

  it('renders gated copy for onboarding and unknown states', () => {
    const { rerender } = render(
      <MemberRestrictedNotice status="onboarding_incomplete" featureLabel="Offerings" />,
    )
    expect(screen.getByTestId('restricted-notice-gated')).toHaveTextContent(/not available/i)
    expect(screen.getByTestId('restricted-notice-gated')).toHaveAttribute('role', 'status')

    rerender(<MemberRestrictedNotice status="something_new" featureLabel="Offerings" />)
    expect(screen.getByTestId('restricted-notice-gated')).toBeInTheDocument()
  })

  it('defaults the feature label when blank or missing', () => {
    const { rerender } = render(<MemberRestrictedNotice status="verified" />)
    expect(screen.getByTestId('restricted-notice-verified')).toHaveTextContent(
      /this restricted feature/,
    )
    rerender(<MemberRestrictedNotice status="verified" featureLabel="   " />)
    expect(screen.getByTestId('restricted-notice-verified')).toHaveTextContent(
      /this restricted feature/,
    )
    rerender(
      <MemberRestrictedNotice status="pending_verification" featureLabel="  Offerings  " />,
    )
    expect(screen.getByTestId('restricted-notice-pending')).toHaveTextContent(/Offerings/)
    expect(screen.getByTestId('restricted-notice-pending')).not.toHaveTextContent(
      /this restricted feature/,
    )
  })

  it('never leaks raw identifiers, scope, reviewer, or status tokens', () => {
    const { container } = render(
      <MemberRestrictedNotice
        status="pending_verification"
        featureLabel="Offerings"
      />,
    )
    const text = container.textContent ?? ''
    expect(text).not.toContain('pending_verification')
    expect(text).not.toContain('onboarding_incomplete')
    expect(text).not.toMatch(/church-[a-z0-9-]+/i)
    expect(text).not.toMatch(/request|reviewer/i)
  })

  it('exposes polite live regions for pending, verified, and gated notices', () => {
    const { rerender } = render(
      <MemberRestrictedNotice status="pending_verification" featureLabel="Offerings" />,
    )
    expect(screen.getByTestId('restricted-notice-pending')).toHaveAttribute('aria-live', 'polite')
    rerender(<MemberRestrictedNotice status="verified" featureLabel="Offerings" />)
    expect(screen.getByTestId('restricted-notice-verified')).toHaveAttribute('aria-live', 'polite')
    rerender(<MemberRestrictedNotice status="onboarding_incomplete" featureLabel="Offerings" />)
    expect(screen.getByTestId('restricted-notice-gated')).toHaveAttribute('aria-live', 'polite')
  })
})
