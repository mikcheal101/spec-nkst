// Display helpers for the contributions views: money, status badges,
// references, and timestamps. Money is formatted from minor units and never
// converted across currencies. Strict TS: no `any`.

import type { BadgeTone } from '../../../components/ui';
import type { ContributionStatus } from '../api/contributionTypes';

/** Formats integer minor units for display: "NGN 12.50". */
export function formatMinor(amountMinor: number, currency: string): string {
  return `${currency} ${(amountMinor / 100).toFixed(2)}`;
}

const STATUS_LABELS: Record<ContributionStatus, string> = {
  PENDING: 'Pending',
  SETTLED: 'Settled',
  REVERSED: 'Reversed',
  FAILED: 'Failed',
};

const STATUS_TONES: Record<ContributionStatus, BadgeTone> = {
  PENDING: 'warning',
  SETTLED: 'success',
  REVERSED: 'danger',
  FAILED: 'danger',
};

export function statusLabelOf(status: ContributionStatus): string {
  return STATUS_LABELS[status];
}

export function statusToneOf(status: ContributionStatus): BadgeTone {
  return STATUS_TONES[status];
}

/** Gateway reference when present, else the local id. Never a secret. */
export function referenceOf(item: { readonly id: string; readonly gatewayReference: string | null }): string {
  return item.gatewayReference ?? `#${item.id}`;
}

/** ISO timestamp as "YYYY-MM-DD HH:MM UTC"; malformed input passes through. */
export function formatTimestamp(value: string): string {
  const time = Date.parse(value);
  if (!Number.isFinite(time)) return value;
  return `${new Date(time).toISOString().replace('T', ' ').slice(0, 16)} UTC`;
}

/** Sorted "CURRENCY amount" lines; entries are never added together. */
export function totalLinesOf(totals: Readonly<Record<string, number>>): string[] {
  return Object.entries(totals)
    .sort(([left], [right]) => left.localeCompare(right))
    .map(([currency, amount]) => formatMinor(amount, currency));
}
