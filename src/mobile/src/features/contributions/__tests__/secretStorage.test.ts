/**
 * T051 [fail-first] Secret storage: no Paystack or webhook secret may live in
 * the contributions code or in device storage.
 *
 * Scope: FR-021/FR-024 and the US2 threat notes. The app talks only to the
 * church API; gateway and webhook secrets stay on the server. The scan covers
 * every production file under the feature (tests are excluded because they
 * carry the detector patterns), and the storage probe runs a real
 * contribution-plus-receipt round trip against a mocked SecureStore.
 *
 * Runner: Jest with an in-memory `expo-secure-store` mock. Strict TS.
 */

import fs from 'fs';
import path from 'path';

import * as SecureStore from 'expo-secure-store';

import { createContribution, getReceipt, type ContributionTransport } from '../api/contributionsApi';

jest.mock('expo-secure-store', () => ({
  setItemAsync: jest.fn(),
  getItemAsync: jest.fn(),
  deleteItemAsync: jest.fn(),
}));

const setItemMock = SecureStore.setItemAsync as unknown as jest.Mock;
const getItemMock = SecureStore.getItemAsync as unknown as jest.Mock;

interface ForbiddenPattern {
  readonly label: string;
  readonly matches: (line: string) => boolean;
}

const lower = (line: string): string => line.toLowerCase();

const FORBIDDEN: readonly ForbiddenPattern[] = [
  { label: 'Paystack secret key', matches: (line) => line.includes('sk_live_') || line.includes('sk_test_') },
  {
    label: 'Paystack secret name',
    matches: (line) => lower(line).includes('paystack') && (lower(line).includes('secret') || lower(line).includes('private')),
  },
  {
    label: 'webhook secret name',
    matches: (line) => lower(line).includes('webhook') && lower(line).includes('secret'),
  },
  { label: 'webhook signing secret', matches: (line) => line.includes('whsec_') },
  { label: 'Paystack host', matches: (line) => lower(line).includes('paystack.com') },
  {
    label: 'assigned secret literal',
    matches: (line) =>
      (lower(line).includes('secret') || lower(line).includes('apikey') || lower(line).includes('privatekey')) &&
      /['"][^'"]{8,}['"]/.test(line),
  },
];

const FEATURE_ROOT = path.resolve(__dirname, '..');

function sourceFiles(directory: string): string[] {
  // eslint-disable-next-line security/detect-non-literal-fs-filename -- scan root is the fixed feature directory
  const entries = fs.readdirSync(directory, { withFileTypes: true });
  return entries.flatMap((entry) => {
    const full = path.join(directory, entry.name);
    if (entry.isDirectory()) return entry.name === '__tests__' ? [] : sourceFiles(full);
    return /\.(ts|tsx)$/.test(entry.name) ? [full] : [];
  });
}

function findingsOf(file: string): string[] {
  // eslint-disable-next-line security/detect-non-literal-fs-filename -- file list comes from the fixed feature directory
  const lines = fs.readFileSync(file, 'utf8').split('\n');
  return lines.flatMap((line, index) =>
    FORBIDDEN.filter(({ matches }) => matches(line)).map(
      ({ label }) => `${path.relative(FEATURE_ROOT, file)}:${index + 1}: ${label}`,
    ),
  );
}

function contributionBody(): Record<string, unknown> {
  return {
    id: 42,
    categoryId: 7,
    amountMinor: 1250,
    currency: 'NGN',
    status: 'PENDING',
    channel: 'PAYSTACK_CHECKOUT',
    createdAt: '2026-01-01T00:00:00Z',
  };
}

function receiptBody(): Record<string, unknown> {
  return {
    reference: 'NKS-2026-000042',
    amountMinor: 1250,
    currency: 'NGN',
    settledAt: '2026-01-02T00:00:00Z',
    status: 'SETTLED',
    shareText: 'NKST receipt NKS-2026-000042: NGN 12.50. Thank you.',
  };
}

function transportWith(request: jest.Mock): ContributionTransport {
  return { request } as unknown as ContributionTransport;
}

describe('contributions source scan', () => {
  it('has production files to scan and none carries a Paystack or webhook secret', () => {
    const files = sourceFiles(FEATURE_ROOT);
    expect(files.length).toBeGreaterThan(0);
    expect(files.flatMap(findingsOf)).toEqual([]);
  });
});

describe('contributions device storage', () => {
  it('never writes or reads storage during a contribution and receipt flow', async () => {
    const request = jest.fn(async (called: string) =>
      called.endsWith('/receipt') ? receiptBody() : contributionBody(),
    );
    const transport = transportWith(request);
    const created = await createContribution(transport, {
      categoryId: '7',
      amountMinor: 1250,
      currency: 'NGN',
      channel: 'PAYSTACK_CHECKOUT',
      idempotencyKey: 'idem-key-000000000001',
    });
    expect(created.kind).toBe('ok');
    await getReceipt(transport, '42');
    expect(setItemMock).not.toHaveBeenCalled();
    expect(getItemMock).not.toHaveBeenCalled();
  });
});

describe('contributions API target', () => {
  it('talks only to the church contributions API on every call', async () => {
    const request = jest.fn(async (_called: string) => contributionBody());
    const transport = transportWith(request);
    await createContribution(transport, {
      categoryId: '7',
      amountMinor: 100,
      currency: 'USD',
      channel: 'DEDICATED_VIRTUAL_ACCOUNT',
      idempotencyKey: 'idem-key-000000000002',
    });
    await getReceipt(transport, '42');
    const paths = request.mock.calls.map((call) => String(call[0]));
    expect(paths.length).toBe(2);
    for (const called of paths) {
      expect(called.startsWith('/api/v1/contributions')).toBe(true);
    }
  });
});
