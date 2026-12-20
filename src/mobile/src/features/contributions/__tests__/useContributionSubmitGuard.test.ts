/**
 * T029 submit guard: a double tap sees the in-flight ref before React can
 * re-render, and one attempt keeps one idempotency key until it settles.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS: no `any`.
 */

import { act, renderHook } from '@testing-library/react-native';

import type {
  ContributionReceipt,
  ContributionRequest,
  ContributionSubmitInput,
} from '../api/contributionSubmitState';
import { useContributionSubmit } from '../hooks/useContributionSubmit';

const INPUT: ContributionSubmitInput = { categoryId: '7', amountMinor: 1250, currency: 'NGN' };

const SETTLED = {
  id: '42',
  churchId: null,
  categoryId: '7',
  amountMinor: 1250,
  currency: 'NGN',
  status: 'settled',
  gatewayReference: 'gw-1',
} as const;

interface Gate<T> {
  readonly promise: Promise<T>;
  readonly resolve: (value: T) => void;
}

function deferred<T>(): Gate<T> {
  let resolve: (value: T) => void = () => undefined;
  const promise = new Promise<T>((settle) => {
    resolve = settle;
  });
  return { promise, resolve };
}

function transportWith(request: jest.Mock): ContributionRequest {
  return { request } as unknown as ContributionRequest;
}

function sentKey(request: jest.Mock, call: number): unknown {
  const options = request.mock.calls[call][1] as
    | { headers?: Record<string, string> }
    | undefined;
  return options?.headers?.['Idempotency-Key'];
}

describe('useContributionSubmit double tap', () => {
  it('sends one POST when submit runs twice in one act', async () => {
    const gate = deferred<unknown>();
    const request = jest.fn(() => gate.promise);
    const { result } = renderHook(() =>
      useContributionSubmit({ client: transportWith(request) }),
    );
    let first: Promise<ContributionReceipt | null> = Promise.resolve(null);
    let second: Promise<ContributionReceipt | null> = Promise.resolve(null);
    act(() => {
      first = result.current.submit(INPUT);
      second = result.current.submit(INPUT);
    });
    expect(request).toHaveBeenCalledTimes(1);
    await act(async () => {
      gate.resolve(SETTLED);
      await first;
      await second;
    });
    expect(await second).toBeNull();
    expect(result.current.phase).toBe('settled');
    expect(result.current.receipt?.id).toBe('42');
  });
});

describe('useContributionSubmit attempt key', () => {
  it('reuses the key after transport loss and rotates it after settlement', async () => {
    const request = jest
      .fn()
      .mockRejectedValueOnce(new Error('socket closed'))
      .mockRejectedValueOnce(new Error('socket closed'))
      .mockResolvedValueOnce(SETTLED)
      .mockResolvedValueOnce(SETTLED);
    const { result } = renderHook(() =>
      useContributionSubmit({ client: transportWith(request) }),
    );
    await act(async () => {
      await result.current.submit(INPUT);
    });
    expect(result.current.offline).toBe(true);
    await act(async () => {
      await result.current.submit(INPUT);
    });
    await act(async () => {
      await result.current.submit(INPUT);
    });
    expect(request).toHaveBeenCalledTimes(4);
    const keys = [0, 1, 2, 3].map((call) => sentKey(request, call));
    expect(keys[0]).toBe(keys[1]);
    expect(keys[2]).toBe(keys[0]);
    expect(keys[3]).not.toBe(keys[0]);
  });

});

describe('useContributionSubmit attempt key rotation', () => {
  it('rotates the key when the draft payload changes after a denial (L1)', async () => {
    const request = jest
      .fn()
      .mockRejectedValueOnce({ status: 403, code: 'AUTHZ_FORBIDDEN', message: 'Access denied' })
      .mockResolvedValueOnce(SETTLED);
    const { result } = renderHook(() =>
      useContributionSubmit({ client: transportWith(request) }),
    );
    await act(async () => {
      await result.current.submit(INPUT);
    });
    await act(async () => {
      await result.current.submit({ ...INPUT, amountMinor: 9999 });
    });
    expect(request).toHaveBeenCalledTimes(2);
    expect(sentKey(request, 0)).not.toBe(sentKey(request, 1));
  });
});
