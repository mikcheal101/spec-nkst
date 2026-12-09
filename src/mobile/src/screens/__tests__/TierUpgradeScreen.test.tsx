/**
 * T037 mobile tier upgrade screen tests (member classification tiers, US2).
 *
 * Scope: staff-mediated upgrade (no member-self transition POST exists —
 * the backend denies self transitions). The press reads the saved draft
 * (P2), files it whole for review (P4 submit, existing shape), then always
 * refreshes the tier session. The refreshed authoritative tier alone
 * drives the display: still Guest waits for staff review, Standard or
 * better shows success. Incomplete onboarding keeps the submit blocked.
 * Communicant-only guidance stays visible after upgrade.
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

const DRAFT_FIELDS = {
  displayName: 'Member One',
  phone: '0712345678',
  email: 'member-one@example.com',
  street: '1 Church Road',
  city: 'Kampala',
  state: 'Central',
  country: 'Uganda',
  baptismStatus: 'baptized',
  communicantStatus: 'communicant',
  photoId: 'photo-1',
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

describe('TierUpgradeScreen (US2)', () => {
  it('shows complete guidance with an enabled submit inside the narrow viewport', () => {
    render(<TierUpgradeScreen client={{ request: async (_path: string) => ({}) }} onboardingComplete current={CURRENT} />);
    expect(screen.getByText(/Become a Standard Member/)).toBeTruthy();
    expect(screen.getByTestId('tier-upgrade-communicant-note')).toBeTruthy();
    expect(screen.getByTestId('tier-upgrade-button').props.accessibilityState.disabled).toBe(false);
    const content = screen.getByTestId('tier-upgrade-content');
    expect(content.props.style.maxWidth <= 375).toBe(true);
  });

  it('keeps submit blocked while onboarding is incomplete', () => {
    const request = jest.fn(async (_path: string) => ({}));
    render(<TierUpgradeScreen client={{ request }} onboardingComplete={false} current={CURRENT} />);
    expect(screen.getByTestId('tier-upgrade-button').props.accessibilityState.disabled).toBe(true);
    pressUpgrade();
    expect(request).not.toHaveBeenCalled();
  });

  it('files the full draft on first tap, then waits with no success and no error while still Guest', async () => {
    const request = jest.fn(async (path: string) => {
      if (path === DRAFT_PATH) return { draft: DRAFT_FIELDS };
      if (path === TIER_PATH) return { tier: 'GUEST', churchId: 'church-a', version: 2, suspended: false };
      return {};
    });
    const onUpgraded: jest.Mock = jest.fn();
    render(
      <TierUpgradeScreen client={{ request }} onboardingComplete current={CURRENT} onUpgraded={onUpgraded} />,
    );
    pressUpgrade();
    await waitFor(() => {
      expect(request.mock.calls.some((call) => call[0] === TIER_PATH)).toBe(true);
    });
    const submitCall = request.mock.calls.find((call) => call[0] === SUBMIT_PATH) as unknown as [
      string,
      { body?: unknown },
    ];
    expect(submitCall[0]).toBe(SUBMIT_PATH);
    const sent = JSON.parse(String(submitCall[1]?.body ?? '{}')) as Record<string, unknown>;
    expect(sent.displayName).toBe('Member One');
    expect(sent.photoId).toBe('photo-1');
    expect(typeof sent.idempotencyKey).toBe('string');
    expect(postedTransition(request)).toBe(false);
    expect(screen.queryByTestId('tier-upgrade-success')).toBeNull();
    expect(screen.queryByTestId('tier-upgrade-error')).toBeNull();
    expect(onUpgraded).not.toHaveBeenCalled();
  });

  it('shows success with no error when a locked resubmit meets a granted Standard tier', async () => {
    const locked = { status: 403, code: 'STATUS_LOCKED', message: 'Profile is locked for review.' };
    const request = jest.fn(async (path: string): Promise<unknown> => {
      if (path === DRAFT_PATH) return DRAFT_FIELDS;
      if (path === SUBMIT_PATH) throw locked;
      if (path === TIER_PATH) return { tier: 'STANDARD_MEMBER', churchId: 'church-a', version: 3 };
      return {};
    });
    const onUpgraded: jest.Mock = jest.fn();
    render(
      <TierUpgradeScreen client={{ request }} onboardingComplete current={CURRENT} onUpgraded={onUpgraded} />,
    );
    pressUpgrade();
    expect(await screen.findByTestId('tier-upgrade-success')).toBeTruthy();
    expect(screen.queryByTestId('tier-upgrade-error')).toBeNull();
    expect(postedTransition(request)).toBe(false);
    expect(onUpgraded).toHaveBeenCalledWith(expect.objectContaining({ tier: 'STANDARD_MEMBER' }));
  });

  it('renders failure guidance with no success state on a 422 submit with a Guest refresh', async () => {
    const incomplete = { status: 422, code: 'EVIDENCE_INCOMPLETE', message: 'Evidence incomplete.' };
    const request = jest.fn(async (path: string): Promise<unknown> => {
      if (path === DRAFT_PATH) return { draft: {} };
      if (path === SUBMIT_PATH) throw incomplete;
      if (path === TIER_PATH) return { tier: 'GUEST', churchId: 'church-a', version: 2 };
      return {};
    });
    render(<TierUpgradeScreen client={{ request }} onboardingComplete current={CURRENT} />);
    pressUpgrade();
    expect(await screen.findByTestId('tier-upgrade-error')).toBeTruthy();
    expect(screen.queryByTestId('tier-upgrade-success')).toBeNull();
    expect(postedTransition(request)).toBe(false);
  });

  it('ignores a second press while the draft read is in flight', async () => {
    let resolveDraft: (value: unknown) => void = () => undefined;
    const request = jest.fn(
      (path: string) =>
        new Promise<unknown>((resolve) => {
          if (path === DRAFT_PATH) {
            resolveDraft = resolve;
          } else if (path === TIER_PATH) {
            resolve({ tier: 'STANDARD_MEMBER', churchId: 'church-a', version: 2, suspended: false });
          } else {
            resolve({});
          }
        }),
    );
    render(<TierUpgradeScreen client={{ request }} onboardingComplete current={CURRENT} />);
    fireEvent.press(screen.getByTestId('tier-upgrade-button'));
    await waitFor(() => {
      expect(request.mock.calls.some((call) => call[0] === DRAFT_PATH)).toBe(true);
    });
    fireEvent.press(screen.getByTestId('tier-upgrade-button'));
    resolveDraft({ draft: DRAFT_FIELDS });
    expect(await screen.findByTestId('tier-upgrade-success')).toBeTruthy();
    expect(request.mock.calls.filter((call) => call[0] === SUBMIT_PATH)).toHaveLength(1);
    expect(postedTransition(request)).toBe(false);
  });

  it('renders failure guidance with no success state when refresh rejects', async () => {
    const request = jest.fn(async (path: string): Promise<unknown> => {
      if (path === DRAFT_PATH) return { draft: DRAFT_FIELDS };
      if (path === TIER_PATH) throw new Error('refresh boom');
      return {};
    });
    render(<TierUpgradeScreen client={{ request }} onboardingComplete current={CURRENT} />);
    pressUpgrade();
    expect(await screen.findByTestId('tier-upgrade-error')).toBeTruthy();
    expect(screen.queryByTestId('tier-upgrade-success')).toBeNull();
    expect(postedTransition(request)).toBe(false);
  });

  it('fires the refresh callback when revocation clears the fresh snapshot', async () => {
    const denial = {
      status: 403,
      error: 'Forbidden',
      code: 'AUTHZ_FORBIDDEN',
      message: 'Access denied',
      path: '/api/v1/members/me/tier',
      correlationId: 'corr-tier-revoked',
    };
    const request = jest.fn(async (path: string): Promise<unknown> => {
      if (path === DRAFT_PATH) return { draft: DRAFT_FIELDS };
      if (path === TIER_PATH) throw denial;
      return {};
    });
    const onRefreshNeeded: jest.Mock = jest.fn();
    render(
      <TierUpgradeScreen client={{ request }} onboardingComplete current={CURRENT} onRefreshNeeded={onRefreshNeeded} />,
    );
    pressUpgrade();
    await waitFor(() => {
      expect(onRefreshNeeded).toHaveBeenCalledTimes(1);
    });
    expect(screen.queryByTestId('tier-upgrade-success')).toBeNull();
    expect(postedTransition(request)).toBe(false);
  });
});
