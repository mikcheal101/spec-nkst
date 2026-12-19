// Receipt detail and share sheet (T067). Shows the settled receipt and hands
// the server-composed share text to the native sheet; the app never adds
// gateway references or secrets to that text. Loading, error with retry, and
// empty surfaces are explicit. Strict TS: no `any`.

import type { ReactElement } from 'react';
import { useCallback, useState } from 'react';
import { Share } from 'react-native';

import { StatusState } from '../../../components/ui';
import type { Receipt } from '../api/contributionTypes';
import {
  ReceiptActions,
  ReceiptCard,
  ReceiptSummary,
  ShareStatus,
  type ShareState,
} from './ReceiptDetailViews';

type ShareOutcome = 'shared' | 'dismissed';

/** Opens the native share sheet with the server receipt text. */
async function shareReceipt(receipt: Receipt): Promise<ShareOutcome> {
  const result = await Share.share({
    title: `Receipt ${receipt.reference}`,
    message: receipt.shareText,
  });
  return result.action === Share.sharedAction ? 'shared' : 'dismissed';
}

export interface ReceiptDetailProps {
  readonly receipt: Receipt | null;
  readonly loading?: boolean;
  readonly error?: string | null;
  readonly onRetry?: () => void;
  readonly onClose?: () => void;
  readonly testID?: string;
}

/** Share sheet state for one receipt; failures stay local to the view. */
function useShareReceipt(receipt: Receipt): {
  readonly state: ShareState;
  readonly share: () => Promise<void>;
} {
  const [state, setState] = useState<ShareState>('idle');
  const share = useCallback(async (): Promise<void> => {
    try {
      setState(await shareReceipt(receipt));
    } catch {
      setState('error');
    }
  }, [receipt]);
  return { state, share };
}

interface ReceiptSurfaceProps {
  readonly loading: boolean;
  readonly error: string | null;
  readonly onRetry: (() => void) | undefined;
}

/** The pre-receipt surface: loading first, then error with retry, then empty. */
function ReceiptSurface({ loading, error, onRetry }: ReceiptSurfaceProps): ReactElement {
  if (loading) {
    return <StatusState state="loading" title="Loading receipt" testID="receipt-loading" />;
  }
  if (error !== null) {
    return (
      <StatusState
        state="error"
        title="Receipt unavailable"
        message={error}
        actionLabel={onRetry === undefined ? undefined : 'Retry'}
        onAction={onRetry}
        testID="receipt-error"
      />
    );
  }
  return (
    <StatusState
      state="empty"
      title="No receipt selected"
      message="Settled contributions show their receipt here."
      testID="receipt-empty"
    />
  );
}

function ReceiptContent({
  receipt,
  onClose,
  testID,
}: {
  readonly receipt: Receipt;
  readonly onClose: (() => void) | undefined;
  readonly testID: string;
}): ReactElement {
  const share = useShareReceipt(receipt);
  return (
    <ReceiptSheet
      receipt={receipt}
      shareState={share.state}
      onShare={() => {
        void share.share();
      }}
      onClose={onClose}
      testID={testID}
    />
  );
}

function ReceiptSheet({
  receipt,
  shareState,
  onShare,
  onClose,
  testID,
}: {
  readonly receipt: Receipt;
  readonly shareState: ShareState;
  readonly onShare: () => void;
  readonly onClose: (() => void) | undefined;
  readonly testID: string;
}): ReactElement {
  return (
    <ReceiptCard testID={testID}>
      <ReceiptSummary receipt={receipt} />
      <ShareStatus state={shareState} />
      <ReceiptActions onShare={onShare} onClose={onClose} />
    </ReceiptCard>
  );
}

/** One receipt surface; the parent owns fetching and closing. */
export function ReceiptDetail({
  receipt,
  loading = false,
  error = null,
  onRetry,
  onClose,
  testID = 'receipt-detail',
}: ReceiptDetailProps): ReactElement {
  if (receipt === null) return <ReceiptSurface loading={loading} error={error} onRetry={onRetry} />;
  return <ReceiptContent receipt={receipt} onClose={onClose} testID={testID} />;
}
