/**
 * T062 Amount and currency validation. Owner decision: contributions accept
 * NGN only (USD/GBP are legacy history values).
 *
 * Covers the currency union, the per-currency rules, minor-unit parsing,
 * amount messages, and the draft validator that gates the payment form.
 *
 * Runner: Jest. Strict TS: no `any`.
 */

import {
  CONTRIBUTION_CURRENCIES,
  amountErrorOf,
  currencyRuleOf,
  isContributionCurrency,
  parseAmountToMinor,
  validateContributionDraft,
} from '../validation/contributionValidation';

describe('isContributionCurrency', () => {
  it('accepts exactly NGN', () => {
    expect(CONTRIBUTION_CURRENCIES).toEqual(['NGN']);
    for (const code of CONTRIBUTION_CURRENCIES) {
      expect(isContributionCurrency(code)).toBe(true);
    }
  });

  it('rejects legacy and unknown currencies and non-string values', () => {
    expect(isContributionCurrency('USD')).toBe(false);
    expect(isContributionCurrency('GBP')).toBe(false);
    expect(isContributionCurrency('EUR')).toBe(false);
    expect(isContributionCurrency(null)).toBe(false);
    expect(isContributionCurrency(3)).toBe(false);
  });
});

describe('currencyRuleOf', () => {
  it('returns a two-decimal rule for every currency', () => {
    for (const code of CONTRIBUTION_CURRENCIES) {
      const rule = currencyRuleOf(code);
      expect(rule.code).toBe(code);
      expect(rule.fractionDigits).toBe(2);
      expect(rule.label.length).toBeGreaterThan(0);
    }
  });
});

describe('parseAmountToMinor', () => {
  it('parses whole and fractional entries', () => {
    expect(parseAmountToMinor('12.50')).toBe(1250);
    expect(parseAmountToMinor('10')).toBe(1000);
    expect(parseAmountToMinor('0.01')).toBe(1);
    expect(parseAmountToMinor(' 7.5 ')).toBe(750);
  });

  it('rejects blank, zero, signed, and malformed entries', () => {
    expect(parseAmountToMinor('')).toBeNull();
    expect(parseAmountToMinor('0')).toBeNull();
    expect(parseAmountToMinor('0.00')).toBeNull();
    expect(parseAmountToMinor('-5')).toBeNull();
    expect(parseAmountToMinor('1,000')).toBeNull();
    expect(parseAmountToMinor('abc')).toBeNull();
    expect(parseAmountToMinor('.50')).toBeNull();
  });

  it('rejects over-precise and oversized entries', () => {
    expect(parseAmountToMinor('1.234')).toBeNull();
    expect(parseAmountToMinor('1.2.3')).toBeNull();
    expect(parseAmountToMinor('1234567890123')).toBeNull();
  });
});

describe('amountErrorOf', () => {
  it('names the empty and invalid cases', () => {
    expect(amountErrorOf('')).toContain('Enter an amount');
    expect(amountErrorOf('abc')).toContain('positive amount');
  });

  it('accepts a valid amount', () => {
    expect(amountErrorOf('12.50')).toBeNull();
  });
});

const VALID_DRAFT = {
  categoryId: '7',
  amount: '12.50',
  currency: 'NGN',
  channel: 'PAYSTACK_CHECKOUT',
} as const;

describe('validateContributionDraft', () => {
  it('returns no errors for a complete draft', () => {
    expect(validateContributionDraft(VALID_DRAFT)).toEqual({});
  });

  it('requires a category', () => {
    expect(validateContributionDraft({ ...VALID_DRAFT, categoryId: null }).categoryId).toBeDefined();
    expect(validateContributionDraft({ ...VALID_DRAFT, categoryId: '  ' }).categoryId).toBeDefined();
  });

  it('requires a supported currency', () => {
    const errors = validateContributionDraft({ ...VALID_DRAFT, currency: 'EUR' });
    expect(errors.currency).toBeDefined();
    expect(errors.amount).toBeUndefined();
  });

  it('requires a valid amount for the chosen currency', () => {
    expect(validateContributionDraft({ ...VALID_DRAFT, amount: '' }).amount).toBeDefined();
    expect(validateContributionDraft({ ...VALID_DRAFT, amount: '0' }).amount).toBeDefined();
  });

  it('rejects a draft whose currency contradicts the fund (CURRENCY_MISMATCH)', () => {
    const errors = validateContributionDraft({ ...VALID_DRAFT, currency: 'USD' }, 'NGN');
    expect(errors.currency).toContain('NGN only');
    expect(errors.amount).toBeUndefined();
  });

  it('rejects any draft against a non-NGN legacy fund', () => {
    expect(validateContributionDraft(VALID_DRAFT, 'USD').currency).toContain('USD only');
  });

  it('ignores an absent or blank fund currency', () => {
    expect(validateContributionDraft(VALID_DRAFT, null)).toEqual({});
    expect(validateContributionDraft(VALID_DRAFT, '  ')).toEqual({});
  });

  it('requires a payment channel', () => {
    expect(validateContributionDraft({ ...VALID_DRAFT, channel: '' }).channel).toBeDefined();
  });
});
