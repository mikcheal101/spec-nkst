import { describe, expect, it } from 'vitest'
import config from '../../playwright.config'

/**
 * The release gate depends on reduced-motion mode: the dialog's full-screen
 * backdrop blur otherwise drops headless WebKit to ~1 fps, which makes
 * Playwright's two-frame stability check consume the UX timing budget.
 *
 * Reduced motion is deliberately scoped to the projects that assert UX timing
 * instead of being a global default, so a future accessibility project is not
 * silently forced out of the user's real motion preference. Playwright Test
 * silently ignores a top-level `reducedMotion` key, so this asserts the option
 * is forwarded where it actually takes effect.
 */
const TIMING_SENSITIVE_PROJECTS = [
  'chromium',
  'firefox',
  'webkit',
  'edge',
  'chromium-tablet',
  'chromium-mobile',
]

describe('release-gate Playwright configuration', () => {
  it('forwards reduced motion through each timing-sensitive project', () => {
    expect(config.use?.contextOptions?.reducedMotion).toBeUndefined()

    for (const name of TIMING_SENSITIVE_PROJECTS) {
      const project = config.projects?.find((candidate) => candidate.name === name)
      expect(project, `project ${name} must exist`).toBeDefined()
      expect(
        project?.use?.contextOptions?.reducedMotion,
        `project ${name} must opt into reduced motion`,
      ).toBe('reduce')
    }
  })
})
