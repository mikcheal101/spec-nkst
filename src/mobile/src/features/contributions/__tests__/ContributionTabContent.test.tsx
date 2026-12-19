/**
 * M5: the Give tab opens only an https checkout URL, catches a rejected
 * platform opener, and shows the failure instead of leaving an unhandled
 * rejection.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import { fireEvent, render, screen } from '@testing-library/react-native';
import { Linking } from 'react-native';

import type { UseContributionCategoriesResult } from '../hooks/useContributionCategories';
import type { UseContributionFormResult } from '../hooks/useContributionForm';
import { GiveTab, isSafeCheckoutUrl } from '../components/ContributionTabContent';

const CHECKOUT_URL = 'https://checkout.paystack.com/abc';

function formOf(overrides: Partial<UseContributionFormResult> = {}): UseContributionFormResult {
  return {
    draft: { categoryId: '7', amount: '12.50', currency: 'NGN', channel: 'PAYSTACK_CHECKOUT' },
    dispatch: jest.fn(),
    errors: {},
    amountMinor: 1250,
    canSubmit: true,
    submission: {
      phase: 'idle',
      submitting: false,
      error: null,
      contribution: null,
      submit: jest.fn(async () => null),
      reset: jest.fn(),
    },
    transfer: null,
    transferError: null,
    checkoutUrl: CHECKOUT_URL,
    checkoutChannel: null,
    checkoutStatus: null,
    awaitingPayment: true,
    dismissCheckout: jest.fn(),
    submit: jest.fn(async () => undefined),
    ...overrides,
  };
}

const CATEGORIES: UseContributionCategoriesResult = {
  categories: [],
  loading: false,
  error: null,
  reload: jest.fn(async () => undefined),
};

describe('isSafeCheckoutUrl', () => {
  it('accepts only absolute https URLs', () => {
    expect(isSafeCheckoutUrl(CHECKOUT_URL)).toBe(true);
    expect(isSafeCheckoutUrl('https://')).toBe(false);
    expect(isSafeCheckoutUrl('http://checkout.paystack.com/abc')).toBe(false);
    expect(isSafeCheckoutUrl('intent://evil')).toBe(false);
    expect(isSafeCheckoutUrl('javascript:alert(1)')).toBe(false);
  });
});

describe('GiveTab checkout opener (M5)', () => {
  let openURL: jest.SpyInstance;

  beforeEach(() => {
    openURL = jest.spyOn(Linking, 'openURL').mockResolvedValue(undefined);
  });

  afterEach(() => {
    openURL.mockRestore();
  });

  it('opens an https checkout URL', () => {
    render(<GiveTab form={formOf()} categories={CATEGORIES} />);
    fireEvent.press(screen.getByTestId('contribution-checkout-open'));
    expect(openURL).toHaveBeenCalledWith(CHECKOUT_URL);
  });

  it.each(['intent://evil', 'javascript:alert(1)'])('refuses to open %s', (url) => {
    render(<GiveTab form={formOf({ checkoutUrl: url })} categories={CATEGORIES} />);
    fireEvent.press(screen.getByTestId('contribution-checkout-open'));
    expect(openURL).not.toHaveBeenCalled();
    expect(screen.getByTestId('contribution-form-checkout-error')).toBeTruthy();
  });

  it('renders an error when the platform opener rejects', async () => {
    openURL.mockRejectedValueOnce(new Error('no handler'));
    render(<GiveTab form={formOf()} categories={CATEGORIES} />);
    fireEvent.press(screen.getByTestId('contribution-checkout-open'));
    expect(await screen.findByText('Could not open the checkout page. Try again.')).toBeTruthy();
  });
});

describe('GiveTab checkout failure reset (M5)', () => {
  it('clears a stale checkout failure when the URL changes', () => {
    const { rerender } = render(
      <GiveTab form={formOf({ checkoutUrl: 'intent://evil' })} categories={CATEGORIES} />,
    );
    fireEvent.press(screen.getByTestId('contribution-checkout-open'));
    expect(screen.getByTestId('contribution-form-checkout-error')).toBeTruthy();

    rerender(<GiveTab form={formOf({ checkoutUrl: CHECKOUT_URL })} categories={CATEGORIES} />);

    expect(screen.queryByTestId('contribution-form-checkout-error')).toBeNull();
  });

  it('clears a stale checkout failure when the checkout is dismissed', () => {
    const dismissCheckout = jest.fn();
    render(
      <GiveTab
        form={formOf({ checkoutUrl: 'intent://evil', dismissCheckout })}
        categories={CATEGORIES}
      />,
    );
    fireEvent.press(screen.getByTestId('contribution-checkout-open'));
    expect(screen.getByTestId('contribution-form-checkout-error')).toBeTruthy();

    fireEvent.press(screen.getByTestId('contribution-checkout-dismiss'));

    expect(screen.queryByTestId('contribution-form-checkout-error')).toBeNull();
    expect(dismissCheckout).toHaveBeenCalledTimes(1);
  });
});
