import { describe, expect, it } from 'vitest'
import config from '../../playwright.config'

/**
 * The release gate depends on reduced-motion mode: the dialog's full-screen
 * backdrop blur otherwise drops headless WebKit to ~1 fps, which makes
 * Playwright's two-frame stability check consume the UX timing budget.
 *
 * Playwright Test silently ignores a top-level `reducedMotion` key, so this
 * asserts the option is forwarded where it actually takes effect.
 */
describe('release-gate Playwright configuration', () => {
  it('forwards reduced motion through contextOptions', () => {
    expect(config.use?.contextOptions?.reducedMotion).toBe('reduce')
  })
})
