/**
 * stepUpApi: POST /api/v1/auth/step-up mints a one-time step-up token.
 * The password is sent only in the request body and never logged/stored.
 */
import {
  STEP_UP_PATH,
  stepUp,
  stepUpBodyOf,
  parseStepUpResult,
  type StepUpRequest,
} from '../stepUpApi';

function transport(request: jest.Mock): StepUpRequest {
  return { request } as unknown as StepUpRequest;
}

describe('stepUpBodyOf', () => {
  it('copies only the password field', () => {
    expect(stepUpBodyOf({ password: 'OldPass!23' })).toEqual({ password: 'OldPass!23' });
  });
});

describe('parseStepUpResult', () => {
  it('accepts a token with numeric expiresIn', () => {
    expect(parseStepUpResult({ stepUpToken: 'tok-1', expiresIn: 300 })).toEqual({
      stepUpToken: 'tok-1',
      expiresIn: 300,
    });
  });

  it('rejects missing or empty token', () => {
    expect(parseStepUpResult({ expiresIn: 300 })).toBeNull();
    expect(parseStepUpResult({ stepUpToken: '', expiresIn: 300 })).toBeNull();
    expect(parseStepUpResult(null)).toBeNull();
  });

  it('rejects a missing or non-positive expiry', () => {
    expect(parseStepUpResult({ stepUpToken: 'tok-1' })).toBeNull();
    expect(parseStepUpResult({ stepUpToken: 'tok-1', expiresIn: 0 })).toBeNull();
    expect(parseStepUpResult({ stepUpToken: 'tok-1', expiresIn: 'soon' })).toBeNull();
  });
});

describe('stepUp', () => {
  it('posts the password to the default path and returns the token', async () => {
    const request = jest.fn().mockResolvedValue({ stepUpToken: 'tok-2', expiresIn: 120 });
    const result = await stepUp(transport(request), { password: 'OldPass!23' });
    expect(request).toHaveBeenCalledTimes(1);
    const [path, init] = request.mock.calls[0];
    expect(path).toBe(STEP_UP_PATH);
    expect(init.method).toBe('POST');
    expect(init.headers).toEqual({ 'Content-Type': 'application/json' });
    expect(JSON.parse(String(init.body))).toEqual({ password: 'OldPass!23' });
    expect(result).toEqual({ stepUpToken: 'tok-2', expiresIn: 120 });
  });

  it('fails closed on an unreadable body', async () => {
    const request = jest.fn().mockResolvedValue({ ok: true });
    await expect(stepUp(transport(request), { password: 'OldPass!23' })).rejects.toThrow(
      'Step-up confirmation could not be completed. Try again.',
    );
  });

  it('propagates denial envelopes unchanged', async () => {
    const envelope = { status: 401, code: 'INVALID_CREDENTIALS', message: 'Invalid credentials' };
    const request = jest.fn().mockRejectedValue(envelope);
    await expect(stepUp(transport(request), { password: 'OldPass!23' })).rejects.toBe(envelope);
  });
});
