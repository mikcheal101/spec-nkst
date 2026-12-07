import { expect, test, type Page } from '@playwright/test'
import { loginAsSuperAdmin } from '../tests/helpers/auth'
import {
  BUNDLED_LOCALES,
  expectNoRawI18nKeys,
  forEachBundledLocale,
  setLocale,
} from './helpers/locale-scan'
import { GATED_ROUTE_PERMISSIONS, grantClientPermissions } from './helpers/permission-grant'
import { VIEWPORT_MATRIX } from './helpers/viewport-matrix'

/**
 * T042 — US6 full-route locale key-leak audit (contracts/verification.md §2).
 *
 * Every routed page renders zero raw i18n keys (no visible dotted key such as
 * `profile.account.title` or `onboarding.fields.email`) in every bundled
 * locale (`en/es/fr/ha/ig/tiv/yo`) at every matrix viewport (1920/768/375).
 * Missing bundle entries must fall back to translated English text, never the
 * raw key. Authenticated routes use a real super-admin sign-in; public auth
 * pages run logged-out; /first-login uses a mocked must-change-password token
 * because the release fixture account is not in that gated state.
 *
 * TDD: this spec MUST FAIL until T044 adds the missing `onboarding.*`
 * namespace (absent from every bundle including `en`, so fallback cannot
 * rescue it) — the /onboarding walk below pins that failure.
 *
 * Run (fixtures from `npm run prepare:e2e`, loaded by playwright.config.ts):
 *   npx playwright test e2e/ui-polish-locale-audit.spec.ts --project=chromium
 */

const CREDENTIALS_MISSING =
  !process.env.PROFILE_E2E_USERNAME || !process.env.PROFILE_E2E_PASSWORD

function requiredFixture(name: string): string {
  const value = process.env[name]
  if (!value || !value.trim()) {
    throw new Error(
      `Missing ${name}. Run "npm run prepare:e2e" from src/web to provision deterministic fixtures.`,
    )
  }
  return value
}

/** Rendered content is present once the first heading lands (loading screens render none). */
async function expectRouteReady(page: Page, path: string): Promise<void> {
  // One retry on ERR_ABORTED: a locale-persistence reload (setLocale fallback)
  // can settle into an app redirect that is still committing when the next
  // iteration navigates. A genuine guard redirect is caught below by the
  // pathname assertion, so the retry cannot mask a wrong-page render.
  let lastError: unknown = null
  for (let attempt = 0; attempt < 2; attempt += 1) {
    try {
      await page.goto(path, { waitUntil: 'domcontentloaded' })
      lastError = null
      break
    } catch (error) {
      lastError = error
      if (!String(error).includes('ERR_ABORTED')) throw error
    }
  }
  if (lastError) throw lastError
  await expect(page.locator('h1, h2').first(), `ready heading for ${path}`).toBeVisible({
    timeout: 20000,
  })
  // The scan must run on the requested route, never on a redirect target.
  expect(
    new URL(page.url()).pathname,
    `expected to stay on ${path} (guard redirect would scan the wrong page)`,
  ).toBe(path)
}

/**
 * Seed-data dotted strings that are NOT i18n keys (documented per the helper's
 * `ignore` contract — the same exception-with-justification pattern as axe
 * `allowRules`). Verified absent from every bundle in `src/shared/i18n/*.json`:
 * - `example.test`: RFC 2606 reserved documentation domain used by E2E seed
 *   emails (`e2e-admin@example.test`, ...). No locale key is named this.
 * - `sabo.admin`: local-part of the seeded operator email
 *   (`sabo.admin@mail.com`) rendered in directory data cells. No locale key is
 *   named this.
 * Any other dotted string still fails the scan, so genuine key leaks cannot hide.
 */
const SEED_DATA_LOOKALIKES = [/^example\.test$/, /^sabo\.admin$/]

async function expectNoKeyLeaks(page: Page): Promise<void> {
  await expectNoRawI18nKeys(page, { ignore: SEED_DATA_LOOKALIKES })
}

/** One locale × viewport pass over a single route. */
async function scanRoute(page: Page, path: string): Promise<void> {
  // Establish an origin first: setLocale persists via localStorage, which
  // throws on the initial blank page (opaque origin) for logged-out routes.
  await page.goto(path, { waitUntil: 'domcontentloaded' })
  await forEachBundledLocale(page, async () => {
    for (const viewport of VIEWPORT_MATRIX) {
      await page.setViewportSize({ width: viewport.width, height: viewport.height })
      await expectRouteReady(page, path)
      await expectNoKeyLeaks(page)
    }
  })
}

interface AuthRoute {
  name: string
  path: () => string
}

const AUTH_ROUTES: AuthRoute[] = [
  { name: 'dashboard', path: () => '/dashboard' },
  { name: 'churches list', path: () => '/churches' },
  { name: 'church detail with parent', path: () => `/churches/${requiredFixture('E2E_PARENT_CHURCH_ID')}` },
  { name: 'church detail without parent', path: () => `/churches/${requiredFixture('E2E_ROOT_CHURCH_ID')}` },
  { name: 'members directory', path: () => '/members' },
  { name: 'member detail', path: () => `/members/${requiredFixture('E2E_ASSIGNEE_A_MEMBER_ID')}` },
  { name: 'member detail by user', path: () => `/members/by-user/${requiredFixture('E2E_ASSIGNEE_A_USER_ID')}` },
  { name: 'admins directory', path: () => '/admins' },
  { name: 'announcements', path: () => '/announcements' },
  { name: 'search empty state', path: () => '/search' },
  { name: 'settings', path: () => '/settings' },
  { name: 'profile account tab', path: () => '/profile' },
  { name: 'onboarding', path: () => '/onboarding' },
]

/**
 * Routes the release fixture cannot render without the union mock: the
 * fixture SUPER_ADMIN lacks these six granular client permissions, so
 * `PermissionRoute` redirects them to /dashboard (correct RBAC behavior —
 * verified by probe, never weakened). Each test installs
 * `grantClientPermissions` BEFORE sign-in so the mount-time permissions fetch
 * carries the union; backend authorization and data responses stay real.
 */
const GATED_AUTH_ROUTES: (AuthRoute & { sidebarLabel: RegExp })[] = [
  { name: 'pastors list', path: () => '/pastors', sidebarLabel: /pastors/i },
  { name: 'elders list', path: () => '/elders', sidebarLabel: /elders/i },
  { name: 'deacons list', path: () => '/deacons', sidebarLabel: /deacons/i },
  { name: 'contributions', path: () => '/contributions', sidebarLabel: /contributions/i },
  { name: 'projects', path: () => '/projects', sidebarLabel: /projects/i },
  { name: 'notifications', path: () => '/notifications', sidebarLabel: /notifications/i },
]

/** Sign in with the client-gate union installed (permissions fetch fires during the login reload). */
async function loginWithGatedPermissions(page: Page): Promise<void> {
  await grantClientPermissions(page, GATED_ROUTE_PERMISSIONS)
  const permissionsLoaded = page
    .waitForResponse('**/api/v1/me/permissions', { timeout: 20000 })
    .catch(() => null)
  await loginAsSuperAdmin(page)
  await permissionsLoaded
}

/** Click the first directory row through to its detail page; null when the directory is empty. */
async function openFirstDetail(
  page: Page,
  listPath: string,
  detailPrefix: string,
  options: { skipGoto?: boolean; sidebarLabel?: RegExp } = {},
): Promise<string | null> {
  if (options.skipGoto && options.sidebarLabel) {
    // Gated flow: the caller already primed the union into this document;
    // render the list client-side so the guard reads union permissions.
    // Scoped to the sidebar: header links (e.g. the notifications bell) match
    // the same names but render without gating and would short-circuit sync.
    const link = page.locator('nav[aria-label="Primary"] a', { hasText: options.sidebarLabel }).first()
    await expect(link, `gated sidebar link for ${listPath}`).toBeVisible({ timeout: 20000 })
    await link.click()
    await expect
      .poll(async () => new URL(page.url()).pathname, {
        message: `client-side navigation to ${listPath}`,
        timeout: 15000,
      })
      .toBe(listPath)
  } else {
    await page.goto(listPath, { waitUntil: 'domcontentloaded' })
  }
  await expect(page.locator('h1, h2').first()).toBeVisible({ timeout: 20000 })
  const anchor = page.locator(`a[href^="${detailPrefix}/"]`).first()
  if ((await anchor.count()) > 0) {
    return (await anchor.getAttribute('href')) ?? null
  }
  const row = page.locator('tbody tr.cursor-pointer').first()
  if ((await row.count()) === 0) return null
  await row.click()
  await expect(page).toHaveURL(new RegExp(`${detailPrefix}/[^/]+`), { timeout: 15000 })
  return new URL(page.url()).pathname
}

/**
 * Sidebar-scoped link: the header also contains links (e.g. the notifications
 * bell) that match the same accessible names but render WITHOUT permission
 * gating. Waiting on/clicking an unscoped match short-circuits union sync and
 * reintroduces the JWT-first race. The sidebar renders a link ONLY when the
 * union reached context, so it is the honest signal AND the correct click
 * target.
 */
function sidebarLink(page: Page, label: RegExp) {
  return page.locator('nav[aria-label="Primary"] a', { hasText: label }).first()
}

/**
 * Prime+render navigation for permission-gated routes.
 *
 * Every fresh document load renders guards synchronously with JWT-derived
 * permissions BEFORE the async union fetch resolves, so a bare goto always
 * redirects. The prime load fires the union fetch; the SIDEBAR link appearing
 * proves the union reached context IN THAT DOCUMENT; the render step then
 * navigates client-side (same document, union in place) so the guard passes.
 * Backend authorization, tokens, and data responses are untouched.
 */
async function renderGatedRoute(page: Page, path: string, sidebarLabel: RegExp): Promise<void> {
  await page.goto(path, { waitUntil: 'domcontentloaded' })
  const link = sidebarLink(page, sidebarLabel)
  await expect(link, `gated sidebar link for ${path}`).toBeVisible({ timeout: 20000 })
  await link.click()
  await expect
    .poll(async () => new URL(page.url()).pathname, {
      message: `client-side navigation to ${path}`,
      timeout: 15000,
    })
    .toBe(path)
  await expect(page.locator('h1, h2').first(), `ready heading for ${path}`).toBeVisible({
    timeout: 20000,
  })
}

/** Gated-route audit: ONE document per test — prime once, then scan all locales × viewports without reloads. */
async function scanGatedRoute(page: Page, path: string, sidebarLabel: RegExp): Promise<void> {
  await renderGatedRoute(page, path, sidebarLabel)
  await forEachBundledLocale(page, async () => {
    for (const viewport of VIEWPORT_MATRIX) {
      await page.setViewportSize({ width: viewport.width, height: viewport.height })
      await expect(page.locator('h1, h2').first(), `ready heading for ${path}`).toBeVisible({
        timeout: 20000,
      })
      expect(
        new URL(page.url()).pathname,
        `expected to stay on ${path} (guard redirect would scan the wrong page)`,
      ).toBe(path)
      await expectNoKeyLeaks(page)
    }
  })
}

test.describe('US6 locale audit: zero raw i18n keys on every routed page (real stack)', () => {
  test.skip(
    CREDENTIALS_MISSING,
    'Set PROFILE_E2E_USERNAME and PROFILE_E2E_PASSWORD (npm run prepare:e2e) for cross-stack run',
  )

  test.describe('authenticated routes', () => {
    test.beforeEach(async ({ page }) => {
      await loginAsSuperAdmin(page)
    })

    for (const route of AUTH_ROUTES) {
      test(`${route.name} (${BUNDLED_LOCALES.join('/')}) × 1920/768/375`, async ({ page }) => {
        test.setTimeout(300000)
        await scanRoute(page, route.path())
      })
    }

    test('profile security tab (password grid keys) in every locale', async ({ page }) => {
      test.setTimeout(300000)
      await forEachBundledLocale(page, async () => {
        for (const viewport of VIEWPORT_MATRIX) {
          await page.setViewportSize({ width: viewport.width, height: viewport.height })
          await expectRouteReady(page, '/profile')
          const tabs = page.locator('.rounded-card div.border-b > button')
          await expect(tabs).toHaveCount(2, { timeout: 10000 })
          await tabs.nth(1).click()
          await expect(page.locator('input[name="currentPassword"]')).toBeVisible({
            timeout: 10000,
          })
          await expectNoKeyLeaks(page)
        }
      })
    })
  })

  test.describe('permission-gated routes (client gate opened by union mock)', () => {
    for (const route of GATED_AUTH_ROUTES) {
      test(`${route.name} (${BUNDLED_LOCALES.join('/')}) × 1920/768/375`, async ({ page }) => {
        test.setTimeout(300000)
        await loginWithGatedPermissions(page)
        await scanGatedRoute(page, route.path(), route.sidebarLabel)
      })
    }

    for (const entity of ['pastors', 'elders', 'deacons'] as const) {
      test(`${entity} detail via first row (${BUNDLED_LOCALES.join('/')}) × 1920/768/375`, async ({
        page,
      }) => {
        test.setTimeout(300000)
        await loginWithGatedPermissions(page)
        await setLocale(page, 'en')
        // Single-document flow: prime the union, render the list client-side,
        // then click through to the detail — all in the union-bearing document.
        await page.goto(`/${entity}`, { waitUntil: 'domcontentloaded' })
        const detailPath = await openFirstDetail(page, `/${entity}`, `/${entity}`, {
          skipGoto: true,
          sidebarLabel: new RegExp(entity, 'i'),
        })
        if (!detailPath) test.skip(true, `${entity} directory is empty — list scan covers the route`)
        await forEachBundledLocale(page, async () => {
          for (const viewport of VIEWPORT_MATRIX) {
            await page.setViewportSize({ width: viewport.width, height: viewport.height })
            await expect(page.locator('h1, h2').first(), `ready heading for ${detailPath}`).toBeVisible({
              timeout: 20000,
            })
            expect(
              new URL(page.url()).pathname,
              `expected to stay on ${detailPath} (guard redirect would scan the wrong page)`,
            ).toBe(detailPath)
            await expectNoKeyLeaks(page)
          }
        })
      })
    }
  })

  test.describe('public auth pages (logged out)', () => {
    for (const path of ['/login', '/forgot-password', '/reset-password']) {
      test(`${path} (${BUNDLED_LOCALES.join('/')}) × 1920/768/375`, async ({ page }) => {
        test.setTimeout(300000)
        await scanRoute(page, path)
      })
    }
  })

  test.describe('gated first-login (mocked must-change-password token)', () => {
    test(`/first-login (${BUNDLED_LOCALES.join('/')}) × 1920/768/375`, async ({ page }) => {
      test.setTimeout(300000)
      const encode = (value: unknown) => Buffer.from(JSON.stringify(value)).toString('base64url')
      const payload = {
        sub: 'rotation-user',
        username: 'rotation-user',
        roles: ['CHURCH_ADMIN'],
        permissions: ['CHURCHES:READ'],
        sec_state_v: 1,
        must_change_password: true,
        onboarding_required: false,
        onboarding_missing: [] as string[],
        cred_state: 'TEMPORARY',
        cred_epoch: 0,
      }
      const token = `${encode({ alg: 'HS256', typ: 'JWT' })}.${encode(payload)}.sig`
      await page.addInitScript((accessToken: string) => {
        localStorage.setItem('accessToken', accessToken)
        localStorage.setItem('refreshToken', 'fake-refresh')
      }, token)
      // Keep the mocked session alive: AuthProvider refreshes permissions on
      // mount and the api layer hard-redirects to /login on any 401 (plus a
      // boot refresh attempt). Answer both with the mocked token/permissions
      // so the guard keeps rendering /first-login (mirrors the
      // member-onboarding-hardening mocked harness).
      await page.route('**/api/v1/auth/refresh', async (route) => {
        await route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify({ data: { accessToken: token, refreshToken: 'fake-refresh' } }),
        })
      })
      await page.route('**/api/v1/me/permissions', async (route) => {
        await route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify({ data: ['CHURCHES:READ'] }),
        })
      })
      // scanRoute's initial goto establishes the origin (so setLocale's
      // localStorage persistence works) with the mocked token already installed.
      await scanRoute(page, '/first-login')
    })
  })
})
