/**
 * ContributionsSheetView: amount formatting/parsing helpers and the
 * presentational branches (loading, error/retry, empty, disabled/busy Give
 * Now, transfer and receipt blocks).
 *
 * Runner: Jest plus React Native Testing Library. Strict TS: no `any`.
 */

import { fireEvent, render, screen } from '@testing-library/react-native';
import { Keyboard } from 'react-native';

import type { UseContributionSubmitResult } from '../../features/contributions';
import {
  ContributionsSheetView,
  formatMinor,
  parseAmountMinor,
  type ContributionsSheetViewProps,
} from '../../features/contributions/components/ContributionsSheetView';

const idle: UseContributionSubmitResult = {
  phase: 'idle',
  loading: false,
  error: null,
  timedOut: false,
  offline: false,
  receipt: null,
  transfer: null,
  submit: jest.fn(),
  reset: jest.fn(),
};

const settledWithTransfer: UseContributionSubmitResult = {
  ...idle,
  phase: 'settled',
  error: 'Partial failure',
  receipt: {
    id: 'contrib-1',
    churchId: 'church-a',
    categoryId: '7',
    amountMinor: 1250,
    currency: 'NGN',
    status: 'settled',
    gatewayReference: 'gw-1',
  },
  transfer: {
    contributionId: 'contrib-bt-1',
    accountNumber: '0123456789',
    bankName: 'Gateway Bank',
    amountMinor: 1250,
    currency: 'NGN',
    reference: 'gw-bt-1',
    expiresAt: null,
  },
};

function viewProps(overrides: Partial<ContributionsSheetViewProps> = {}): ContributionsSheetViewProps {
  return {
    amountMajor: '12.50',
    amountMinor: 1250,
    categories: [{ id: '7', name: 'Tithe', currency: 'NGN' }],
    categoriesError: null,
    categoriesLoading: false,
    categoryId: '7',
    channel: 'checkout',
    currency: 'NGN',
    onAmountChange: jest.fn(),
    onCategorySelect: jest.fn(),
    onChannelSelect: jest.fn(),
    onCurrencySelect: jest.fn(),
    onGiveNow: jest.fn(),
    onRetryCategories: jest.fn(),
    submission: idle,
    ...overrides,
  };
}

describe('amount helpers', () => {
  it('formats minor units per currency', () => {
    expect(formatMinor(1250, 'NGN')).toBe('NGN 12.50');
    expect(formatMinor(5, 'USD')).toBe('USD 0.05');
  });

  it('parses only positive amounts into integer minor units', () => {
    expect(parseAmountMinor('')).toBeNull();
    expect(parseAmountMinor('  ')).toBeNull();
    expect(parseAmountMinor('abc')).toBeNull();
    expect(parseAmountMinor('0')).toBeNull();
    expect(parseAmountMinor('-3')).toBeNull();
    expect(parseAmountMinor('0.001')).toBeNull();
    expect(parseAmountMinor('12.50')).toBe(1250);
    expect(parseAmountMinor(' 5 ')).toBe(500);
  });
});

describe('ContributionsSheetView', () => {
  it('renders the entered amount and forwards input and pill presses', () => {
    const props = viewProps();
    render(<ContributionsSheetView {...props} />);
    expect(screen.getByTestId('contributions-amount')).toHaveTextContent('NGN 12.50');
    fireEvent.changeText(screen.getByTestId('contributions-amount-input'), '9');
    expect(props.onAmountChange).toHaveBeenCalledWith('9');
    fireEvent.press(screen.getByTestId('contributions-fund-7'));
    expect(props.onCategorySelect).toHaveBeenCalledWith('7');
    fireEvent.press(screen.getByTestId('contributions-currency-USD'));
    expect(props.onCurrencySelect).toHaveBeenCalledWith('USD');
    fireEvent.press(screen.getByTestId('contributions-channel-bank-transfer'));
    expect(props.onChannelSelect).toHaveBeenCalledWith('bank-transfer');
    fireEvent.press(screen.getByTestId('contributions-give-now'));
    expect(props.onGiveNow).toHaveBeenCalledTimes(1);
  });

  });

describe('ContributionsSheetView 2', () => {
it('defaults the header amount to zero when nothing is entered', () => {
    render(<ContributionsSheetView {...viewProps({ amountMajor: '', amountMinor: null })} />);
    expect(screen.getByTestId('contributions-amount')).toHaveTextContent('NGN 0.00');
  });

  });

describe('ContributionsSheetView 3', () => {
it('shows the loading state without the empty copy', () => {
    render(<ContributionsSheetView {...viewProps({ categories: [], categoriesLoading: true })} />);
    expect(screen.getByTestId('contributions-categories-loading')).toBeTruthy();
    expect(screen.queryByTestId('contributions-categories-empty')).toBeNull();
  });

  });

describe('ContributionsSheetView 4', () => {
it('shows the error state and retries', () => {
    const props = viewProps({ categoriesError: 'Service down' });
    render(<ContributionsSheetView {...props} />);
    expect(screen.getByTestId('contributions-categories-error')).toHaveTextContent('Service down');
    fireEvent.press(screen.getByTestId('contributions-categories-retry'));
    expect(props.onRetryCategories).toHaveBeenCalledTimes(1);
  });

  });

describe('ContributionsSheetView 5', () => {
it('shows the empty copy when no category is active', () => {
    render(<ContributionsSheetView {...viewProps({ categories: [], categoryId: null })} />);
    expect(screen.getByTestId('contributions-categories-empty')).toBeTruthy();
  });

  });

describe('ContributionsSheetView 6', () => {
it('disables Give Now when no handler is available', () => {
    render(<ContributionsSheetView {...viewProps({ onGiveNow: undefined })} />);
    expect(screen.getByTestId('contributions-give-now').props.accessibilityState).toEqual({
      busy: false,
      disabled: true,
    });
    fireEvent.press(screen.getByTestId('contributions-give-now'));
  });

  });

describe('ContributionsSheetView 7', () => {
it('shows a busy Give Now while submitting', () => {
    render(
      <ContributionsSheetView
        {...viewProps({
          onGiveNow: undefined,
          submission: { ...idle, phase: 'submitting', loading: true },
        })}
      />,
    );
    expect(screen.getByText('Processing…')).toBeTruthy();
    expect(screen.getByTestId('contributions-status')).toHaveTextContent('submitting');
  });

  });

describe('ContributionsSheetView 8', () => {
it('renders the transfer, error, and settled receipt blocks', () => {
    render(
      <ContributionsSheetView
        {...viewProps({ channel: 'bank-transfer', submission: settledWithTransfer })}
      />,
    );
    expect(screen.getByTestId('contributions-transfer-account')).toHaveTextContent('0123456789');
    expect(screen.getByTestId('contributions-transfer-expiry')).toHaveTextContent('Valid for 24 hours');
    expect(screen.getByTestId('contributions-error')).toHaveTextContent('Partial failure');
    expect(screen.getByTestId('contributions-receipt')).toHaveTextContent('NGN 12.50');
  });
;

  });

describe('ContributionsSheetView 9', () => {
it('dismisses the keyboard from the amount header in the E2E env', () => {
    process.env.EXPO_PUBLIC_E2E_VERIFICATION_STATUS = 'verified';
    const dismiss = jest.spyOn(Keyboard, 'dismiss').mockImplementation(() => undefined);
    try {
      render(<ContributionsSheetView {...viewProps()} />);
      fireEvent.press(screen.getByTestId('contributions-amount-header'));
      expect(dismiss).toHaveBeenCalledTimes(1);
    } finally {
      dismiss.mockRestore();
      delete process.env.EXPO_PUBLIC_E2E_VERIFICATION_STATUS;
    }
  });

  });

describe('ContributionsSheetView 10', () => {
it('keeps the amount header non-interactive when the E2E env is unset', () => {
    delete process.env.EXPO_PUBLIC_E2E_VERIFICATION_STATUS;
    const dismiss = jest.spyOn(Keyboard, 'dismiss').mockImplementation(() => undefined);
    try {
      render(<ContributionsSheetView {...viewProps()} />);
      fireEvent.press(screen.getByTestId('contributions-amount-header'));
      expect(dismiss).not.toHaveBeenCalled();
    } finally {
      dismiss.mockRestore();
    }
  });

  });

describe('ContributionsSheetView 11', () => {
it('keeps the amount header non-interactive in a production build even with the env set', () => {
    process.env.EXPO_PUBLIC_E2E_VERIFICATION_STATUS = 'verified';
    const slot = globalThis as unknown as { __DEV__?: unknown };
    const previous = slot.__DEV__;
    slot.__DEV__ = false;
    const dismiss = jest.spyOn(Keyboard, 'dismiss').mockImplementation(() => undefined);
    try {
      render(<ContributionsSheetView {...viewProps()} />);
      fireEvent.press(screen.getByTestId('contributions-amount-header'));
      expect(dismiss).not.toHaveBeenCalled();
    } finally {
      dismiss.mockRestore();
      delete process.env.EXPO_PUBLIC_E2E_VERIFICATION_STATUS;
      slot.__DEV__ = previous;
    }
  });

  });

describe('ContributionsSheetView 12', () => {
it('labels the amount input with its currency and uses the decimal keypad', () => {
    const props = viewProps({ currency: 'USD' });
    render(<ContributionsSheetView {...props} />);
    const input = screen.getByTestId('contributions-amount-input');
    expect(input.props.accessibilityLabel).toBe('Amount in USD');
    expect(input.props.keyboardType).toBe('decimal-pad');
  });

  });

describe('ContributionsSheetView 13', () => {
it('announces submission errors as a live alert region', () => {
    const failing = viewProps({
      submission: { ...idle, phase: 'error', error: 'Contribution denied' },
    });
    render(<ContributionsSheetView {...failing} />);
    const error = screen.getByTestId('contributions-error');
    expect(error.props.accessibilityRole).toBe('alert');
    expect(error.props.accessibilityLiveRegion).toBe('polite');
  });
});
