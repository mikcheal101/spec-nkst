import { describe, expect, it } from 'vitest'
import en from './en.json'
import es from './es.json'
import fr from './fr.json'
import ha from './ha.json'
import ig from './ig.json'
import tiv from './tiv.json'
import yo from './yo.json'

const locales: Record<string, unknown> = { en, es, fr, ha, ig, tiv, yo }

const requiredKeys = [
  'search.placeholder',
  'search.loading',
  'search.noResults',
  'search.error',
  'search.retry',
  'search.groups.churches',
  'search.groups.people',
  'search.more',
  'search.openResult',
  'churches.createdToast',
  'churches.highlighted',
  'dashboard.unavailable',
  'dashboard.unavailableReasons.NO_PROVIDER_CONFIGURED',
  'dashboard.unavailableReasons.PROVIDER_TIMEOUT',
  'dashboard.unavailableReasons.PROVIDER_ERROR',
  'dashboard.unavailableReasons.FORBIDDEN',
]

function valueAt(source: unknown, key: string): unknown {
  return key.split('.').reduce<unknown>((current, segment) => {
    if (current && typeof current === 'object' && segment in current) {
      return (current as Record<string, unknown>)[segment]
    }
    return undefined
  }, source)
}

describe('feature locale coverage', () => {
  it.each(Object.keys(locales))('%s contains every new search, creation, and availability key', (locale) => {
    const missing = requiredKeys.filter((key) => {
      const value = valueAt(locales[locale], key)
      return typeof value !== 'string' || value.trim().length === 0
    })

    expect(missing, `${locale} is missing ${missing.join(', ')}`).toEqual([])
  })

  it('keeps interpolation placeholders consistent with English', () => {
    const placeholders = (text: string) => (text.match(/{{\s*\w+\s*}}/g) ?? []).sort()

    for (const key of ['search.noResults', 'churches.createdToast', 'churches.highlighted']) {
      const expected = placeholders(valueAt(en, key) as string)
      for (const [locale, bundle] of Object.entries(locales)) {
        const actual = placeholders(valueAt(bundle, key) as string)
        expect(actual, `${locale}.${key}`).toEqual(expected)
      }
    }
  })
})
