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
    fireEvent.press(screen.getByTestId('contribution-form-currency-GBP'));
    expect(form.onCurrency).toHaveBeenCalledWith('GBP');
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
    fireEvent.press(screen.getByTestId('contribution-checkout-open'));
    expect(onOpenCheckout).toHaveBeenCalledTimes(1);
    fireEvent.press(screen.getByTestId('contribution-checkout-dismiss'));
    expect(onDismissCheckout).toHaveBeenCalledTimes(1);
  });
});
