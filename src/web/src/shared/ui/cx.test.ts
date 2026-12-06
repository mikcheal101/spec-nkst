import { describe, expect, it } from 'vitest'
import { cx } from './cx'

describe('cx', () => {
  it('joins truthy strings', () => {
    expect(cx('a', 'b', 'c')).toBe('a b c')
  })

  it('ignores falsy values', () => {
    expect(cx('a', undefined, null, false, '', 'b')).toBe('a b')
  })

  it('keeps numeric values', () => {
    expect(cx('a', 0, 3, 'b')).toBe('a 3 b')
  })

  it('flattens nested arrays', () => {
    expect(cx('a', ['b', ['c', false, ['d']]])).toBe('a b c d')
  })

  it('drops empty nested arrays', () => {
    expect(cx('a', [], ['', null])).toBe('a')
  })

  it('keeps object keys whose value is truthy', () => {
    expect(cx({ active: true, hidden: false, empty: null, missing: undefined }, 'base')).toBe('active base')
  })

  it('returns an empty string when nothing is provided', () => {
    expect(cx()).toBe('')
  })
})
