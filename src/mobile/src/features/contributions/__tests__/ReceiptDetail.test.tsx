/**
 * T050 [fail-first] ReceiptDetail: reference, amount, settlement time, status
 * badge, the native share sheet call, share outcomes, and the loading/error
 * surfaces.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS: no `any`.
 */

import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import { Share } from 'react-native';

import type { Receipt } from '../api/contributionTypes';
import { ReceiptDetail } from '../components/ReceiptDetail';

const RECEIPT: Receipt = {
  reference: 'NKS-2026-000042',
  amountMinor: 125050,
  currency: 'NGN',
  settledAt: '2026-01-02T10:30:00Z',
  status: 'SETTLED',
  shareText: 'NKST receipt NKS-2026-000042: NGN 1250.50 settled on 2026-01-02. Thank you.',
};

function mockShare(action: string): jest.SpyInstance {
  return jest.spyOn(Share, 'share').mockResolvedValue({ action } as never);
}

afterEach(() => {
  jest.restoreAllMocks();
});

describe('ReceiptDetail content', () => {
  it('renders the reference, amount, settlement date, and settled badge', () => {
    render(<ReceiptDetail receipt={RECEIPT} />);
    expect(screen.getByText('NKS-2026-000042')).toBeTruthy();
    expect(screen.getByText('NGN 1250.50')).toBeTruthy();
    expect(screen.getByText('Settled')).toBeTruthy();
    expect(screen.getByTestId('receipt-settled-at')).toBeTruthy();
  });

  it('renders the loading surface while the receipt is fetched', () => {
    render(<ReceiptDetail receipt={null} loading />);
    expect(screen.getByTestId('receipt-loading')).toBeTruthy();
  });

  it('renders the error surface with a retry action', () => {
    const onRetry = jest.fn();
    render(<ReceiptDetail receipt={null} error="Receipt failed (409)." onRetry={onRetry} />);
    expect(screen.getByText('Receipt failed (409).')).toBeTruthy();
    fireEvent.press(screen.getByTestId('receipt-error-action'));
    expect(onRetry).toHaveBeenCalledTimes(1);
  });

  it('renders an empty surface without a receipt or a pending state', () => {
    render(<ReceiptDetail receipt={null} />);
    expect(screen.getByTestId('receipt-empty')).toBeTruthy();
  });
});

describe('ReceiptDetail share success', () => {
  it('shares the server receipt text and confirms success', async () => {
    const share = mockShare(Share.sharedAction);
    render(<ReceiptDetail receipt={RECEIPT} />);
    fireEvent.press(screen.getByTestId('receipt-share'));
    await waitFor(() => {
      expect(screen.getByTestId('receipt-share-status')).toHaveTextContent('Receipt shared.');
    });
    expect(share).toHaveBeenCalledTimes(1);
    const payload = share.mock.calls[0][0] as { message: string; title: string };
    expect(payload.message).toBe(RECEIPT.shareText);
    expect(payload.title).toContain(RECEIPT.reference);
  });
});

describe('ReceiptDetail share outcomes', () => {
  it('reports a dismissed share without claiming success', async () => {
    mockShare(Share.dismissedAction);
    render(<ReceiptDetail receipt={RECEIPT} />);
    fireEvent.press(screen.getByTestId('receipt-share'));
    await waitFor(() => {
      expect(screen.getByTestId('receipt-share-status')).toHaveTextContent('Share cancelled.');
    });
  });

  it('reports a share failure', async () => {
    jest.spyOn(Share, 'share').mockRejectedValue(new Error('sheet unavailable'));
    render(<ReceiptDetail receipt={RECEIPT} />);
    fireEvent.press(screen.getByTestId('receipt-share'));
    await waitFor(() => {
      expect(screen.getByTestId('receipt-share-status')).toHaveTextContent(
        'Could not share the receipt. Try again.',
      );
    });
  });
});

describe('ReceiptDetail close', () => {
  it('fires the close handler', () => {
    const onClose = jest.fn();
    render(<ReceiptDetail receipt={RECEIPT} onClose={onClose} />);
    fireEvent.press(screen.getByTestId('receipt-close'));
    expect(onClose).toHaveBeenCalledTimes(1);
  });
});
