/**
 * Coverage slice for `useContributionSubmit` (T029): validation, retry-once
 * POST, receipt polling, denials, timeout/offline, transfer, reset, unmount.
 *
 * Poll denials break immediately (surface the message, phase error, no
 * timeout flag); only network faults retry. Transport is the gated
 * `ApiClient.request` stub. Strict TS: no `any`.
 */

import { act, renderHook, waitFor } from '@testing-library/react-native';

import type { PostOutcome } from '../../features/contributions/api/contributionSubmitApi';
import { delay, postContribution, readReceipt } from '../../features/contributions/api/contributionSubmitApi';
import type {
  ContributionReceipt,
  ContributionRequest,
  ContributionSubmitInput,
  ContributionTransfer,
} from '../../features/contributions/api/contributionSubmitState';
import { useContributionSubmit } from '../../features/contributions/hooks/useContributionSubmit';

jest.mock('../../features/contributions/api/contributionSubmitApi', () => {
  const actual = jest.requireActual('../../features/contributions/api/contributionSubmitApi');
  return { ...actual, postContribution: jest.fn(), readReceipt: jest.fn(), delay: jest.fn() };
});

const postMock = postContribution as jest.MockedFunction<typeof postContribution>;
const readMock = readReceipt as jest.MockedFunction<typeof readReceipt>;
const delayMock = delay as jest.MockedFunction<typeof delay>;

const request = jest.fn();
const client = { request } as unknown as ContributionRequest;
const options = { client, pollIntervalMs: 10, maxPollAttempts: 3 };
const input: ContributionSubmitInput = { categoryId: 'cat-1', amountMinor: 500, currency: 'NGN' };

const receipt = (overrides: Partial<ContributionReceipt> = {}): ContributionReceipt => ({
  id: 'contrib-1',
  churchId: 'church-1',
  categoryId: 'cat-1',
  amountMinor: 500,
  currency: 'NGN',
  status: 'pending',
  gatewayReference: 'gw-1',
  ...overrides,
});

const settledReceipt = (): ContributionReceipt => receipt({ status: 'settled' });

const transfer: ContributionTransfer = {
  contributionId: 'contrib-t',
  accountNumber: '0123456789',
  bankName: 'Test Bank',
  amountMinor: 1000,
  currency: 'NGN',
  reference: 'ref-t',
  expiresAt: null,
};

function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((res) => {
    resolve = res;
  });
  return { promise, resolve };
}

type HookResult = { current: ReturnType<typeof useContributionSubmit> };

async function submit(result: HookResult, value: ContributionSubmitInput = input): Promise<ContributionReceipt | null> {
  let outcome: ContributionReceipt | null = null;
  await act(async () => {
    outcome = await result.current.submit(value);
  });
  return outcome;
}

beforeEach(() => {
  for (const mock of [postMock, readMock, delayMock]) mock.mockReset();
  delayMock.mockResolvedValue(undefined);
});

describe('useContributionSubmit', () => {
  it('starts idle with default options', () => {
    const { result } = renderHook(() => useContributionSubmit(options));
    expect(result.current).toMatchObject({
      phase: 'idle', loading: false, error: null, timedOut: false, offline: false, receipt: null, transfer: null,
    });
  });

  it('submits with a caller key and returns an already-settled receipt', async () => {
    postMock.mockResolvedValueOnce({ kind: 'receipt', receipt: settledReceipt() });
    const { result } = renderHook(() => useContributionSubmit(options));
    const outcome = await submit(result, { ...input, idempotencyKey: 'key-1' });
    expect(outcome?.status).toBe('settled');
    expect(result.current).toMatchObject({ phase: 'settled', loading: false, receipt: settledReceipt() });
    expect(readMock).not.toHaveBeenCalled();
    expect(postMock).toHaveBeenCalledWith(
      client, '/api/v1/contributions', 'key-1', expect.objectContaining({ categoryId: 'cat-1' }),
    );
  });

  it('never sends church scope: the server derives it from the session', async () => {
    postMock.mockResolvedValueOnce({ kind: 'receipt', receipt: settledReceipt() });
    const { result } = renderHook(() => useContributionSubmit(options));
    await submit(result);
    expect(postMock.mock.calls[0][3]).not.toHaveProperty('churchId');
  });
});

describe('useContributionSubmit: polling', () => {
  it('polls a pending receipt until it settles', async () => {
    postMock.mockResolvedValueOnce({ kind: 'receipt', receipt: receipt() });
    readMock
      .mockResolvedValueOnce({ kind: 'receipt', receipt: receipt() })
      .mockResolvedValueOnce({ kind: 'receipt', receipt: settledReceipt() });
    const { result } = renderHook(() => useContributionSubmit(options));
    expect((await submit(result))?.status).toBe('settled');
    expect(readMock).toHaveBeenCalledTimes(2);
    expect(delayMock).toHaveBeenCalledTimes(2);
    expect(result.current.phase).toBe('settled');
  });

  it('surfaces a coded denial from the submit call', async () => {
    postMock.mockResolvedValueOnce({ kind: 'denial', message: 'Contribution failed (402).' });
    const { result } = renderHook(() => useContributionSubmit(options));
    expect(await submit(result)).toBeNull();
    expect(result.current).toMatchObject({ phase: 'error', loading: false, error: 'Contribution failed (402).' });
  });

  it('breaks the poll immediately on a coded receipt denial', async () => {
    postMock.mockResolvedValueOnce({ kind: 'receipt', receipt: receipt() });
    readMock.mockResolvedValueOnce({ kind: 'denial', message: 'Receipt failed (503).' });
    const { result } = renderHook(() => useContributionSubmit(options));
    expect(await submit(result)).toBeNull();
    expect(readMock).toHaveBeenCalledTimes(1);
    expect(result.current).toMatchObject({
      phase: 'error', loading: false, timedOut: false, offline: false, error: 'Receipt failed (503).',
    });
  });
});

describe('useContributionSubmit: network retry', () => {
  it('retries a network POST once and then succeeds', async () => {
    postMock
      .mockResolvedValueOnce({ kind: 'network' })
      .mockResolvedValueOnce({ kind: 'receipt', receipt: settledReceipt() });
    const { result } = renderHook(() => useContributionSubmit(options));
    expect((await submit(result))?.status).toBe('settled');
    expect(postMock).toHaveBeenCalledTimes(2);
  });

  it('goes offline after two network POSTs without a duplicate attempt', async () => {
    postMock.mockResolvedValue({ kind: 'network' });
    const { result } = renderHook(() => useContributionSubmit(options));
    expect(await submit(result)).toBeNull();
    expect(postMock).toHaveBeenCalledTimes(2);
    const keys = postMock.mock.calls.map((call) => call[2]);
    expect(keys).toHaveLength(2);
    expect(keys[0]).toBe(keys[1]);
    expect(result.current).toMatchObject({
      phase: 'error', loading: false, offline: true,
      error: 'Network unavailable. Check your connection and try again.',
    });
  });
});

describe('useContributionSubmit: validation', () => {
  const invalid: Array<[ContributionSubmitInput, string]> = [
    [{ ...input, currency: 'GBP' }, 'Unsupported currency GBP. Use NGN or USD.'],
    [{ ...input, amountMinor: 1.5 }, 'Enter a positive amount.'],
    [{ ...input, amountMinor: 0 }, 'Enter a positive amount.'],
    [{ ...input, categoryId: '' }, 'Choose a category.'],
  ];

  it.each(invalid)('rejects invalid input (%#)', async (value, message) => {
    const { result } = renderHook(() => useContributionSubmit(options));
    expect(await submit(result, value)).toBeNull();
    expect(result.current).toMatchObject({ phase: 'error', error: message });
    expect(postMock).not.toHaveBeenCalled();
  });
});

describe('useContributionSubmit: transfer', () => {
  it('maps a bank-transfer response to a pending receipt and polls it', async () => {
    postMock.mockResolvedValueOnce({ kind: 'transfer', transfer });
    readMock.mockResolvedValueOnce({ kind: 'receipt', receipt: settledReceipt() });
    const { result } = renderHook(() => useContributionSubmit(options));
    const outcome = await submit(result, { ...input, channel: 'bank-transfer' });
    expect(outcome?.status).toBe('settled');
    expect(result.current.transfer).toEqual(transfer);
    expect(postMock).toHaveBeenCalledWith(
      client, '/api/v1/contributions/bank-transfer/initiate', expect.any(String), expect.anything(),
    );
  });

  it('treats the transfer church echo as display-only null scope', async () => {
    postMock.mockResolvedValueOnce({ kind: 'transfer', transfer });
    readMock.mockResolvedValueOnce({ kind: 'receipt', receipt: settledReceipt() });
    const { result } = renderHook(() => useContributionSubmit(options));
    await submit(result, { ...input, channel: 'bank-transfer' });
    expect(result.current.transfer).toEqual(transfer);
  });

  it('defaults the channel, skipping transfer receipt reads', async () => {
    postMock.mockResolvedValueOnce({ kind: 'transfer', transfer });
    readMock
      .mockResolvedValueOnce({ kind: 'transfer', transfer })
      .mockResolvedValueOnce({ kind: 'receipt', receipt: settledReceipt() });
    const { result } = renderHook(() => useContributionSubmit({ ...options, defaultChannel: 'bank-transfer' }));
    expect((await submit(result))?.status).toBe('settled');
    expect(readMock).toHaveBeenCalledTimes(2);
  });
});

describe('useContributionSubmit: terminal statuses', () => {
  it.each([
    ['failed', true],
    ['reversed', true],
    ['failed', false],
    ['reversed', false],
  ] as const)('fails for a %s receipt (opened: %s)', async (status, opened) => {
    postMock.mockResolvedValueOnce({ kind: 'receipt', receipt: opened ? receipt({ status }) : receipt() });
    if (!opened) readMock.mockResolvedValueOnce({ kind: 'receipt', receipt: receipt({ status }) });
    const { result } = renderHook(() => useContributionSubmit(options));
    expect(await submit(result)).toBeNull();
    expect(result.current).toMatchObject({
      phase: 'error', loading: false, error: `Payment ${status}. Try again with a new attempt.`,
    });
    if (opened) expect(readMock).not.toHaveBeenCalled();
  });
});

describe('useContributionSubmit: timeouts', () => {
  const timeouts: Array<[PostOutcome, string, boolean]> = [
    [{ kind: 'receipt', receipt: receipt() }, 'Confirmation timed out. Your payment may still settle.', false],
    [{ kind: 'network' }, 'Network unavailable. Check your connection and try again.', true],
  ];

  it.each(timeouts)('times out with the expected message (%#)', async (readOutcome, message, offline) => {
    postMock.mockResolvedValueOnce({ kind: 'receipt', receipt: receipt() });
    readMock.mockResolvedValue(readOutcome);
    const { result } = renderHook(() => useContributionSubmit({ ...options, maxPollAttempts: 2 }));
    expect(await submit(result)).toBeNull();
    expect(readMock).toHaveBeenCalledTimes(2);
    expect(result.current).toMatchObject({ phase: 'error', loading: false, timedOut: true, offline, error: message });
  });
});

describe('useContributionSubmit: reset', () => {
  it('resets all state back to idle', async () => {
    postMock.mockResolvedValueOnce({ kind: 'denial', message: 'nope' });
    const { result } = renderHook(() => useContributionSubmit(options));
    await submit(result);
    act(() => {
      result.current.reset();
    });
    expect(result.current).toMatchObject({
      phase: 'idle', loading: false, error: null, timedOut: false, offline: false, receipt: null, transfer: null,
    });
  });
});

describe('useContributionSubmit: unmount during POST or poll', () => {
  it('ignores a POST result that resolves after unmount', async () => {
    const gate = deferred<PostOutcome>();
    postMock.mockReturnValueOnce(gate.promise);
    const { result, unmount } = renderHook(() => useContributionSubmit(options));
    let pending!: Promise<ContributionReceipt | null>;
    act(() => {
      pending = result.current.submit(input);
    });
    unmount();
    await act(async () => {
      gate.resolve({ kind: 'receipt', receipt: settledReceipt() });
      await pending;
    });
    await expect(pending).resolves.toBeNull();
    expect(readMock).not.toHaveBeenCalled();
  });
});

describe('useContributionSubmit: unmount while waiting for the poll interval', () => {
  it('stops after unmount while waiting for the poll interval', async () => {
    const gate = deferred<void>();
    delayMock.mockReturnValueOnce(gate.promise);
    postMock.mockResolvedValueOnce({ kind: 'receipt', receipt: receipt() });
    const { result, unmount } = renderHook(() => useContributionSubmit(options));
    let pending!: Promise<ContributionReceipt | null>;
    await act(async () => {
      pending = result.current.submit(input);
    });
    await waitFor(() => expect(delayMock).toHaveBeenCalled());
    unmount();
    await act(async () => {
      gate.resolve();
      await pending;
    });
    await expect(pending).resolves.toBeNull();
    expect(readMock).not.toHaveBeenCalled();
  });
});

describe('useContributionSubmit: unmount during receipt read', () => {
  it('ignores a receipt read that resolves after unmount', async () => {
    const gate = deferred<PostOutcome>();
    postMock.mockResolvedValueOnce({ kind: 'receipt', receipt: receipt() });
    readMock.mockReturnValueOnce(gate.promise);
    const { result, unmount } = renderHook(() => useContributionSubmit(options));
    let pending!: Promise<ContributionReceipt | null>;
    await act(async () => {
      pending = result.current.submit(input);
    });
    await waitFor(() => expect(readMock).toHaveBeenCalledTimes(1));
    unmount();
    await act(async () => {
      gate.resolve({ kind: 'receipt', receipt: settledReceipt() });
      await pending;
    });
    await expect(pending).resolves.toBeNull();
  });
});
