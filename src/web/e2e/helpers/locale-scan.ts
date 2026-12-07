import { expect, type Page } from '@playwright/test'

/**
 * T006 — locale key-leak DOM-scan helper (contracts/screen-layout.md).
 *
 * Fails a spec when visible page text contains a raw i18n key instead of a
 * translation, and iterates every bundled locale so the scan covers
 * `en/es/fr/ha/ig/tiv/yo` (the resources registered in
 * `src/web/src/shared/i18n/i18n.ts`).
 */

/** Every locale bundled by `src/web/src/shared/i18n/i18n.ts`. */
export const BUNDLED_LOCALES = ['en', 'es', 'fr', 'ha', 'ig', 'tiv', 'yo'] as const

export type BundledLocale = (typeof BUNDLED_LOCALES)[number]

/**
 * Raw i18n-key pattern: dotted keys like `section.key` or `section.key.more`.
 *
 * - `\b[a-zA-Z]` — keys start with a letter, so version strings like `1.2.3`
 *   never match.
 * - `[a-zA-Z0-9_-]*` per segment — matches the camel/snake/kebab segments used
 *   across `src/web/src/shared/i18n/*.json`.
 * - `(?:\.[a-zA-Z0-9_-]+)+` — at least one dot with a non-empty tail, so plain
 *   words (`Profile`) and single tokens never match.
 */
export const RAW_I18N_KEY_PATTERN = /\b[a-zA-Z][a-zA-Z0-9_-]*(?:\.[a-zA-Z0-9_-]+)+\b/g

/**
 * Last-segment tails that look dotted but are never locale keys (file
 * extensions and domain TLDs, e.g. `report.json` or `example.com`).
 */
const NON_KEY_TAILS = new Set([
  'com',
  'org',
  'net',
  'io',
  'dev',
  'app',
  'json',
  'ts',
  'tsx',
  'js',
  'css',
  'html',
  'svg',
  'png',
  'jpg',
])

/** Common prose abbreviations (`e.g.`, `i.e.`) that match the dotted shape. */
const PROSE_ABBREVIATIONS = new Set(['e.g', 'i.e'])

export interface LocaleScanOptions {
  /** Subtree to scan; defaults to the whole `body`. */
  scope?: string
  /** Extra patterns to exclude (known-technical strings that look like keys). */
  ignore?: RegExp[]
}

/** Pure collector over visible strings: deduped, sorted offending keys. */
export function collectRawI18nKeys(texts: string[], ignore: RegExp[] = []): string[] {
  const found = new Set<string>()
  for (const text of texts) {
    for (const match of text.match(RAW_I18N_KEY_PATTERN) ?? []) {
      const tail = match.split('.').pop()?.toLowerCase() ?? ''
      if (NON_KEY_TAILS.has(tail)) continue
      if (PROSE_ABBREVIATIONS.has(match.toLowerCase())) continue
      if (ignore.some((pattern) => pattern.test(match))) continue
      found.add(match)
    }
  }
  return [...found].sort()
}

/**
 * Collect visible text nodes under `scope`, skipping hidden subtrees and
 * non-rendered elements (`script`/`style`/`noscript`, plus `option` text that
 * only renders inside an open native dropdown such as the language switcher).
 */
export async function collectVisibleTexts(page: Page, scope = 'body'): Promise<string[]> {
  return page.locator(scope).evaluate((root) => {
    const texts: string[] = []
    const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT)
    let node = walker.nextNode()
    while (node) {
      const value = node.nodeValue ?? ''
      const parent = node.parentElement
      if (value.trim() && parent) {
        const tag = parent.tagName.toLowerCase()
        if (!['script', 'style', 'noscript', 'option'].includes(tag)) {
          const rect = parent.getBoundingClientRect()
          const style = window.getComputedStyle(parent)
          if (
            rect.width > 0 &&
            rect.height > 0 &&
            style.visibility !== 'hidden' &&
            style.display !== 'none'
          ) {
            texts.push(value)
          }
        }
      }
      node = walker.nextNode()
    }
    return texts
  })
}

/** Fail with the list of offending strings when any raw key is visible. */
export async function expectNoRawI18nKeys(
  page: Page,
  options: LocaleScanOptions = {},
): Promise<void> {
  const texts = await collectVisibleTexts(page, options.scope)
  const keys = collectRawI18nKeys(texts, options.ignore)
  expect(keys, `raw i18n keys visible: ${keys.join(', ')}`).toEqual([])
}

/**
 * Set the app locale for a spec.
 *
 * The app exposes a UI locale switcher (a `select` offering the bundled locale
 * codes — `LanguageSwitcher` in the logged-out header and the matching select
 * in the authenticated layout), and persists the choice in the `i18nextLng`
 * `localStorage` key that `i18n.ts` reads at startup. When a switcher select
 * is visible, the helper drives it; otherwise (e.g. a screen without the
 * switcher mounted) it writes the same storage key directly and reloads, which
 * is exactly what specs must do for switcher-less surfaces.
 */
export async function setLocale(page: Page, lng: string): Promise<void> {
  const selects = page.locator('select')
  const count = await selects.count()
  for (let index = 0; index < count; index += 1) {
    const select = selects.nth(index)
    if (!(await select.isVisible())) continue
    const values = await select
      .locator('option')
      .evaluateAll((options) => options.map((option) => (option as HTMLOptionElement).value))
    if (values.includes(lng)) {
      await select.selectOption(lng)
      await page
        .waitForFunction((code: string) => localStorage.getItem('i18nextLng') === code, lng, {
          timeout: 5000,
        })
        .catch(() => undefined)
      return
    }
  }

  await page.evaluate((code: string) => {
    localStorage.setItem('i18nextLng', code)
  }, lng)
  await page.reload()
}

/** Run a scan callback once per bundled locale (defaults to all seven). */
export async function forEachBundledLocale(
  page: Page,
  callback: (lng: BundledLocale) => Promise<unknown>,
  locales: readonly BundledLocale[] = BUNDLED_LOCALES,
): Promise<void> {
  for (const lng of locales) {
    await setLocale(page, lng)
    await callback(lng)
  }
}

/**
 * T026 — 40% long-string expansion matrix (spec 018 US5, FR-013 / SC-003).
 *
 * Multi-locale risk coverage: a translated string can run at least 40%
 * longer than its base text. These fixtures are pseudo-locale stress strings,
 * not real translations. Each bundled locale pairs with pre-expanded samples
 * so the locale-plus-zoom suite can load a long-string locale at 375 px and
 * 200% zoom and confirm wrap-first behaviour. Existing exports above
 * (`BUNDLED_LOCALES`, scan helpers, `setLocale`, `forEachBundledLocale`) stay
 * unchanged.
 */

/** Required text-expansion ratio for long-string risk coverage (40%). */
export const LONG_STRING_EXPANSION_RATIO = 0.4

/** Wrappable pad unit used to reach the expansion target (spaces allow wrap). */
export const LONG_STRING_PAD_UNIT = ' · more'

/** Representative critical labels (navigation, buttons, headers, form labels). */
export const LONG_STRING_BASE_SAMPLES: readonly string[] = [
  'Members',
  'Churches',
  'Save changes',
  'Church name',
  'Search members',
  'Confirm delete',
]

/** Expand `text` to at least `(1 + ratio)` times its length. */
export function expandWithLongString(
  text: string,
  ratio: number = LONG_STRING_EXPANSION_RATIO,
): string {
  const base = text.length > 0 ? text : 'Label'
  const target = Math.ceil(base.length * (1 + ratio))
  if (base.length >= target) return base
  let expanded = base
  while (expanded.length < target) expanded += LONG_STRING_PAD_UNIT
  return expanded
}

/** True when `expanded` reaches at least `(1 + ratio)` times `baseLength`. */
export function meetsExpansionRatio(
  expanded: string,
  baseLength: number,
  ratio: number = LONG_STRING_EXPANSION_RATIO,
): boolean {
  if (baseLength <= 0) return expanded.length > 0
  return expanded.length >= Math.ceil(baseLength * (1 + ratio))
}

function buildLongStringSamples(locale: BundledLocale): readonly string[] {
  return LONG_STRING_BASE_SAMPLES.map((sample) => expandWithLongString(`[${locale}] ${sample}`))
}

/** One bundled locale paired with its pre-expanded stress samples. */
export interface LongStringLocaleCase {
  readonly locale: BundledLocale
  readonly samples: readonly string[]
}

/** Pre-expanded pseudo-locale samples per bundled locale (each at least +40%). */
export const LONG_STRING_FIXTURES: Record<BundledLocale, readonly string[]> = {
  en: buildLongStringSamples('en'),
  es: buildLongStringSamples('es'),
  fr: buildLongStringSamples('fr'),
  ha: buildLongStringSamples('ha'),
  ig: buildLongStringSamples('ig'),
  tiv: buildLongStringSamples('tiv'),
  yo: buildLongStringSamples('yo'),
}

/** Locale matrix for long-string coverage (one entry per bundled locale). */
export const LONG_STRING_LOCALE_MATRIX: readonly LongStringLocaleCase[] = BUNDLED_LOCALES.map(
  (locale) => ({
    locale,
    samples: LONG_STRING_FIXTURES[locale],
  }),
)

/**
 * Expand visible text under `scope` in place to simulate a 40%-longer
 * locale. Runs after `setLocale` so the stress applies per bundled locale.
 */
export async function applyLongStringExpansion(
  page: Page,
  scope = 'body',
  ratio: number = LONG_STRING_EXPANSION_RATIO,
): Promise<void> {
  await page.locator(scope).evaluate(
    (root, expansionRatio) => {
      const unit = ' · more'
      const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT)
      const nodes: Text[] = []
      let node = walker.nextNode()
      while (node) {
        if ((node.nodeValue ?? '').trim()) nodes.push(node as Text)
        node = walker.nextNode()
      }
      for (const textNode of nodes) {
        const value = textNode.nodeValue ?? ''
        const target = Math.ceil(value.length * (1 + expansionRatio))
        if (value.length >= target) continue
        let expanded = value
        while (expanded.length < target) expanded += unit
        textNode.nodeValue = expanded
      }
    },
    ratio,
  )
}

/** Run a callback once per bundled locale with long-string stress applied. */
export async function forEachLongStringLocale(
  page: Page,
  callback: (lng: BundledLocale, samples: readonly string[]) => Promise<unknown>,
  locales: readonly BundledLocale[] = BUNDLED_LOCALES,
): Promise<void> {
  for (const lng of locales) {
    await setLocale(page, lng)
    await applyLongStringExpansion(page)
    await callback(lng, LONG_STRING_FIXTURES[lng])
  }
}
