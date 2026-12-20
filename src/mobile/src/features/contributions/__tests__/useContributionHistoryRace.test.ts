/**
 * useContributionHistory request identity: only the newest reload may write.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS: no `any`.
 */

import { act, renderHook } from '@testing-library/react-native';

import type { ContributionTransport } from '../api/contributionsApi';
import { useContributionHistory } from '../hooks/useContributionHistory';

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

function pageWith(totalItems: number): Record<string, unknown> {
  return { items: [], page: 0, size: 20, totalItems, totals: {} };
}

describe('useContributionHistory request identity', () => {
  it('ignores an older page that resolves after a newer one', async () => {
    const gates: Array<Gate<unknown>> = [];
    const request = jest.fn(() => {
      const gate = deferred<unknown>();
      gates.push(gate);
      return gate.promise;
    });
    const transport = transportWith(request);
    const { result } = renderHook(() => useContributionHistory(transport));
    expect(gates).toHaveLength(1);
    act(() => {
      void result.current.reload();
    });
    expect(gates).toHaveLength(2);
    await act(async () => {
      gates[1].resolve(pageWith(2));
      await gates[1].promise;
    });
    expect(result.current.pageData?.totalItems).toBe(2);
    await act(async () => {
      gates[0].resolve(pageWith(1));
      await gates[0].promise;
    });
    expect(result.current.pageData?.totalItems).toBe(2);
    expect(result.current.loading).toBe(false);
  });
});
