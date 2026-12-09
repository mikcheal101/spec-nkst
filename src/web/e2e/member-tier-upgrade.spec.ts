import { expect, test, type Page } from '@playwright/test'
import { apiFetchTier, type TierApiResult } from './helpers/member-tier'
import {
  authenticate,
  buildToken,
  CHURCH_A,
  COMMUNICANT_ANNOUNCEMENT,
  ELIGIBLE_CONTRIBUTION,
  freshState,
  MEMBER_ID,
  mockUpgradeBackend,
  UPGRADE_CORRELATION_ID,
  type AuditEvent,
} from './helpers/tier-upgrade-backend'

/**
 * 020 — Member classification tiers, US2 Guest-to-Standard upgrade (tasks.md T040).
 *
 * Covers quickstart Scenario 2: the negative upgrade with incomplete
 * onboarding first, then the completed upgrade, the session refresh that
 * surfaces the new tier on web, and the proof that communicant-only content
 * stays denied (including reuse of the stale pre-upgrade token, N3).
 *
 * Transition responses follow contracts/tier-transitions.md; denials follow
 * contracts/guard-errors.md (`AUTHZ_FORBIDDEN`, `Access denied`, no data).
 * Route handlers live in e2e/helpers/tier-upgrade-backend.ts; shared token,
 * fetch and denial primitives live in e2e/helpers/member-tier.ts.
 */

function apiFetch(
  page: Page,
  method: string,
  path: string,
  options: { token?: string | null; body?: unknown; correlationId?: string } = {},
): Promise<TierApiResult> {
  return apiFetchTier(page, method, path, { ...options, fallbackId: UPGRADE_CORRELATION_ID })
}

test.describe('020 guest-to-standard upgrade with session refresh (Scenario 2)', () => {
  test('incomplete onboarding rejects the upgrade and the tier stays Guest', async ({ page }) => {
    const state = freshState()
    const adminToken = buildToken({ sub: 'admin-a', memberTier: 'VERIFIED_COMMUNICANT' })
    await authenticate(page)
    await mockUpgradeBackend(page, state)
    await page.goto('/announcements')

    const rejected = await apiFetch(page, 'POST', `/api/v1/members/${MEMBER_ID}/tier-upgrade`, {
      token: adminToken,
      body: { expectedVersion: 1 },
    })
    expect(rejected.status).toBe(403)
    expect(rejected.correlationHeader).toBe(UPGRADE_CORRELATION_ID)
    const denial = rejected.body as Record<string, unknown>
    expect(denial.code).toBe('AUTHZ_FORBIDDEN')
    expect(denial.message).toBe('Access denied')
    expect(denial.details ?? null).toBeNull()
    expect(state.member.tier).toBe('GUEST')
    expect(state.member.version).toBe(1)

    const ledger = await apiFetch(page, 'GET', '/api/v1/audit-logs?page=0&size=20', { token: adminToken })
    const events = (ledger.body as { data: { content: AuditEvent[] } }).data.content
    expect(events.filter((event) => event.eventType === 'TIER_UPGRADED')).toHaveLength(0)
  })

  test('complete onboarding upgrades the tier and refreshes the session', async ({ page }) => {
    const state = freshState()
    state.member.onboardingComplete = true
    const adminToken = buildToken({ sub: 'admin-a', memberTier: 'VERIFIED_COMMUNICANT' })
    const staleGuestToken = await authenticate(page)
    await mockUpgradeBackend(page, state)
    await page.goto('/announcements')

    const upgraded = await apiFetch(page, 'POST', `/api/v1/members/${MEMBER_ID}/tier-upgrade`, {
      token: adminToken,
      body: { expectedVersion: 1 },
    })
    expect(upgraded.status).toBe(200)
    const transition = upgraded.body as Record<string, unknown>
    expect(transition).toMatchObject({
      memberId: MEMBER_ID,
      churchId: CHURCH_A,
      beforeTier: 'GUEST',
      afterTier: 'STANDARD_MEMBER',
      version: 2,
      correlationId: UPGRADE_CORRELATION_ID,
    })

    // Session refresh mints a new access token carrying the upgraded tier.
    const refreshed = await apiFetch(page, 'POST', '/api/v1/auth/refresh', {
      body: { refreshToken: 'fake-refresh-token' },
    })
    expect(refreshed.status).toBe(200)
    const tokens = (refreshed.body as { data: { accessToken: string } }).data
    const claims = JSON.parse(
      Buffer.from(tokens.accessToken.split('.')[1] ?? '', 'base64url').toString('utf8'),
    ) as { memberTier?: string }
    expect(claims.memberTier).toBe('STANDARD_MEMBER')

    await page.evaluate((nextToken: string) => {
      localStorage.setItem('accessToken', nextToken)
      localStorage.setItem('refreshToken', 'rotated-refresh-token')
    }, tokens.accessToken)
    await page.reload()
    await expect(page.getByText('General Notice One')).toBeVisible()

    // T036/T059 render the refreshed tier with verification guidance.
    await expect(page.locator('body')).toContainText(/Standard Member/i)
    await expect(page.locator('body')).toContainText(/verif/i)

    // The upgraded member opens eligible contributions ...
    const contribution = await apiFetch(page, 'GET', `/api/v1/contributions/${ELIGIBLE_CONTRIBUTION.id}`, {
      token: tokens.accessToken,
    })
    expect(contribution.status).toBe(200)

    // ... while communicant-only content stays denied (N3 stale-token reuse).
    const staleAttempt = await apiFetch(page, 'GET', `/api/v1/announcements/${COMMUNICANT_ANNOUNCEMENT.id}`, {
      token: staleGuestToken,
    })
    expect(staleAttempt.status).toBe(403)
    const freshAttempt = await apiFetch(page, 'GET', `/api/v1/announcements/${COMMUNICANT_ANNOUNCEMENT.id}`, {
      token: tokens.accessToken,
    })
    expect(freshAttempt.status).toBe(403)
    expect((freshAttempt.body as Record<string, unknown>).code).toBe('AUTHZ_FORBIDDEN')

    const ledger = await apiFetch(page, 'GET', '/api/v1/audit-logs?page=0&size=20', { token: adminToken })
    const events = (ledger.body as { data: { content: AuditEvent[] } }).data.content
    expect(events.filter((event) => event.eventType === 'TIER_UPGRADED')).toHaveLength(1)
  })

  test('a stale expected version loses the upgrade race with 409', async ({ page }) => {
    const state = freshState()
    state.member.onboardingComplete = true
    const adminToken = buildToken({ sub: 'admin-a', memberTier: 'VERIFIED_COMMUNICANT' })
    await authenticate(page)
    await mockUpgradeBackend(page, state)
    await page.goto('/announcements')

    const winner = await apiFetch(page, 'POST', `/api/v1/members/${MEMBER_ID}/tier-upgrade`, {
      token: adminToken,
      body: { expectedVersion: 1 },
    })
    expect(winner.status).toBe(200)

    const loser = await apiFetch(page, 'POST', `/api/v1/members/${MEMBER_ID}/tier-upgrade`, {
      token: adminToken,
      body: { expectedVersion: 1 },
    })
    expect(loser.status).toBe(409)
    expect((loser.body as Record<string, unknown>).code).toBe('TIER_VERSION_CONFLICT')

    const ledger = await apiFetch(page, 'GET', '/api/v1/audit-logs?page=0&size=20', { token: adminToken })
    const events = (ledger.body as { data: { content: AuditEvent[] } }).data.content
    expect(events.filter((event) => event.eventType === 'TIER_UPGRADED')).toHaveLength(1)
  })
})
