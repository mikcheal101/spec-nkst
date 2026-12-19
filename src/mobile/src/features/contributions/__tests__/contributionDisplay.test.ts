/**
 * Display helpers for the contributions views: money, status badges,
 * references, timestamps, and per-currency total lines.
 *
 * Runner: Jest. Strict TS: no `any`.
 */

import {
  formatMinor,
  formatTimestamp,
  referenceOf,
  statusLabelOf,
  statusToneOf,
  totalLinesOf,
} from '../components/contributionDisplay';

describe('money and status display', () => {
  it('formats minor units without converting currency', () => {
    expect(formatMinor(1250, 'NGN')).toBe('NGN 12.50');
    expect(formatMinor(1, 'USD')).toBe('USD 0.01');
  });

  it('labels and tones every status', () => {
    expect(statusLabelOf('PENDING')).toBe('Pending');
    expect(statusLabelOf('SETTLED')).toBe('Settled');
    expect(statusLabelOf('REVERSED')).toBe('Reversed');
    expect(statusLabelOf('FAILED')).toBe('Failed');
    expect(statusToneOf('PENDING')).toBe('warning');
    expect(statusToneOf('SETTLED')).toBe('success');
    expect(statusToneOf('REVERSED')).toBe('danger');
    expect(statusToneOf('FAILED')).toBe('danger');
  });
});

describe('reference and timestamp display', () => {
  it('prefers the gateway reference and falls back to the id', () => {
    expect(referenceOf({ id: '42', gatewayReference: 'gw-1' })).toBe('gw-1');
    expect(referenceOf({ id: '42', gatewayReference: null })).toBe('#42');
  });

  it('formats a valid timestamp and passes a malformed one through', () => {
    expect(formatTimestamp('2026-01-01T10:30:00Z')).toBe('2026-01-01 10:30 UTC');
    expect(formatTimestamp('not-a-date')).toBe('not-a-date');
  });
});

describe('totalLinesOf', () => {
  it('renders one sorted line per currency', () => {
    expect(totalLinesOf({ USD: 100, NGN: 2500 })).toEqual(['NGN 25.00', 'USD 1.00']);
  });

  it('renders no line for an empty map', () => {
    expect(totalLinesOf({})).toEqual([]);
  });
});
