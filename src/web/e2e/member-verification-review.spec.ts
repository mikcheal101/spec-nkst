import fs from 'node:fs'
import path from 'node:path'
import { expect, test, type Page, type Response } from '@playwright/test'

/**
 * 026 US1 (T016) — clerk review-queue journey: filter and paging.
 * Fixture: run `./scripts/seed-verification-review.sh` first (writes
 * `seed-output/verification-review-seed.json`, mode 600, never committed).
 * Route contract: `/verification-review` renders VerificationReviewQueue
 * behind VerificationReviewGuard; queue items carry churchId/state/version.
 */

const QUEUE_PATH = '/verification-review'
const CONTRACT_STATES = ['pending_verification', 'verified', 'rejected'] as const
const SEED_PATH = path.resolve(process.cwd(), '..', '..', 'seed-output', 'verification-review-seed.json')

interface VerificationReviewSeed { churchA: { id: string }; churchB: { id: string }; clerkA: { username: string; password: string; memberId: string }; memberA: { memberId: string; username: string; password: string }; memberB: { memberId: string } }
interface QueueItem { churchId?: unknown; memberId?: unknown; state?: unknown }
interface QueuePayload { items?: QueueItem[]; total?: unknown }

function loadSeed(): VerificationReviewSeed | null {
  try {
    if (!fs.existsSync(SEED_PATH)) return null
    const raw = JSON.parse(fs.readFileSync(SEED_PATH, 'utf8')) as Record<string, Record<string, unknown>>
    const id = (g: string, f: string): string | null => { const v = raw[g]?.[f]; return typeof v === 'string' || typeof v === 'number' ? String(v) : null }
    const text = (g: string, f: string): string | null => { const v = raw[g]?.[f]; return typeof v === 'string' && v.trim() ? v : null }
    const churchA = id('churchA', 'id'); const clerkUser = text('clerkA', 'username'); const clerkPass = text('clerkA', 'password')
    const memberA = id('memberA', 'memberId'); const memberB = id('memberB', 'memberId')
    if (!churchA || !clerkUser || !clerkPass || !memberA || !memberB) return null
    return { churchA: { id: churchA }, churchB: { id: id('churchB', 'id') ?? '' }, clerkA: { username: clerkUser, password: clerkPass, memberId: id('clerkA', 'memberId') ?? '' }, memberA: { memberId: memberA, username: text('memberA', 'username') ?? '', password: text('memberA', 'password') ?? '' }, memberB: { memberId: memberB } }
  } catch { return null }
}
const seed = loadSeed()
function activeSeed(): VerificationReviewSeed { test.skip(seed === null, `Seed the stack first: ./scripts/seed-verification-review.sh (writes ${SEED_PATH}).`); return seed as VerificationReviewSeed }
async function loginAs(page: Page, creds: { username: string; password: string }): Promise<void> { await page.goto('/login'); await page.getByLabel('Username').fill(creds.username); await page.getByLabel('Password').fill(creds.password); await page.getByRole('button', { name: 'Sign In' }).click(); await expect(page).toHaveURL(/\/dashboard/, { timeout: 30000 }) }
async function loginAsClerk(page: Page, clerk: { username: string; password: string }): Promise<void> { return loginAs(page, clerk) }
async function accessToken(page: Page): Promise<string> { const token = await page.evaluate(() => localStorage.getItem('accessToken')); expect(token, 'app must store accessToken in localStorage after login').toBeTruthy(); return token as string }
function isQueueList(r: Response): boolean { return r.request().method() === 'GET' && /\/api\/v1\/churches\/[^/]+\/verifications$/.test(new URL(r.url()).pathname) }
function queueChurchId(r: Response): string { const m = new URL(r.url()).pathname.match(/\/api\/v1\/churches\/([^/]+)\/verifications$/); return m ? decodeURIComponent(m[1]) : '' }
async function readQueue(r: Response): Promise<{ items: QueueItem[]; total: number }> { const b = (await r.json()) as QueuePayload; const items = Array.isArray(b.items) ? b.items : []; return { items, total: Number(b.total ?? Number.NaN) } }
function expectChurchAOnly(items: QueueItem[], churchAId: string): void { expect(items.length).toBeGreaterThan(0); for (const i of items) expect(String(i.churchId ?? '')).toBe(churchAId) }

test.describe('026 US1 clerk review queue', () => {
  test.beforeEach(async ({ page }) => {
    const live = activeSeed()
    await loginAsClerk(page, live.clerkA)
    await page.goto(QUEUE_PATH)
  })

  test('shows only Church-A rows with scoped totals', async ({ page }) => {
    const live = activeSeed()
    const queueCall = page.waitForResponse(isQueueList)
    await page.reload()
    const response = await queueCall
    expect(response.status()).toBe(200)
    expect(queueChurchId(response)).toBe(live.churchA.id)

    const { items, total } = await readQueue(response)
    expectChurchAOnly(items, live.churchA.id)
    expect(total).toBe(items.length)

    await expect(page.getByRole('heading', { name: /verification review queue/i })).toBeVisible()
    await expect(page.getByText(`Member ${live.memberA.memberId}`)).toBeVisible()
    await expect(page.getByText(`Member ${live.memberB.memberId}`)).toHaveCount(0)
    await expect(page.getByTestId('queue-totals')).toContainText(`of ${total}`)
  })

  test('filters by each state with scoped totals and no cross-church leak', async ({ page }) => {
    const live = activeSeed()
    await expect(page.getByRole('heading', { name: /verification review queue/i })).toBeVisible()
    const stateFilter = page.getByTestId('queue-state-filter')

    for (const state of CONTRACT_STATES) {
      const filtered = page.waitForResponse(
        (response) => isQueueList(response) && new URL(response.url()).searchParams.get('state') === state,
      )
      await stateFilter.selectOption(state)
      const response = await filtered
      expect(response.status()).toBe(200)
      expect(queueChurchId(response)).toBe(live.churchA.id)

      const { items, total } = await readQueue(response)
      expect(total).toBe(items.length)
      for (const item of items) {
        expect(String(item.churchId ?? '')).toBe(live.churchA.id)
        expect(String(item.state ?? '')).toBe(state)
      }
      await expect(page.getByText(`Member ${live.memberB.memberId}`)).toHaveCount(0)
      await expect(page.getByTestId('queue-totals')).toContainText(`of ${total}`)
      if (items.length === 0) {
        await expect(page.getByTestId('queue-empty')).toBeVisible()
      } else {
        await expect(page.getByText(`Member ${live.memberA.memberId}`)).toBeVisible()
      }
    }
  })

  test('pages through the scoped set without leaking other-church rows', async ({ page }) => {
    const live = activeSeed()
    await expect(page.getByRole('heading', { name: /verification review queue/i })).toBeVisible()
    const totals = page.getByTestId('queue-totals')
    const before = await totals.textContent()
    expect(before).toContain('of ')

    const pager = page.getByRole('navigation', { name: /verification queue pages/i })
    await expect(pager).toBeVisible()
    const prev = page.getByTestId('queue-prev-page')
    const next = page.getByTestId('queue-next-page')
    await expect(prev).toBeDisabled()
    if (await next.isEnabled()) {
      const secondPage = page.waitForResponse(isQueueList)
      await next.click()
      const response = await secondPage
      expect(response.status()).toBe(200)
      const { items, total } = await readQueue(response)
      for (const item of items) {
        expect(String(item.churchId ?? '')).toBe(live.churchA.id)
      }
      await expect(totals).toContainText(`of ${total}`)
      await expect(page.getByText(`Member ${live.memberB.memberId}`)).toHaveCount(0)
      const back = page.waitForResponse(isQueueList)
      await prev.click()
      await back
      await expect(totals).toHaveText(before ?? '')
    } else {
      await expect(next).toBeDisabled()
    }

    const token = await accessToken(page)
    const probe = await page.evaluate(async (args: { churchId: string; token: string }) => {
      const auth = { Authorization: `Bearer ${args.token}` }
      const call = async (pageNo: number) => {
        const res = await fetch(`/api/v1/churches/${encodeURIComponent(args.churchId)}/verifications?page=${pageNo}&size=1`, { headers: auth })
        const body = (await res.json()) as QueuePayload
        const rows = Array.isArray(body.items) ? body.items : []
        return {
          status: res.status,
          total: Number(body.total ?? Number.NaN),
          count: rows.length,
          churchIds: rows.map((row) => String(row.churchId ?? '')),
        }
      }
      return { first: await call(1), second: await call(2) }
    }, { churchId: live.churchA.id, token })

    for (const leg of [probe.first, probe.second]) {
      expect(leg.status).toBe(200)
      expect(leg.total).toBe(probe.first.total)
      for (const churchId of leg.churchIds) {
        expect(churchId).toBe(live.churchA.id)
      }
    }
    expect(probe.first.count).toBeGreaterThan(0)
    expect(probe.second.total).toBe(probe.first.count + probe.second.count)
  })
})

test.describe('026 US2 clerk approve, reject, and conflict decisions', () => {
  // T027 (US2): clerk decision journey. One double decision commits once (200) and conflicts once (409); no bulk path may exist.
  test.beforeEach(async ({ page }) => {
    const live = activeSeed()
    await loginAsClerk(page, live.clerkA)
    await page.goto(QUEUE_PATH)
  })

  interface PendingSubmission { id: string; version: number }

  async function pendingSubmissions(page: Page, churchId: string): Promise<PendingSubmission[]> {
    const token = await accessToken(page)
    return page.evaluate(async (args: { church: string; token: string }) => {
      const res = await fetch(`/api/v1/churches/${encodeURIComponent(args.church)}/verifications?state=pending_verification&page=1&size=100`, { headers: { Authorization: `Bearer ${args.token}` } })
      const body = (await res.json()) as { items?: Array<Record<string, unknown>>; content?: Array<Record<string, unknown>> }
      const rows = Array.isArray(body.items) ? body.items : Array.isArray(body.content) ? body.content : []
      return rows
        .filter((row) => String(row.state ?? '') === 'pending_verification')
        .map((row) => ({ id: String(row.id ?? row.submissionId ?? ''), version: Number(row.version ?? 1) }))
        .filter((row) => row.id.length > 0 && Number.isFinite(row.version))
    }, { church: churchId, token })
  }

  async function decide(page: Page, churchId: string, submissionId: string, action: string, body: unknown): Promise<{ status: number; json: Record<string, unknown> | null }> {
    const token = await accessToken(page)
    return page.evaluate(async (args: { churchId: string; submissionId: string; action: string; body: unknown; token: string }) => {
      const path = args.submissionId ? `/${encodeURIComponent(args.submissionId)}` : ''
      const res = await fetch(`/api/v1/churches/${encodeURIComponent(args.churchId)}/verifications${path}/${args.action}`, {
        method: 'POST', headers: { 'content-type': 'application/json', Authorization: `Bearer ${args.token}`, 'Idempotency-Key': crypto.randomUUID() }, body: JSON.stringify(args.body),
      })
      return { status: res.status, json: (await res.json().catch(() => null)) as Record<string, unknown> | null }
    }, { churchId, submissionId, action, body, token })
  }

  async function firstPending(page: Page, churchId: string): Promise<PendingSubmission> {
    const [head] = await pendingSubmissions(page, churchId)
    expect(head, 'seed must provide a pending Church-A submission').toBeDefined()
    return head as PendingSubmission
  }

  test('concurrent double decision commits one outcome and reports one conflict', async ({ page }) => {
    const live = activeSeed()
    const target = await firstPending(page, live.churchA.id)
    const [first, second] = await Promise.all([
      decide(page, live.churchA.id, target.id, 'approve', { version: target.version }),
      decide(page, live.churchA.id, target.id, 'approve', { version: target.version }),
    ])
    expect([first.status, second.status].sort((a, b) => a - b)).toEqual([200, 409])
    const committed = first.status === 200 ? first : second
    expect(String(committed.json?.outcome ?? '')).toBe('verified')
  })

  test('rejects a second submission with a valid reason', async ({ page }) => {
    const live = activeSeed()
    const target = await firstPending(page, live.churchA.id)
    const result = await decide(page, live.churchA.id, target.id, 'reject', {
      version: target.version,
      reasons: ['Baptism date is missing from the record.'],
    })
    expect(result.status).toBe(200)
    expect(String(result.json?.outcome ?? '')).toBe('rejected')
  })

  test('rejects bulk approval with no single-submission path', async ({ page }) => {
    const live = activeSeed()
    for (const dialog of ['approve-dialog', 'reject-dialog']) await expect(page.getByTestId(dialog)).toHaveCount(0)
    await expect(page.getByRole('button', { name: /bulk/i })).toHaveCount(0)
    const result = await decide(page, live.churchA.id, '', 'approve', [
      { submissionId: 'sub_001', version: 1 },
      { submissionId: 'sub_002', version: 1 },
    ])
    expect([400, 404, 405]).toContain(result.status)
  })
})

test.describe('026 US3 denial and IDOR', () => {
  // T033 (US3, depends on T032): self fail-closed 403/404, cross-church 403/404 zero leak, unauth 401, guards redirect.
  async function call(page: Page, method: string, url: string, body?: unknown): Promise<{ status: number; text: string }> {
    const token = await accessToken(page)
    return page.evaluate(async (a: { method: string; url: string; body?: unknown; token: string }) => {
      const res = await fetch(a.url, { method: a.method, headers: { 'content-type': 'application/json', Authorization: `Bearer ${a.token}`, 'Idempotency-Key': crypto.randomUUID() }, body: a.body === undefined ? undefined : JSON.stringify(a.body) })
      return { status: res.status, text: await res.text().catch(() => '') }
    }, { method, url, body, token })
  }
  function parsedBody(text: string): Record<string, unknown> | null { try { const v = JSON.parse(text) as unknown; return typeof v === 'object' && v !== null ? (v as Record<string, unknown>) : null } catch { return null } }
  function expectForbiddenCode(resp: { status: number; text: string }): void { if (resp.status !== 403) return; const b = parsedBody(resp.text); expect(b, '403 denial must carry JSON error body').not.toBeNull(); expect(String(b?.code ?? '')).toBe('AUTHZ_FORBIDDEN') }
  function expectZeroMemberLeak(text: string, forbiddenIds: string[], forbiddenChurchIds: string[] = []): void {
    const body = parsedBody(text)
    if (body === null) { for (const id of forbiddenIds) expect(text).not.toContain(id); return }
    for (const key of ['items', 'content', 'rows', 'members']) { const v = body[key]; if (Array.isArray(v)) expect(v, `denial body must not leak rows via ${key}`).toHaveLength(0) }
    const leaves: string[] = []
    const paths: string[] = []
    const walk = (n: unknown): void => { if (typeof n === 'string' || typeof n === 'number') leaves.push(String(n)); else if (Array.isArray(n)) n.forEach(walk); else if (typeof n === 'object' && n !== null) Object.entries(n).forEach(([k, v]) => { if (k === 'timestamp' || k === 'traceId') return; if (k === 'path') { paths.push(String(v ?? '')); return } walk(v) }) }
    walk(body)
    for (const id of forbiddenIds.filter((s) => s)) expect(leaves, `denial body must not leak member ${id}`).not.toContain(id)
    for (const churchId of forbiddenChurchIds.filter((s) => s)) {
      expect(leaves, `denial body must not leak foreign church ${churchId}`).not.toContain(churchId)
      for (const responsePath of paths) expect(responsePath, `denial body path must not leak foreign church ${churchId}`).not.toContain(churchId)
    }
  }
  test('denies self-approval with zero state change', async ({ page }) => {
    const live = activeSeed()
    test.skip(!live.clerkA.memberId, 'seed must provide clerkA.memberId for self-approval probe')
    // Submission ids ARE member ids by design (member_verification_status PK),
    // so approving clerkA.memberId genuinely exercises the self-approval rule.
    await loginAs(page, live.clerkA)
    const q = `/api/v1/churches/${encodeURIComponent(live.churchA.id)}/verifications?state=pending_verification&page=1&size=100`
    const before = await call(page, 'GET', q)
    expect(before.status).toBe(200)
    const denied = await call(page, 'POST', `/api/v1/churches/${encodeURIComponent(live.churchA.id)}/verifications/${encodeURIComponent(live.clerkA.memberId)}/approve`, { version: 1 })
    expect([403, 404]).toContain(denied.status)
    // Byte-equality of the queue listing before/after is the primary
    // zero-state-change proof (no raw substring reliance).
    const after = await call(page, 'GET', q)
    expect(after.status).toBe(200)
    expect(after.text).toBe(before.text)
  })
  test('denies cross-church IDOR with zero data leak', async ({ page }) => {
    const live = activeSeed()
    test.skip(!live.churchB.id, 'seed must provide churchB for IDOR probe')
    await loginAs(page, live.clerkA)
    const foreignQueue = await call(page, 'GET', `/api/v1/churches/${encodeURIComponent(live.churchB.id)}/verifications?state=pending_verification&page=1&size=20`)
    expect([403, 404]).toContain(foreignQueue.status)
    expectForbiddenCode(foreignQueue)
    expectZeroMemberLeak(foreignQueue.text, [live.memberA.memberId, live.memberB.memberId], [live.churchB.id])
    const foreignDecide = await call(page, 'POST', `/api/v1/churches/${encodeURIComponent(live.churchB.id)}/verifications/${encodeURIComponent(live.memberB.memberId)}/approve`, { version: 1 })
    expect([403, 404]).toContain(foreignDecide.status)
    expectForbiddenCode(foreignDecide)
    expectZeroMemberLeak(foreignDecide.text, [live.memberB.memberId, live.memberA.memberId], [live.churchB.id])
  })
  test('denies unauthenticated API with 401 and redirects guards', async ({ page, request }) => {
    const live = activeSeed()
    const anon = await request.get(`/api/v1/churches/${encodeURIComponent(live.churchA.id)}/verifications?state=pending_verification&page=1&size=20`)
    expect(anon.status()).toBe(401)
    await page.goto(QUEUE_PATH)
    await expect(page).toHaveURL(/\/login/)
    test.skip(!live.memberA.username || !live.memberA.password, 'seed must provide memberA credentials for guard probe')
    await loginAs(page, { username: live.memberA.username, password: live.memberA.password })
    await page.goto(QUEUE_PATH)
    await expect(page).toHaveURL(/\/dashboard/)
  })
})
