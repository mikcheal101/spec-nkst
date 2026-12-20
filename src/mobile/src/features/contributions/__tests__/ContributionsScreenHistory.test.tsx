/**
 * T068 ContributionsScreen history and receipt composition: tab switch,
 * history rows, filter and paging requests, range blocking, receipt open and
 * close, and the receipt denial surface.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS: no `any`.
 */

import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import type { TierPrincipal } from '../../../security/tierGuard';
import type { ContributionTransport } from '../api/contributionsApi';
import { ContributionsScreen } from '../ContributionsScreen';

const MEMBER: TierPrincipal = { tier: 'STANDARD_MEMBER', churchId: 'church-a' };

const ITEM = {
  id: 42,
  categoryId: 7,
  amountMinor: 1250,
  currency: 'NGN',
  status: 'SETTLED',
  channel: 'PAYSTACK_CHECKOUT',
  gatewayReference: 'gw-1',
  createdAt: '2026-01-01T00:00:00Z',
};

const PAGE = { items: [ITEM], page: 0, size: 20, totalItems: 21, totals: { NGN: 1250 } };

const RECEIPT = {
  reference: 'NKS-2026-000042',
  amountMinor: 1250,
  currency: 'NGN',
  settledAt: '2026-01-02T00:00:00Z',
  status: 'SETTLED',
  shareText: 'NKST receipt NKS-2026-000042: NGN 12.50. Thank you.',
};

function bodyOf(path: string, method = 'GET'): Record<string, unknown> {
  if (path.includes('/receipt')) return RECEIPT;
  if (method === 'POST') return { ...ITEM, status: 'PENDING' };
  return PAGE;
}

function routed(): jest.Mock {
  return jest.fn(async (path: string, options?: { method?: string }) =>
    bodyOf(path, options?.method),
  );
}

function renderScreen(request: jest.Mock = routed()): jest.Mock {
  render(
    <ContributionsScreen
      client={{ request } as unknown as ContributionTransport}
      principal={MEMBER}
    />,
  );
  return request;
}

function pageRequest(page: Record<string, unknown>): jest.Mock {
  return jest.fn(async (path: string, options?: { method?: string }) => {
    const isHistory = options?.method === 'GET' && !path.includes('/receipt');
    return isHistory ? page : bodyOf(path, options?.method);
  });
}

async function openHistory(): Promise<void> {
  fireEvent.press(screen.getByTestId('contributions-tab-history'));
  await screen.findByTestId('history-item-42');
}

describe('ContributionsScreen tabs', () => {
  it('switches to the history tab and marks it selected', async () => {
    renderScreen();
    await openHistory();
    expect(screen.getByTestId('contributions-tab-history').props.accessibilityState).toEqual({
      selected: true,
    });
    expect(screen.getByTestId('history-totals')).toBeTruthy();
  });

  it('reloads history each time the tab is opened', async () => {
    const request = renderScreen();
    await openHistory();
    const historyReads = (): number =>
      request.mock.calls.filter(([path, options]) => {
        const target = String(path);
        const isHistoryRead =
          (target === '/api/v1/contributions' || target.startsWith('/api/v1/contributions?')) &&
          (options?.method ?? 'GET') === 'GET';
        return isHistoryRead;
      }).length;
    const first = historyReads();
    fireEvent.press(screen.getByTestId('contributions-tab-give'));
    fireEvent.press(screen.getByTestId('contributions-tab-history'));
    await waitFor(() => {
      expect(historyReads()).toBeGreaterThan(first);
    });
  });
});

describe('ContributionsScreen history filters', () => {
  it('requests the selected filter', async () => {
    const request = renderScreen();
    await openHistory();
    fireEvent.press(screen.getByTestId('history-filters-status-SETTLED'));
    await waitFor(() => {
      expect(request.mock.calls.some((call) => String(call[0]).includes('status=SETTLED'))).toBe(true);
    });
  });

  it('blocks the request while the date range is invalid', async () => {
    const request = renderScreen();
    await openHistory();
    fireEvent.changeText(screen.getByTestId('history-filters-from-input'), 'bad-date');
    expect(await screen.findByTestId('history-filters-range-error')).toBeTruthy();
    expect(request.mock.calls.some((call) => String(call[0]).includes('from=bad-date'))).toBe(false);
  });
});

describe('ContributionsScreen history paging', () => {
  it('requests the next page', async () => {
    const request = renderScreen();
    await openHistory();
    fireEvent.press(screen.getByTestId('history-next'));
    await waitFor(() => {
      expect(request.mock.calls.some((call) => String(call[0]).includes('page=1'))).toBe(true);
    });
  });

  it('returns to the previous page', async () => {
    renderScreen();
    await openHistory();
    fireEvent.press(screen.getByTestId('history-next'));
    await waitFor(() => {
      expect(screen.getByTestId('history-page')).toHaveTextContent('Page 2 of 2');
    });
    fireEvent.press(screen.getByTestId('history-previous'));
    await waitFor(() => {
      expect(screen.getByTestId('history-page')).toHaveTextContent('Page 1 of 2');
    });
  });
});

describe('ContributionsScreen history errors', () => {
  it('shows the error surface and retries', async () => {
    const request = jest.fn(async (path: string, options?: { method?: string }) => {
      if (options?.method === 'GET' && !path.includes('/receipt')) throw new Error('offline');
      return bodyOf(path, options?.method);
    });
    renderScreen(request);
    fireEvent.press(screen.getByTestId('contributions-tab-history'));
    expect(await screen.findByTestId('history-list-error')).toBeTruthy();
    fireEvent.press(screen.getByTestId('history-list-error-action'));
    expect(request.mock.calls.filter((call) => call[1]?.method === 'GET').length).toBeGreaterThan(2);
  });
});

describe('ContributionsScreen receipt', () => {
  it('opens the receipt of a settled row and closes it', async () => {
    renderScreen();
    await openHistory();
    fireEvent.press(screen.getByTestId('history-receipt-42'));
    expect(await screen.findByText('NKS-2026-000042')).toBeTruthy();
    fireEvent.press(screen.getByTestId('receipt-close'));
    expect(screen.queryByTestId('receipt-detail')).toBeNull();
  });

  it('shows the receipt denial surface', async () => {
    const request = jest.fn(async (path: string) => {
      if (path.includes('/receipt')) {
        throw { status: 409, code: 'NOT_SETTLED', message: 'Contribution is not settled' };
      }
      return bodyOf(path);
    });
    renderScreen(request);
    await openHistory();
    fireEvent.press(screen.getByTestId('history-receipt-42'));
    expect(await screen.findByTestId('receipt-error')).toBeTruthy();
    expect(screen.getByText('Contribution is not settled (NOT_SETTLED)')).toBeTruthy();
  });
});

describe('ContributionsScreen history empty', () => {
  it('shows the empty surface for an empty page', async () => {
    renderScreen(pageRequest({ ...PAGE, items: [], totalItems: 0, totals: {} }));
    fireEvent.press(screen.getByTestId('contributions-tab-history'));
    expect(await screen.findByTestId('history-list-empty')).toBeTruthy();
  });
});

describe('ContributionsScreen history totals', () => {
  it('keeps one total line per currency', async () => {
    renderScreen(pageRequest({ ...PAGE, totals: { NGN: 9900, USD: 100 } }));
    await openHistory();
    expect(screen.getByText('NGN 99.00')).toBeTruthy();
    expect(screen.getByText('USD 1.00')).toBeTruthy();
  });
});
