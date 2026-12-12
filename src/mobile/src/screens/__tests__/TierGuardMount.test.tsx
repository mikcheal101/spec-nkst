// Guard-mount coverage: every tier-gated screen re-guards on navigation
// when the shell passes a guard, the upgrade screen forwards privilege loss,
// and offline announcement reads filter through the tier principal.
//
// Runner: Jest plus React Native Testing Library. Strict TS.

import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import { TIER_DENIAL_ROUTE, type TierPrincipal } from '../../security/tierGuard';
import type { TierSnapshot } from '../../security/tierSession';
import type { TierGuardState } from '../../hooks/useTierGuard';
import { AnnouncementsScreen } from '../AnnouncementsScreen';
import { CommunicantApprovalScreen } from '../CommunicantApprovalScreen';
import { ContributionsScreen } from '../ContributionsScreen';
import { NotificationsScreen } from '../NotificationsScreen';
import { TierUpgradeScreen } from '../TierUpgradeScreen';

const GUEST: TierPrincipal = { tier: 'GUEST', churchId: 'church-a' };
const STANDARD: TierPrincipal = { tier: 'STANDARD_MEMBER', churchId: 'church-a' };

function guardFor(route: string, principal: TierPrincipal | null = GUEST): { guard: TierGuardState; navigate: jest.Mock } {
  const navigate: jest.Mock = jest.fn();
  return { guard: { principal, currentRoute: route, navigate }, navigate };
}

const CURRENT: TierSnapshot = { tier: 'GUEST', churchId: 'church-a', version: 1, suspended: false, revoked: false };

function denialBody(): Record<string, unknown> {
  return {
    status: 403,
    error: 'Forbidden',
    code: 'AUTHZ_FORBIDDEN',
    message: 'Access denied',
    path: '/api/v1/members/me/tier',
    correlationId: 'corr-mount-1',
  };
}

describe('tier-gated screens re-guard on navigation', () => {
  it('redirects ContributionsScreen from a blocked route', () => {
    const { guard, navigate } = guardFor('/contributions');
    render(<ContributionsScreen client={{ request: jest.fn() }} guard={guard} />);
    expect(navigate).toHaveBeenCalledWith(TIER_DENIAL_ROUTE);
  });

  it('redirects AnnouncementsScreen from a blocked route', () => {
    const { guard, navigate } = guardFor('/contributions');
    render(<AnnouncementsScreen announcements={[]} guard={guard} />);
    expect(navigate).toHaveBeenCalledWith(TIER_DENIAL_ROUTE);
  });

  it('redirects NotificationsScreen from a blocked route', () => {
    const { guard, navigate } = guardFor('/contributions');
    render(<NotificationsScreen notifications={[]} guard={guard} />);
    expect(navigate).toHaveBeenCalledWith(TIER_DENIAL_ROUTE);
  });

  it('redirects CommunicantApprovalScreen from a blocked route', () => {
    const { guard, navigate } = guardFor('/communicant');
    render(<CommunicantApprovalScreen client={{ request: jest.fn() }} mode="member" tierLabel="Guest" guard={guard} />);
    expect(navigate).toHaveBeenCalledWith(TIER_DENIAL_ROUTE);
  });

  it('redirects TierUpgradeScreen from a blocked route', () => {
    const { guard, navigate } = guardFor('/contributions');
    render(
      <TierUpgradeScreen client={{ request: jest.fn() }} onboardingComplete current={CURRENT} guard={guard} />,
    );
    expect(navigate).toHaveBeenCalledWith(TIER_DENIAL_ROUTE);
  });

  it('stays on open routes and on the denial route itself', () => {
    const open = guardFor('/announcements');
    render(<AnnouncementsScreen announcements={[]} guard={open.guard} />);
    expect(open.navigate).not.toHaveBeenCalled();

    const denial = guardFor(TIER_DENIAL_ROUTE);
    render(<ContributionsScreen client={{ request: jest.fn() }} guard={denial.guard} />);
    expect(denial.navigate).not.toHaveBeenCalled();
  });
});

describe('TierUpgradeScreen forwards privilege loss', () => {
  it('fires onPrivilegeLost exactly once on revocation denial', async () => {
    const request = jest.fn(async (path: string): Promise<unknown> => {
      if (path === '/api/v1/members/me/tier') throw denialBody();
      return {};
    });
    const navigate: jest.Mock = jest.fn();
    const onPrivilegeLost: jest.Mock = jest.fn();
    render(
      <TierUpgradeScreen
        client={{ request }}
        onboardingComplete
        current={CURRENT}
        guard={{ principal: GUEST, currentRoute: '/announcements', navigate, onPrivilegeLost }}
      />,
    );
    fireEvent.press(screen.getByTestId('tier-upgrade-button'));
    await waitFor(() => {
      expect(onPrivilegeLost).toHaveBeenCalledTimes(1);
    });
    expect(navigate).not.toHaveBeenCalled();
  });

  it('stays silent on privilege gain with the callback wired', async () => {
    const request = jest.fn(async (path: string) => {
      if (path === '/api/v1/members/me/tier') {
        return { tier: 'STANDARD_MEMBER', churchId: 'church-a', version: 2, suspended: false };
      }
      return {};
    });
    const onPrivilegeLost: jest.Mock = jest.fn();
    render(
      <TierUpgradeScreen
        client={{ request }}
        onboardingComplete
        current={CURRENT}
        guard={{ principal: GUEST, currentRoute: '/announcements', navigate: jest.fn(), onPrivilegeLost }}
      />,
    );
    fireEvent.press(screen.getByTestId('tier-upgrade-button'));
    expect(await screen.findByTestId('tier-upgrade-success')).toBeTruthy();
    expect(onPrivilegeLost).not.toHaveBeenCalled();
  });
});

describe('AnnouncementsScreen offline tier filter', () => {
  const ROWS = [
    { id: 'g-1', title: 'General here', audience: 'all', churchId: 'church-a' },
    { id: 't-1', title: 'Targeted here', audience: 'targeted', churchId: 'church-a', eligibleStandard: true },
    { id: 't-2', title: 'Targeted away', audience: 'targeted', churchId: 'church-b', eligibleStandard: true },
    { id: 'c-1', title: 'Clerk only', audience: 'communicant-only', churchId: 'church-a' },
    { id: 'g-2', title: 'General away', audience: 'all', churchId: 'church-b' },
  ];

  it('shows only visible rows with offline guidance when a guard is present', () => {
    const { guard, navigate } = guardFor('/announcements', STANDARD);
    render(<AnnouncementsScreen announcements={ROWS} offline guard={guard} />);
    expect(screen.getByTestId('announcement-row-g-1')).toBeTruthy();
    expect(screen.getByTestId('announcement-row-t-1')).toBeTruthy();
    expect(screen.queryByTestId('announcement-row-t-2')).toBeNull();
    expect(screen.queryByTestId('announcement-row-c-1')).toBeNull();
    expect(screen.queryByTestId('announcement-row-g-2')).toBeNull();
    expect(screen.getByTestId('announcements-offline-guidance')).toBeTruthy();
    expect(screen.getByTestId('announcements-upgrade-guidance')).toBeTruthy();
    expect(navigate).not.toHaveBeenCalled();
  });

  it('renders the empty state when revocation removes all access', () => {
    const revoked: TierPrincipal = { tier: 'STANDARD_MEMBER', churchId: 'church-a', revoked: true };
    const { guard, navigate } = guardFor('/announcements', revoked);
    render(<AnnouncementsScreen announcements={ROWS} offline guard={guard} />);
    expect(screen.getByTestId('announcements-empty')).toBeTruthy();
    expect(screen.getByTestId('announcements-offline-guidance')).toBeTruthy();
    expect(screen.queryByTestId('announcement-row-g-1')).toBeNull();
    expect(navigate).toHaveBeenCalledWith(TIER_DENIAL_ROUTE);
  });

  it('keeps pass-through behavior with no guard', () => {
    const bare = [
      { id: 'a-1', title: 'Sunday service', audience: 'all' },
      { id: 'a-2', title: 'Choir practice', audience: 'all' },
    ];
    render(<AnnouncementsScreen announcements={bare} offline />);
    expect(screen.getByTestId('announcement-row-a-1')).toBeTruthy();
    expect(screen.getByTestId('announcement-row-a-2')).toBeTruthy();
    expect(screen.getByTestId('announcements-offline-guidance')).toBeTruthy();
  });
});
