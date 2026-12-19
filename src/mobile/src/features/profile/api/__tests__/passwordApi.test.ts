/**
 * T033 password adapter: POST `/api/v1/profile/change-password`, exact
 * contract serialization, optional step-up token, and denial passthrough.
 *
 * Runner: Jest with a stubbed `ApiClient.request`. Strict TS: no `any`.
 */

import {
  CHANGE_PASSWORD_PATH,
  changePassword,
  changePasswordBodyOf,
  changePasswordWithStepUp,
  isStepUpRequiredError,
  type ChangePasswordRequest,
  type PasswordRequest,
} from '../passwordApi';
import { STEP_UP_PATH } from '../stepUpApi';

const REQUEST: ChangePasswordRequest = {
  currentPassword: 'OldPass!23',
  newPassword: 'NewPass!45',
  confirmPassword: 'NewPass!45',
};

function transport(request: jest.Mock): PasswordRequest {
  return { request } as unknown as PasswordRequest;
}

describe('changePasswordBodyOf', () => {
  it('copies exactly the contract fields', () => {
    expect(changePasswordBodyOf(REQUEST)).toEqual(REQUEST);
  });

  it('appends a step-up token only when it is non-empty', () => {
    expect(changePasswordBodyOf(REQUEST, '')).toEqual(REQUEST);
    expect(changePasswordBodyOf(REQUEST, 'step-2')).toEqual({ ...REQUEST, stepUpToken: 'step-2' });
  });
});

describe('changePassword', () => {
  it('posts the contract body to the default path with JSON headers', async () => {
    const request = jest.fn().mockResolvedValue(undefined);
    await changePassword(transport(request), REQUEST);
    expect(request).toHaveBeenCalledTimes(1);
    const [path, init] = request.mock.calls[0];
    expect(path).toBe(CHANGE_PASSWORD_PATH);
    expect(init.method).toBe('POST');
    expect(init.headers).toEqual({ 'Content-Type': 'application/json' });
    expect(JSON.parse(String(init.body))).toEqual(REQUEST);
  });

  it('forwards a supplied step-up token in the body', async () => {
    const request = jest.fn().mockResolvedValue(undefined);
    await changePassword(transport(request), REQUEST, { stepUpToken: 'step-1' });
    expect(JSON.parse(String(request.mock.calls[0][1].body))).toEqual({
      ...REQUEST,
      stepUpToken: 'step-1',
    });
  });

  it('honours a path override', async () => {
    const request = jest.fn().mockResolvedValue(undefined);
    await changePassword(transport(request), REQUEST, { path: '/v2/change-password' });
    expect(request.mock.calls[0][0]).toBe('/v2/change-password');
  });

  it('propagates a denial envelope unchanged', async () => {
    const envelope = { status: 401, code: 'INVALID_CREDENTIALS', message: 'Invalid credentials' };
    const request = jest.fn().mockRejectedValue(envelope);
    await expect(changePassword(transport(request), REQUEST)).rejects.toBe(envelope);
  });
});

describe('isStepUpRequiredError', () => {
  it('matches only 403 with the STEP_UP_REQUIRED code', async () => {
    const denial = { status: 403, code: 'STEP_UP_REQUIRED', message: 'Step-up required.' };
    expect(isStepUpRequiredError(denial)).toBe(true);
    expect(isStepUpRequiredError({ ...denial, status: 401 })).toBe(false);
    expect(isStepUpRequiredError({ ...denial, code: 'ROTATION_REQUIRED' })).toBe(false);
    expect(isStepUpRequiredError(null)).toBe(false);
  });
});

const STEP_UP_DENIAL = { status: 403, code: 'STEP_UP_REQUIRED', message: 'Step-up required.' };

/** Routes change-password and step-up paths to separate stubs. */
function routed(change: jest.Mock, minted: jest.Mock): PasswordRequest {
  const request = jest.fn((path: string, init?: unknown) =>
    (path === STEP_UP_PATH ? minted : change)(path, init),
  );
  return transport(request);
}

describe('changePasswordWithStepUp', () => {
  it('sends one change when no step-up is required', async () => {
    const change = jest.fn().mockResolvedValue(undefined);
    const minted = jest.fn();
    await changePasswordWithStepUp(routed(change, minted), REQUEST);
    expect(change).toHaveBeenCalledTimes(1);
    expect(minted).not.toHaveBeenCalled();
  });

  it('mints with the current password and retries once with the token', async () => {
    const change = jest.fn().mockRejectedValueOnce(STEP_UP_DENIAL).mockResolvedValueOnce(undefined);
    const minted = jest.fn().mockResolvedValue({ stepUpToken: 'step-9', expiresIn: 300 });
    await changePasswordWithStepUp(routed(change, minted), REQUEST);
    expect(minted).toHaveBeenCalledTimes(1);
    expect(JSON.parse(String(minted.mock.calls[0][1]?.body))).toEqual({
      password: REQUEST.currentPassword,
    });
    expect(change).toHaveBeenCalledTimes(2);
    expect(JSON.parse(String(change.mock.calls[1][1]?.body))).toEqual({
      ...REQUEST,
      stepUpToken: 'step-9',
    });
  });

  it('throws the mint denial with no retry loop', async () => {
    const denial = { status: 401, code: 'INVALID_CREDENTIALS', message: 'Invalid credentials' };
    const change = jest.fn().mockRejectedValue(STEP_UP_DENIAL);
    const minted = jest.fn().mockRejectedValue(denial);
    await expect(changePasswordWithStepUp(routed(change, minted), REQUEST)).rejects.toBe(denial);
    expect(change).toHaveBeenCalledTimes(1);
    expect(minted).toHaveBeenCalledTimes(1);
  });
});

describe('changePasswordWithStepUp retry denial', () => {
  it('throws the retry denial with no further retries', async () => {
    const denial = { status: 401, code: 'INVALID_CREDENTIALS', message: 'Invalid credentials' };
    const change = jest.fn().mockRejectedValueOnce(STEP_UP_DENIAL).mockRejectedValueOnce(denial);
    const minted = jest.fn().mockResolvedValue({ stepUpToken: 'step-7', expiresIn: 300 });
    await expect(changePasswordWithStepUp(routed(change, minted), REQUEST)).rejects.toBe(denial);
    expect(change).toHaveBeenCalledTimes(2);
    expect(minted).toHaveBeenCalledTimes(1);
  });
});
