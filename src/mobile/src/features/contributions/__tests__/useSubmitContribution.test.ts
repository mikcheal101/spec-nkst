/**
 * T048 [fail-first] useSubmitContribution: double-tap protection.
 *
 * Scope: two rapid taps produce exactly one POST, the in-flight attempt keeps
 * one idempotency key, a denial keeps the key for retry, a success rotates it,
 * reset clears the surface, and a late response after unmount is dropped.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS: no `any`.
 */

import { act, renderHook } from '@testing-library/react-native';

import type { ContributionTransport } from '../api/contributionsApi';
import type { ContributionDraftInput } from '../api/contributionTypes';
import { useSubmitContribution } from '../hooks/useSubmitContribution';

const INPUT: ContributionDraftInput = {
  categoryId: '7',
  amountMinor: 1250,
  currency: 'NGN',
  channel: 'PAYSTACK_CHECKOUT',
};

const KEY_A = 'idem-key-00000000000a';
const KEY_B = 'idem-key-00000000000b';

function contributionBody(): Record<string, unknown> {
  return {
    id: 42,
    categoryId: 7,
    amountMinor: 1250,
    currency: 'NGN',
    status: 'SETTLED',
    channel: 'PAYSTACK_CHECKOUT',
    gatewayReference: 'gw-1',
    createdAt: '2026-01-01T00:00:00Z',
  };
}

function transportWith(request: jest.Mock): ContributionTransport {
  return { request } as unknown as ContributionTransport;
}

/** The idempotency key travels in the header, never the body. */
function sentKey(request: jest.Mock, call: number): unknown {
  return request.mock.calls[call][1]?.headers?.['Idempotency-Key'];
}

function deferred(): { promise: Promise<unknown>; resolve: (value: unknown) => void } {
  let resolve: (value: unknown) => void = () => undefined;
  const promise = new Promise<unknown>((settle) => {
    resolve = settle;
  });
  return { promise, resolve };
}

describe('useSubmitContribution double-tap', () => {
  it('sends one request when submit is tapped twice while in flight', async () => {
    const pending = deferred();
    const request = jest.fn(() => pending.promise);
    const { result } = renderHook(() =>
      useSubmitContribution({ client: transportWith(request), createKey: () => KEY_A }),
    );
    let first: Promise<unknown> = Promise.resolve(null);
    let second: Promise<unknown> = Promise.resolve(null);
    act(() => {
      first = result.current.submit(INPUT);
      second = result.current.submit(INPUT);
    });
    expect(result.current.submitting).toBe(true);
    expect(request).toHaveBeenCalledTimes(1);
    await act(async () => {
      pending.resolve(contributionBody());
      await first;
      await second;
    });
    expect(await second).toBeNull();
    expect(result.current.phase).toBe('settled');
    expect(result.current.contribution?.id).toBe('42');
    expect(result.current.submitting).toBe(false);
  });
});

describe('useSubmitContribution idempotency', () => {
  it('keeps the same key after a denial so a retry replays it', async () => {
    const request = jest
      .fn()
      .mockRejectedValueOnce({ status: 403, code: 'AUTHZ_FORBIDDEN', message: 'Access denied' })
      .mockResolvedValueOnce(contributionBody());
    const createKey = jest.fn(() => KEY_A);
    const { result } = renderHook(() =>
      useSubmitContribution({ client: transportWith(request), createKey }),
    );
    await act(async () => {
      await result.current.submit(INPUT);
    });
    expect(result.current.phase).toBe('error');
    expect(result.current.error).toContain('AUTHZ_FORBIDDEN');
    await act(async () => {
      await result.current.submit(INPUT);
    });
    expect(request).toHaveBeenCalledTimes(2);
    expect(sentKey(request, 0)).toBe(KEY_A);
    expect(sentKey(request, 1)).toBe(KEY_A);
    expect(createKey).toHaveBeenCalledTimes(1);
    expect(result.current.phase).toBe('settled');
  });
});

describe('useSubmitContribution key rotation', () => {
  it('rotates the key after a settled contribution', async () => {
    const request = jest.fn().mockResolvedValue(contributionBody());
    const createKey = jest.fn().mockReturnValueOnce(KEY_A).mockReturnValueOnce(KEY_B);
    const { result } = renderHook(() =>
      useSubmitContribution({ client: transportWith(request), createKey }),
    );
    await act(async () => {
      await result.current.submit(INPUT);
    });
    await act(async () => {
      await result.current.submit(INPUT);
    });
    expect(sentKey(request, 0)).toBe(KEY_A);
    expect(sentKey(request, 1)).toBe(KEY_B);
  });
});

describe('useSubmitContribution transport loss', () => {
  it('reports an offline loss and allows a retry', async () => {
    const request = jest
      .fn()
      .mockRejectedValueOnce(new Error('socket closed'))
      .mockResolvedValueOnce(contributionBody());
    const { result } = renderHook(() =>
      useSubmitContribution({ client: transportWith(request), createKey: () => KEY_A }),
    );
    await act(async () => {
      await result.current.submit(INPUT);
    });
    expect(result.current.phase).toBe('error');
    expect(result.current.error).toContain('Network unavailable');
    await act(async () => {
      await result.current.submit(INPUT);
    });
    expect(result.current.phase).toBe('settled');
  });
});

describe('useSubmitContribution reset', () => {
  it('clears every field', async () => {
    const request = jest.fn().mockResolvedValue(contributionBody());
    const { result } = renderHook(() =>
      useSubmitContribution({ client: transportWith(request), createKey: () => KEY_A }),
    );
    await act(async () => {
      await result.current.submit(INPUT);
    });
    act(() => {
      result.current.reset();
    });
    expect(result.current.phase).toBe('idle');
    expect(result.current.error).toBeNull();
    expect(result.current.contribution).toBeNull();
  });
});

describe('useSubmitContribution unmount', () => {
  it('drops a late response', async () => {
    const pending = deferred();
    const request = jest.fn(() => pending.promise);
    const { result, unmount } = renderHook(() =>
      useSubmitContribution({ client: transportWith(request), createKey: () => KEY_A }),
    );
    act(() => {
      void result.current.submit(INPUT);
    });
    unmount();
    await act(async () => {
      pending.resolve(contributionBody());
      await pending.promise;
    });
    expect(request).toHaveBeenCalledTimes(1);
  });
});

describe('useSubmitContribution payload binding', () => {
  it('mints a new key when the payload changes after a denial', async () => {
    const request = jest
      .fn()
      .mockRejectedValueOnce({ status: 403, code: 'AUTHZ_FORBIDDEN', message: 'Access denied' })
      .mockResolvedValueOnce(contributionBody());
    const createKey = jest.fn().mockReturnValueOnce(KEY_A).mockReturnValueOnce(KEY_B);
    const { result } = renderHook(() =>
      useSubmitContribution({ client: transportWith(request), createKey }),
    );
    await act(async () => {
      await result.current.submit(INPUT);
    });
    await act(async () => {
      await result.current.submit({ ...INPUT, amountMinor: 9999 });
    });
    expect(result.current.phase).toBe('settled');
    expect(createKey).toHaveBeenCalledTimes(2);
    expect(sentKey(request, 0)).toBe(KEY_A);
    expect(sentKey(request, 1)).toBe(KEY_B);
  });
});

describe('useSubmitContribution key reuse', () => {
  it('reuses the key after transport loss for the same payload', async () => {
    const request = jest
      .fn()
      .mockRejectedValueOnce(new Error('socket closed'))
      .mockResolvedValueOnce(contributionBody());
    const createKey = jest.fn(() => KEY_A);
    const { result } = renderHook(() =>
      useSubmitContribution({ client: transportWith(request), createKey }),
    );
    await act(async () => {
      await result.current.submit(INPUT);
    });
    await act(async () => {
      await result.current.submit(INPUT);
    });
    expect(createKey).toHaveBeenCalledTimes(1);
    expect(sentKey(request, 0)).toBe(KEY_A);
    expect(sentKey(request, 1)).toBe(KEY_A);
  });
});
