/**
 * T016 [fail-first] useChangePassword: session retention.
 *
 * Scope: a successful password change keeps the existing session (no keystore
 * clear, no token overwrite, no client session mutation), a denial keeps it
 * too, and an authoritative 401 UNAUTHENTICATED only forwards expiry to the
 * shell. Local checks (required fields, confirmation match, new differs from
 * current) stop the request before it is sent, and a double tap sends once.
 *
 * Red proof: `../useChangePassword` does not exist until T034 lands.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS: no `any`.
 */

import { act, renderHook } from '@testing-library/react-native';

import { ROTATION_ROUTE } from '../../../../api/client';
import { clearSession, saveSession } from '../../../../security/CredentialStore';
import { CHANGE_PASSWORD_PATH, type PasswordRequest } from '../../api/passwordApi';
import { STEP_UP_PATH } from '../../api/stepUpApi';
import {
  PASSWORD_CHANGE_FAILED_MESSAGE,
  PASSWORD_ROTATION_MESSAGE,
  useChangePassword,
  type ChangePasswordValues,
  type UseChangePasswordResult,
} from '../useChangePassword';

jest.mock('../../../../security/CredentialStore', () => ({
  clearSession: jest.fn(),
  saveSession: jest.fn(),
  readSession: jest.fn(),
}));

const clearSessionMock = clearSession as unknown as jest.Mock;
const saveSessionMock = saveSession as unknown as jest.Mock;

const VALUES: ChangePasswordValues = {
  currentPassword: 'OldPass!23',
  newPassword: 'NewPass!45',
  confirmPassword: 'NewPass!45',
};

interface StubClient extends PasswordRequest {
  clearSession: jest.Mock;
  setSession: jest.Mock;
}

function stubClient(request: jest.Mock): StubClient {
  return { request, clearSession: jest.fn(), setSession: jest.fn() };
}

type HookResult = { current: UseChangePasswordResult };

/** Runs one submit inside act and returns its boolean outcome. */
async function submit(result: HookResult, values: ChangePasswordValues = VALUES): Promise<boolean> {
  let changed = false;
  await act(async () => {
    changed = await result.current.submit(values);
  });
  return changed;
}

function deferred(): { promise: Promise<unknown>; resolve: (value: unknown) => void } {
  let resolve: (value: unknown) => void = () => undefined;
  const promise = new Promise<unknown>((settle) => {
    resolve = settle;
  });
  return { promise, resolve };
}

function sentBody(request: jest.Mock, call = 0): Record<string, unknown> {
  return JSON.parse(String(request.mock.calls[call][1]?.body)) as Record<string, unknown>;
}

beforeEach(() => {
  jest.clearAllMocks();
});

describe('useChangePassword: success keeps the session', () => {
  it('posts the three contract fields and retains every stored token', async () => {
    const request = jest.fn().mockResolvedValue(undefined);
    const client = stubClient(request);
    const onChanged = jest.fn();
    const { result } = renderHook(() => useChangePassword({ client, onChanged }));

    expect(await submit(result)).toBe(true);

    expect(request).toHaveBeenCalledTimes(1);
    expect(request.mock.calls[0][0]).toBe(CHANGE_PASSWORD_PATH);
    expect(request.mock.calls[0][1]?.method).toBe('POST');
    expect(sentBody(request)).toEqual({
      currentPassword: VALUES.currentPassword,
      newPassword: VALUES.newPassword,
      confirmPassword: VALUES.confirmPassword,
    });
    expect(onChanged).toHaveBeenCalledTimes(1);
    expect(result.current.successMessage).not.toBeNull();
    // Session retention: nothing clears or rewrites the stored tokens.
    expect(clearSessionMock).not.toHaveBeenCalled();
    expect(saveSessionMock).not.toHaveBeenCalled();
    expect(client.clearSession).not.toHaveBeenCalled();
    expect(client.setSession).not.toHaveBeenCalled();
  });

  it('forwards a step-up token only when the caller supplies one', async () => {
    const request = jest.fn().mockResolvedValue(undefined);
    const { result } = renderHook(() =>
      useChangePassword({ client: stubClient(request), stepUpToken: 'step-up-1' }),
    );
    await submit(result);
    expect(sentBody(request).stepUpToken).toBe('step-up-1');
  });
});

describe('useChangePassword: failures keep the session', () => {
  it('shows the server message for a wrong current password and clears nothing', async () => {
    const request = jest.fn().mockRejectedValue({
      status: 401,
      error: 'Unauthorized',
      code: 'INVALID_CREDENTIALS',
      message: 'Invalid credentials',
      correlationId: 'corr-pwd-1',
    });
    const client = stubClient(request);
    const { result } = renderHook(() => useChangePassword({ client }));

    expect(await submit(result)).toBe(false);

    expect(result.current.errorMessage).toBe('Invalid credentials');
    expect(clearSessionMock).not.toHaveBeenCalled();
    expect(client.clearSession).not.toHaveBeenCalled();
  });

  it('forwards an authoritative session expiry without clearing tokens itself', async () => {
    const request = jest.fn().mockRejectedValue({
      status: 401,
      error: 'Unauthorized',
      code: 'UNAUTHENTICATED',
      message: 'Session is missing, invalid, or expired.',
      correlationId: 'corr-pwd-2',
    });
    const onSessionExpired = jest.fn();
    const client = stubClient(request);
    const { result } = renderHook(() => useChangePassword({ client, onSessionExpired }));

    await submit(result);

    expect(onSessionExpired).toHaveBeenCalledTimes(1);
    expect(clearSessionMock).not.toHaveBeenCalled();
    expect(client.clearSession).not.toHaveBeenCalled();
  });
});

describe('useChangePassword: local checks stop the request', () => {
  it('requires every field', async () => {
    const request = jest.fn();
    const { result } = renderHook(() => useChangePassword({ client: stubClient(request) }));
    await submit(result, { currentPassword: '', newPassword: '', confirmPassword: '' });
    expect(request).not.toHaveBeenCalled();
    expect(result.current.fieldErrors.currentPassword).toBeDefined();
    expect(result.current.fieldErrors.newPassword).toBeDefined();
    expect(result.current.fieldErrors.confirmPassword).toBeDefined();
  });

  it('rejects a confirmation that does not match', async () => {
    const request = jest.fn();
    const { result } = renderHook(() => useChangePassword({ client: stubClient(request) }));
    await submit(result, { ...VALUES, confirmPassword: 'Other!99' });
    expect(request).not.toHaveBeenCalled();
    expect(result.current.fieldErrors.confirmPassword).toBeDefined();
  });

  it('rejects a new password equal to the current one', async () => {
    const request = jest.fn();
    const { result } = renderHook(() => useChangePassword({ client: stubClient(request) }));
    const same = VALUES.currentPassword;
    await submit(result, { currentPassword: same, newPassword: same, confirmPassword: same });
    expect(request).not.toHaveBeenCalled();
    expect(result.current.fieldErrors.newPassword).toBeDefined();
  });
});

describe('useChangePassword: gate and fallback messages', () => {
  it('maps a rotation denial to the rotation message and forwards the route', async () => {
    const request = jest.fn().mockRejectedValue({
      status: 403,
      error: 'Forbidden',
      code: 'ROTATION_REQUIRED',
      message: 'Password rotation is required before continuing.',
    });
    const onRotationRequired = jest.fn();
    const { result } = renderHook(() =>
      useChangePassword({ client: stubClient(request), onRotationRequired }),
    );

    expect(await submit(result)).toBe(false);

    expect(result.current.errorMessage).toBe(PASSWORD_ROTATION_MESSAGE);
    expect(onRotationRequired).toHaveBeenCalledWith(ROTATION_ROUTE);
    expect(clearSessionMock).not.toHaveBeenCalled();
  });

  it('keeps the envelope message for an expiry with no callback', async () => {
    const request = jest.fn().mockRejectedValue({
      status: 401,
      error: 'Unauthorized',
      code: 'UNAUTHENTICATED',
      message: 'Session is missing, invalid, or expired.',
      correlationId: 'corr-pwd-3',
    });
    const { result } = renderHook(() => useChangePassword({ client: stubClient(request) }));
    await submit(result);
    expect(result.current.errorMessage).toBe('Session is missing, invalid, or expired.');
  });
});

const STEP_UP_DENIAL = {
  status: 403,
  error: 'Forbidden',
  code: 'STEP_UP_REQUIRED',
  message: 'Step-up confirmation is required.',
  correlationId: 'corr-step-1',
};

const WRONG_PASSWORD_DENIAL = {
  status: 401,
  error: 'Unauthorized',
  code: 'INVALID_CREDENTIALS',
  message: 'Invalid credentials',
  correlationId: 'corr-step-2',
};

/** Routes change-password and step-up paths to separate stubs. */
function stepUpClient(change: jest.Mock, minted: jest.Mock): StubClient {
  return stubClient(jest.fn((p: string, i?: unknown) => (p === STEP_UP_PATH ? minted : change)(p, i)));
}

describe('useChangePassword: step-up retry', () => {
  it('mints a token with the current password and retries once', async () => {
    const change = jest.fn().mockRejectedValueOnce(STEP_UP_DENIAL).mockResolvedValueOnce(undefined);
    const minted = jest.fn().mockResolvedValue({ stepUpToken: 'step-9', expiresIn: 300 });
    const client = stepUpClient(change, minted);
    const onChanged = jest.fn();
    const { result } = renderHook(() => useChangePassword({ client, onChanged }));
    expect(await submit(result)).toBe(true);
    expect(minted).toHaveBeenCalledTimes(1);
    expect(JSON.parse(String(minted.mock.calls[0][1]?.body))).toEqual({
      password: VALUES.currentPassword,
    });
    expect(change).toHaveBeenCalledTimes(2);
    expect(JSON.parse(String(change.mock.calls[1][1]?.body))).toEqual({
      ...VALUES,
      stepUpToken: 'step-9',
    });
    expect(onChanged).toHaveBeenCalledTimes(1);
    expect(result.current.successMessage).not.toBeNull();
    expect(clearSessionMock).not.toHaveBeenCalled();
    expect(saveSessionMock).not.toHaveBeenCalled();
  });
});

describe('useChangePassword: step-up failures', () => {
  it('surfaces the mint denial with no retry loop', async () => {
    const change = jest.fn().mockRejectedValue(STEP_UP_DENIAL);
    const minted = jest.fn().mockRejectedValue(WRONG_PASSWORD_DENIAL);
    const { result } = renderHook(() => useChangePassword({ client: stepUpClient(change, minted) }));
    expect(await submit(result)).toBe(false);
    expect(change).toHaveBeenCalledTimes(1);
    expect(minted).toHaveBeenCalledTimes(1);
    expect(result.current.errorMessage).toBe('Invalid credentials');
    expect(clearSessionMock).not.toHaveBeenCalled();
  });

  it('surfaces the retry denial with no further retries', async () => {
    const change = jest.fn().mockRejectedValueOnce(STEP_UP_DENIAL).mockRejectedValueOnce(WRONG_PASSWORD_DENIAL);
    const minted = jest.fn().mockResolvedValue({ stepUpToken: 'step-7', expiresIn: 300 });
    const { result } = renderHook(() => useChangePassword({ client: stepUpClient(change, minted) }));
    expect(await submit(result)).toBe(false);
    expect(change).toHaveBeenCalledTimes(2);
    expect(minted).toHaveBeenCalledTimes(1);
    expect(result.current.errorMessage).toBe('Invalid credentials');
    expect(clearSessionMock).not.toHaveBeenCalled();
  });

  it('does not step up for non-step-up denials', async () => {
    const change = jest.fn().mockRejectedValue(WRONG_PASSWORD_DENIAL);
    const minted = jest.fn();
    const { result } = renderHook(() => useChangePassword({ client: stepUpClient(change, minted) }));
    expect(await submit(result)).toBe(false);
    expect(change).toHaveBeenCalledTimes(1);
    expect(minted).not.toHaveBeenCalled();
  });
});

describe('useChangePassword: transport fallback', () => {
  it('falls back to the generic message for a transport failure', async () => {
    const request = jest.fn().mockRejectedValue(new Error('offline'));
    const { result } = renderHook(() => useChangePassword({ client: stubClient(request) }));
    await submit(result);
    expect(result.current.errorMessage).toBe(PASSWORD_CHANGE_FAILED_MESSAGE);
  });
});

describe('useChangePassword: reset', () => {
  it('clears the field errors and the outcome messages', async () => {
    const request = jest.fn();
    const { result } = renderHook(() => useChangePassword({ client: stubClient(request) }));
    await submit(result, { currentPassword: '', newPassword: '', confirmPassword: '' });
    expect(result.current.fieldErrors.currentPassword).toBeDefined();
    act(() => result.current.reset());
    expect(result.current.fieldErrors).toEqual({});
    expect(result.current.errorMessage).toBeNull();
    expect(result.current.successMessage).toBeNull();
  });
});

describe('useChangePassword: in-flight guard', () => {
  it('sends one request when submit is tapped twice', async () => {
    const pending = deferred();
    const request = jest.fn(() => pending.promise);
    const { result } = renderHook(() => useChangePassword({ client: stubClient(request) }));

    let first: Promise<boolean> = Promise.resolve(false);
    let second: Promise<boolean> = Promise.resolve(false);
    act(() => {
      first = result.current.submit(VALUES);
      second = result.current.submit(VALUES);
    });
    expect(result.current.submitting).toBe(true);
    expect(request).toHaveBeenCalledTimes(1);

    await act(async () => {
      pending.resolve(undefined);
      await first;
      await second;
    });
    expect(result.current.submitting).toBe(false);
  });
});
