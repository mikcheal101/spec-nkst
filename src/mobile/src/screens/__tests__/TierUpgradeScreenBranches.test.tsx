/**
 * T081 slice B — TierUpgradeScreen failure-path slice (auth scope only).
 *
 * Staff-mediated submit: the flow reads the saved draft (P2), files it
 * whole (P4 submit), then always refreshes — never a member-self
 * transition POST. These tests drive failures that escape to the catch —
 * a rejected submit and a rejected refresh after filing — plus the denial
 * path that routes to `onRefreshNeeded`, the empty-draft arm that files
 * nothing yet still refreshes, and the revoked-body arm that stays
 * silent with no callback.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import { TierUpgradeScreen } from '../TierUpgradeScreen';
import type { TierSnapshot } from '../../security/tierSession';

const CURRENT: TierSnapshot = { tier: 'GUEST', churchId: 'church-a', version: 1, suspended: false, revoked: false };
const DRAFT_PATH = '/api/v1/members/me/profile/draft';
const SUBMIT_PATH = '/api/v1/members/me/profile/submit';
const TIER_PATH = '/api/v1/members/me/tier';

const DENIAL = {
  status: 403,
  error: 'Forbidden',
  code: 'AUTHZ_FORBIDDEN',
  message: 'Access denied',
  path: '/api/v1/members/me/tier',
  correlationId: 'corr-tier-branches',
};

function pressUpgrade(): void {
  fireEvent.press(screen.getByTestId('tier-upgrade-button'));
}

/** True iff any recorded call posts a member-self tier transition. */
function postedTransition(request: jest.Mock): boolean {
  return request.mock.calls.some(
    (call) => typeof call[0] === 'string' && (call[0] as string).endsWith('/tier-upgrade'),
  );
}

describe('TierUpgradeScreen submit failure paths', () => {
  it('reports submit guidance when the P4 submit rejects over a Guest refresh', async () => {
    const request = jest.fn(async (path: string): Promise<unknown> => {
      if (path === DRAFT_PATH) return { draft: { displayName: 'Member One' } };
      if (path === SUBMIT_PATH) throw new Error('submit boom');
      return { tier: 'GUEST', churchId: 'church-a', version: 2 };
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
    pressUpgrade();
    expect(await screen.findByTestId('tier-upgrade-error')).toBeTruthy();
    expect(screen.getByTestId('tier-upgrade-error').props.children).toBe(
      'Upgrade failed. Check your connection and try again.',
    );
    expect(screen.queryByTestId('tier-upgrade-success')).toBeNull();
    expect(onUpgraded).not.toHaveBeenCalled();
    expect(onRefreshNeeded).not.toHaveBeenCalled();
    expect(postedTransition(request)).toBe(false);
  });

  it('reports submit guidance when the tier refresh rejects after filing', async () => {
    const request = jest.fn(async (path: string): Promise<unknown> => {
      if (path === TIER_PATH) throw new Error('refresh boom');
      return {};
    });
    const onUpgraded = jest.fn();
    render(
      <TierUpgradeScreen client={{ request }} onboardingComplete current={CURRENT} onUpgraded={onUpgraded} />,
    );
    pressUpgrade();
    expect(await screen.findByTestId('tier-upgrade-error')).toBeTruthy();
    expect(screen.queryByTestId('tier-upgrade-success')).toBeNull();
    expect(onUpgraded).not.toHaveBeenCalled();
    expect(postedTransition(request)).toBe(false);
  });

  it('fires the refresh callback when a denial clears the snapshot after filing', async () => {
    const request = jest.fn(async (path: string): Promise<unknown> => {
      if (path === TIER_PATH) throw DENIAL;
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
    pressUpgrade();
    await waitFor(() => {
      expect(onRefreshNeeded).toHaveBeenCalledTimes(1);
    });
    expect(onUpgraded).not.toHaveBeenCalled();
    expect(screen.queryByTestId('tier-upgrade-success')).toBeNull();
    expect(screen.queryByTestId('tier-upgrade-error')).toBeNull();
    expect(postedTransition(request)).toBe(false);
  });

  it('files nothing yet still refreshes on an empty draft, showing the error while Guest', async () => {
    const request = jest.fn(async (path: string): Promise<unknown> => {
      if (path === DRAFT_PATH) return { draft: null };
      if (path === TIER_PATH) return { tier: 'GUEST', churchId: 'church-a', version: 2 };
      return {};
    });
    render(<TierUpgradeScreen client={{ request }} onboardingComplete current={CURRENT} />);
    pressUpgrade();
    expect(await screen.findByTestId('tier-upgrade-error')).toBeTruthy();
    expect(screen.queryByTestId('tier-upgrade-success')).toBeNull();
    expect(request.mock.calls.some((call) => call[0] === SUBMIT_PATH)).toBe(false);
    expect(request.mock.calls.some((call) => call[0] === TIER_PATH)).toBe(true);
    expect(postedTransition(request)).toBe(false);
  });

  it('stays silent when a revoked body survives refresh without a callback', async () => {
    const request = jest.fn(async (path: string): Promise<unknown> => {
      if (path === TIER_PATH) {
        return { tier: 'GUEST', churchId: 'church-a', version: 2, revoked: true };
      }
      return {};
    });
    const onUpgraded = jest.fn();
    render(
      <TierUpgradeScreen client={{ request }} onboardingComplete current={CURRENT} onUpgraded={onUpgraded} />,
    );
    pressUpgrade();
    await waitFor(() => {
      expect(request.mock.calls.some((call) => call[0] === TIER_PATH)).toBe(true);
    });
    expect(screen.queryByTestId('tier-upgrade-success')).toBeNull();
    expect(screen.queryByTestId('tier-upgrade-error')).toBeNull();
    expect(onUpgraded).not.toHaveBeenCalled();
    expect(postedTransition(request)).toBe(false);
  });
});

describe('TierUpgradeScreen rotation-gated client (Android-only path)', () => {
  /**
   * ASD-STE100: the shell `ApiClient` resolves `undefined` with zero network
   * calls while the session is rotation-gated (client-side redirect to the
   * rotation route). The Android round-10 device resolved the upgrade press
   * without an authenticated session while iOS held the ACTIVE session, so
   * the press must attribute the gate distinctly: nothing is filed, the
   * stale snapshot never drives the display, and the copy names rotation —
   * never the connection-error copy. Fail-closed: no success, no transition.
   */
  const GATED_COPY =
    'Password rotation is required before continuing. Complete rotation to proceed.';

  it('files nothing and names rotation when the gated client returns undefined for draft', async () => {
    const request = jest.fn(async (path: string): Promise<unknown> => {
      if (path === DRAFT_PATH) return undefined;
      if (path === TIER_PATH) return undefined;
      return undefined;
    });
    const onUpgraded = jest.fn();
    render(
      <TierUpgradeScreen client={{ request }} onboardingComplete current={CURRENT} onUpgraded={onUpgraded} />,
    );
    pressUpgrade();
    expect(await screen.findByTestId('tier-upgrade-error')).toBeTruthy();
    expect(screen.getByTestId('tier-upgrade-error').props.children).toBe(GATED_COPY);
    expect(screen.queryByTestId('tier-upgrade-success')).toBeNull();
    expect(onUpgraded).not.toHaveBeenCalled();
    expect(request.mock.calls.some((call) => call[0] === SUBMIT_PATH)).toBe(false);
    expect(postedTransition(request)).toBe(false);
  });

  it('never reports success from a stale snapshot while gated', async () => {
    const staleStandard: TierSnapshot = {
      tier: 'STANDARD_MEMBER',
      churchId: 'church-a',
      version: 3,
      suspended: false,
      revoked: false,
    };
    const request = jest.fn(async (_path: string): Promise<unknown> => undefined);
    const onUpgraded = jest.fn();
    render(
      <TierUpgradeScreen
        client={{ request }}
        onboardingComplete
        current={staleStandard}
        onUpgraded={onUpgraded}
      />,
    );
    pressUpgrade();
    expect(await screen.findByTestId('tier-upgrade-error')).toBeTruthy();
    expect(screen.getByTestId('tier-upgrade-error').props.children).toBe(GATED_COPY);
    expect(screen.queryByTestId('tier-upgrade-success')).toBeNull();
    expect(onUpgraded).not.toHaveBeenCalled();
    expect(request.mock.calls.some((call) => call[0] === SUBMIT_PATH)).toBe(false);
    expect(postedTransition(request)).toBe(false);
  });

  it('names rotation when the submit leg itself is gated after a good draft', async () => {
    const request = jest.fn(async (path: string): Promise<unknown> => {
      if (path === DRAFT_PATH) return { draft: { displayName: 'Member One' } };
      if (path === SUBMIT_PATH) return undefined;
      if (path === TIER_PATH) return undefined;
      return undefined;
    });
    render(<TierUpgradeScreen client={{ request }} onboardingComplete current={CURRENT} />);
    pressUpgrade();
    expect(await screen.findByTestId('tier-upgrade-error')).toBeTruthy();
    expect(screen.getByTestId('tier-upgrade-error').props.children).toBe(GATED_COPY);
    expect(screen.queryByTestId('tier-upgrade-success')).toBeNull();
    expect(postedTransition(request)).toBe(false);
  });

  it('keeps the connection-error copy for a genuine submit rejection over Guest', async () => {
    const rejected = { status: 422, code: 'EVIDENCE_INCOMPLETE', message: 'Evidence incomplete.' };
    const request = jest.fn(async (path: string): Promise<unknown> => {
      if (path === DRAFT_PATH) return { draft: { displayName: 'Member One' } };
      if (path === SUBMIT_PATH) throw rejected;
      if (path === TIER_PATH) return { tier: 'GUEST', churchId: 'church-a', version: 2 };
      return {};
    });
    render(<TierUpgradeScreen client={{ request }} onboardingComplete current={CURRENT} />);
    pressUpgrade();
    expect(await screen.findByTestId('tier-upgrade-error')).toBeTruthy();
    expect(screen.getByTestId('tier-upgrade-error').props.children).toBe(
      'Upgrade failed. Check your connection and try again.',
    );
    expect(screen.queryByTestId('tier-upgrade-success')).toBeNull();
    expect(postedTransition(request)).toBe(false);
  });
});
