/**
 * Shell navigation handlers: verification-gated navigation, sign-in target,
 * onboarding routes, and fail-closed auth-success hydration.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import { act, renderHook, waitFor } from '@testing-library/react-native';

import type { ApiClient } from '../../api/client';
import type { AuthSession, SecurityState } from '../../api/types';
import { saveSession } from '../../security/CredentialStore';
import { refreshShellTier } from '../tierRefresh';
import {
  ONBOARDING_ROUTE,
  ROTATION_ROUTE,
  SIGN_IN_ROUTE,
  STATUS_ROUTE,
  TIER_DENIAL_ROUTE,
} from '../routes';
import { useShellHandlers } from '../useShellHandlers';

jest.mock('../../security/CredentialStore', () => ({ saveSession: jest.fn() }));
jest.mock('../tierRefresh', () => ({ refreshShellTier: jest.fn() }));

const saveSessionMock = saveSession as unknown as jest.Mock;
const refreshTierMock = refreshShellTier as unknown as jest.Mock;

type HandlerArgs = Parameters<typeof useShellHandlers>[0];

function client(): ApiClient {
  return { setSession: jest.fn() } as unknown as ApiClient;
}

function securityState(overrides: Partial<SecurityState> = {}): SecurityState {
  return {
    mustChangePassword: false,
    onboardingRequired: true,
    onboardingMissing: [],
    credentialState: 'ACTIVE',
    credentialEpoch: 0,
    ...overrides,
  };
}

function session(overrides: Partial<AuthSession> = {}): AuthSession {
  return {
    accessToken: 'access',
    refreshToken: 'refresh',
    rotationRequired: false,
    credentialState: 'ACTIVE',
    ...overrides,
  };
}

function setup(overrides: Partial<HandlerArgs> = {}): {
  args: HandlerArgs;
  result: { current: ReturnType<typeof useShellHandlers> };
} {
  const args: HandlerArgs = {
    verificationStatus: 'verified',
    setCurrentRoute: jest.fn(),
    apiClient: client(),
    setSecurityState: jest.fn(),
    setTierSnapshot: jest.fn(),
    beginTierRead: jest.fn(() => () => false),
    setMemberDenied: jest.fn(),
    clearExpiry: jest.fn(),
    signOut: jest.fn(async () => true),
    ...overrides,
  };
  const { result } = renderHook(() => useShellHandlers(args));
  return { args, result };
}

beforeEach(() => {
  jest.clearAllMocks();
  saveSessionMock.mockResolvedValue(undefined);
});

describe('useShellHandlers navigation', () => {
  it('navigates a verified shell to the requested route', () => {
    const { args, result } = setup();
    result.current.handleNavPress('/announcements');
    expect(args.setCurrentRoute).toHaveBeenCalledWith('/announcements');
  });

  it('bounces a gated shell to the status route', () => {
    const { args, result } = setup({ verificationStatus: null });
    result.current.handleNavPress('/restricted/contributions');
    expect(args.setCurrentRoute).toHaveBeenCalledWith(STATUS_ROUTE);
  });

  it('routes a tier denial retry back to status', () => {
    const { args, result } = setup();
    result.current.handleTierDenialRetry();
    expect(args.setCurrentRoute).toHaveBeenCalledWith(STATUS_ROUTE);
  });

  it('defaults sign-in to the sign-in route when no callback exists', () => {
    const { args, result } = setup();
    result.current.handleSignIn();
    expect(args.setCurrentRoute).toHaveBeenCalledWith(SIGN_IN_ROUTE);
  });

  it('delegates sign-in to the injected callback instead', () => {
    const onSignIn = jest.fn();
    const { args, result } = setup({ onSignIn });
    result.current.handleSignIn();
    expect(onSignIn).toHaveBeenCalledTimes(1);
    expect(args.setCurrentRoute).not.toHaveBeenCalled();
  });
});

describe('useShellHandlers switch account', () => {
  it('signs out before routing to the sign-in screen', async () => {
    const signOut = jest.fn(async () => true);
    const { args, result } = setup({ signOut });
    act(() => result.current.handleSwitchAccount());
    await waitFor(() => expect(args.setCurrentRoute).toHaveBeenCalledWith(SIGN_IN_ROUTE));
    expect(signOut).toHaveBeenCalledTimes(1);
  });

  it('stays put when the keystore clear fails so the switch is not implied', async () => {
    const signOut = jest.fn(async () => false);
    const { args, result } = setup({ signOut });
    await act(async () => {
      result.current.handleSwitchAccount();
    });
    expect(signOut).toHaveBeenCalledTimes(1);
    expect(args.setCurrentRoute).not.toHaveBeenCalled();
    expect(result.current.switchAccountFailed).toBe(true);
  });

  it('clears the failure feedback and navigates when the retry succeeds', async () => {
    const signOut = jest
      .fn<Promise<boolean>, []>()
      .mockResolvedValueOnce(false)
      .mockResolvedValueOnce(true);
    const { args, result } = setup({ signOut });
    await act(async () => {
      result.current.handleSwitchAccount();
    });
    expect(result.current.switchAccountFailed).toBe(true);

    await act(async () => {
      result.current.handleSwitchAccount();
    });
    expect(result.current.switchAccountFailed).toBe(false);
    expect(args.setCurrentRoute).toHaveBeenCalledWith(SIGN_IN_ROUTE);
  });
});

describe('useShellHandlers switch account in-flight guard', () => {
  it('ignores a second tap while the first switch is still in flight', async () => {
    let resolveFirst: (cleared: boolean) => void = () => undefined;
    const signOut = jest.fn(
      () =>
        new Promise<boolean>((resolve) => {
          resolveFirst = resolve;
        }),
    );
    const { args, result } = setup({ signOut });
    act(() => result.current.handleSwitchAccount());
    act(() => result.current.handleSwitchAccount());
    expect(signOut).toHaveBeenCalledTimes(1);

    await act(async () => {
      resolveFirst(true);
    });
    expect(args.setCurrentRoute).toHaveBeenCalledWith(SIGN_IN_ROUTE);
    expect(result.current.switchAccountFailed).toBe(false);
  });
});

describe('useShellHandlers switch account rejection', () => {
  it('reports the failure, releases the guard, and allows a retry', async () => {
    const signOut = jest.fn<Promise<boolean>, []>().mockRejectedValueOnce(new Error('boom'));
    const { args, result } = setup({ signOut });
    await act(async () => {
      result.current.handleSwitchAccount();
    });
    expect(result.current.switchAccountFailed).toBe(true);
    signOut.mockResolvedValueOnce(true);
    await act(async () => {
      result.current.handleSwitchAccount();
    });
    expect(signOut).toHaveBeenCalledTimes(2);
    expect(args.setCurrentRoute).toHaveBeenCalledWith(SIGN_IN_ROUTE);
  });
});

describe('useShellHandlers onboarding intents', () => {
  it('routes onboarding and resubmit intents to the onboarding screen', () => {
    const { args, result } = setup();
    result.current.handleStartOnboarding();
    result.current.handleResubmit();
    expect((args.setCurrentRoute as jest.Mock).mock.calls).toEqual([
      [ONBOARDING_ROUTE],
      [ONBOARDING_ROUTE],
    ]);
  });
});

describe('useShellHandlers auth success routing', () => {
  it('hydrates and gates a rotation-required session without a tier read', () => {
    const { args, result } = setup();
    const next = session({
      rotationRequired: true,
      credentialState: 'TEMPORARY',
      securityState: securityState({ mustChangePassword: true, onboardingMissing: ['PASSWORD'] }),
    });
    act(() => result.current.handleAuthSuccess(next));
    expect(args.apiClient.setSession).toHaveBeenCalledWith(next);
    expect(saveSessionMock).toHaveBeenCalledWith({
      accessToken: 'access',
      refreshToken: 'refresh',
      rotationRequired: true,
      credentialState: 'TEMPORARY',
    });
    expect(args.setSecurityState).toHaveBeenCalledWith(next.securityState);
    expect(args.setCurrentRoute).toHaveBeenCalledWith(ROTATION_ROUTE);
    expect(args.clearExpiry).toHaveBeenCalledTimes(1);
    expect(refreshTierMock).not.toHaveBeenCalled();
  });
});

describe('useShellHandlers tier refresh', () => {
  it('lands a post-rotation session missing PROFILE on onboarding and refreshes the tier', () => {
    const { args, result } = setup();
    const next = session({ securityState: securityState({ onboardingMissing: ['PROFILE'] }) });
    act(() => result.current.handleAuthSuccess(next));
    expect(args.setCurrentRoute).toHaveBeenCalledWith(ONBOARDING_ROUTE);
    expect(refreshTierMock).toHaveBeenCalledTimes(1);
    const [clientArg, snapshotArg, onRevoked] = refreshTierMock.mock.calls[0];
    expect(clientArg).toBe(args.apiClient);
    expect(snapshotArg).toBe(args.setTierSnapshot);
    onRevoked();
    expect(args.setCurrentRoute).toHaveBeenLastCalledWith(TIER_DENIAL_ROUTE);
  });

  it('lands a complete post-rotation session on status', () => {
    const { args, result } = setup();
    act(() => result.current.handleAuthSuccess(session()));
    expect(args.setCurrentRoute).toHaveBeenCalledWith(STATUS_ROUTE);
    expect(refreshTierMock).toHaveBeenCalledTimes(1);
  });
});

describe('useShellHandlers fallback security state', () => {
  it('builds a fail-closed security state when the session carries none', () => {
    const { args, result } = setup();
    act(() =>
      result.current.handleAuthSuccess(session({ rotationRequired: true, credentialState: 'TEMPORARY' })),
    );
    expect(args.setSecurityState).toHaveBeenCalledWith({
      mustChangePassword: true,
      onboardingRequired: true,
      onboardingMissing: ['PASSWORD'],
      credentialState: 'TEMPORARY',
      credentialEpoch: 0,
    });
  });

  it('keeps navigating when persisting the session fails', () => {
    saveSessionMock.mockRejectedValueOnce(new Error('keystore unavailable'));
    const { args, result } = setup();
    act(() => result.current.handleAuthSuccess(session()));
    expect(args.setCurrentRoute).toHaveBeenCalledWith(STATUS_ROUTE);
  });
});
