/**
 * T066 HistoryList: filter routing, loading/error/empty surfaces, per-currency
 * totals, row badges and references, receipt action, and pagination.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS: no `any`.
 */

import { fireEvent, render, screen } from '@testing-library/react-native';

import type { Contribution, HistoryPage } from '../api/contributionTypes';
import { HistoryList } from '../components/HistoryList';
import { HistoryTotals } from '../components/HistoryListParts';
import type { UseContributionHistoryResult } from '../hooks/useContributionHistory';
import { EMPTY_HISTORY_FILTERS } from '../validation/historyFilters';

function row(overrides: Partial<Contribution> = {}): Contribution {
  return {
    id: '42',
    categoryId: '7',
    amountMinor: 1250,
    currency: 'NGN',
    status: 'SETTLED',
    channel: 'PAYSTACK_CHECKOUT',
    gatewayReference: 'gw-1',
    checkoutUrl: null,
    createdAt: '2026-01-01T00:00:00Z',
    settledAt: '2026-01-02T00:00:00Z',
    ...overrides,
  };
}

const PAGE: HistoryPage = {
  items: [row(), row({ id: '43', status: 'PENDING', gatewayReference: null, amountMinor: 1250, createdAt: '2026-01-03T00:00:00Z' })],
  page: 0,
  size: 20,
  totalItems: 21,
  totals: { NGN: 2500, USD: 100 },
};

function history(
  overrides: Partial<UseContributionHistoryResult> = {},
): UseContributionHistoryResult {
  return {
    filters: EMPTY_HISTORY_FILTERS,
    activeCount: 0,
    applyFilter: jest.fn(),
    page: 0,
    pageData: PAGE,
    loading: false,
    error: null,
    rangeError: null,
    hasNext: true,
    hasPrevious: false,
    nextPage: jest.fn(),
    previousPage: jest.fn(),
    reload: jest.fn(async () => undefined),
    ...overrides,
  };
}

const CATEGORIES = [{ id: '7', name: 'Tithe' }];

function renderList(state: UseContributionHistoryResult, onOpenReceipt = jest.fn()): void {
  render(<HistoryList history={state} categories={CATEGORIES} onOpenReceipt={onOpenReceipt} />);
}

describe('HistoryList filter pills', () => {
  it('maps status and currency pills to their filter actions', () => {
    const applyFilter = jest.fn();
    renderList(history({ applyFilter }));
    fireEvent.press(screen.getByTestId('history-filters-status-SETTLED'));
    expect(applyFilter).toHaveBeenCalledWith({ type: 'status', value: 'SETTLED' });
    fireEvent.press(screen.getByTestId('history-filters-currency-GBP'));
    expect(applyFilter).toHaveBeenCalledWith({ type: 'currency', value: 'GBP' });
  });

  it('maps the "All" pill back to null', () => {
    const applyFilter = jest.fn();
    renderList(history({ applyFilter, filters: { ...EMPTY_HISTORY_FILTERS, status: 'SETTLED' } }));
    fireEvent.press(screen.getByTestId('history-filters-status-ALL'));
    expect(applyFilter).toHaveBeenCalledWith({ type: 'status', value: null });
  });

  it('routes category and date range changes', () => {
    const applyFilter = jest.fn();
    renderList(history({ applyFilter }));
    fireEvent.press(screen.getByTestId('history-filters-category-7'));
    expect(applyFilter).toHaveBeenCalledWith({ type: 'category', value: '7' });
    fireEvent.changeText(screen.getByTestId('history-filters-from-input'), '2026-01-01');
    expect(applyFilter).toHaveBeenCalledWith({ type: 'from', value: '2026-01-01' });
    fireEvent.changeText(screen.getByTestId('history-filters-to-input'), '2026-01-31');
    expect(applyFilter).toHaveBeenCalledWith({ type: 'to', value: '2026-01-31' });
  });
});

describe('HistoryList filter feedback', () => {
  it('shows the range error and the clear action when filters are active', () => {
    const applyFilter = jest.fn();
    renderList(history({ applyFilter, activeCount: 2, rangeError: 'Bad range' }));
    expect(screen.getByText('Bad range')).toBeTruthy();
    fireEvent.press(screen.getByTestId('history-filters-clear'));
    expect(applyFilter).toHaveBeenCalledWith({ type: 'clear' });
  });

  it('hides the clear action when no filter is active', () => {
    renderList(history());
    expect(screen.queryByTestId('history-filters-clear')).toBeNull();
  });
});

describe('HistoryList surfaces', () => {
  it('shows loading before the page', () => {
    renderList(history({ loading: true, pageData: null }));
    expect(screen.getByTestId('history-list-loading')).toBeTruthy();
  });

  it('shows the error surface and retries', () => {
    const reload = jest.fn(async () => undefined);
    renderList(history({ error: 'No network', pageData: null, reload }));
    fireEvent.press(screen.getByTestId('history-list-error-action'));
    expect(reload).toHaveBeenCalledTimes(1);
  });

  it('shows the empty surface for a page with no items', () => {
    renderList(history({ pageData: { ...PAGE, items: [] } }));
    expect(screen.getByTestId('history-list-empty')).toBeTruthy();
  });
});

describe('HistoryList entries', () => {
  it('renders one total line per currency and both rows', () => {
    renderList(history());
    expect(screen.getByText('NGN 25.00')).toBeTruthy();
    expect(screen.getByText('USD 1.00')).toBeTruthy();
    expect(screen.getByTestId('history-item-42')).toBeTruthy();
    expect(screen.getByTestId('history-item-43')).toBeTruthy();
  });

  it('shows the badge, reference, timestamp, and receipt action of a settled row', () => {
    const onOpenReceipt = jest.fn();
    renderList(history(), onOpenReceipt);
    expect(screen.getByTestId('history-status-42-label')).toHaveTextContent('Settled');
    expect(screen.getByText('Ref gw-1')).toBeTruthy();
    expect(screen.getByText('2026-01-01 00:00 UTC')).toBeTruthy();
    fireEvent.press(screen.getByTestId('history-receipt-42'));
    expect(onOpenReceipt).toHaveBeenCalledWith('42');
  });

  it('withholds the receipt action until settlement', () => {
    renderList(history());
    expect(screen.queryByTestId('history-receipt-43')).toBeNull();
    expect(screen.getByText('Receipt available after settlement.')).toBeTruthy();
  });

  it('renders no totals block for an empty total map', () => {
    const { toJSON } = render(<HistoryTotals totals={{}} />);
    expect(toJSON()).toBeNull();
  });
});

describe('HistoryList pager', () => {
  it('reads the page count and pages forward', () => {
    const nextPage = jest.fn();
    renderList(history({ nextPage }));
    expect(screen.getByTestId('history-page')).toHaveTextContent('Page 1 of 2');
    fireEvent.press(screen.getByTestId('history-next'));
    expect(nextPage).toHaveBeenCalledTimes(1);
  });

  it('disables previous on the first page', () => {
    const previousPage = jest.fn();
    renderList(history({ previousPage }));
    expect(screen.getByTestId('history-previous').props.accessibilityState).toEqual({
      disabled: true,
    });
    fireEvent.press(screen.getByTestId('history-previous'));
    expect(previousPage).not.toHaveBeenCalled();
  });

});

describe('HistoryList pager on the last page', () => {
  it('pages backward and blocks next', () => {
    const previousPage = jest.fn();
    const nextPage = jest.fn();
    renderList(
      history({
        page: 1,
        pageData: { ...PAGE, page: 1 },
        hasPrevious: true,
        hasNext: false,
        previousPage,
        nextPage,
      }),
    );
    fireEvent.press(screen.getByTestId('history-previous'));
    expect(previousPage).toHaveBeenCalledTimes(1);
    fireEvent.press(screen.getByTestId('history-next'));
    expect(nextPage).not.toHaveBeenCalled();
  });
});
