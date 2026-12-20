/**
 * useContributionReceipt request identity: the latest open wins, and close
 * invalidates an open that is still in flight.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS: no `any`.
 */

import { act, renderHook } from '@testing-library/react-native';

import type { ContributionTransport } from '../api/contributionsApi';
import { useContributionReceipt } from '../hooks/useContributionReceipt';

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

function transportWith(request: jest.Mock): ContributionTransport {
  return { request } as unknown as ContributionTransport;
}

function receiptWith(reference: string): Record<string, unknown> {
  return {
    reference,
    amountMinor: 100,
    currency: 'NGN',
    settledAt: '2026-01-01T00:00:00Z',
    status: 'SETTLED',
    shareText: `Thank you (${reference}).`,
  };
}

describe('useContributionReceipt request identity', () => {
  it('keeps the newest receipt when an older open resolves last', async () => {
    const gates: Array<Gate<unknown>> = [];
    const request = jest.fn(() => {
      const gate = deferred<unknown>();
      gates.push(gate);
      return gate.promise;
    });
    const { result } = renderHook(() => useContributionReceipt(transportWith(request)));
    act(() => {
      void result.current.open('a');
    });
    act(() => {
      void result.current.open('b');
    });
    expect(gates).toHaveLength(2);
    await act(async () => {
      gates[1].resolve(receiptWith('NKS-B'));
      await gates[1].promise;
    });
    expect(result.current.receipt?.reference).toBe('NKS-B');
    await act(async () => {
      gates[0].resolve(receiptWith('NKS-A'));
      await gates[0].promise;
    });
    expect(result.current.receipt?.reference).toBe('NKS-B');
    expect(result.current.loading).toBe(false);
  });
});

describe('useContributionReceipt close', () => {
  it('drops a pending open after close', async () => {
    const gate = deferred<unknown>();
    const request = jest.fn(() => gate.promise);
    const { result } = renderHook(() => useContributionReceipt(transportWith(request)));
    act(() => {
      void result.current.open('a');
    });
    act(() => {
      result.current.close();
    });
    await act(async () => {
      gate.resolve(receiptWith('NKS-A'));
      await gate.promise;
    });
    expect(result.current.receipt).toBeNull();
    expect(result.current.loading).toBe(false);
  });
});
