// Guard-mount coverage: every tier-gated screen re-guards on navigation
// when the shell passes a guard, and offline announcement reads filter
// through the tier principal.
//
// Runner: Jest plus React Native Testing Library. Strict TS.

import { render, screen } from '@testing-library/react-native';

import { TIER_DENIAL_ROUTE, type TierPrincipal } from '../../security/tierGuard';
import type { TierGuardState } from '../../hooks/useTierGuard';
import { AnnouncementsScreen } from '../../features/announcements';
import { ContributionsScreen } from '../../features/contributions/components/ContributionsSheetScreen';
import { NotificationsScreen } from '../../features/announcements';

const GUEST: TierPrincipal = { tier: 'GUEST', churchId: 'church-a' };
const STANDARD: TierPrincipal = { tier: 'STANDARD_MEMBER', churchId: 'church-a' };

function guardFor(route: string, principal: TierPrincipal | null = GUEST): { guard: TierGuardState; navigate: jest.Mock } {
  const navigate: jest.Mock = jest.fn();
  return { guard: { principal, currentRoute: route, navigate }, navigate };
}

const ROWS = [
  { id: 'g-1', title: 'General here', audience: 'all', churchId: 'church-a' },
  { id: 't-1', title: 'Targeted here', audience: 'targeted', churchId: 'church-a', eligibleStandard: true },
  { id: 't-2', title: 'Targeted away', audience: 'targeted', churchId: 'church-b', eligibleStandard: true },
  { id: 'c-1', title: 'Clerk only', audience: 'communicant-only', churchId: 'church-a' },
  { id: 'g-2', title: 'General away', audience: 'all', churchId: 'church-b' },
];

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

  it('stays on open routes and on the denial route itself', () => {
    const open = guardFor('/announcements');
    render(<AnnouncementsScreen announcements={[]} guard={open.guard} />);
    expect(open.navigate).not.toHaveBeenCalled();

    const denial = guardFor(TIER_DENIAL_ROUTE);
    render(<ContributionsScreen client={{ request: jest.fn() }} guard={denial.guard} />);
    expect(denial.navigate).not.toHaveBeenCalled();
  });
});

describe('AnnouncementsScreen offline tier filter', () => {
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
