import { describe, expect, it } from 'vitest'
import { formatMinor, resolveAmountMinor, toMinor } from '../logic/contributionMoney'

describe('formatMinor', () => {
  it('renders exactly two fraction digits', () => {
    expect(formatMinor(5000, 'NGN')).toBe('NGN 50.00')
    expect(formatMinor(1, 'NGN')).toBe('NGN 0.01')
    expect(formatMinor(123456, 'USD')).toBe('USD 1,234.56')
  })
})

describe('toMinor', () => {
  it('converts major units once with rounding', () => {
    expect(toMinor(10.1)).toBe(1010)
    expect(toMinor(12.345)).toBe(1235)
    expect(toMinor(0)).toBe(0)
  })
})

describe('resolveAmountMinor', () => {
  it('prefers an explicit minor-unit field over a major-unit amount', () => {
    expect(resolveAmountMinor({ amountMinor: 5000, amount: 1 })).toBe(5000)
    expect(resolveAmountMinor({ amount_minor: 250, amount: 999 })).toBe(250)
  })

  it('derives minor units from a major-unit amount when no minor field exists', () => {
    expect(resolveAmountMinor({ amount: 12.34 })).toBe(1234)
    expect(resolveAmountMinor({ amount: 12.345 })).toBe(1235)
  })

  it('returns undefined for missing or non-finite values', () => {
    expect(resolveAmountMinor({})).toBeUndefined()
    expect(resolveAmountMinor(null)).toBeUndefined()
    expect(resolveAmountMinor(undefined)).toBeUndefined()
    expect(resolveAmountMinor({ amountMinor: NaN, amount: 'x' })).toBeUndefined()
    expect(resolveAmountMinor({ amount: Number.POSITIVE_INFINITY })).toBeUndefined()
  })
})
