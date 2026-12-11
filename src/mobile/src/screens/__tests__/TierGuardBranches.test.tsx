/**
 * Tier guard branch-closure tests (member classification tiers, Decision 2).
 *
 * Scope: the early-return consequents that fireEvent.press cannot reach
 * because React Native Testing Library does not invoke `onPress` on a
 * disabled Pressable. The guard bodies (`busy || !onboardingComplete`,
 * `approvingId !== null || offline`, `isResubmitting`) are invoked here
 * through the rendered `onPress` prop directly, proving the handler itself
 * refuses the request: no transport call, no state flip, no callback.
 * The upgrade slice pins the staff-mediated submit (P4 submit plus tier
 * refresh, never a member-self transition POST) on every outcome arm.
 * Sign-in coverage pins the T101 null-branch button plus the
 * session-expired branch on both sides of the optional `onSignIn` callback.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import { TierUpgradeScreen } from '../TierUpgradeScreen';
import { CommunicantApprovalScreen } from '../CommunicantApprovalScreen';
import { StatusScreen } from '../StatusScreen';
import type { TierSnapshot } from '../../security/tierSession';

const CURRENT: TierSnapshot = { tier: 'GUEST', churchId: 'church-a', version: 1, suspended: false, revoked: false };
const SUBMIT_PATH = '/api/v1/members/me/profile/submit';
const TIER_PATH = '/api/v1/members/me/tier';

function pressDirect(testID: string): void {
  // fireEvent.press never reaches `onPress` on a disabled Pressable (RNTL
  // blocks it at the responder level: `onStartShouldSetResponder` returns
  // false while disabled), so the guard body would stay uncovered. Invoking
  // the composite Pressable's `onPress` prop directly runs the real handler
  // while the button is disabled, proving the handler itself refuses the
  // request: no transport call, no state flip, no callback.
  const candidates = screen.UNSAFE_queryAllByProps({ testID: testID });
  const target = candidates.find(
    (instance) => typeof (instance.props as Record<string, unknown>).onPress === 'function',
  );
  if (target === undefined) throw new Error(`No onPress handler found for ${testID}`);
  ((target.props as Record<string, unknown>).onPress as () => void)();
}

/** True iff any recorded call posts a member-self tier transition. */
function postedTransition(request: jest.Mock): boolean {
  return request.mock.calls.some(
    (call) => typeof call[0] === 'string' && (call[0] as string).endsWith('/tier-upgrade'),
  );
}

describe('TierUpgradeScreen guard body (line 53 consequent)', () => {
  it('takes the early return without requesting when onboarding is incomplete', () => {
    const request = jest.fn(async (_path: string) => ({}));
    render(<TierUpgradeScreen client={{ request }} onboardingComplete={false} current={CURRENT} />);
    pressDirect('tier-upgrade-button');
    expect(request).not.toHaveBeenCalled();
    expect(screen.queryByTestId('tier-upgrade-error')).toBeNull();
    expect(screen.queryByTestId('tier-upgrade-success')).toBeNull();
  });

  it('ignores a direct re-press while the submit is in flight', async () => {
    let resolveSubmit: (value: unknown) => void = () => undefined;
    const request = jest.fn(
      (path: string) =>
        new Promise<unknown>((resolve) => {
          if (path === SUBMIT_PATH) {
            resolveSubmit = resolve;
          } else {
            resolve({ tier: 'STANDARD_MEMBER', churchId: 'church-a', version: 2, suspended: false });
          }
        }),
    );
    render(<TierUpgradeScreen client={{ request }} onboardingComplete current={CURRENT} />);
    fireEvent.press(screen.getByTestId('tier-upgrade-button'));
    await waitFor(() => {
      expect(request.mock.calls.some((call) => call[0] === SUBMIT_PATH)).toBe(true);
    });
    pressDirect('tier-upgrade-button');
    resolveSubmit({});
    expect(await screen.findByTestId('tier-upgrade-success')).toBeTruthy();
    expect(request.mock.calls.filter((call) => call[0] === SUBMIT_PATH)).toHaveLength(1);
    expect(postedTransition(request)).toBe(false);
  });

  it('reports submit guidance when the P4 submit rejects', async () => {
    const request = jest.fn(async (path: string): Promise<unknown> => {
      if (path === SUBMIT_PATH) throw new Error('submit boom');
      // A valid Guest refresh keeps this on the submit-failure arm; a
      // malformed body parses as revoked and routes to onRefreshNeeded.
      if (path === TIER_PATH) return { tier: 'GUEST', churchId: 'church-a', version: 2 };
      return {};
    });
    const onUpgraded = jest.fn();
    const onRefreshNeeded = jest.fn();
    render(
      <TierUpgradeScreen
        client={{ request }}
        onboardingComplete
        current={CURRENT}
        onUpgraded={onUpgraded}
        onRefreshNeeded={onRefreshNeeded}
      />,
    );
    fireEvent.press(screen.getByTestId('tier-upgrade-button'));
    expect(await screen.findByTestId('tier-upgrade-error')).toBeTruthy();
    expect(screen.getByTestId('tier-upgrade-error').props.children).toBe(
      'Upgrade failed. Check your connection and try again.',
    );
    expect(screen.queryByTestId('tier-upgrade-success')).toBeNull();
    expect(onUpgraded).not.toHaveBeenCalled();
    expect(onRefreshNeeded).not.toHaveBeenCalled();
    expect(postedTransition(request)).toBe(false);
  });

  it('reports submit guidance when the refresh rejects after filing', async () => {
    const request = jest.fn(async (path: string): Promise<unknown> => {
      if (path === TIER_PATH) throw new Error('refresh boom');
      return {};
    });
    const onUpgraded = jest.fn();
    render(
      <TierUpgradeScreen client={{ request }} onboardingComplete current={CURRENT} onUpgraded={onUpgraded} />,
    );
    fireEvent.press(screen.getByTestId('tier-upgrade-button'));
    expect(await screen.findByTestId('tier-upgrade-error')).toBeTruthy();
    expect(screen.queryByTestId('tier-upgrade-success')).toBeNull();
    expect(onUpgraded).not.toHaveBeenCalled();
    expect(postedTransition(request)).toBe(false);
  });

  it('renders no success and no error when a suspended snapshot survives refresh', async () => {
    const request = jest.fn(async (path: string): Promise<unknown> => {
      if (path === TIER_PATH) {
        return { tier: 'STANDARD_MEMBER', churchId: 'church-a', version: 2, suspended: true };
      }
      return {};
    });
    const onUpgraded = jest.fn();
    render(
      <TierUpgradeScreen client={{ request }} onboardingComplete current={CURRENT} onUpgraded={onUpgraded} />,
    );
    fireEvent.press(screen.getByTestId('tier-upgrade-button'));
    await waitFor(() => {
      expect(request.mock.calls.some((call) => call[0] === TIER_PATH)).toBe(true);
    });
    expect(screen.queryByTestId('tier-upgrade-success')).toBeNull();
    expect(screen.queryByTestId('tier-upgrade-error')).toBeNull();
    expect(onUpgraded).not.toHaveBeenCalled();
    expect(postedTransition(request)).toBe(false);
  });

  it('renders no success and no refresh side effect when revocation clears the snapshot without a callback', async () => {
    const denial = {
      status: 403,
      error: 'Forbidden',
      code: 'AUTHZ_FORBIDDEN',
      message: 'Access denied',
      path: '/api/v1/members/me/tier',
      correlationId: 'corr-tier-revoked-no-callback',
    };
    const request = jest.fn(async (path: string): Promise<unknown> => {
      if (path === TIER_PATH) throw denial;
      return {};
    });
    render(<TierUpgradeScreen client={{ request }} onboardingComplete current={CURRENT} />);
    fireEvent.press(screen.getByTestId('tier-upgrade-button'));
    await waitFor(() => {
      expect(request.mock.calls.some((call) => call[0] === TIER_PATH)).toBe(true);
    });
    expect(screen.queryByTestId('tier-upgrade-success')).toBeNull();
    expect(screen.queryByTestId('tier-upgrade-error')).toBeNull();
    expect(postedTransition(request)).toBe(false);
  });
});

describe('CommunicantApprovalScreen guard body (line 63 consequent)', () => {
  const candidates = [{ memberId: 'm-1001', displayName: 'Member One', version: 2 }];

  it('takes the early return without requesting while offline', () => {
    const request = jest.fn(async () => ({}));
    render(
      <CommunicantApprovalScreen
        client={{ request }}
        mode="clerk"
        tierLabel="Clerk"
        candidates={candidates}
        offline
      />,
    );
    pressDirect('approve-button-m-1001');
    expect(request).not.toHaveBeenCalled();
    expect(screen.queryByTestId('communicant-approval-error')).toBeNull();
  });

  it('takes the early return on a second candidate while one approval is in flight', async () => {
    let resolveFirst: (value: unknown) => void = () => undefined;
    const request = jest.fn(
      () =>
        new Promise<unknown>((resolve) => {
          resolveFirst = resolve;
        }),
    );
    const both = [
      ...candidates,
      { memberId: 'm-1002', displayName: 'Member Two', version: 1 },
    ];
    render(
      <CommunicantApprovalScreen client={{ request }} mode="clerk" tierLabel="Clerk" candidates={both} />,
    );
    fireEvent.press(screen.getByTestId('approve-button-m-1001'));
    pressDirect('approve-button-m-1002');
    resolveFirst({});
    await screen.findByTestId('communicant-approval-content');
    expect(request).toHaveBeenCalledTimes(1);
  });

  it('succeeds without a refresh callback and leaves no error behind', async () => {
    const request = jest.fn(async (_path: string) => ({ memberId: 'm-1001', afterTier: 'VERIFIED_COMMUNICANT' }));
    render(
      <CommunicantApprovalScreen client={{ request }} mode="clerk" tierLabel="Clerk" candidates={candidates} />,
    );
    fireEvent.press(screen.getByTestId('approve-button-m-1001'));
    await screen.findByTestId('communicant-approval-content');
    expect(request).toHaveBeenCalledTimes(1);
    expect(screen.queryByTestId('communicant-approval-error')).toBeNull();
  });
});

describe('StatusScreen sign-in and resubmit guards (T101, Decision 2)', () => {
  it('fires onSignIn from the session-expired branch with no restricted data', () => {
    const onSignIn: jest.Mock = jest.fn();
    render(<StatusScreen status={null} sessionExpired onSignIn={onSignIn} />);
    fireEvent.press(screen.getByTestId('sign-in-button'));
    expect(onSignIn).toHaveBeenCalledTimes(1);
    expect(screen.getByTestId('session-expired')).toBeTruthy();
    expect(screen.queryByTestId('status-loading')).toBeNull();
  });

  it('fires onSignIn from the null-status branch (T101 sign-in button)', () => {
    const onSignIn: jest.Mock = jest.fn();
    render(<StatusScreen status={null} onSignIn={onSignIn} />);
    fireEvent.press(screen.getByTestId('sign-in-button'));
    expect(onSignIn).toHaveBeenCalledTimes(1);
    expect(screen.getByTestId('status-loading')).toBeTruthy();
  });

  it('tolerates a sign-in press with no callback on either branch', () => {
    const { unmount } = render(<StatusScreen status={null} sessionExpired />);
    fireEvent.press(screen.getByTestId('sign-in-button'));
    expect(screen.getByTestId('session-expired')).toBeTruthy();
    unmount();
    render(<StatusScreen status={null} />);
    fireEvent.press(screen.getByTestId('sign-in-button'));
    expect(screen.getByTestId('status-loading')).toBeTruthy();
  });

  it('ignores a direct resubmit while resubmitting (V5 idempotent intent)', () => {
    const onResubmit: jest.Mock = jest.fn();
    render(
      <StatusScreen
        status={{
          status: 'rejected',
          effectiveTime: '2026-12-07T10:00:00.000Z',
          reasons: ['Too dark.'],
          correctionSteps: ['Retake.'],
          churchId: 'church-019-a',
        }}
        onResubmit={onResubmit}
        isResubmitting
      />,
    );
    expect(screen.getByTestId('resubmit-loading')).toBeTruthy();
    pressDirect('resubmit-button');
    expect(onResubmit).not.toHaveBeenCalled();
  });
});
