/**
 * Contribution form orchestration: fund-currency mismatch (M6), the created
 * contribution id owning the repeat block even without a checkout URL
 * (M7/H1), and the transfer request keyed off the requested channel (M4).
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import { act, renderHook } from '@testing-library/react-native';

import type { ContributionTransport } from '../api/contributionsApi';
import type { Contribution } from '../api/contributionTypes';
import { useContributionForm } from '../hooks/useContributionForm';
import { paymentReducer } from '../hooks/usePaymentFlow';

const CREATED: Contribution = {
  id: '42',
  categoryId: '7',
  amountMinor: 1250,
  currency: 'NGN',
  status: 'PENDING',
  channel: 'PAYSTACK_CHECKOUT',
  gatewayReference: null,
  checkoutUrl: null,
  createdAt: '2026-01-01T00:00:00Z',
  settledAt: null,
};

const ACCOUNT = { bankName: 'Bank', accountNumber: '0123456789', accountName: 'NKST' };

function transportWith(request: jest.Mock): ContributionTransport {
  return { request } as unknown as ContributionTransport;
}

function fillDraft(
  form: ReturnType<typeof useContributionForm>,
  channel: 'PAYSTACK_CHECKOUT' | 'DEDICATED_VIRTUAL_ACCOUNT' = 'PAYSTACK_CHECKOUT',
): void {
  act(() => {
    form.dispatch({ type: 'category', value: '7' });
    form.dispatch({ type: 'amount', value: '12.50' });
    form.dispatch({ type: 'channel', value: channel });
  });
}

describe('useContributionForm fund currency (M6)', () => {
  it('rejects a draft currency that contradicts the selected fund', () => {
    const { result } = renderHook(() =>
      useContributionForm(transportWith(jest.fn()), () => 'NGN'),
    );
    fillDraft(result.current);
    act(() => result.current.dispatch({ type: 'currency', value: 'USD' }));
    expect(result.current.errors.currency).toContain('NGN only');
    expect(result.current.canSubmit).toBe(false);
  });

  it('accepts a matching currency', () => {
    const { result } = renderHook(() =>
      useContributionForm(transportWith(jest.fn()), () => 'NGN'),
    );
    fillDraft(result.current);
    expect(result.current.errors).toEqual({});
    expect(result.current.canSubmit).toBe(true);
  });
});

describe('useContributionForm awaiting payment (M7/H1)', () => {
  it('blocks a repeat submit after a contribution with no checkout URL', async () => {
    const request = jest.fn(async () => CREATED);
    const { result } = renderHook(() => useContributionForm(transportWith(request)));
    fillDraft(result.current);

    await act(async () => {
      await result.current.submit();
    });
    expect(result.current.awaitingPayment).toBe(true);
    expect(result.current.canSubmit).toBe(false);

    // Refill the draft WITHOUT dismissing: the repeat block must come from the
    // created contribution id, not from the cleared draft being invalid.
    fillDraft(result.current);
    await act(async () => {
      await result.current.submit();
    });
    expect(request).toHaveBeenCalledTimes(1);

    act(() => result.current.dismissCheckout());
    fillDraft(result.current);
    await act(async () => {
      await result.current.submit();
    });
    expect(request).toHaveBeenCalledTimes(2);
  });
});

describe('useContributionForm transfer request (M4)', () => {
  it('requests the account for the requested channel, not the echoed row channel', async () => {
    const request = jest.fn(async (path: string, _options?: unknown) =>
      String(path).endsWith('/bank-transfer/initiate') ? ACCOUNT : CREATED,
    );
    const { result } = renderHook(() => useContributionForm(transportWith(request)));
    fillDraft(result.current, 'DEDICATED_VIRTUAL_ACCOUNT');

    await act(async () => {
      await result.current.submit();
    });

    const bankCall = request.mock.calls.find(([path]) =>
      String(path).endsWith('/bank-transfer/initiate'),
    );
    expect(bankCall).toBeDefined();
    const bankOptions = bankCall?.[1] as { body?: string } | undefined;
    expect(JSON.parse(String(bankOptions?.body))).toEqual({ contributionId: 42 });
    expect(result.current.transfer?.accountNumber).toBe(ACCOUNT.accountNumber);
  });

  it('skips the transfer request for a checkout draft even when the row echoes a bank channel', async () => {
    const request = jest.fn(async (path: string) =>
      String(path).endsWith('/bank-transfer/initiate')
        ? ACCOUNT
        : { ...CREATED, channel: 'DEDICATED_VIRTUAL_ACCOUNT' },
    );
    const { result } = renderHook(() => useContributionForm(transportWith(request)));
    fillDraft(result.current);

    await act(async () => {
      await result.current.submit();
    });

    expect(
      request.mock.calls.some(([path]) => String(path).endsWith('/bank-transfer/initiate')),
    ).toBe(false);
  });
});

function deferred(): { promise: Promise<Contribution>; resolve: (value: Contribution) => void } {
  let resolve: (value: Contribution) => void = () => undefined;
  const promise = new Promise<Contribution>((settle) => {
    resolve = settle;
  });
  return { promise, resolve };
}

describe('useContributionForm guards', () => {
  it('does not submit an incomplete draft', async () => {
    const request = jest.fn();
    const { result } = renderHook(() => useContributionForm(transportWith(request)));
    await act(async () => {
      await result.current.submit();
    });
    expect(request).not.toHaveBeenCalled();
  });

  it('keeps the form usable after a denial (no awaiting payment)', async () => {
    const request = jest
      .fn()
      .mockRejectedValueOnce({ status: 403, code: 'AUTHZ_FORBIDDEN', message: 'Access denied' });
    const { result } = renderHook(() => useContributionForm(transportWith(request)));
    fillDraft(result.current);
    await act(async () => {
      await result.current.submit();
    });
    expect(result.current.awaitingPayment).toBe(false);
    expect(result.current.canSubmit).toBe(true);
    expect(result.current.submission.error).toContain('Access denied');
  });
});

describe('useContributionForm in-flight guard', () => {
  it('sends one request when submit runs twice while in flight', async () => {
    const gate = deferred();
    const request = jest.fn(() => gate.promise);
    const { result } = renderHook(() => useContributionForm(transportWith(request)));
    fillDraft(result.current);
    let first: Promise<void> = Promise.resolve();
    act(() => {
      first = result.current.submit();
      void result.current.submit();
    });
    expect(request).toHaveBeenCalledTimes(1);
    await act(async () => {
      gate.resolve(CREATED);
      await first;
    });
  });
});

describe('paymentReducer', () => {
  it('keeps the state for an unknown action', () => {
    const initial = paymentReducer(undefined as never, { type: 'dismiss' });
    expect(initial).toEqual({
      transfer: null,
      transferError: null,
      checkoutUrl: null,
      awaitingPaymentId: null,
      channel: null,
      status: null,
    });
    expect(paymentReducer(initial, { type: 'unknown' } as never)).toBe(initial);
  });
});
