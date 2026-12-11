/**
 * ContributionsScreen: category loading/error/retry, fund selection, amount
 * parsing, Give Now gating, and the submit/transfer/receipt states.
 *
 * Transport is the injectable `ApiFetcher` (no real network). Runner: Jest
 * plus React Native Testing Library. Strict TS: no `any`.
 */

import type { ReactElement } from 'react';

import { act, fireEvent, render, screen } from '@testing-library/react-native';

import type { ApiFetcher, ApiFetcherResponse, ApiRequestInit } from '../../api/client';
import * as tierGuard from '../../security/tierGuard';
import type { UseContributionSubmitOptions } from '../../hooks/useContributionSubmit';
import { ContributionsScreen } from '../ContributionsScreen';

const BASE_URL = 'https://api.test';
const CATEGORIES_PATH = '/api/v1/contributions/categories';
const ROWS = [
  { id: 7, name: 'Tithe', currency: 'NGN' },
  { id: '8', name: 'Offering', currency: 'USD', min_amount_minor: 100, maxAmountMinor: '500000' },
];

function ok(body: unknown, status = 200): ApiFetcherResponse {
  return { status, body };
}

function receipt(): Record<string, unknown> {
  return {
    id: 'contrib-1',
    church_id: 'church-a',
    category_id: '7',
    amountMinor: 1250,
    currency: 'NGN',
    status: 'settled',
    gateway_reference: 'gw-1',
  };
}

function transferBody(expiresAt: string | null): Record<string, unknown> {
  return {
    contribution_id: 'contrib-bt-1',
    account_number: '0123456789',
    bank_name: 'Gateway Bank',
    reference: 'gw-bt-1',
    amountMinor: 1250,
    currency: 'NGN',
    ...(expiresAt === null ? {} : { expires_at: expiresAt }),
  };
}

interface Handlers {
  categories?: (ApiFetcherResponse | (() => Promise<ApiFetcherResponse>))[];
  post?: ApiFetcherResponse;
  receipt?: ApiFetcherResponse;
}

function routedFetcher(handlers: Handlers = {}): jest.Mock {
  const queue = [...(handlers.categories ?? [ok({ data: ROWS })])];
  return jest.fn(async (url: string, init?: ApiRequestInit) => {
    if (url.endsWith(CATEGORIES_PATH)) {
      const next = queue.length > 1 ? queue.shift() : queue[0];
      return typeof next === 'function' ? next() : next;
    }
    return init?.method === 'GET' ? (handlers.receipt ?? ok(receipt())) : (handlers.post ?? ok(receipt(), 201));
  });
}

function optionsFor(fetcher: ApiFetcher): UseContributionSubmitOptions {
  return { baseUrl: BASE_URL, fetcher, pollIntervalMs: 1, maxPollAttempts: 2 };
}

function deferred(): { promise: Promise<ApiFetcherResponse>; resolve: (value: ApiFetcherResponse) => void } {
  let resolve: (value: ApiFetcherResponse) => void = () => undefined;
  const promise = new Promise<ApiFetcherResponse>((settle) => {
    resolve = settle;
  });
  return { promise, resolve };
}

function renderSheet(fetcher: ApiFetcher) {
  return render(<ContributionsScreen submitOptions={optionsFor(fetcher)} />);
}

async function enterAmount(value: string): Promise<void> {
  fireEvent.changeText(screen.getByTestId('contributions-amount-input'), value);
}

describe('ContributionsScreen categories and Give Now', () => {
  it('loads categories on mount and posts the selected id with parsed minor units', async () => {
    const fetcher = routedFetcher();
    renderSheet(fetcher);
    expect(screen.getByTestId('contributions-categories-loading')).toBeTruthy();
    expect(await screen.findByTestId('contributions-fund-7')).toBeTruthy();
    expect(screen.getByTestId('contributions-fund-7').props.accessibilityState).toEqual({ selected: true });
    fireEvent.press(screen.getByTestId('contributions-fund-8'));
    await enterAmount('12.50');
    expect(screen.getByTestId('contributions-amount')).toHaveTextContent('NGN 12.50');
    fireEvent.press(screen.getByTestId('contributions-give-now'));
    expect(await screen.findByTestId('contributions-receipt')).toHaveTextContent('NGN 12.50');
    const post = fetcher.mock.calls.find((call) => call[1]?.method === 'POST');
    expect(JSON.parse(String(post?.[1]?.body))).toMatchObject({
      category_id: '8',
      amountMinor: 1250,
      currency: 'NGN',
    });
  });

  it('keeps Give Now disabled until the amount is a positive number', async () => {
    const fetcher = routedFetcher();
    renderSheet(fetcher);
    await screen.findByTestId('contributions-fund-7');
    const give = screen.getByTestId('contributions-give-now');
    expect(give.props.accessibilityState).toEqual({ busy: false, disabled: true });
    for (const value of ['', '0', '-3', 'abc']) {
      await enterAmount(value);
      expect(screen.getByTestId('contributions-give-now').props.accessibilityState.disabled).toBe(true);
      fireEvent.press(screen.getByTestId('contributions-give-now'));
    }
    expect(fetcher.mock.calls.some((call) => call[1]?.method === 'POST')).toBe(false);
    await enterAmount('0.01');
    expect(screen.getByTestId('contributions-give-now').props.accessibilityState.disabled).toBe(false);
  });

  it('shows the loading state until the category read resolves', async () => {
    const pending = deferred();
    const fetcher = routedFetcher({ categories: [() => pending.promise] });
    renderSheet(fetcher);
    expect(screen.getByTestId('contributions-categories-loading')).toBeTruthy();
    expect(screen.queryByTestId('contributions-fund-7')).toBeNull();
    expect(screen.getByTestId('contributions-give-now').props.accessibilityState.disabled).toBe(true);
    await act(async () => {
      pending.resolve(ok({ data: ROWS }));
    });
    expect(await screen.findByTestId('contributions-fund-7')).toBeTruthy();
    expect(screen.queryByTestId('contributions-categories-loading')).toBeNull();
  });

  it('shows a coded denial and retries the read', async () => {
    const fetcher = routedFetcher({
      categories: [ok({ message: 'Service down', code: 'DOWN' }, 503), ok({ data: ROWS })],
    });
    renderSheet(fetcher);
    expect(await screen.findByTestId('contributions-categories-error')).toHaveTextContent('Service down (DOWN)');
    expect(screen.queryByTestId('contributions-fund-7')).toBeNull();
    fireEvent.press(screen.getByTestId('contributions-categories-retry'));
    expect(await screen.findByTestId('contributions-fund-7')).toBeTruthy();
  });

  it('reports a network loss and retries', async () => {
    const fetcher = routedFetcher({
      categories: [() => Promise.reject(new Error('offline')), ok({ data: ROWS })],
    });
    renderSheet(fetcher);
    expect(await screen.findByTestId('contributions-categories-error')).toHaveTextContent(
      'Network unavailable. Check your connection and try again.',
    );
    fireEvent.press(screen.getByTestId('contributions-categories-retry'));
    expect(await screen.findByTestId('contributions-fund-7')).toBeTruthy();
  });

  it('renders the empty state when no category is active', async () => {
    renderSheet(routedFetcher({ categories: [ok({ data: [] })] }));
    expect(await screen.findByTestId('contributions-categories-empty')).toBeTruthy();
    expect(screen.getByTestId('contributions-give-now').props.accessibilityState.disabled).toBe(true);
  });

  it('serves the sheet with the documented default props', async () => {
    const original = process.env.EXPO_PUBLIC_API_BASE_URL;
    delete process.env.EXPO_PUBLIC_API_BASE_URL;
    try {
      function DirectCallHarness(): ReactElement {
        return ContributionsScreen();
      }
      render(<DirectCallHarness />);
      expect(screen.getByTestId('contributions-sheet')).toBeTruthy();
      expect(await screen.findByTestId('contributions-categories-error')).toBeTruthy();
    } finally {
      if (original !== undefined) process.env.EXPO_PUBLIC_API_BASE_URL = original;
    }
  });

  it('runs the inert guard navigate and the pill handlers', async () => {
    const redirect = jest.spyOn(tierGuard, 'shouldRedirectToDenial').mockReturnValue(true);
    try {
      renderSheet(routedFetcher());
      await screen.findByTestId('contributions-fund-7');
      fireEvent.press(screen.getByTestId('contributions-fund-8'));
      fireEvent.press(screen.getByTestId('contributions-currency-USD'));
      fireEvent.press(screen.getByTestId('contributions-channel-bank-transfer'));
      expect(screen.getByTestId('contributions-amount')).toHaveTextContent('USD 0.00');
      expect(screen.getByTestId('contributions-fund-8').props.accessibilityState).toEqual({ selected: true });
      expect(screen.getByTestId('contributions-currency-USD').props.accessibilityState).toEqual({ selected: true });
      expect(screen.getByTestId('contributions-channel-bank-transfer').props.accessibilityState).toEqual({
        selected: true,
      });
    } finally {
      redirect.mockRestore();
    }
  });

  it('keeps Give Now disabled while the submission is in flight', async () => {
    const pending = deferred();
    const fetcher: ApiFetcher = jest.fn(async (url: string, init?: ApiRequestInit) => {
      if (url.endsWith(CATEGORIES_PATH)) return ok({ data: ROWS });
      if (init?.method === 'POST') return pending.promise;
      return ok(receipt());
    });
    renderSheet(fetcher);
    await screen.findByTestId('contributions-fund-7');
    await enterAmount('5');
    fireEvent.press(screen.getByTestId('contributions-give-now'));
    expect(await screen.findByText('Processing…')).toBeTruthy();
    expect(screen.getByTestId('contributions-give-now').props.accessibilityState).toEqual({
      busy: true,
      disabled: true,
    });
    await act(async () => {
      pending.resolve(ok(receipt(), 201));
    });
    expect(await screen.findByTestId('contributions-receipt')).toBeTruthy();
  });

  it('shows the error text when the gateway denies the contribution', async () => {
    renderSheet(routedFetcher({ post: ok({ message: 'Contribution denied', code: 'AUTHZ_FORBIDDEN' }, 403) }));
    await screen.findByTestId('contributions-fund-7');
    await enterAmount('5');
    fireEvent.press(screen.getByTestId('contributions-give-now'));
    expect(await screen.findByTestId('contributions-error')).toHaveTextContent(
      'Contribution denied (AUTHZ_FORBIDDEN)',
    );
    expect(screen.getByTestId('contributions-status')).toHaveTextContent('error');
  });

  it('renders bank transfer details with the gateway expiry', async () => {
    renderSheet(routedFetcher({ post: ok(transferBody('2026-12-12T10:00:00.000Z'), 201) }));
    await screen.findByTestId('contributions-fund-7');
    await enterAmount('12.50');
    fireEvent.press(screen.getByTestId('contributions-channel-bank-transfer'));
    fireEvent.press(screen.getByTestId('contributions-give-now'));
    expect(await screen.findByTestId('contributions-transfer-account')).toHaveTextContent('0123456789');
    expect(screen.getByTestId('contributions-transfer-bank')).toHaveTextContent('Gateway Bank');
    expect(screen.getByTestId('contributions-transfer-amount')).toHaveTextContent('NGN 12.50');
    expect(screen.getByTestId('contributions-transfer-reference')).toHaveTextContent('gw-bt-1');
    expect(screen.getByTestId('contributions-transfer-expiry')).toHaveTextContent('2026-12-12T10:00:00.000Z');
  });

  it('falls back to the 24-hour transfer validity copy without an expiry', async () => {
    renderSheet(routedFetcher({ post: ok(transferBody(null), 201) }));
    await screen.findByTestId('contributions-fund-7');
    await enterAmount('12.50');
    fireEvent.press(screen.getByTestId('contributions-channel-bank-transfer'));
    fireEvent.press(screen.getByTestId('contributions-give-now'));
    expect(await screen.findByTestId('contributions-transfer-expiry')).toHaveTextContent('Valid for 24 hours');
  });
});
