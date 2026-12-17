/**
 * T049 [fail-first] History filters: reducer transitions, active-filter
 * counting, date-range validation, and the query projection sent to the API.
 *
 * Runner: Jest. Strict TS: no `any`.
 */

import {
  EMPTY_HISTORY_FILTERS,
  activeHistoryFilterCount,
  dateRangeError,
  historyFilterReducer,
  historyQueryOf,
  type HistoryFilterAction,
} from '../validation/historyFilters';

function apply(...actions: HistoryFilterAction[]) {
  return actions.reduce(historyFilterReducer, EMPTY_HISTORY_FILTERS);
}

describe('historyFilterReducer setters', () => {
  it('sets the status and currency', () => {
    const state = apply({ type: 'status', value: 'SETTLED' }, { type: 'currency', value: 'USD' });
    expect(state.status).toBe('SETTLED');
    expect(state.currency).toBe('USD');
  });

  it('sets the category and the date range', () => {
    const state = apply(
      { type: 'category', value: '7' },
      { type: 'from', value: '2026-01-01' },
      { type: 'to', value: '2026-01-31' },
    );
    expect(state.categoryId).toBe('7');
    expect(state.from).toBe('2026-01-01');
    expect(state.to).toBe('2026-01-31');
  });
});

describe('historyFilterReducer clearing', () => {
  it('clears one dimension back to its empty value', () => {
    const state = apply(
      { type: 'status', value: 'FAILED' },
      { type: 'currency', value: 'GBP' },
      { type: 'status', value: null },
      { type: 'currency', value: null },
    );
    expect(state).toEqual(EMPTY_HISTORY_FILTERS);
  });

  it('clears every dimension and ignores unknown actions', () => {
    const filled = apply({ type: 'category', value: '9' }, { type: 'status', value: 'PENDING' });
    const unknown = { type: 'unknown' } as unknown as HistoryFilterAction;
    expect(historyFilterReducer(filled, unknown)).toBe(filled);
    expect(historyFilterReducer(filled, { type: 'clear' })).toEqual(EMPTY_HISTORY_FILTERS);
  });
});

describe('activeHistoryFilterCount', () => {
  it('is zero when empty and counts each set dimension', () => {
    expect(activeHistoryFilterCount(EMPTY_HISTORY_FILTERS)).toBe(0);
    const all = apply(
      { type: 'category', value: '7' },
      { type: 'status', value: 'SETTLED' },
      { type: 'currency', value: 'USD' },
      { type: 'from', value: '2026-01-01' },
      { type: 'to', value: '2026-01-31' },
    );
    expect(activeHistoryFilterCount(all)).toBe(5);
  });
});

describe('dateRangeError', () => {
  it('accepts an empty or ordered range', () => {
    expect(dateRangeError(EMPTY_HISTORY_FILTERS)).toBeNull();
    const same = apply({ type: 'from', value: '2026-01-01' }, { type: 'to', value: '2026-01-01' });
    expect(dateRangeError(same)).toBeNull();
  });

  it('rejects a malformed start date', () => {
    expect(dateRangeError(apply({ type: 'from', value: '2026-13-01' }))).toContain('start date');
  });

  it('rejects a malformed end date', () => {
    expect(dateRangeError(apply({ type: 'to', value: '31-01-2026' }))).toContain('end date');
  });

  it('rejects a start date after the end date', () => {
    const reversed = apply({ type: 'from', value: '2026-03-01' }, { type: 'to', value: '2026-02-01' });
    expect(dateRangeError(reversed)).toContain('must not be after');
  });
});

describe('historyQueryOf', () => {
  it('omits empty dimensions and keeps set ones', () => {
    expect(historyQueryOf(EMPTY_HISTORY_FILTERS)).toEqual({});
    const filled = apply(
      { type: 'category', value: ' 7 ' },
      { type: 'status', value: 'SETTLED' },
      { type: 'currency', value: 'GBP' },
      { type: 'from', value: '2026-01-01' },
      { type: 'to', value: '2026-01-31' },
    );
    expect(historyQueryOf(filled)).toEqual({
      categoryId: '7',
      status: 'SETTLED',
      currency: 'GBP',
      from: '2026-01-01',
      to: '2026-01-31',
    });
  });
});
