/**
 * T030 [US3] Web route-guard test for verification review routes (TDD: red first).
 *
 * Planned component contract (implemented by T032 in
 * `src/web/src/features/members/components/VerificationReviewGuards.tsx`):
 * - A guard component (accepted export names, in order:
 *   `VerificationReviewGuard`, `VerificationReviewGuards`, `ReviewGuard`,
 *   or a default export) rendering `children` only for sessions with
 *   verification authority (update-level review permission).
 * - A user WITHOUT verification authority (plain member: no review
 *   permission, no clerk/admin role, `hasAuthority: false`) MUST NOT see
 *   the review route content, MUST be denied fail-closed (redirect to
 *   `/dashboard` plus an "Access denied" toast), and MUST NOT trigger any
 *   `fetch` (no queue/decision request fires).
 * - An unauthenticated session (`user: null`) MUST be sent to `/login`
 *   with no fetch.
 */
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { cleanup, render, screen } from '@testing-library/react'
import type { ComponentType, ReactNode } from 'react'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: { children: ReactNode }) => children,
}))

const mockNavigate = vi.fn()
vi.mock('react-router-dom', () => ({
  Navigate: (props: { to: string; replace?: boolean }) => {
    mockNavigate(props)
    return <div data-testid="navigate" data-to={props.to} data-replace={String(props.replace)} />
  },
}))

const mockToastError = vi.fn()
vi.mock('react-hot-toast', () => ({
  default: { error: (...args: unknown[]) => mockToastError(...args), success: vi.fn() },
}))

const mockUseAuth = vi.fn()
vi.mock('../../../context/AuthContext', () => ({
  useAuth: () => mockUseAuth(),
}))

import * as GuardsModule from '../components/VerificationReviewGuards'
import { hasVerificationAuthority } from '../components/VerificationReviewGuards'

type GuardProps = { children: ReactNode }

function resolveGuard(): ComponentType<GuardProps> {
  const moduleRecord = GuardsModule as Record<string, unknown>
  const candidate =
    moduleRecord.VerificationReviewGuard ??
    moduleRecord.VerificationReviewGuards ??
    moduleRecord.ReviewGuard ??
    moduleRecord.default
  if (typeof candidate === 'function') return candidate as ComponentType<GuardProps>
  throw new Error(
    'T032 contract: VerificationReviewGuards.tsx must export VerificationReviewGuard ' +
      '(or VerificationReviewGuards / ReviewGuard / default) accepting { children }.',
  )
}

function renderGuarded(children: ReactNode) {
  const Guard = resolveGuard()
  return render(<Guard>{children}</Guard>)
}

function userWithoutAuthority() {
  return {
    username: 'plain-member',
    churchId: 'church-a',
    permissions: ['MEMBERS:READ'],
    roles: ['MEMBER'],
    hasAuthority: false,
  }
}

beforeEach(() => {
  vi.clearAllMocks()
})

afterEach(() => {
  cleanup()
  vi.restoreAllMocks()
  mockUseAuth.mockReset()
})

describe('VerificationReviewGuards (US3, T030)', () => {
  it('hides review routes for a user without verification authority', () => {
    mockUseAuth.mockReturnValue({ user: userWithoutAuthority(), loading: false })
    renderGuarded(<div>Verification review queue</div>)

    expect(screen.queryByText('Verification review queue')).not.toBeInTheDocument()
    expect(screen.getByTestId('navigate')).toHaveAttribute('data-to', '/dashboard')
  })

  it('shows a denial without fetching when authority is missing', () => {
    mockUseAuth.mockReturnValue({ user: userWithoutAuthority(), loading: false })
    const fetchSpy = vi.spyOn(globalThis, 'fetch').mockRejectedValue(new Error('must not fetch'))
    renderGuarded(<div>Verification review queue</div>)

    expect(mockToastError).toHaveBeenCalledWith(expect.stringMatching(/access denied/i))
    expect(fetchSpy).not.toHaveBeenCalled()
  })

  it('denies unauthenticated sessions without fetching review data', () => {
    mockUseAuth.mockReturnValue({ user: null, loading: false })
    const fetchSpy = vi.spyOn(globalThis, 'fetch').mockRejectedValue(new Error('must not fetch'))
    renderGuarded(<div>Approve or reject decision</div>)

    expect(screen.queryByText('Approve or reject decision')).not.toBeInTheDocument()
    expect(screen.getByTestId('navigate')).toHaveAttribute('data-to', '/login')
    expect(mockToastError).not.toHaveBeenCalled()
    expect(fetchSpy).not.toHaveBeenCalled()
  })

  it('renders the loading screen while the session is resolving', () => {
    mockUseAuth.mockReturnValue({ user: userWithoutAuthority(), loading: true })
    const fetchSpy = vi.spyOn(globalThis, 'fetch').mockRejectedValue(new Error('must not fetch'))
    renderGuarded(<div>Verification review queue</div>)

    expect(screen.getByRole('status')).toHaveTextContent('Loading...')
    expect(screen.queryByText('Verification review queue')).not.toBeInTheDocument()
    expect(screen.queryByTestId('navigate')).not.toBeInTheDocument()
    expect(mockToastError).not.toHaveBeenCalled()
    expect(fetchSpy).not.toHaveBeenCalled()
  })

  it.each([
    'can_update_members',
    'MEMBERS:UPDATE',
    'can_verify_members',
    'MEMBERS:VERIFY',
    'VERIFICATION:REVIEW',
  ])('renders review children for authority alias %s without denial', (permission) => {
    mockUseAuth.mockReturnValue({
      user: { ...userWithoutAuthority(), permissions: [permission], hasAuthority: true },
      loading: false,
    })
    renderGuarded(<div>Verification review queue</div>)

    expect(screen.getByText('Verification review queue')).toBeInTheDocument()
    expect(screen.queryByTestId('navigate')).not.toBeInTheDocument()
    expect(mockToastError).not.toHaveBeenCalled()
  })

  it.each([null, undefined])('denies sessions with %s permissions fail-closed', (permissions) => {
    mockUseAuth.mockReturnValue({
      user: { ...userWithoutAuthority(), permissions: permissions as unknown as string[] },
      loading: false,
    })
    renderGuarded(<div>Verification review queue</div>)

    expect(screen.queryByText('Verification review queue')).not.toBeInTheDocument()
    expect(screen.getByTestId('navigate')).toHaveAttribute('data-to', '/dashboard')
    expect(mockToastError).toHaveBeenCalledWith(expect.stringMatching(/access denied/i))
  })

  it('hasVerificationAuthority rejects nullish permission sets', () => {
    expect(hasVerificationAuthority(null)).toBe(false)
    expect(hasVerificationAuthority(undefined)).toBe(false)
    expect(hasVerificationAuthority([])).toBe(false)
  })

  it('notifies exactly once across denied rerenders (notifiedRef latch)', () => {
    const Guard = resolveGuard()
    mockUseAuth.mockReturnValue({ user: userWithoutAuthority(), loading: false })
    const { rerender } = render(<Guard><div>Verification review queue</div></Guard>)
    expect(mockToastError).toHaveBeenCalledTimes(1)

    // New session object identity forces the effect to re-run while denied;
    // the notifiedRef latch must suppress the second toast.
    mockUseAuth.mockReturnValue({
      user: { ...userWithoutAuthority(), username: 'plain-member-2' },
      loading: false,
    })
    rerender(<Guard><div>Verification review queue</div></Guard>)

    expect(mockToastError).toHaveBeenCalledTimes(1)
    expect(screen.getByTestId('navigate')).toHaveAttribute('data-to', '/dashboard')
  })
})
