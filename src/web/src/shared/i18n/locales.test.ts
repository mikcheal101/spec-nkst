import { describe, expect, it } from 'vitest'
import en from './en.json'
import es from './es.json'
import fr from './fr.json'
import ha from './ha.json'
import ig from './ig.json'
import tiv from './tiv.json'
import yo from './yo.json'
import i18n from './i18n'

const locales: Record<string, unknown> = { en, es, fr, ha, ig, tiv, yo }

const nonEnglishLocales = Object.keys(locales).filter((locale) => locale !== 'en')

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
  'credentials.title',
  'credentials.description',
  'credentials.username',
  'credentials.temporaryPassword',
  'credentials.expiresAt',
  'credentials.copy',
  'credentials.copied',
  'credentials.shownOnce',
  'credentials.dismiss',
  'credentials.status.ISSUED',
  'credentials.status.PENDING',
  'credentials.status.FAILED',
  'credentials.retry',
  'credentials.copyFailed',
  'members.churchRequired',
  'members.churchInactive',
  'members.churchSearch.label',
  'members.churchSearch.placeholder',
  'members.churchSearch.listLabel',
  'members.churchSearch.loading',
  'members.churchSearch.loadingMore',
  'members.churchSearch.loadMore',
  'members.churchSearch.noResults',
  'members.churchSearch.noResultsHint',
  'members.churchSearch.endOfResults',
  'members.churchSearch.error',
  'members.churchSearch.retry',
  'members.churchSearch.total',
  'members.churchSearch.selected',
  'members.churchSearch.clear',
  'scoping.noManagedChurches',
  'scoping.selfRoleForbidden',
  'scoping.selfTargetForbidden',
  'scoping.readOnlyProfileHeading',
  'scoping.directoryUnavailable',
  'scoping.noAccessEmptyState',
  'scoping.governanceUnavailable',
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

/**
 * T008 — missing-key fallback for the Profile/Onboarding screens.
 *
 * Per inventory-locale.md the whole `onboarding.*` namespace and all ten
 * `profile.account.*` keys are absent from every bundle (and es/ig/yo lack
 * the top-level `profile` section entirely), so t() currently returns raw
 * dotted keys. These tests assert translated English resolution with
 * fallback, and MUST FAIL until T025 adds the bundle copy (TDD).
 */
const profileAccountKeys = [
  'profile.account.saved',
  'profile.account.clearNotAllowed',
  'profile.account.saveFailed',
  'profile.account.title',
  'profile.account.description',
  'profile.account.incomplete',
  'profile.account.goToOnboarding',
  'profile.account.clear',
  'profile.account.clearWarning',
  'profile.account.confirmClear',
]

const onboardingKeys = [
  'onboarding.title',
  'onboarding.description',
  'onboarding.passwordFirst',
  'onboarding.goToPassword',
  'onboarding.save',
  'onboarding.saving',
  'onboarding.signedInAs',
  'onboarding.steps.password',
  'onboarding.steps.passwordDone',
  'onboarding.steps.passwordPending',
  'onboarding.steps.profile',
  'onboarding.steps.profileDone',
  'onboarding.steps.profilePending',
  'onboarding.fields.fullName',
  'onboarding.fields.email',
  'onboarding.fields.phoneNumber',
  'onboarding.conflicts.email',
  'onboarding.conflicts.phone',
  'onboarding.errors.fullNameRequired',
  'onboarding.errors.fullNameTooLong',
  'onboarding.errors.emailRequired',
  'onboarding.errors.emailInvalid',
  'onboarding.errors.phoneRequired',
  'onboarding.errors.phoneInvalid',
  'onboarding.errors.clearNotAllowed',
  'onboarding.errors.generic',
  'onboarding.success.title',
  'onboarding.success.description',
  'onboarding.success.continue',
]

const profileOnboardingKeys = [...profileAccountKeys, ...onboardingKeys]

describe('profile/onboarding locale fallback', () => {
  it('resolves every Profile/Onboarding key in `en` (never returns the raw dotted key)', () => {
    const leaked = profileOnboardingKeys.filter((key) => {
      const resolved = i18n.t(key, { lng: 'en' })
      return resolved === key || resolved.trim().length === 0
    })

    expect(leaked, `en is missing ${leaked.join(', ')}`).toEqual([])
  })

  it.each(nonEnglishLocales)('%s falls back to translated English text, never the raw dotted key', (locale) => {
    const leaked: string[] = []
    const wrongFallback: string[] = []

    for (const key of profileOnboardingKeys) {
      const resolved = i18n.t(key, { lng: locale })
      if (resolved === key || resolved.trim().length === 0) {
        leaked.push(key)
        continue
      }
      const own = valueAt(locales[locale], key)
      if ((typeof own !== 'string' || own.trim().length === 0) && resolved !== i18n.t(key, { lng: 'en' })) {
        wrongFallback.push(key)
      }
    }

    expect(leaked, `${locale} leaks raw keys ${leaked.join(', ')}`).toEqual([])
    expect(wrongFallback, `${locale} does not fall back to English for ${wrongFallback.join(', ')}`).toEqual([])
  })

  it.each(Object.keys(locales))('%s bundles the top-level `profile` section', (locale) => {
    const section = (locales[locale] as Record<string, unknown>)['profile']

    expect(section, `${locale} is missing the top-level profile section`).toBeDefined()
    expect(typeof section, `${locale}.profile is not an object`).toBe('object')
  })
})
