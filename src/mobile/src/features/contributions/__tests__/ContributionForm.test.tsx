/**
 * T065 ContributionForm: category, amount, currency, and channel inputs route
 * to their handlers; the submit control honours `canSubmit` and `submitting`;
 * messages and dedicated-account details render from props.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS: no `any`.
 */

import { fireEvent, render, screen } from '@testing-library/react-native';

import type { ContributionCategory } from '../api/contributionTypes';
import { ContributionForm, type ContributionFormProps } from '../components/ContributionForm';

const CATEGORIES: readonly ContributionCategory[] = [
  { id: '7', name: 'Tithe', type: 'TITHE', active: true },
];

function props(overrides: Partial<ContributionFormProps> = {}): ContributionFormProps {
  return {
    categories: CATEGORIES,
    selectedCategoryId: '7',
    amount: '12.50',
    currency: 'NGN',
    channel: 'PAYSTACK_CHECKOUT',
    onCategory: jest.fn(),
    onAmount: jest.fn(),
    onCurrency: jest.fn(),
    onChannel: jest.fn(),
    onSubmit: jest.fn(),
    canSubmit: true,
    submitting: false,
    ...overrides,
  };
}

describe('ContributionForm inputs', () => {
  it('routes the amount change and the category press', () => {
    const form = props();
    render(<ContributionForm {...form} />);
    fireEvent.changeText(screen.getByTestId('contribution-form-amount-input'), '20');
    expect(form.onAmount).toHaveBeenCalledWith('20');
    fireEvent.press(screen.getByTestId('contribution-form-categories-item-7'));
    expect(form.onCategory).toHaveBeenCalledWith('7');
  });

  it('routes the currency and channel choices', () => {
    const form = props();
    render(<ContributionForm {...form} />);
    fireEvent.press(screen.getByTestId('contribution-form-currency-NGN'));
    expect(form.onCurrency).toHaveBeenCalledWith('NGN');
    // Owner decision: USD/GBP are never offered for a new contribution.
    expect(screen.queryByTestId('contribution-form-currency-USD')).toBeNull();
    expect(screen.queryByTestId('contribution-form-currency-GBP')).toBeNull();
    fireEvent.press(screen.getByTestId('contribution-form-channel-DEDICATED_VIRTUAL_ACCOUNT'));
    expect(form.onChannel).toHaveBeenCalledWith('DEDICATED_VIRTUAL_ACCOUNT');
  });
});

describe('ContributionForm submit control', () => {
  it('fires submit when enabled', () => {
    const form = props();
    render(<ContributionForm {...form} />);
    fireEvent.press(screen.getByTestId('contribution-form-submit'));
    expect(form.onSubmit).toHaveBeenCalledTimes(1);
  });

  it('blocks submit when invalid or already submitting', () => {
    const onSubmit = jest.fn();
    const { rerender } = render(<ContributionForm {...props({ canSubmit: false, onSubmit })} />);
    expect(screen.getByTestId('contribution-form-submit').props.accessibilityState).toEqual({
      disabled: true,
    });
    fireEvent.press(screen.getByTestId('contribution-form-submit'));
    expect(onSubmit).not.toHaveBeenCalled();
    rerender(<ContributionForm {...props({ submitting: true, onSubmit })} />);
    expect(screen.getByText('Starting...')).toBeTruthy();
  });
});

describe('ContributionForm messages', () => {
  it('renders the category, submit, and transfer errors', () => {
    render(
      <ContributionForm
        {...props({
          errors: { categoryId: 'Choose a category.', amount: 'Bad amount.' },
          submissionError: 'Access denied',
          transferError: 'Account unavailable',
        })}
      />,
    );
    expect(screen.getByText('Choose a category.')).toBeTruthy();
    expect(screen.getByText('Bad amount.')).toBeTruthy();
    expect(screen.getByText('Access denied')).toBeTruthy();
    expect(screen.getByText('Account unavailable')).toBeTruthy();
  });

  it('renders the dedicated account details with expiry', () => {
    render(
      <ContributionForm
        {...props({
          transfer: {
            bankName: 'Bank',
            accountNumber: '0123',
            accountName: 'NKST',
            expiresAt: '2026-01-01T10:00:00Z',
          },
        })}
      />,
    );
    expect(screen.getByTestId('contribution-transfer-bank')).toHaveTextContent('Bank');
    expect(screen.getByTestId('contribution-transfer-number')).toHaveTextContent('0123');
    expect(screen.getByTestId('contribution-transfer-name')).toHaveTextContent('NKST');
    expect(screen.getByText(/Expires 2026-01-01 10:00 UTC/)).toBeTruthy();
  });
});

describe('ContributionForm checkout follow-up', () => {
  it('renders the created checkout and routes open and dismiss', () => {
    const onOpenCheckout = jest.fn();
    const onDismissCheckout = jest.fn();
    render(<ContributionForm {...props({
      checkoutUrl: 'https://checkout.example/x',
      canSubmit: false,
      onOpenCheckout,
      onDismissCheckout,
    })} />);

    expect(screen.getByTestId('contribution-checkout-url')).toBeTruthy();
    expect(screen.getByText('Contribution started. Open the secure checkout to pay.')).toBeTruthy();
    fireEvent.press(screen.getByTestId('contribution-checkout-open'));
    expect(onOpenCheckout).toHaveBeenCalledTimes(1);
    fireEvent.press(screen.getByTestId('contribution-checkout-dismiss'));
    expect(onDismissCheckout).toHaveBeenCalledTimes(1);
  });
});

describe('ContributionForm payment guidance', () => {
  it('guides a bank transfer instead of the hosted checkout', () => {
    render(
      <ContributionForm
        {...props({
          checkoutUrl: null,
          awaitingPayment: true,
          checkoutChannel: 'DEDICATED_VIRTUAL_ACCOUNT',
        })}
      />,
    );
    expect(screen.getByText(/Transfer to the account below/)).toBeTruthy();
  });

  it('does not ask for payment on a settled contribution', () => {
    render(
      <ContributionForm
        {...props({
          checkoutUrl: null,
          awaitingPayment: true,
          checkoutStatus: 'SETTLED',
          checkoutChannel: 'DEDICATED_VIRTUAL_ACCOUNT',
        })}
      />,
    );
    expect(screen.getByText(/settled/i)).toBeTruthy();
  });
});

describe('ContributionForm checkout controls', () => {
  it('keeps the dismiss control reachable when the contribution has no URL', () => {
    const onDismissCheckout = jest.fn();
    render(<ContributionForm {...props({
      checkoutUrl: null,
      awaitingPayment: true,
      canSubmit: false,
      onDismissCheckout,
    })} />);

    expect(screen.queryByTestId('contribution-checkout-open')).toBeNull();
    fireEvent.press(screen.getByTestId('contribution-checkout-dismiss'));
    expect(onDismissCheckout).toHaveBeenCalledTimes(1);
  });

  it('gives the dismiss control a 44x44 touch target (L6)', () => {
    render(<ContributionForm {...props({ checkoutUrl: 'https://checkout.example/x' })} />);
    expect(screen.getByTestId('contribution-checkout-dismiss')).toHaveStyle({
      minHeight: 44,
      minWidth: 44,
    });
  });

  it('renders the checkout open error', () => {
    render(<ContributionForm {...props({
      checkoutUrl: 'https://checkout.example/x',
      checkoutError: 'Could not open the checkout page. Try again.',
    })} />);
    expect(screen.getByTestId('contribution-form-checkout-error')).toHaveTextContent(
      'Could not open the checkout page. Try again.',
    );
  });
});
