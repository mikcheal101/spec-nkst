/**
 * RouteContent mapping: announcements and tier-denial branches, the
 * fail-closed restricted redirect, and the status fallback.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import { fireEvent, render, screen } from '@testing-library/react-native';

import type { ApiClient } from '../../api/client';
import { TIER_DENIAL_ROUTE } from '../../security/tierGuard';
import { RouteContent } from '../RouteContent';
import { ANNOUNCEMENTS_ROUTE, STATUS_ROUTE } from '../routes';
import type { ShellState } from '../useShellState';

function client(): ApiClient {
  return { request: jest.fn() } as unknown as ApiClient;
}

function shell(overrides: Partial<ShellState> = {}): ShellState {
  return {
    verificationStatus: 'verified',
    currentRoute: ANNOUNCEMENTS_ROUTE,
    setCurrentRoute: jest.fn(),
    sessionExpired: false,
    apiClient: client(),
    signInClient: client(),
    securityState: null,
    memberDenied: false,
    tierSnapshot: undefined,
    setTierSnapshot: jest.fn(),
    beginTierRead: jest.fn(() => () => false),
    resolvedTierPrincipal: { tier: 'GUEST', churchId: null },
    visibleTier: 'GUEST',
    canSeeContributionsTab: false,
    handleNavPress: jest.fn(),
    handleTierDenialRetry: jest.fn(),
    handleSwitchAccount: jest.fn(),
    switchAccountFailed: false,
    handleSignIn: jest.fn(),
    handleAuthSuccess: jest.fn(),
    handleStartOnboarding: jest.fn(),
    handleResubmit: jest.fn(),
    ...overrides,
  };
}

describe('RouteContent', () => {
  it('renders the live scoped feed for the announcements route', async () => {
    render(<RouteContent shell={shell()} />);
    expect(screen.getByTestId('announcements-loading')).toBeTruthy();
    expect(await screen.findByTestId('announcements-empty')).toBeTruthy();
  });

  it('renders the denial view and retries from the tier-denial route', () => {
    const handleTierDenialRetry = jest.fn();
    render(
      <RouteContent shell={shell({ currentRoute: TIER_DENIAL_ROUTE, handleTierDenialRetry })} />,
    );
    expect(screen.getByTestId('announcements-denial')).toBeTruthy();
    fireEvent.press(screen.getByTestId('denial-retry-button'));
    expect(handleTierDenialRetry).toHaveBeenCalledTimes(1);
  });

  it('keeps a restricted route on status until the member is verified', () => {
    render(
      <RouteContent
        shell={shell({
          currentRoute: '/restricted/contributions',
          verificationStatus: 'pending_verification',
        })}
      />,
    );
    expect(screen.getByTestId('status-scroll')).toBeTruthy();
  });

  it('falls back to the status screen for the status route', () => {
    render(<RouteContent shell={shell({ currentRoute: STATUS_ROUTE })} />);
    expect(screen.getByTestId('status-scroll')).toBeTruthy();
  });
});

describe('RouteContent denial exit', () => {
  it('offers the switch-account exit on a sticky member denial', () => {
    const handleSwitchAccount = jest.fn();
    render(
      <RouteContent
        shell={shell({
          currentRoute: TIER_DENIAL_ROUTE,
          memberDenied: true,
          handleSwitchAccount,
        })}
      />,
    );
    expect(screen.getByTestId('announcements-denial')).toBeTruthy();
    fireEvent.press(screen.getByTestId('denial-switch-account-button'));
    expect(handleSwitchAccount).toHaveBeenCalledTimes(1);
  });
});

describe('RouteContent denial feedback', () => {
  it('shows feedback when the switch-account clear failed', () => {
    render(
      <RouteContent
        shell={shell({
          currentRoute: TIER_DENIAL_ROUTE,
          memberDenied: true,
          switchAccountFailed: true,
        })}
      />,
    );
    expect(screen.getByTestId('denial-switch-account-error')).toBeTruthy();
    expect(screen.getByText(/Could not sign out/)).toBeTruthy();
  });

  it('hides the clear-failure feedback by default', () => {
    render(
      <RouteContent shell={shell({ currentRoute: TIER_DENIAL_ROUTE, memberDenied: true })} />,
    );
    expect(screen.queryByTestId('denial-switch-account-error')).toBeNull();
  });
});
