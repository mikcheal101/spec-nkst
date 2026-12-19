/**
 * ContributionsScreen: category loading/error/retry, fund selection, amount
 * parsing, Give Now gating, and the submit/transfer/receipt states.
 *
 * Transport is the gated `ApiClient.request` stub (the client owns the
 * session, so paths stay relative and no token ever appears in a URL).
 * Runner: Jest plus React Native Testing Library. Strict TS: no `any`.
 */

import type { ReactElement } from 'react';

import { act, fireEvent, render, screen } from '@testing-library/react-native';

import type { ApiRequestOptions } from '../../api/client';
import * as tierGuard from '../../security/tierGuard';
import type { ContributionRequest } from '../../features/contributions/api/contributionSubmitState';
import { ContributionsScreen } from '../../features/contributions/components/ContributionsSheetScreen';

const CATEGORIES_PATH = '/api/v1/contributions/categories';
const ROWS = [
  { id: 7, name: 'Tithe', currency: 'NGN' },
  { id: '8', name: 'Offering', currency: 'USD', min_amount_minor: 100, maxAmountMinor: '500000' },
];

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
    id: 'contrib-bt-1',
    category_id: '7',
    amountMinor: 1250,
    currency: 'NGN',
    status: 'pending',
    channel: 'DEDICATED_VIRTUAL_ACCOUNT',
    account: {
      accountNumber: '0123456789',
      bankName: 'Gateway Bank',
      accountName: 'Gateway Member',
      amountMinor: 1250,
      currency: 'NGN',
      reference: 'gw-bt-1',
    },
    ...(expiresAt === null ? {} : { expires_at: expiresAt }),
  };
}

interface Handlers {
  categories?: unknown[] | Array<() => Promise<unknown>>;
  post?: unknown;
  receipt?: unknown;
}

/** Gated-transport stub routing on the relative path (never a full URL). */
function routedRequest(handlers: Handlers = {}): jest.Mock {
  const queue = [...(handlers.categories ?? [{ data: ROWS }])];
  return jest.fn(async (path: string, options?: ApiRequestOptions) => {
    if (path === CATEGORIES_PATH) {
      const next = queue.length > 1 ? queue.shift() : queue[0];
      if (typeof next === 'function') return next();
      if (next instanceof Error) throw next;
      return next;
    }
    if (options?.method === 'GET') return handlers.receipt ?? receipt();
    return handlers.post ?? receipt();
  });
}

function clientFor(request: jest.Mock): ContributionRequest {
  return { request } as unknown as ContributionRequest;
}

function renderSheet(request: jest.Mock): void {
  render(
    <ContributionsScreen
      client={clientFor(request)}
      submitOptions={{ pollIntervalMs: 1, maxPollAttempts: 2 }}
    />,
  );
}

function deferred<T>(): { promise: Promise<T>; resolve: (value: T) => void } {
  let resolve: (value: T) => void = () => undefined;
  const promise = new Promise<T>((settle) => {
    resolve = settle;
  });
  return { promise, resolve };
}

async function enterAmount(value: string): Promise<void> {
  fireEvent.changeText(screen.getByTestId('contributions-amount-input'), value);
}

describe('ContributionsScreen categories and Give Now', () => {
  it('loads categories on mount and posts the selected id with parsed minor units', async () => {
    const request = routedRequest();
    renderSheet(request);
    expect(screen.getByTestId('contributions-categories-loading')).toBeTruthy();
    expect(await screen.findByTestId('contributions-fund-7')).toBeTruthy();
    expect(screen.getByTestId('contributions-fund-7').props.accessibilityState).toEqual({ selected: true });
    fireEvent.press(screen.getByTestId('contributions-fund-8'));
    await enterAmount('12.50');
    expect(screen.getByTestId('contributions-amount')).toHaveTextContent('NGN 12.50');
    fireEvent.press(screen.getByTestId('contributions-give-now'));
    expect(await screen.findByTestId('contributions-receipt')).toHaveTextContent('NGN 12.50');
    const post = request.mock.calls.find((call) => call[1]?.method === 'POST');
    expect(post[0]).toBe('/api/v1/contributions');
    expect(JSON.parse(String(post?.[1]?.body))).toEqual({
      category_id: '8',
      amountMinor: 1250,
      currency: 'NGN',
    });
  });

  });

describe('ContributionsScreen categories and Give Now 2', () => {
it('sends the bearer session through the client, never a token in the URL', async () => {
    const request = routedRequest();
    renderSheet(request);
    await screen.findByTestId('contributions-fund-7');
    await enterAmount('5');
    fireEvent.press(screen.getByTestId('contributions-give-now'));
    expect(await screen.findByTestId('contributions-receipt')).toBeTruthy();
    for (const call of request.mock.calls) {
      expect(String(call[0])).not.toMatch(/token|bearer|accessToken|session/i);
      expect(String(call[0]).startsWith('/api/v1/')).toBe(true);
    }
  });

  });

describe('ContributionsScreen categories and Give Now 3', () => {
it('keeps Give Now disabled until the amount is a positive number', async () => {
    const request = routedRequest();
    renderSheet(request);
    await screen.findByTestId('contributions-fund-7');
    const give = screen.getByTestId('contributions-give-now');
    expect(give.props.accessibilityState).toEqual({ busy: false, disabled: true });
    for (const value of ['', '0', '-3', 'abc']) {
      await enterAmount(value);
      expect(screen.getByTestId('contributions-give-now').props.accessibilityState.disabled).toBe(true);
      fireEvent.press(screen.getByTestId('contributions-give-now'));
    }
    expect(request.mock.calls.some((call) => call[1]?.method === 'POST')).toBe(false);
    await enterAmount('0.01');
    expect(screen.getByTestId('contributions-give-now').props.accessibilityState.disabled).toBe(false);
  });

  });

describe('ContributionsScreen categories and Give Now 4', () => {
it('shows the loading state until the category read resolves', async () => {
    const pending = deferred<unknown>();
    const request = routedRequest({ categories: [() => pending.promise] });
    renderSheet(request);
    expect(screen.getByTestId('contributions-categories-loading')).toBeTruthy();
    expect(screen.queryByTestId('contributions-fund-7')).toBeNull();
    expect(screen.getByTestId('contributions-give-now').props.accessibilityState.disabled).toBe(true);
    await act(async () => {
      pending.resolve({ data: ROWS });
    });
    expect(await screen.findByTestId('contributions-fund-7')).toBeTruthy();
    expect(screen.queryByTestId('contributions-categories-loading')).toBeNull();
  });

  });

describe('ContributionsScreen categories and Give Now 5', () => {
it('shows a coded denial and retries the read', async () => {
    const failing = jest.fn(async (path: string, options?: ApiRequestOptions) => {
      if (path === CATEGORIES_PATH) {
        const calls = failing.mock.calls.length;
        if (calls === 1) throw { message: 'Service down', code: 'DOWN' };
        return { data: ROWS };
      }
      if (options?.method === 'GET') return receipt();
      return receipt();
    });
    render(<ContributionsScreen client={clientFor(failing)} submitOptions={{ pollIntervalMs: 1, maxPollAttempts: 2 }} />);
    expect(await screen.findByTestId('contributions-categories-error')).toHaveTextContent('Service down (DOWN)');
    expect(screen.queryByTestId('contributions-fund-7')).toBeNull();
    fireEvent.press(screen.getByTestId('contributions-categories-retry'));
    expect(await screen.findByTestId('contributions-fund-7')).toBeTruthy();
  });

  });

describe('ContributionsScreen categories and Give Now 6', () => {
it('reports a network loss and retries', async () => {
    const failing = jest.fn(async (path: string, options?: ApiRequestOptions) => {
      if (path === CATEGORIES_PATH) {
        if (failing.mock.calls.length === 1) throw new Error('offline');
        return { data: ROWS };
      }
      if (options?.method === 'GET') return receipt();
      return receipt();
    });
    render(<ContributionsScreen client={clientFor(failing)} submitOptions={{ pollIntervalMs: 1, maxPollAttempts: 2 }} />);
    expect(await screen.findByTestId('contributions-categories-error')).toHaveTextContent(
      'Network unavailable. Check your connection and try again.',
    );
    fireEvent.press(screen.getByTestId('contributions-categories-retry'));
    expect(await screen.findByTestId('contributions-fund-7')).toBeTruthy();
  });

  });

describe('ContributionsScreen categories and Give Now 7', () => {
it('renders the empty state when no category is active', async () => {
    renderSheet(routedRequest({ categories: [{ data: [] }] }));
    expect(await screen.findByTestId('contributions-categories-empty')).toBeTruthy();
    expect(screen.getByTestId('contributions-give-now').props.accessibilityState.disabled).toBe(true);
  });

  });

describe('ContributionsScreen categories and Give Now 8', () => {
it('serves the sheet with the documented default props', async () => {
    const failing = jest.fn(async () => {
      throw new Error('offline');
    });
    function DirectCallHarness(): ReactElement {
      return <ContributionsScreen client={clientFor(failing)} />;
    }
    render(<DirectCallHarness />);
    expect(screen.getByTestId('contributions-sheet')).toBeTruthy();
    expect(await screen.findByTestId('contributions-categories-error')).toBeTruthy();
  });

  });

describe('ContributionsScreen categories and Give Now 9', () => {
it('runs the inert guard navigate and the pill handlers', async () => {
    const redirect = jest.spyOn(tierGuard, 'shouldRedirectToDenial').mockReturnValue(true);
    try {
      renderSheet(routedRequest());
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

  });

describe('ContributionsScreen categories and Give Now 10', () => {
it('keeps Give Now disabled while the submission is in flight', async () => {
    const pending = deferred<unknown>();
    const request: jest.Mock = jest.fn(async (path: string, options?: ApiRequestOptions) => {
      if (path === CATEGORIES_PATH) return { data: ROWS };
      if (options?.method === 'POST') return pending.promise;
      return receipt();
    });
    renderSheet(request);
    await screen.findByTestId('contributions-fund-7');
    await enterAmount('5');
    fireEvent.press(screen.getByTestId('contributions-give-now'));
    expect(await screen.findByText('Processing…')).toBeTruthy();
    expect(screen.getByTestId('contributions-give-now').props.accessibilityState).toEqual({
      busy: true,
      disabled: true,
    });
    await act(async () => {
      pending.resolve(receipt());
    });
    expect(await screen.findByTestId('contributions-receipt')).toBeTruthy();
  });

  });

describe('ContributionsScreen categories and Give Now 11', () => {
it('shows the error text when the gateway denies the contribution', async () => {
    const denying = jest.fn(async (path: string, options?: ApiRequestOptions) => {
      if (path === CATEGORIES_PATH) return { data: ROWS };
      if (options?.method === 'POST') throw { message: 'Contribution denied', code: 'AUTHZ_FORBIDDEN' };
      return receipt();
    });
    render(<ContributionsScreen client={clientFor(denying)} submitOptions={{ pollIntervalMs: 1, maxPollAttempts: 2 }} />);
    await screen.findByTestId('contributions-fund-7');
    await enterAmount('5');
    fireEvent.press(screen.getByTestId('contributions-give-now'));
    expect(await screen.findByTestId('contributions-error')).toHaveTextContent(
      'Contribution denied (AUTHZ_FORBIDDEN)',
    );
    expect(screen.getByTestId('contributions-status')).toHaveTextContent('error');
  });

  });

describe('ContributionsScreen categories and Give Now 12', () => {
it('renders bank transfer details with the gateway expiry', async () => {
    renderSheet(routedRequest({ post: transferBody('2026-12-12T10:00:00.000Z') }));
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

  });

describe('ContributionsScreen categories and Give Now 13', () => {
it('falls back to the 24-hour transfer validity copy without an expiry', async () => {
    renderSheet(routedRequest({ post: transferBody(null) }));
    await screen.findByTestId('contributions-fund-7');
    await enterAmount('12.50');
    fireEvent.press(screen.getByTestId('contributions-channel-bank-transfer'));
    fireEvent.press(screen.getByTestId('contributions-give-now'));
    expect(await screen.findByTestId('contributions-transfer-expiry')).toHaveTextContent('Valid for 24 hours');
  });
});
