/**
 * T112 member shell wiring (028-platform-stabilization US4): the member
 * route mounts the composed member experience. `MainShell` renders
 * `MemberNavigator` with a `renderTab` slot backed by the three feature
 * entry points (profile barrel, announcements, contributions) while
 * guest/legacy routes keep the legacy bar and screens.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import { fireEvent, render, screen } from '@testing-library/react-native';

import type { ApiClient } from '../api/client';
import type { TierPrincipal } from '../security/tierGuard';
import { MainShell } from '../shell/ShellViews';
import type { ShellState } from '../shell/useShellState';

jest.mock('react-native-safe-area-context', () => ({
  SafeAreaProvider: ({ children }: { children: unknown }) => children,
  SafeAreaView: ({ children }: { children: unknown }) => children,
}));

function client(): ApiClient {
  return { request: jest.fn() } as unknown as ApiClient;
}

const STANDARD_MEMBER: TierPrincipal = { tier: 'STANDARD_MEMBER', churchId: 'church-a' };

function baseClients(): Pick<ShellState, 'apiClient' | 'signInClient'> {
  return { apiClient: client(), signInClient: client() };
}

function baseHandlers(): Pick<
  ShellState,
  | 'setCurrentRoute'
  | 'setTierSnapshot'
  | 'beginTierRead'
  | 'handleNavPress'
  | 'handleTierDenialRetry'
  | 'handleSwitchAccount'
  | 'switchAccountFailed'
  | 'handleSignIn'
  | 'handleAuthSuccess'
  | 'handleStartOnboarding'
  | 'handleResubmit'
> {
  return {
    setCurrentRoute: jest.fn(),
    setTierSnapshot: jest.fn(),
    beginTierRead: jest.fn(() => () => false),
    handleNavPress: jest.fn(),
    handleTierDenialRetry: jest.fn(),
    handleSwitchAccount: jest.fn(),
    switchAccountFailed: false,
    handleSignIn: jest.fn(),
    handleAuthSuccess: jest.fn(),
    handleStartOnboarding: jest.fn(),
    handleResubmit: jest.fn(),
  };
}

function shell(overrides: Partial<ShellState> = {}): ShellState {
  return {
    verificationStatus: 'verified',
    currentRoute: '/announcements',
    sessionExpired: false,
    securityState: null,
    memberDenied: false,
    tierSnapshot: undefined,
    resolvedTierPrincipal: { tier: 'GUEST', churchId: null },
    visibleTier: 'GUEST',
    canSeeContributionsTab: false,
    ...baseClients(),
    ...baseHandlers(),
    ...overrides,
  };
}

describe('member shell wiring: tab content (T112)', () => {
  it('mounts MemberNavigator with the live announcements tab on the announcements route', async () => {
    render(<MainShell shell={shell()} />);
    expect(screen.getByTestId('member-tab-bar')).toBeTruthy();
    expect(screen.queryByTestId('bottom-tab-bar')).toBeNull();
    expect(screen.getByTestId('announcements-loading')).toBeTruthy();
    expect(await screen.findByTestId('announcements-empty')).toBeTruthy();
  });

  it('mounts verification branches plus the profile editor on the status tab when verified', () => {
    render(<MainShell shell={shell({ currentRoute: '/status' })} />);
    expect(screen.getByTestId('member-tab-bar')).toBeTruthy();
    expect(screen.getByTestId('status-scroll')).toBeTruthy();
    expect(screen.getByTestId('verified-access')).toBeTruthy();
    expect(screen.getByTestId('profile-phone-input')).toBeTruthy();
    expect(screen.getByTestId('profile-save')).toBeTruthy();
  });

});

describe('member shell wiring: verified status tab (T112)', () => {
  it('keeps the profile editor hidden until the member is verified', () => {
    render(
      <MainShell
        shell={shell({ currentRoute: '/status', verificationStatus: 'pending_verification' })}
      />,
    );
    expect(screen.getByTestId('status-scroll')).toBeTruthy();
    expect(screen.queryByTestId('profile-phone-input')).toBeNull();
  });

  it('mounts the feature contributions screen on the restricted route when verified', async () => {
    render(
      <MainShell
        shell={shell({
          currentRoute: '/restricted/contributions',
          resolvedTierPrincipal: STANDARD_MEMBER,
          canSeeContributionsTab: true,
        })}
      />,
    );
    expect(screen.getByTestId('member-tab-bar')).toBeTruthy();
    expect(screen.getByTestId('nav-contributions')).toBeTruthy();
    expect(await screen.findByTestId('contributions-screen')).toBeTruthy();
  });

});

describe('member shell wiring: guest routes and navigation (T112)', () => {
  it('keeps guest routes on the legacy bar and screens', () => {
    render(<MainShell shell={shell({ currentRoute: '/sign-in', verificationStatus: null })} />);
    expect(screen.queryByTestId('member-tab-bar')).toBeNull();
    expect(screen.getByTestId('bottom-tab-bar')).toBeTruthy();
    expect(screen.getByTestId('signin-username')).toBeTruthy();
  });

  it('navigates member tabs through the shell route', () => {
    const setCurrentRoute = jest.fn();
    render(
      <MainShell shell={shell({ currentRoute: '/status', setCurrentRoute })} />,
    );
    fireEvent.press(screen.getByTestId('nav-announcements'));
    expect(setCurrentRoute).toHaveBeenCalledWith('/announcements');
  });
});
