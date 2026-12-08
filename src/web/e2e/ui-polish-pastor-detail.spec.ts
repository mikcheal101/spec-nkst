import { expect, test, type Page } from '@playwright/test'
import { loginAsSuperAdmin } from '../tests/helpers/auth'
import { runViewportMatrix } from './helpers/viewport-matrix'
import { grantClientPermissions } from './helpers/permission-grant'

/**
 * PastorDetail rendered-detail evidence (closes the PastorDetail E2E gap).
 *
 * Unit coverage already exists in `src/pages/PastorDetail.test.tsx` (~40 mocked
 * tests), but no `e2e/*pastor*detail*` spec exercised the real
 * `/pastors/:id` route. This spec provisions a throwaway member + pastor via
 * the same API surface the UI uses, asserts the rendered detail
 * (breadcrumb, hero title/badge, meta values, edit/delete hooks, in-frame
 * cards across the 1920/768/375 matrix), then deletes everything it created.
 *
 * Residue strategy (Option A — create + delete, nothing shared is touched):
 *  1. Member and pastor rows use unique tel/email/name values per run, so a
 *     re-run can never collide with a previous run's soft-deleted rows.
 *  2. Teardown runs in `finally` (pastor first, then member — the member
 *     delete does not cascade to pastor rows), so residue is removed even
 *     when an assertion fails.
 *  3. Before deleting the member, teardown polls until the member row carries
 *     a linked userId (best-effort). The backend offboards the linked auth
 *     account through the member-user link table on member delete, so waiting
 *     for the link guarantees the auto-provisioned login is disabled with its
 *     roles/permissions stripped. There is no user hard-delete endpoint; the
 *     disabled, role-less account is the backend-canonical end state of a
 *     member delete and is invisible to member list/search/GET.
 *  4. Teardown verifies: pastor GET → 404, member GET → 404, member search by
 *     the unique tel → empty. Any leftover fails the test loudly.
 *
 * Run (fixtures are written by `npm run prepare:e2e` into the gitignored
 * src/web/.env.e2e and loaded by playwright.config.ts):
 *   npx playwright test e2e/ui-polish-pastor-detail.spec.ts --project=chromium
 *
 * Permission gating note: the release fixture SUPER_ADMIN lacks the singular
 * client permissions `can_read_pastor`/`can_view_pastor` (the backend grants
 * the plural `CAN_VIEW_PASTORS`), so `PermissionRoute` would redirect
 * `/pastors/:id` to /dashboard — correct RBAC behavior that this spec must
 * not weaken. Following `ui-polish-locale-audit.spec.ts`, the spec installs
 * the sanctioned `grantClientPermissions` union mock BEFORE sign-in so only
 * the client gate opens; backend authorization, tokens, and data responses
 * stay real. The mock is a per-page route interception — no server writes,
 * no shared-state mutation.
 */

function requiredFixture(name: string): string {
  const value = process.env[name]
  if (!value || !value.trim()) {
    throw new Error(
      `Missing ${name}. Run "npm run prepare:e2e" from src/web to provision deterministic fixtures.`,
    )
  }
  return value
}

interface ApiResult {
  status: number
  text: string
}

/** Same-origin API call through the browser, so traffic uses the app's own proxy. */
async function apiCall(page: Page, method: string, path: string, body?: unknown): Promise<ApiResult> {
  return page.evaluate(
    async ({ method: innerMethod, path: innerPath, body: innerBody }) => {
      const token = localStorage.getItem('accessToken') ?? ''
      const response = await fetch(innerPath, {
        method: innerMethod,
        headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
        body: innerBody === undefined ? undefined : JSON.stringify(innerBody),
      })
      return { status: response.status, text: await response.text() }
    },
    { method, path, body },
  )
}

/**
 * Lenient body parser. Member-create responses embed the generated credential
 * plaintext, which can contain characters that break strict JSON parsing, so
 * fall back to a targeted regex when `JSON.parse` fails.
 */
function bodyData(text: string): unknown {
  try {
    const parsed: unknown = JSON.parse(text)
    if (parsed && typeof parsed === 'object' && 'data' in (parsed as Record<string, unknown>)) {
      return (parsed as { data: unknown }).data ?? parsed
    }
    return parsed
  } catch {
    return null
  }
}

function extractId(text: string): number {
  const data = bodyData(text) as { id?: unknown } | null
  if (data && typeof data.id === 'number') return data.id
  const match = /"id"\s*:\s*(\d+)/.exec(text)
  if (match) return Number(match[1])
  throw new Error(`API response carried no id: ${text.slice(0, 200)}`)
}

function extractUserId(text: string): number | null {
  const data = bodyData(text) as { userId?: unknown } | null
  if (data && typeof data.userId === 'number') return data.userId
  const match = /"userId"\s*:\s*(\d+)/.exec(text)
  return match ? Number(match[1]) : null
}

function extractContent(text: string): Array<Record<string, unknown>> {
  const data = bodyData(text) as { content?: unknown } | Array<Record<string, unknown>> | null
  if (Array.isArray(data)) return data as Array<Record<string, unknown>>
  if (data && Array.isArray((data as { content?: unknown }).content)) {
    return (data as { content: Array<Record<string, unknown>> }).content
  }
  return []
}

async function getPastorRoles(page: Page): Promise<Array<{ id: number; name: string }>> {
  const result = await apiCall(page, 'GET', '/api/v1/pastor-roles')
  expect(result.status, 'list pastor roles').toBeLessThan(300)
  const roles = extractContent(result.text)
    .filter((row) => typeof row.id === 'number' && typeof row.name === 'string')
    .map((row) => ({ id: row.id as number, name: row.name as string }))
  expect(roles.length, 'seeded pastor roles exist').toBeGreaterThan(0)
  return roles
}

/** Best-effort wait for the async member→user link so delete offboards the login. Never throws. */
async function waitForLinkedUser(page: Page, memberId: number): Promise<void> {
  const deadline = Date.now() + 20000
  while (Date.now() < deadline) {
    const result = await apiCall(page, 'GET', `/api/v1/members/${memberId}`)
    if (result.status < 300 && extractUserId(result.text) !== null) return
    await page.waitForTimeout(500)
  }
}

test('pastor detail renders an API-provisioned pastor and removes all residue', async ({ page }) => {
  const parentChurchId = Number(requiredFixture('E2E_PARENT_CHURCH_ID'))
  const parentChurchName = process.env.E2E_PARENT_CHURCH_NAME ?? 'E2E-PARENT-CHURCH'
  // Open only the client gate (per-page interception, zero server writes) before
  // sign-in: the permissions fetch fires during the login reload.
  await grantClientPermissions(page, ['can_read_pastor', 'can_view_pastor'])
  const permissionsLoaded = page
    .waitForResponse('**/api/v1/me/permissions', { timeout: 20000 })
    .catch(() => null)
  await loginAsSuperAdmin(page)
  await permissionsLoaded

  let memberId: number | null = null
  let pastorId: number | null = null
  let memberTel = ''
  try {
    // Roles are read before anything is created so a roles failure leaves nothing to clean up.
    const roles = await getPastorRoles(page)
    const role = roles[0]

    const stamp = Date.now().toString(36).toUpperCase()
    memberTel = `09${Date.now().toString().slice(-8)}${Math.floor(Math.random() * 100)
      .toString()
      .padStart(2, '0')}`
    const firstName = 'E2E'
    const lastName = `Pastor${stamp}`
    const email = `e2e-pastor-detail-${Date.now()}@example.test`

    const createdMember = await apiCall(page, 'POST', '/api/v1/members', {
      tel: memberTel,
      firstName,
      middleName: '',
      lastName,
      gender: 'MALE',
      emailAddress: email,
      churchId: parentChurchId,
      isBaptised: false,
    })
    expect(createdMember.status, 'create detail-fixture member').toBeLessThan(300)
    memberId = extractId(createdMember.text)

    const createdPastor = await apiCall(page, 'POST', '/api/v1/pastors', {
      memberId,
      pastorRoleId: role.id,
      churchId: parentChurchId,
    })
    expect(createdPastor.status, 'create detail-fixture pastor').toBeLessThan(300)
    pastorId = extractId(createdPastor.text)

    // Gated-route rule (see auditGatedResponsiveContrast in
    // ui-polish-contrast-responsive-audit.spec.ts): every fresh document load
    // denies on JWT permissions first, so the union-bearing document must be
    // reached client-side. The list goto reloads (guard bounces to
    // /dashboard), the intercepted permissions fetch primes the union into
    // that document, then the sidebar link and the pastor row navigate
    // client-side with the union in context.
    await page.goto('/pastors', { waitUntil: 'domcontentloaded' })
    const pastorsLink = page.locator('nav[aria-label="Primary"] a', { hasText: /pastors/i }).first()
    await expect(pastorsLink, 'gated sidebar link for /pastors').toBeVisible({ timeout: 20000 })
    await pastorsLink.click()
    await expect
      .poll(async () => new URL(page.url()).pathname, {
        message: 'client-side navigation to /pastors',
        timeout: 15000,
      })
      .toBe('/pastors')

    // List evidence: the fixture pastor renders as a row with name + church.
    const pastorRow = page.locator('tbody tr', { hasText: lastName }).first()
    await expect(pastorRow, 'fixture pastor row in /pastors').toBeVisible({ timeout: 15000 })
    await expect(pastorRow).toContainText(`${firstName} ${lastName}`)
    await expect(pastorRow).toContainText(parentChurchName)
    await pastorRow.getByTitle('View').click()
    await expect
      .poll(async () => new URL(page.url()).pathname, {
        message: `client-side navigation to /pastors/${pastorId}`,
        timeout: 15000,
      })
      .toBe(`/pastors/${pastorId}`)

    const hero = page.locator('.cd-hero')
    await expect(hero).toBeVisible({ timeout: 15000 })

    // Rendered-detail evidence: breadcrumb, hero title/badge, meta values, action hooks.
    const breadcrumb = page.locator('.cd-breadcrumb')
    await expect(breadcrumb).toBeVisible()
    await expect(breadcrumb).toContainText('Pastors')
    await expect(breadcrumb).toContainText(`${firstName} ${lastName}`)
    await expect(page.locator('.cd-hero-title')).toContainText(`${firstName} ${lastName}`)
    await expect(page.locator('.cd-hero-badge')).toContainText(role.name)
    expect(await page.locator('.cd-hero-meta-value').count()).toBeGreaterThanOrEqual(4)
    await expect(hero).toContainText(email)
    await expect(hero).toContainText(parentChurchName)
    await expect(page.getByRole('button', { name: /^edit$/i })).toBeVisible()
    await expect(page.getByRole('button', { name: /^delete$/i })).toBeVisible()
    await expect(page.getByText('Pastor not found')).toHaveCount(0)

    // Detail cards stay in-frame with no clipped controls across the matrix.
    await runViewportMatrix(page, '.cd-hero', async () => {
      await expect(page.locator('.cd-hero-title')).toBeVisible()
      await expect(page.locator('.cd-hero-meta-value').first()).toBeVisible()
    })

    // Edit hook smoke: the dialog opens (roles/churches/member queries fire) and closes.
    await page.getByRole('button', { name: /^edit$/i }).click()
    await expect(page.locator('.mf-overlay')).toBeVisible()
    await expect(page.locator('.mf-dialog')).toContainText('Edit Pastor')
    await page.locator('.mf-dialog .mf-close').click()
    await expect(page.locator('.mf-dialog')).toHaveCount(0)

    // Delete hook smoke: the confirm dialog opens and is dismissed without writing.
    await page.getByRole('button', { name: /^delete$/i }).click()
    const confirmDialog = page.getByRole('dialog')
    await expect(confirmDialog).toContainText('Delete this pastor?')
    await page.keyboard.press('Escape')
    await expect(confirmDialog).toHaveCount(0)
    await expect(hero).toBeVisible()
  } finally {
    // Pastor before member: the member delete does not cascade to pastor rows.
    if (pastorId !== null) {
      const deleted = await apiCall(page, 'DELETE', `/api/v1/pastors/${pastorId}`)
      expect([200, 204, 404], `delete fixture pastor ${pastorId}`).toContain(deleted.status)
      const check = await apiCall(page, 'GET', `/api/v1/pastors/${pastorId}`)
      expect(check.status, `fixture pastor ${pastorId} leaves no residue`).toBe(404)
    }
    if (memberId !== null) {
      await waitForLinkedUser(page, memberId)
      const deleted = await apiCall(page, 'DELETE', `/api/v1/members/${memberId}`)
      expect([200, 204, 404], `delete fixture member ${memberId}`).toContain(deleted.status)
      const check = await apiCall(page, 'GET', `/api/v1/members/${memberId}`)
      expect(check.status, `fixture member ${memberId} leaves no residue`).toBe(404)
      if (memberTel) {
        const search = await apiCall(
          page,
          'GET',
          `/api/v1/members/search?query=${encodeURIComponent(memberTel)}`,
        )
        expect(extractContent(search.text).length, 'member search leaves no residue').toBe(0)
        expect(search.text, 'member tel leaves no residue').not.toContain(memberTel)
      }
    }
  }
})
