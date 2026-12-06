import { expect, test, type Page, type Route } from '@playwright/test'

/**
 * T104 — SC-008 first-attempt instrumentation.
 *
 * SC-008 requires a church administrator to complete the add-member task with the *correct*
 * church on the first attempt in at least 95% of tested attempts. This spec replays the canonical
 * first-attempt path N times across the managed hierarchy, records whether the first Save carried
 * the selected church id, prints a machine-readable `SC008_EVIDENCE` line, and fails below 95%.
 *
 * It is an automated proxy for a human usability session: the run still needs a live compose stack
 * (or a mocked backend, as here) and a real moderator for the human-only part. The live-stack
 * attempt and any dated exception are recorded in `specs/.../quickstart-evidence.md`.
 */

const ATTEMPTS = Number(process.env.SC008_ATTEMPTS ?? 20)
const TARGET = 95

const CHURCHES = [
  { id: 1, name: 'A', address: '1 A Way', parentChurch: null },
  { id: 2, name: 'A1', address: '2 A Way', parentChurch: { id: 1, name: 'A' } },
  { id: 3, name: 'A1a', address: '3 A Way', parentChurch: { id: 2, name: 'A1' } },
]

const PERMISSIONS = [
  'MEMBERS:READ', 'MEMBERS:VIEW', 'MEMBERS:CREATE', 'MEMBERS:UPDATE',
  'CHURCH:READ', 'CHURCHES:READ',
]

function buildToken(): string {
  const encode = (value: unknown) => Buffer.from(JSON.stringify(value)).toString('base64url')
  const payload = {
    sub: 'admin-a', username: 'admin-a', uid: 100,
    roles: ['CHURCH_ADMIN'], permissions: PERMISSIONS,
    sec_state_v: 1, must_change_password: false,
    onboarding_required: false, onboarding_missing: [] as string[],
    cred_state: 'ACTIVE', cred_epoch: 0,
  }
  return `${encode({ alg: 'HS256', typ: 'JWT' })}.${encode(payload)}.sig`
}

async function authenticate(page: Page) {
  const token = buildToken()
  await page.addInitScript((accessToken) => {
    localStorage.setItem('accessToken', accessToken)
    localStorage.setItem('refreshToken', 'fake-refresh')
  }, token)
}

async function fulfillJson(route: Route, body: unknown, status = 200) {
  await route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) })
}

interface RecordedCreate {
  status: number
  churchId: number | null
}

/** Deterministic scoped backend that records every create attempt and its submitted church. */
async function mockBackend(page: Page, creates: RecordedCreate[]) {
  await page.route('**/api/**', async (route) => {
    const request = route.request()
    const path = new URL(request.url()).pathname

    if (path === '/api/v1/me/permissions') {
      await fulfillJson(route, { data: PERMISSIONS })
      return
    }
    if (path === '/api/v1/churches') {
      const search = (new URL(request.url()).searchParams.get('search') ?? '').toLowerCase()
      const content = CHURCHES.filter((church) => church.name.toLowerCase().includes(search))
      await fulfillJson(route, {
        data: { content, totalPages: 1, totalElements: content.length, last: true },
      })
      return
    }
    if (path === '/api/v1/members' && request.method() === 'POST') {
      const body = request.postDataJSON() as { churchId?: number | null }
      creates.push({ status: 201, churchId: body.churchId ?? null })
      await fulfillJson(route, {
        data: { id: 900 + creates.length, firstName: 'Attempt', lastName: 'Member', church: CHURCHES[0] },
      }, 201)
      return
    }
    if (path === '/api/v1/members') {
      await fulfillJson(route, { data: { content: [], totalPages: 0, totalElements: 0 } })
      return
    }
    await fulfillJson(route, { data: null })
  })
}

test.describe('SC-008 add-member first attempt', () => {
  test(`completes with the correct church on the first attempt in >= ${TARGET}% of ${ATTEMPTS} attempts`, async ({ page }) => {
    // 20 mocked dialog cycles measure 11-27 s on every project (Edge 11.1 s, Chromium 18-22 s,
    // Firefox 16-18 s, WebKit 25-27 s). 180 s keeps ~6x headroom for a loaded runner while
    // still failing fast: the earlier 120 s/240 s/360 s budgets only ever fired because of the
    // unbounded clean-up click fixed below, never because the journey itself was slow.
    test.setTimeout(180_000)
    const creates: RecordedCreate[] = []
    await authenticate(page)
    await mockBackend(page, creates)

    let successes = 0
    const results: Array<{ attempt: number; target: string; submittedChurchId: number | null; ok: boolean }> = []

    for (let attempt = 0; attempt < ATTEMPTS; attempt++) {
      const target = CHURCHES[attempt % CHURCHES.length]
      const before = creates.length

      await page.goto('/members')
      await page.getByRole('button', { name: /add member/i }).click()
      const dialog = page.getByRole('dialog', { name: /add member/i })
      await expect(dialog).toBeVisible({ timeout: 15000 })

      await dialog.locator('#member-first-name').fill(`Attempt${attempt}`)
      await dialog.locator('#member-last-name').fill('Member')
      await dialog.locator('#member-phone').fill(`0800000${String(attempt).padStart(4, '0')}`)

      const churchInput = dialog.locator('#member-church-combobox')
      await churchInput.click()
      await churchInput.fill(target.name)
      await dialog.getByRole('option', { name: new RegExp(`^${target.name}\\b`) }).click()
      await expect(dialog.locator(`[aria-label="Selected church: ${target.name}"]`)).toBeVisible({ timeout: 15000 })

      // One Save only: a retry means the first attempt failed SC-008.
      await dialog.getByRole('button', { name: /^save$/i }).click()
      await expect.poll(() => creates.length, { timeout: 30000 }).toBeGreaterThan(before)

      const submitted = creates[creates.length - 1].churchId
      const ok = submitted === target.id
      if (ok) successes++
      results.push({ attempt: attempt + 1, target: target.name, submittedChurchId: submitted, ok })

      // A successful Save unmounts the form and renders the outcome panel on the page, so the
      // dialog is expected to disappear on its own. Wait for that explicitly: probing
      // isVisible() and then clicking Close races the unmount, and a locator action with no
      // per-step timeout waits for the *remaining test budget* (a 6-minute stall that looked
      // like a 20x slowdown). The scoped name also avoids matching both Close and Cancel.
      await expect(dialog).toBeHidden({ timeout: 15000 })
    }

    const percentage = (successes / ATTEMPTS) * 100
    const evidence = {
      metric: 'SC-008',
      attempts: ATTEMPTS,
      successes,
      percentage: Number(percentage.toFixed(2)),
      threshold: TARGET,
      results,
    }
    await test.info().attach('sc-008-first-attempt.json', {
      body: JSON.stringify(evidence, null, 2),
      contentType: 'application/json',
    })
    console.log(`SC008_EVIDENCE attempts=${ATTEMPTS} successes=${successes} percentage=${percentage.toFixed(2)} threshold=${TARGET}`)

    expect(creates).toHaveLength(ATTEMPTS)
    expect(percentage, 'SC-008 first-attempt success rate').toBeGreaterThanOrEqual(TARGET)
  })
})
