import { describe, expect, it } from 'vitest'
import {
  alertBase,
  alertVariants,
  badgeBase,
  badgeVariants,
  buttonBase,
  buttonSizes,
  buttonVariants,
  cardBase,
  fieldBase,
  inputBase,
  labelBase,
  pageHeader,
  pageSubtitle,
  pageTitle,
  tableBase,
  tableBodyCell,
  tableHead,
  tableHeadCell,
  tableWrapper,
} from './primitives'

function expectTailwindTokens(value: string) {
  expect(value.trim().length).toBeGreaterThan(0)
  expect(value).not.toContain('--')
  expect(value).not.toContain('var(')
  expect(value).not.toContain('!important')
}

describe('primitives', () => {
  it('exposes non-empty token-only base strings', () => {
    for (const value of [
      buttonBase,
      fieldBase,
      labelBase,
      inputBase,
      cardBase,
      badgeBase,
      tableWrapper,
      tableBase,
      tableHead,
      tableHeadCell,
      tableBodyCell,
      alertBase,
      pageTitle,
      pageSubtitle,
      pageHeader,
    ]) {
      expectTailwindTokens(value)
    }
  })

  it('defines every button variant and size', () => {
    expect(Object.keys(buttonVariants).sort()).toEqual(['danger', 'ghost', 'outline', 'primary', 'secondary'])
    expect(Object.keys(buttonSizes).sort()).toEqual(['icon', 'md', 'sm'])
    for (const value of [...Object.values(buttonVariants), ...Object.values(buttonSizes)]) {
      expectTailwindTokens(value)
    }
  })

  it('defines every badge and alert variant', () => {
    expect(Object.keys(badgeVariants).sort()).toEqual(['danger', 'info', 'neutral', 'success', 'warning'])
    expect(Object.keys(alertVariants).sort()).toEqual(['error', 'info', 'success', 'warning'])
    for (const value of [...Object.values(badgeVariants), ...Object.values(alertVariants)]) {
      expectTailwindTokens(value)
    }
  })
})
