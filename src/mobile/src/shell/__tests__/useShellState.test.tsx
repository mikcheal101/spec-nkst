/**
 * Shell-state session-reset tests:
 * - M1: a new auth session must not inherit the previous tier snapshot. A
 *   verified snapshot from the prior account is dropped (fail closed) before
 *   the fresh tier read resolves.
 * - Odin round 4: switching accounts drops the whole session-derived state
 *   (rotation gate, verification status, tier snapshot, sticky denial), so a
 *   first-login leader reaches sign-in instead of bouncing back to rotation,
 *   and a newly signed-in unverified account never inherits the verified gate.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import { act, renderHook, waitFor } from '@testing-library/react-native';

import type { ApiFetcher, ApiFetcherResponse } from '../../api/client';
import type { AuthSession } from '../../api/types';
import { clearSession, readSession } from '../../security/CredentialStore';
import { TIER_STATUS_PATH } from '../../security/tierSession';
import type { TierSnapshot } from '../../security/tierSession';
import { VERIFICATION_STATUS_PATH } from '../useMemberVerificationStatus';
import { ROTATION_ROUTE, SIGN_IN_ROUTE, STATUS_ROUTE } from '../routes';
import { useShellState } from '../useShellState';

jest.mock('expo-secure-store', () => ({
  getItemAsync: jest.fn(async () => null),
  setItemAsync: jest.fn(async () => undefined),
  deleteItemAsync: jest.fn(async () => undefined),
}));

jest.mock('../../security/CredentialStore', () => ({
  saveSession: jest.fn(async () => undefined),
  readSession: jest.fn(async () => null),
  clearSession: jest.fn(async () => undefined),
}));

const readSessionMock = readSession as unknown as jest.Mock;

function jwt(claims: Record<string, unknown>): string {
  const encode = (value: object): string =>
    Buffer.from(JSON.stringify(value)).toString('base64url');
  return `${encode({ alg: 'none' })}.${encode(claims)}.signature`;
}

function memberSession(): AuthSession {
  return {
    accessToken: jwt({ authorities: ['ROLE_MEMBER'], sub: 'member-1' }),
    refreshToken: 'refresh',
    rotationRequired: false,
    credentialState: 'ACTIVE',
  };
}

const PREVIOUS_VERIFIED: TierSnapshot = {
  tier: 'VERIFIED_COMMUNICANT',
  churchId: 'church-a',
  version: 3,
  suspended: false,
  revoked: false,
};

beforeEach(() => {
  readSessionMock.mockReset();
  readSessionMock.mockResolvedValue(null);
});

describe('useShellState tier snapshot reset (M1)', () => {
  it('drops the previous verified snapshot when another session signs in', async () => {
    let resolveTier: (value: ApiFetcherResponse) => void = () => undefined;
    const tierRead = new Promise<ApiFetcherResponse>((resolve) => {
      resolveTier = resolve;
    });
    const fetcher: ApiFetcher = jest.fn(async (url: string) =>
      url.endsWith(TIER_STATUS_PATH) ? tierRead : { status: 200, body: {} },
    );
    const { result } = renderHook(() => useShellState({ verificationStatus: 'verified', fetcher }));

    act(() => result.current.setTierSnapshot(PREVIOUS_VERIFIED));
    expect(result.current.canSeeContributionsTab).toBe(true);

    act(() => result.current.handleAuthSuccess(memberSession()));
    // Before the fresh read resolves the stale VERIFIED snapshot is gone and
    // the shell is back on its fail-closed GUEST default.
    expect(result.current.canSeeContributionsTab).toBe(false);
    expect(result.current.resolvedTierPrincipal).toEqual({ tier: 'GUEST', churchId: null });

    await waitFor(() => expect(fetcher).toHaveBeenCalled());
    await act(async () => {
      resolveTier({ status: 200, body: { tier: 'GUEST', churchId: 'church-a' } });
      await tierRead;
    });
    await waitFor(() => expect(result.current.resolvedTierPrincipal?.tier).toBe('GUEST'));
    expect(result.current.canSeeContributionsTab).toBe(false);
  });
});

const FIRST_LOGIN_LEADER = {
  accessToken: jwt({ authorities: ['ROLE_PASTOR'], sub: 'leader-1' }),
  refreshToken: 'leader-refresh',
  rotationRequired: true,
  credentialState: 'TEMPORARY' as const,
};

const STORED_MEMBER = {
  accessToken: jwt({ authorities: ['ROLE_MEMBER'], sub: 'member-1' }),
  refreshToken: 'refresh',
  rotationRequired: false,
  credentialState: 'ACTIVE' as const,
};

describe('useShellState rotation gate reset (Odin round 4)', () => {
  it('drops the rotation gate so a first-login leader reaches sign-in and can sign in again', async () => {
    readSessionMock.mockResolvedValueOnce(FIRST_LOGIN_LEADER);
    const fetcher: ApiFetcher = jest.fn(async () => ({ status: 200, body: {} }));
    const { result } = renderHook(() => useShellState({ fetcher }));

    await waitFor(() => expect(result.current.memberDenied).toBe(true));
    await waitFor(() => expect(result.current.currentRoute).toBe(ROTATION_ROUTE));

    await act(async () => {
      result.current.handleSwitchAccount();
    });
    await waitFor(() => expect(result.current.currentRoute).toBe(SIGN_IN_ROUTE));
    expect(result.current.securityState).toBeNull();
    // The rotation guard must not bounce sign-in back to rotation.
    expect(result.current.currentRoute).toBe(SIGN_IN_ROUTE);

    act(() => result.current.handleAuthSuccess(memberSession()));
    expect(result.current.currentRoute).toBe(STATUS_ROUTE);
  });
});

describe('useShellState sign-out failure (Odin round 5)', () => {
  it('does not open sign-in when the keystore clear keeps failing', async () => {
    const clearSessionMock = clearSession as unknown as jest.Mock;
    clearSessionMock.mockClear();
    clearSessionMock.mockRejectedValueOnce(new Error('keystore locked'));
    clearSessionMock.mockRejectedValueOnce(new Error('keystore locked'));
    const fetcher: ApiFetcher = jest.fn(async () => ({ status: 200, body: {} }));
    const { result } = renderHook(() => useShellState({ fetcher }));

    await act(async () => {
      result.current.handleSwitchAccount();
    });

    await waitFor(() => expect(clearSessionMock).toHaveBeenCalledTimes(2));
    expect(result.current.currentRoute).not.toBe(SIGN_IN_ROUTE);
  });
});

describe('useShellState verification reset (Odin round 4)', () => {
  it('re-reads verification status after switching from a verified to an unverified account', async () => {
    readSessionMock.mockResolvedValueOnce(STORED_MEMBER);
    let verificationBody: unknown = { status: 'verified', churchId: 'church-a' };
    const fetcher: ApiFetcher = jest.fn(async (url: string) => {
      if (url.endsWith(VERIFICATION_STATUS_PATH)) return { status: 200, body: verificationBody };
      if (url.endsWith(TIER_STATUS_PATH)) {
        return { status: 200, body: { tier: 'GUEST', churchId: 'church-a' } };
      }
      return { status: 200, body: {} };
    });
    const { result } = renderHook(() => useShellState({ fetcher }));

    await waitFor(() => expect(result.current.verificationStatus).toBe('verified'));

    verificationBody = { status: 'pending_verification', churchId: 'church-a' };
    await act(async () => {
      result.current.handleSwitchAccount();
    });
    await waitFor(() => expect(result.current.currentRoute).toBe(SIGN_IN_ROUTE));
    expect(result.current.verificationStatus).toBeNull();

    act(() => result.current.handleAuthSuccess(memberSession()));
    await waitFor(() => expect(result.current.verificationStatus).toBe('pending_verification'));
  });
});
