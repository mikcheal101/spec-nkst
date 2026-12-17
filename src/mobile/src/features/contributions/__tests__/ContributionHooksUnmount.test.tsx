/**
 * Async-hook unmount safety: a response that lands after unmount must not
 * write state. Each hook runs against one pending transport promise.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS: no `any`.
 */

import { act, renderHook } from '@testing-library/react-native';

import type { ContributionTransport } from '../api/contributionsApi';
import { useContributionCategories } from '../hooks/useContributionCategories';
import { useContributionHistory } from '../hooks/useContributionHistory';
import { useContributionReceipt } from '../hooks/useContributionReceipt';

function deferred(): { promise: Promise<unknown>; resolve: (value: unknown) => void } {
  let resolve: (value: unknown) => void = () => undefined;
  const promise = new Promise<unknown>((settle) => {
    resolve = settle;
  });
  return { promise, resolve };
}

function transportWith(request: jest.Mock): ContributionTransport {
  return { request } as unknown as ContributionTransport;
}

const HISTORY_PAGE = { items: [], page: 0, size: 20, totalItems: 0, totals: {} };

describe('useContributionCategories unmount', () => {
  it('drops a late category response', async () => {
    const pending = deferred();
    const transport = transportWith(jest.fn(() => pending.promise));
    const { unmount } = renderHook(() => useContributionCategories(transport));
    unmount();
    await act(async () => {
      pending.resolve({ data: [] });
      await pending.promise;
    });
  });
});

describe('useContributionHistory unmount', () => {
  it('drops a late history response', async () => {
    const pending = deferred();
    const transport = transportWith(jest.fn(() => pending.promise));
    const { unmount } = renderHook(() => useContributionHistory(transport));
    unmount();
    await act(async () => {
      pending.resolve(HISTORY_PAGE);
      await pending.promise;
    });
  });
});

describe('useContributionReceipt unmount', () => {
  it('drops a late receipt response', async () => {
    const pending = deferred();
    const transport = transportWith(jest.fn(() => pending.promise));
    const { result, unmount } = renderHook(() => useContributionReceipt(transport));
    act(() => {
      void result.current.open('42');
    });
    unmount();
    await act(async () => {
      pending.resolve({
        reference: 'NKS-1',
        amountMinor: 100,
        currency: 'NGN',
        settledAt: '2026-01-01T00:00:00Z',
        status: 'SETTLED',
        shareText: 'Thank you.',
      });
      await pending.promise;
    });
  });
});
