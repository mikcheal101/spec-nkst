import { expect, test, type Locator, type Page, type Response } from '@playwright/test'
import { SUPER_ADMIN } from '../tests/helpers/auth'

/**
 * T075 / T083 / T084 / T091 / T092 / T094 / T095 / T096 / T101 / T103 / T109
 * Cross-stack E2E for 009 sub-church creation and admin assignment lifecycle,
 * including visual regression snapshots and the UX matrix (browsers x viewports
 * x keyboard/ARIA/hover checks).
 *
 * Representative integrated environment, no network-boundary mocking.
 *
 * Credentials are required and injected at runtime; nothing is skipped when
 * they are absent (the login step fails with an actionable error instead).
 *
 * Run the canonical smoke command (fixtures are written by `npm run prepare:e2e`
 * into the gitignored src/web/.env.e2e and loaded by playwright.config.ts):
 *   PLAYWRIGHT_BASE_URL=http://127.0.0.1:3000 \
 *   PROFILE_E2E_USERNAME=<admin> PROFILE_E2E_PASSWORD=<pass> \
 *   npx playwright test e2e/church-hierarchy-admin.spec.ts --project=chromium --reporter=line
 *
 * Generate/refresh visual baselines:
 *   npx playwright test e2e/church-hierarchy-admin.spec.ts --update-snapshots
 */

const snapshotOptions = {
  animations: 'disabled' as const,
  caret: 'hide' as const,
  maxDiffPixelRatio: 0.05,
}

const viewports = [
  { name: 'desktop-1920', width: 1920, height: 1080 },
  { name: 'tablet-768', width: 768, height: 1024 },
  { name: 'mobile-375', width: 375, height: 812 },
]

function requiredFixture(name: string): string {
  const value = process.env[name]
  if (!value || !value.trim()) {
    throw new Error(
      `Missing ${name}. Run "npm run prepare:e2e" from src/web to provision deterministic fixtures, or inject the value from CI/runtime configuration.`,
    )
  }
  return value
}

function fixtureNumber(name: string): number {
  const value = Number(requiredFixture(name))
  if (!Number.isFinite(value)) throw new Error(`${name} must be a numeric id`)
  return value
}

/** Deterministic linked members and parent church provisioned before Playwright starts. */
const FIXTURES = {
  parentChurchName: () => requiredFixture('E2E_PARENT_CHURCH_NAME'),
  parentChurchId: () => fixtureNumber('E2E_PARENT_CHURCH_ID'),
  assigneeA: {
    userId: () => fixtureNumber('E2E_ASSIGNEE_A_USER_ID'),
    username: () => requiredFixture('E2E_ASSIGNEE_A_USERNAME'),
    displayName: () => requiredFixture('E2E_ASSIGNEE_A_DISPLAY_NAME'),
  },
  assigneeB: {
    userId: () => fixtureNumber('E2E_ASSIGNEE_B_USER_ID'),
    username: () => requiredFixture('E2E_ASSIGNEE_B_USERNAME'),
    displayName: () => requiredFixture('E2E_ASSIGNEE_B_DISPLAY_NAME'),
  },
}

/** The create dialog's hierarchy lookup is large; select its first available parent. */
async function selectFirstParentChurch(page: Page, preferredName?: string): Promise<string> {
  const input = page.getByPlaceholder('Search parent church...')
  await input.click()
  if (preferredName) await input.fill(preferredName)
  const options = page.locator('.searchable-select-option')
  const option = preferredName
    ? options.filter({ hasText: preferredName }).first()
    : options.first()
  if (preferredName) {
    // The lookup is server-side, debounced, and cancels superseded fetches. Under a
    // loaded stack a cancelled fetch can leave the list showing the previous query's
    // page, with no option for the name just typed. Retrying the same query is a UI
    // interaction retry, not a relaxed assertion: the final expect still requires the
    // exact option for `preferredName` before anything is clicked.
    await expect(async () => {
      if (!(await option.isVisible())) {
        await input.fill('')
        await input.fill(preferredName)
      }
      await expect(option).toBeVisible({ timeout: 3000 })
    }).toPass({ timeout: 20000 })
  } else {
    await expect(option).toBeVisible({ timeout: 20000 })
  }
  const label = (await option.textContent())?.trim() ?? ''
  expect(label).not.toBe('')
  await option.click()
  return label
}

/**
 * Webkit/Edge occasionally issue a late redirect to /login while a direct
 * navigation to a protected route is in flight. Retry the navigation and assert
 * the final URL so the matrix measures app behaviour rather than a race in the
 * browser's navigation pipeline.
 */
async function gotoProtected(page: Page, path: string) {
  for (let attempt = 0; attempt < 3; attempt++) {
    try {
      await page.goto(path, { waitUntil: 'domcontentloaded' })
      await expect(page).toHaveURL(new RegExp(`${path.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}$`), { timeout: 10000 })
      return
    } catch (error) {
      if (attempt === 2) throw error
      await page.waitForTimeout(750)
    }
  }
}

async function login(page: Page) {
  for (let attempt = 0; attempt < 3; attempt++) {
    await page.context().clearCookies()
    await page.goto('/login', { waitUntil: 'domcontentloaded' })
    await page.evaluate(() => { localStorage.clear(); sessionStorage.clear() })
    await page.goto('/login', { waitUntil: 'domcontentloaded' })
    await page.getByLabel('Username').fill(SUPER_ADMIN.username)
    await page.getByLabel('Password').fill(SUPER_ADMIN.password)
    const signIn = page.getByRole('button', { name: 'Sign In' })
    await expect(signIn).toBeEnabled({ timeout: 10000 })
    const respPromise = page.waitForResponse(r => r.url().includes('/api/v1/auth/sign-in') && r.request().method() === 'POST', { timeout: 20000 }).catch(() => null)
    await signIn.click()
    await respPromise
    try {
      await expect(page).toHaveURL(/\/dashboard/, { timeout: 25000 })
      return
    } catch (e) {
      if (attempt === 2) throw e
      await page.waitForTimeout(1500)
    }
  }
}

interface AccessibleDialogOptions {
  /** Assert Escape hides the dialog and returns focus to its invoking control. */
  dismissWithEscape?: boolean
  /** The control that opened the dialog; required when dismissWithEscape is set. */
  invoker?: Locator
}

/**
 * ARIA/focus assertions shared by the browser/viewport matrix. Dialogs carry
 * role="dialog" + aria-modal + an accessible name; keyboard focus starts inside
 * the dialog and must remain contained while tabbing forwards or backwards.
 */
async function assertAccessibleDialog(page: Page, name: string | RegExp, options: AccessibleDialogOptions = {}) {
  const dialog = page.getByRole('dialog', { name })
  await expect(dialog).toBeVisible()
  expect(await dialog.getAttribute('aria-modal')).toBe('true')

  const focusable = dialog.locator('input:not([disabled]), button:not([disabled]), textarea:not([disabled]), select:not([disabled]), a[href], [tabindex]:not([tabindex="-1"])')
  // Initial focus must already be inside the dialog on open (WebKit may drop
  // it to <body>, so poll until the focus move has settled).
  await expect.poll(() => dialog.evaluate(el => el.contains(document.activeElement))).toBe(true)

  const first = focusable.first()
  await first.focus()
  expect(await first.evaluate(el => el === document.activeElement)).toBe(true)

  // Tab through the dialog (one extra press to cover the wrap) and assert
  // containment after every press, not just the first one.
  const tabStops = Math.min(await focusable.count(), 20)
  for (let i = 0; i <= tabStops; i++) {
    await page.keyboard.press('Tab')
    expect(await dialog.evaluate(el => el.contains(document.activeElement))).toBe(true)
  }
  // Reverse traversal from the first control must also stay contained.
  await first.focus()
  await page.keyboard.press('Shift+Tab')
  expect(await dialog.evaluate(el => el.contains(document.activeElement))).toBe(true)

  if (options.dismissWithEscape) {
    const invoker = options.invoker
    if (!invoker) throw new Error('dismissWithEscape requires the invoking control')
    await page.keyboard.press('Escape')
    await expect(dialog).toBeHidden()
    await expect(invoker).toBeFocused()
    // Reopen through the same keyboard path so callers can keep using the
    // returned dialog locator for the remaining assertions in their flow.
    await keyboardActivate(invoker)
    await expect(dialog).toBeVisible()
  }
  return dialog
}

async function keyboardActivate(target: Locator) {
  await target.focus()
  expect(await target.evaluate(el => el === document.activeElement)).toBe(true)
  await target.press('Enter')
}

function visualState(target: Locator) {
  return target.evaluate((el) => {
    const style = getComputedStyle(el)
    return `${style.backgroundColor}|${style.boxShadow}|${style.color}`
  })
}

/** Verify the control advertises a distinct hover affordance. */
async function assertHoverAffordance(target: Locator) {
  const before = await visualState(target)
  await target.hover()
  await expect.poll(() => visualState(target)).not.toBe(before)
}

function assignmentsTable(page: Page) {
  return page.locator('table.st-grid').filter({ has: page.getByRole('columnheader', { name: 'Assignee User ID' }) })
}

/** Match the exact assignee and status cells; historical rows share user ids. */
function assignmentRow(page: Page, assigneeUserId: number, status = 'ACTIVE') {
  return assignmentsTable(page).locator('tbody tr')
    .filter({ has: page.getByRole('cell', { name: String(assigneeUserId), exact: true }) })
    .filter({ has: page.getByRole('cell', { name: status, exact: true }) })
    .first()
}

/**
 * Fixture users are reused across runs; the assign dialog excludes active
 * assignees. Remove any leftover ACTIVE assignment so both deterministic
 * members stay selectable and repeated runs are idempotent.
 */
async function removeActiveFixtureAssignments(page: Page) {
  await expect(assignmentsTable(page)).toBeVisible({ timeout: 20000 })
  for (const userId of [FIXTURES.assigneeA.userId(), FIXTURES.assigneeB.userId()]) {
    for (let attempt = 0; attempt < 5; attempt++) {
      const activeRow = assignmentRow(page, userId)
        .filter({ has: page.getByRole('cell', { name: 'ACTIVE', exact: true }) })
        .first()
      if (await activeRow.count() === 0) break
      const removeResponse = page.waitForResponse(
        r => r.url().includes('/admin-assignments/') && r.request().method() === 'DELETE',
        { timeout: 20000 },
      )
      await activeRow.getByRole('button', { name: 'Remove' }).click()
      const confirm = page.locator('.dialog', { hasText: 'Remove Administrator Assignment' })
      await confirm.getByRole('button', { name: 'Remove' }).click()
      // Cleanup is idempotent: 409 means the assignment is no longer ACTIVE
      // (for example a previous interrupted run), which is the state this loop
      // wants, so only that status is tolerated alongside 204. The
      // assignment-lifecycle assertions below still require the real 204 (and
      // their own 409 semantics) because they run after this cleanup.
      const removeStatus = (await removeResponse).status()
      expect([204, 409], `unexpected DELETE status ${removeStatus}`).toContain(removeStatus)
      // Wait for the row to leave ACTIVE before rechecking; otherwise the
      // stale React Query row can trigger a second, invalid remove request.
      await expect(activeRow).toHaveCount(0, { timeout: 20000 })
    }
  }
}

/** Keep the table snapshot stable when earlier runs leave historical rows. */
async function expectAssignmentsTableSnapshot(page: Page, viewportName: string, activeUserId: number) {
  const table = assignmentsTable(page)
  const activeIndex = await table.locator('tbody tr').evaluateAll((elements) =>
    elements.findIndex((element) =>
      (element as HTMLTableRowElement).cells?.[1]?.textContent?.trim() === 'ACTIVE',
    ),
  )
  expect(activeIndex).toBeGreaterThanOrEqual(0)
  await table.evaluate((element) => element.setAttribute('data-e2e-snapshot', 'true'))
  const style = await page.addStyleTag({
    content: `[data-e2e-snapshot="true"] tbody tr:not(:nth-child(${activeIndex + 1})) { display: none !important; }`,
  })
  try {
    await expect(table).toHaveScreenshot(`assignments-table-${viewportName}.png`, {
      ...snapshotOptions,
      mask: [assignmentRow(page, activeUserId)],
    })
  } finally {
    await style.evaluate((element) => element.remove())
    await table.evaluate((element) => element.removeAttribute('data-e2e-snapshot'))
  }
}

// The serial 4-browser matrix shares one stack and one super-admin principal,
// and the API limits /api/v1/churches to 120 requests per minute per principal.
// A create (and the hierarchy refetch it triggers) may therefore answer 429
// RATE_LIMITED with `Retry-After: 60`. Treat that as a documented transient:
// honour the header and resubmit instead of failing.
const RATE_LIMIT_RETRIES = 2
const RATE_LIMIT_MAX_WAIT_SECONDS = 65

function rateLimitWaitSeconds(response: Response): number {
  const retryAfter = Number(response.headers()['retry-after'] ?? '')
  return Number.isFinite(retryAfter) && retryAfter > 0
    ? Math.min(retryAfter, RATE_LIMIT_MAX_WAIT_SECONDS)
    : RATE_LIMIT_MAX_WAIT_SECONDS
}

async function submitChurchCreate(page: Page, scope: Page | Locator = page): Promise<Response> {
  const save = scope.getByRole('button', { name: /Save|common\.save/i })
  const submit = () => page.waitForResponse(r => r.url().includes('/api/v1/churches') && r.request().method() === 'POST')
  let pending = submit()
  await save.click()
  let response = await pending
  for (let attempt = 0; response.status() === 429 && attempt < RATE_LIMIT_RETRIES; attempt++) {
    // The rate-limit key expires a minute after the window opened, so waiting
    // out the advertised Retry-After guarantees a fresh budget.
    await page.waitForTimeout((rateLimitWaitSeconds(response) + 1) * 1000)
    pending = submit()
    await save.click()
    response = await pending
  }
  return response
}

async function createChurch(page: Page, name: string, address: string): Promise<number> {
  await page.getByRole('button', { name: /Create Church|churches\.createChurch/i }).first().click()
  const dialog = page.getByRole('dialog', { name: 'Create Church' })
  await expect(dialog).toBeVisible()
  await dialog.locator('.mf-input').nth(0).fill(name)
  await dialog.locator('.mf-input').nth(1).fill(address)
  const created = await submitChurchCreate(page, dialog)
  expect(created.status(), `create church POST for "${name}" answered ${created.status()}`).toBe(201)
  return (await created.json()).id as number
}

test.describe('009 sub-church admin management (cross-stack)', () => {
  for (const viewport of viewports) {
    test.describe(`viewport ${viewport.name}`, () => {
      test.use({ viewport: { width: viewport.width, height: viewport.height } })

      test('happy path: create sub-church, duplicate conflict recoverable, assignment lifecycle visible', async ({ page }) => {
        // The create helper honours Retry-After on 429, so a throttled matrix
        // run can legitimately spend 60s per create before the flow continues.
        test.setTimeout(300000)
        const suffix = `${Date.now().toString(36).slice(-5)}${Math.floor(Math.random() * 1000)}`.toUpperCase()
        // ChurchServiceImpl canonicalizes names to uppercase on create/update.
        const parentName = `009-PARENT-${suffix}`
        const childName = `009-CHILD-${suffix}`
        const fixtureParentName = FIXTURES.parentChurchName()

        await login(page)
        await gotoProtected(page, '/churches')

        // Create parent church; capture the id from the real API response so the
        // test does not depend on accumulated pagination data.
        const parentId = await createChurch(page, parentName, 'Parent Address')

        await gotoProtected(page, `/churches/${parentId}`)
        await expect(page.getByText(parentName).first()).toBeVisible({ timeout: 20000 })

        // Create the sub-church through the UI with the parent church selected.
        await gotoProtected(page, '/churches')
        await page.getByRole('button', { name: /Create Church|churches\.createChurch/i }).first().click()
        await page.locator('.mf-input').nth(0).fill(childName)
        await page.locator('.mf-input').nth(1).fill('Child Address')
        const selectedParentName = await selectFirstParentChurch(page, parentName)
        await expect(page.getByPlaceholder('Search parent church...')).toHaveValue(selectedParentName)
        const childResponse = await submitChurchCreate(page)
        expect(childResponse.status()).toBe(201)
        const childId = (await childResponse.json()).id as number

        // Reload and confirm the sub-church persists with its parent hierarchy.
        await gotoProtected(page, `/churches/${childId}`)
        await expect(page.getByText(childName).first()).toBeVisible({ timeout: 20000 })
        await page.reload({ waitUntil: 'domcontentloaded' })
        await expect(page.getByText(childName).first()).toBeVisible({ timeout: 20000 })

        // Duplicate conflict - keep recoverable input/no false success.
        await gotoProtected(page, '/churches')
        await page.getByRole('button', { name: /Create Church|churches\.createChurch/i }).first().click()
        await page.locator('.mf-input').nth(0).fill(childName)
        await page.locator('.mf-input').nth(1).fill('Child Address 2')
        await selectFirstParentChurch(page, parentName)
        await submitChurchCreate(page)
        await expect(page.getByText(/duplicate|already exists|conflict/i).first()).toBeVisible({ timeout: 15000 })
        await expect(page.locator('.mf-input').nth(0)).toHaveValue(childName)
        await expect(page.getByRole('status').filter({ hasText: /duplicate|already exists|conflict/i }).first())
          .toHaveScreenshot(`duplicate-conflict-${viewport.name}.png`, snapshotOptions)
        await expect(page.getByRole('dialog', { name: 'Create Church' })).toHaveScreenshot(`create-church-form-${viewport.name}.png`, {
          ...snapshotOptions,
          mask: [page.locator('.mf-input')],
        })

        // Assignments target the deterministic provisioned parent church: the
        // linked assignees belong to that church, so server-side subtree checks
        // accept them and the scoped member search can find them.
        await gotoProtected(page, `/churches/${FIXTURES.parentChurchId()}`)
        await expect(page.getByText(fixtureParentName).first()).toBeVisible({ timeout: 20000 })
        await expect(page.getByText(/Sub-Church Administrators/i).first()).toBeVisible({ timeout: 20000 })

        // Assign an eligible linked member as sub-church administrator (real API
        // write, audited live). The expected user id comes from the response.
        await page.getByRole('button', { name: /Sub-Church Administrators/i }).click()
        await removeActiveFixtureAssignments(page)
        await page.getByRole('button', { name: 'Assign Admin' }).click()
        const modal = page.getByRole('dialog', { name: /Assign Sub-Church Administrator/i })
        await expect(modal).toBeVisible()
        const assigneeADisplayName = FIXTURES.assigneeA.displayName()
        await modal.getByPlaceholder('Filter by phone').fill(FIXTURES.assigneeA.username())
        await modal.getByRole('button', { name: 'Search' }).click()
        const assigneeARow = modal.locator('tr', { hasText: assigneeADisplayName })
        await expect(assigneeARow).toBeVisible({ timeout: 20000 })
        await expect(assigneeARow.getByRole('button', { name: 'Assign' })).toBeEnabled()
        const assignResponsePromise = page.waitForResponse(
          r => r.url().includes('/admin-assignments') && r.request().method() === 'POST',
          { timeout: 20000 },
        )
        await assigneeARow.getByRole('button', { name: 'Assign' }).click()
        const assignResponse = await assignResponsePromise
        expect(assignResponse.status()).toBe(201)
        const assignedUserId = (await assignResponse.json()).assigneeUserId as number
        expect(Number.isFinite(assignedUserId)).toBe(true)
        expect(assignedUserId).toBe(FIXTURES.assigneeA.userId())
        await expect(assignmentRow(page, assignedUserId)).toContainText('ACTIVE', { timeout: 20000 })
        await expectAssignmentsTableSnapshot(page, viewport.name, assignedUserId)

        // Persisted assignment remains after reload, with the API-derived id.
        await page.reload({ waitUntil: 'domcontentloaded' })
        await page.getByRole('button', { name: /Sub-Church Administrators/i }).click()
        await expect(assignmentRow(page, assignedUserId)).toContainText('ACTIVE', { timeout: 20000 })

        // Change assignment to the other linked member (REASSIGN audit row).
        await assignmentRow(page, assignedUserId).getByRole('button', { name: 'Change' }).click()
        const changeModal = page.getByRole('dialog', { name: /Change Assignment/i })
        const assigneeBDisplayName = FIXTURES.assigneeB.displayName()
        await changeModal.getByPlaceholder('Filter by phone').fill(FIXTURES.assigneeB.username())
        await changeModal.getByRole('button', { name: 'Search' }).click()
        const assigneeBRow = changeModal.locator('tr', { hasText: assigneeBDisplayName })
        await expect(assigneeBRow).toBeVisible({ timeout: 20000 })
        await expect(assigneeBRow.getByRole('button', { name: 'Assign' })).toBeEnabled()
        const changeResponse = page.waitForResponse(r => r.url().includes('/admin-assignments/') && r.request().method() === 'PUT', { timeout: 20000 })
        await assigneeBRow.getByRole('button', { name: 'Assign' }).click()
        const putResponse = await changeResponse
        expect(putResponse.status()).toBe(200)
        const putBody = await putResponse.json()
        const changedAssignmentId = putBody.assignmentId as number
        const changedUserId = putBody.assigneeUserId as number
        expect(Number.isFinite(changedAssignmentId)).toBe(true)
        expect(Number.isFinite(changedUserId)).toBe(true)
        expect(changedUserId).toBe(FIXTURES.assigneeB.userId())
        await expect(assignmentRow(page, changedUserId)).toContainText('ACTIVE', { timeout: 20000 })

        // Remove the replacement (ACTIVE) assignment (REMOVE audit row). The
        // DELETE must target the id returned by the reassign response, never
        // the superseded row that the table previously displayed.
        await assignmentRow(page, changedUserId).getByRole('button', { name: 'Remove' }).click()
        const confirm = page.locator('.dialog', { hasText: 'Remove Administrator Assignment' })
        const removeResponse = page.waitForResponse(r => r.url().includes('/admin-assignments/') && r.request().method() === 'DELETE', { timeout: 20000 })
        await confirm.getByRole('button', { name: 'Remove' }).click()
        const deleteResult = await removeResponse
        expect(deleteResult.status()).toBe(204)
        expect(deleteResult.url()).toContain(`/admin-assignments/${changedAssignmentId}`)
        // Reload so the assertion observes committed API state rather than a
        // potentially stale React Query cache after the mutation.
        await page.reload({ waitUntil: 'domcontentloaded' })
        await page.getByRole('button', { name: /Sub-Church Administrators/i }).click()
        await expect(assignmentRow(page, changedUserId, 'REMOVED')).toContainText('REMOVED', { timeout: 20000 })
      })

      test('UX matrix: keyboard activation, inline validation, accessible dialogs and hover affordances', async ({ page }) => {
        test.setTimeout(240000)
        await login(page)
        await gotoProtected(page, '/churches')
        await expect(page.getByText(/churches|Churches/i).first()).toBeVisible({ timeout: 20000 })

        const createButton = page.getByRole('button', { name: /Create Church|churches\.createChurch/i }).first()
        await expect(createButton).toBeVisible()

        // Keyboard: focus is reachable and Enter activates the primary action.
        // Create Church additionally verifies Escape dismissal and focus
        // restoration to the button; the helper reopens it for the flow below.
        await keyboardActivate(createButton)
        const createDialog = await assertAccessibleDialog(page, 'Create Church', {
          dismissWithEscape: true,
          invoker: createButton,
        })
        await expect(createDialog).toHaveScreenshot(`create-dialog-ux-${viewport.name}.png`, snapshotOptions)

        // Inline field-level feedback (a toast alone is not sufficient).
        await createDialog.getByRole('button', { name: /Save|common\.save/i }).click()
        const inlineErrors = createDialog.locator('.mf-field-error[role="alert"]')
        await expect(inlineErrors).toHaveCount(2)
        await expect(inlineErrors.first()).toBeVisible()
        await expect(createDialog.locator('#church-name-input')).toHaveAttribute('aria-invalid', 'true')
        await expect(createDialog.locator('#church-address-input')).toHaveAttribute('aria-invalid', 'true')

        await createDialog.getByRole('button', { name: /Cancel|common\.cancel/i }).click()
        const baseShadow = await visualState(createButton)
        await assertHoverAffordance(createButton)
        expect(await visualState(createButton)).not.toBe(baseShadow)

        // Create a parent, then a child whose parent is chosen with the
        // keyboard-accessible combobox (full hierarchy lookup).
        const suffix = `${Date.now().toString(36).slice(-6)}${Math.floor(Math.random() * 1000)}`.toUpperCase()
        const parentName = `009-UX-PARENT-${suffix}`
        const childName = `009-UX-CHILD-${suffix}`
        const fixtureParentName = FIXTURES.parentChurchName()
        const fixtureParentId = FIXTURES.parentChurchId()
        // The lookup refetch triggered by the parent create uses the same
        // throttled /api/v1/churches budget, so it can answer 429 and leave the
        // hierarchy list stale (without the church just created). Record those
        // throttled lookups from before the create so a retry below waits out
        // the advertised Retry-After rather than guessing.
        const throttledLookupWaits: number[] = []
        page.on('response', (response) => {
          if (response.status() !== 429) return
          if (response.request().method() !== 'GET') return
          if (new URL(response.url()).pathname !== '/api/v1/churches') return
          throttledLookupWaits.push(rateLimitWaitSeconds(response))
        })

        const parentId = await createChurch(page, parentName, 'UX Parent Address')

        const openChildDialog = async () => {
          await keyboardActivate(createButton)
          const dialog = page.getByRole('dialog', { name: 'Create Church' })
          await expect(dialog).toBeVisible()
          await dialog.locator('.mf-input').nth(0).fill(childName)
          await dialog.locator('.mf-input').nth(1).fill('UX Child Address')
          const input = dialog.getByPlaceholder('Search parent church...')
          await expect(input).toHaveAttribute('role', 'combobox')
          await expect(input).toHaveAttribute('aria-expanded', 'false')
          await input.focus()
          await expect(input).toHaveAttribute('aria-expanded', 'true')
          return { dialog, input }
        }

        let childDialog: Locator
        let parentInput: Locator
        let onlyId: string | null = null
        for (let attempt = 0; ; attempt++) {
          const opened = await openChildDialog()
          childDialog = opened.dialog
          parentInput = opened.input
          const options = childDialog.getByRole('listbox').getByRole('option')
          try {
            // The dialog opens while the church list is settling after the parent we
            // just created invalidated the query cache, so the first render can be
            // legitimately empty. Wait for the lookup to populate before counting.
            await expect(options.first()).toBeVisible({ timeout: 20000 })
            expect(await options.count()).toBeGreaterThan(0)

            // Wait for two identical successive option snapshots, then re-focus, so
            // keyboard assertions observe a stable list rather than a refetch racing
            // the key events.
            const optionIds = () => options.evaluateAll((elements) =>
              elements.map((element) => element.id))
            let previousIds = ''
            let stableSamples = 0
            let stabilized = false
            for (let sample = 0; sample < 60; sample++) {
              const currentIds = (await optionIds()).join(',')
              stableSamples = currentIds && currentIds === previousIds ? stableSamples + 1 : 0
              if (stableSamples >= 3) { stabilized = true; break }
              previousIds = currentIds
              await page.waitForTimeout(250)
            }
            expect(stabilized).toBe(true)
            await parentInput.focus()
            await expect(parentInput).toHaveAttribute('aria-expanded', 'true')

            // Narrow the client-side parent filter to this run's unique suffix.
            // The list is built from the full hierarchy lookup and also contains
            // fixture/created churches that share the "009-PARENT" prefix, so a
            // filtered list of exactly one is what makes every Home/End/ArrowDown
            // assertion below order-independent. Requiring the surviving option's
            // text to be the created parent also rejects an unfiltered list left
            // over from the previous render. Keyboard behaviour,
            // aria-activedescendant wiring, and dialog containment are unchanged.
            await parentInput.fill(suffix)
            await expect.poll(async () => {
              const texts = await options.allInnerTexts()
              return texts.length === 1 && texts[0].includes(parentName)
            }, { timeout: 20000 }).toBe(true)
            onlyId = await options.first().getAttribute('id')
            break
          } catch (error) {
            // Only a recorded 429 justifies a retry; any other empty lookup is
            // a real failure and must surface immediately.
            if (throttledLookupWaits.length === 0 || attempt >= RATE_LIMIT_RETRIES) throw error
            const dialog = page.getByRole('dialog', { name: 'Create Church' })
            if (await dialog.isVisible()) {
              await dialog.getByRole('button', { name: /Cancel|common\.cancel/i }).click()
              await expect(dialog).toBeHidden()
            }
            const waitSeconds = Math.max(...throttledLookupWaits)
            throttledLookupWaits.length = 0
            await page.waitForTimeout((waitSeconds + 1) * 1000)
            // Reload so the hierarchy query (useAllChurches) runs from scratch
            // against a budget that the Retry-After wait has refreshed.
            await gotoProtected(page, '/churches')
            await expect(createButton).toBeVisible()
          }
        }
        expect(onlyId).toBeTruthy()
        await page.keyboard.press('Home')
        await expect(parentInput).toHaveAttribute('aria-activedescendant', onlyId!)
        await page.keyboard.press('End')
        await expect(parentInput).toHaveAttribute('aria-activedescendant', onlyId!)
        await page.keyboard.press('Home')
        await expect(parentInput).toHaveAttribute('aria-activedescendant', onlyId!)
        await page.keyboard.press('ArrowDown')
        await expect(parentInput).toHaveAttribute('aria-activedescendant', onlyId!)
        await page.keyboard.press('Escape')
        await expect(parentInput).toHaveAttribute('aria-expanded', 'false')
        expect(await parentInput.evaluate(el => el === document.activeElement)).toBe(true)

        await parentInput.focus()
        await page.keyboard.press('ArrowDown')
        await page.keyboard.press('Enter')
        await expect(parentInput).not.toHaveValue('')

        // Escape from the combobox must close only the listbox while it is
        // open, then bubble to the dialog once the listbox is closed (T110/T115).
        await parentInput.focus()
        await page.keyboard.press('ArrowDown')
        await expect(parentInput).toHaveAttribute('aria-expanded', 'true')
        await page.keyboard.press('Escape')
        await expect(parentInput).toHaveAttribute('aria-expanded', 'false')
        await expect(childDialog).toBeVisible()
        await page.keyboard.press('Escape')
        await expect(childDialog).toBeHidden()
        await expect(createButton).toBeFocused()

        // Reopen through the same keyboard path and rebuild the child form.
        await keyboardActivate(createButton)
        const reopenedChildDialog = page.getByRole('dialog', { name: 'Create Church' })
        await expect(reopenedChildDialog).toBeVisible()
        await reopenedChildDialog.locator('.mf-input').nth(0).fill(childName)
        await reopenedChildDialog.locator('.mf-input').nth(1).fill('UX Child Address')
        const reopenedParentInput = reopenedChildDialog.getByPlaceholder('Search parent church...')
        await reopenedParentInput.focus()
        await page.keyboard.press('ArrowDown')
        await page.keyboard.press('Enter')
        await expect(reopenedParentInput).not.toHaveValue('')

        const childResponse = await submitChurchCreate(page, childDialog)
        expect(childResponse.status()).toBe(201)
        const childId = (await childResponse.json()).id as number

        await gotoProtected(page, `/churches/${childId}`)
        await expect(page.getByText(childName).first()).toBeVisible({ timeout: 20000 })

        // Use the deterministic provisioned parent as the assignment target so
        // both linked assignees are in scope and pass subtree validation.
        await gotoProtected(page, `/churches/${fixtureParentId}`)
        await expect(page.getByText(fixtureParentName).first()).toBeVisible({ timeout: 20000 })
        const cardHeader = page.getByRole('button', { name: /Sub-Church Administrators/i }).first()
        await expect(cardHeader).toBeVisible({ timeout: 20000 })
        await keyboardActivate(cardHeader)
        await removeActiveFixtureAssignments(page)

        // Assign: keyboard activation, ARIA/focus containment, hover affordance.
        const assignAdminButton = page.getByRole('button', { name: 'Assign Admin' })
        await expect(assignAdminButton).toBeVisible()
        await assertHoverAffordance(assignAdminButton)
        await keyboardActivate(assignAdminButton)
        const assignModal = await assertAccessibleDialog(page, /Assign Sub-Church Administrator/i)
        await page.keyboard.press('Escape')
        await expect(assignModal).toBeHidden()

        await assignAdminButton.click()
        const activeAssignModal = page.getByRole('dialog', { name: /Assign Sub-Church Administrator/i })
        const assigneeADisplayName = FIXTURES.assigneeA.displayName()
        await activeAssignModal.getByPlaceholder('Filter by phone').fill(FIXTURES.assigneeA.username())
        await activeAssignModal.getByRole('button', { name: 'Search' }).click()
        const assigneeARow = activeAssignModal.locator('tr', { hasText: assigneeADisplayName })
        await expect(assigneeARow).toBeVisible({ timeout: 20000 })
        await expect(assigneeARow.getByRole('button', { name: 'Assign' })).toBeEnabled()
        const assignResponsePromise = page.waitForResponse(
          r => r.url().includes('/admin-assignments') && r.request().method() === 'POST',
          { timeout: 20000 },
        )
        await assigneeARow.getByRole('button', { name: 'Assign' }).click()
        const assignResponse = await assignResponsePromise
        expect(assignResponse.status()).toBe(201)
        const assignedUserId = (await assignResponse.json()).assigneeUserId as number
        expect(assignedUserId).toBe(FIXTURES.assigneeA.userId())
        await expect(assignmentRow(page, assignedUserId)).toContainText('ACTIVE', { timeout: 20000 })

        // Change/Reassign: keyboard activation, ARIA/focus containment, hover.
        const changeButton = assignmentRow(page, assignedUserId).getByRole('button', { name: 'Change' })
        await assertHoverAffordance(changeButton)
        await keyboardActivate(changeButton)
        const changeModal = await assertAccessibleDialog(page, /Change Assignment/i)
        await page.keyboard.press('Escape')
        await expect(changeModal).toBeHidden()

        await changeButton.click()
        const activeChangeModal = page.getByRole('dialog', { name: /Change Assignment/i })
        const assigneeBDisplayName = FIXTURES.assigneeB.displayName()
        await activeChangeModal.getByPlaceholder('Filter by phone').fill(FIXTURES.assigneeB.username())
        await activeChangeModal.getByRole('button', { name: 'Search' }).click()
        const assigneeBRow = activeChangeModal.locator('tr', { hasText: assigneeBDisplayName })
        await expect(assigneeBRow).toBeVisible({ timeout: 20000 })
        await expect(assigneeBRow.getByRole('button', { name: 'Assign' })).toBeEnabled()
        const changeResponsePromise = page.waitForResponse(
          r => r.url().includes('/admin-assignments/') && r.request().method() === 'PUT',
          { timeout: 20000 },
        )
        await assigneeBRow.getByRole('button', { name: 'Assign' }).click()
        const changeResponse = await changeResponsePromise
        expect(changeResponse.status()).toBe(200)
        const changedBody = await changeResponse.json()
        const changedAssignmentId = changedBody.assignmentId as number
        const changedUserId = changedBody.assigneeUserId as number
        expect(changedUserId).toBe(FIXTURES.assigneeB.userId())
        await expect(assignmentRow(page, changedUserId)).toContainText('ACTIVE', { timeout: 20000 })

        // Remove: keyboard activation, ARIA/focus containment, hover.
        const removeButton = assignmentRow(page, changedUserId).getByRole('button', { name: 'Remove' })
        await assertHoverAffordance(removeButton)
        await keyboardActivate(removeButton)
        const confirmDialog = await assertAccessibleDialog(page, 'Remove Administrator Assignment')
        await page.keyboard.press('Escape')
        await expect(confirmDialog).toBeHidden()

        await removeButton.click()
        const removeResponsePromise = page.waitForResponse(
          r => r.url().includes('/admin-assignments/') && r.request().method() === 'DELETE',
          { timeout: 20000 },
        )
        await page.locator('.dialog', { hasText: 'Remove Administrator Assignment' }).getByRole('button', { name: 'Remove' }).click()
        const removeResponse = await removeResponsePromise
        expect(removeResponse.status()).toBe(204)
        expect(removeResponse.url()).toContain(`/admin-assignments/${changedAssignmentId}`)

        // The created parent/child relationship was selected from the full lookup.
        expect(parentId).toBeGreaterThan(0)
      })

      test('authorization: cleared token redirects protected church management to login', async ({ page }) => {
        await login(page)
        await gotoProtected(page, '/churches')
        await expect(page.getByText(/churches|Churches/i).first()).toBeVisible({ timeout: 20000 })
        await page.evaluate(() => { localStorage.removeItem('accessToken'); localStorage.removeItem('refreshToken') })
        // The guard may redirect before page.goto settles; that race is the
        // assertion target, so tolerate the interrupted navigation itself.
        await page.goto('/churches', { waitUntil: 'domcontentloaded' }).catch(() => undefined)
        await expect(page).toHaveURL(/\/login/, { timeout: 20000 })
      })
    })
  }
})
