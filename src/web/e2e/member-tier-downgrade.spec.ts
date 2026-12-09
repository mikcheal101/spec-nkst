import { expect, test, type Page } from '@playwright/test'
import { apiFetchTier, type TierApiResult } from './helpers/member-tier'
import {
  ADMIN_TOKEN,
  authenticate,
  CHURCH_A,
  DOWNGRADE_CORRELATION_ID,
  ELIGIBLE_CONTRIBUTION,
  freshState,
  MEMBER_ID,
  mockDowngradeBackend,
  TARGETED_ROW,
  type AuditEvent,
} from './helpers/tier-downgrade-backend'

/**
 * 020 — Member classification tiers, US4 suspend/downgrade/revoke (tasks.md T068).
 *
 * Covers quickstart Scenario 4 in user scope (contributions + announcements
 * with general/targeted audiences): a Verified Communicant is downgraded to
 * Standard Member with an active session, then suspended to Guest level,
 * then revoked. Downgrade keeps targeted announcements and eligible
 * contributions open with the existing token; suspension limits the member
 * to audience ALL and denies contributions; revocation removes all access
 * including audience ALL, purges cached restricted data, and shows tier
 * guidance instead of cached content.
 *
 * Route handlers live in e2e/helpers/tier-downgrade-backend.ts; shared token,
 * fetch and denial primitives live in e2e/helpers/member-tier.ts.
 */

function apiFetch(
  page: Page,
  method: string,
  path: string,
  options: { token?: string | null; body?: unknown } = {},
): Promise<TierApiResult> {
  return apiFetchTier(page, method, path, { ...options, fallbackId: DOWNGRADE_CORRELATION_ID })
}

test.describe('020 downgrade, suspension and revocation apply immediately (Scenario 4)', () => {
  test('downgrade keeps targeted and contribution access with the existing token', async ({ page }) => {
    const state = freshState()
    const activeToken = await authenticate(page)
    await mockDowngradeBackend(page, state)
    await page.goto('/announcements')

    const openBefore = await apiFetch(page, 'GET', `/api/v1/announcements/${TARGETED_ROW.id}`, {
      token: activeToken,
    })
    expect(openBefore.status).toBe(200)

    const downgraded = await apiFetch(page, 'POST', `/api/v1/members/${MEMBER_ID}/tier-downgrade`, {
      token: ADMIN_TOKEN(),
      body: { expectedVersion: 3, targetTier: 'Standard Member', reason: 'Role review' },
    })
    expect(downgraded.status).toBe(200)
    expect(downgraded.body).toMatchObject({
      beforeTier: 'VERIFIED_COMMUNICANT',
      afterTier: 'STANDARD_MEMBER',
      version: 4,
    })

    // No re-login: targeted announcements and eligible contributions stay
    // open for the downgraded Standard Member with the existing token.
    const targetedAfter = await apiFetch(page, 'GET', `/api/v1/announcements/${TARGETED_ROW.id}`, {
      token: activeToken,
    })
    expect(targetedAfter.status).toBe(200)
    const contributionAfter = await apiFetch(page, 'GET', `/api/v1/contributions/${ELIGIBLE_CONTRIBUTION.id}`, {
      token: activeToken,
    })
    expect(contributionAfter.status).toBe(200)

    // Unknown ids fail closed with the identical 403 shape (no disclosure).
    const unknown = await apiFetch(page, 'GET', '/api/v1/announcements/does-not-exist', {
      token: activeToken,
    })
    expect(unknown.status).toBe(403)
    expect((unknown.body as Record<string, unknown>).code).toBe('AUTHZ_FORBIDDEN')

    // General announcements stay open for the downgraded member.
    const general = await apiFetch(page, 'GET', `/api/v1/announcements?churchId=${CHURCH_A}`, {
      token: activeToken,
    })
    expect(general.status).toBe(200)

    // T059/T061 surface the refreshed tier: the targeted briefing stays
    // visible and the tier indicator shows Standard Member.
    await page.reload()
    await expect(page.getByText('Targeted Standard Briefing')).toBeVisible()
    await expect(page.locator('body')).toContainText(/Standard Member/i)
  })

  test('suspension limits the member to audience ALL and denies contributions', async ({ page }) => {
    const state = freshState()
    state.member.tier = 'STANDARD_MEMBER'
    state.member.version = 4
    const activeToken = await authenticate(page, { memberTier: 'STANDARD_MEMBER' })
    await mockDowngradeBackend(page, state)
    await page.goto('/announcements')

    const suspended = await apiFetch(page, 'POST', `/api/v1/members/${MEMBER_ID}/tier-suspend`, {
      token: ADMIN_TOKEN(),
      body: { expectedVersion: 4, reason: 'Conduct review' },
    })
    expect(suspended.status).toBe(200)
    expect(state.member.suspended).toBe(true)

    const targeted = await apiFetch(page, 'GET', `/api/v1/announcements/${TARGETED_ROW.id}`, {
      token: activeToken,
    })
    expect(targeted.status).toBe(403)
    const contribution = await apiFetch(page, 'GET', `/api/v1/contributions/${ELIGIBLE_CONTRIBUTION.id}`, {
      token: activeToken,
    })
    expect(contribution.status).toBe(403)

    const list = await apiFetch(page, 'GET', `/api/v1/announcements?churchId=${CHURCH_A}`, {
      token: activeToken,
    })
    expect(list.status).toBe(200)
    const suspendedPage = (list.body as { data: { content: unknown[]; totalElements: number } }).data
    expect(suspendedPage.totalElements).toBe(1)
    expect(suspendedPage.content).toHaveLength(1)
  })

  test('revocation removes all access and purges cached restricted data', async ({ page }) => {
    const state = freshState()
    state.member.tier = 'STANDARD_MEMBER'
    state.member.version = 4
    const activeToken = await authenticate(page, { memberTier: 'STANDARD_MEMBER' })
    await mockDowngradeBackend(page, state)

    // Seed web storage with previously cached restricted content, as the app
    // holds it before purge rules run: one targeted announcement plus one
    // eligible contribution (user scope only).
    await page.addInitScript(() => {
      localStorage.setItem(
        'tier-content-cache',
        JSON.stringify([
          { id: 'a-targeted-1', title: 'Targeted Standard Briefing', content: 'Restricted standard-member briefing content.' },
          { id: 'c-elig-1', title: 'Eligible Thanksgiving Offering', content: 'Eligible contribution record.' },
        ]),
      )
    })
    await page.goto('/announcements')

    const revoked = await apiFetch(page, 'POST', `/api/v1/members/${MEMBER_ID}/tier-revoke`, {
      token: ADMIN_TOKEN(),
      body: { expectedVersion: 4, reason: 'Membership withdrawn' },
    })
    expect(revoked.status).toBe(200)

    // The revoked member loses all access, including audience ALL.
    const general = await apiFetch(page, 'GET', `/api/v1/announcements?churchId=${CHURCH_A}`, {
      token: activeToken,
    })
    expect(general.status).toBe(403)
    const targeted = await apiFetch(page, 'GET', `/api/v1/announcements/${TARGETED_ROW.id}`, {
      token: activeToken,
    })
    expect(targeted.status).toBe(403)
    const contribution = await apiFetch(page, 'GET', `/api/v1/contributions/${ELIGIBLE_CONTRIBUTION.id}`, {
      token: activeToken,
    })
    expect(contribution.status).toBe(403)

    // Session refresh plus purge: reopen the surface and confirm cached
    // restricted content is gone and tier guidance shows instead.
    await page.reload()
    const cached = await page.evaluate(() => localStorage.getItem('tier-content-cache') ?? '')
    expect(cached).not.toContain('Restricted standard-member briefing content.')
    expect(cached).not.toContain('Eligible contribution record.')
    await expect(page.getByText('Targeted Standard Briefing')).toHaveCount(0)
    await expect(page.getByText('Restricted standard-member briefing content.')).toHaveCount(0)
    await expect(page.locator('body')).toContainText(/guidance|access|revoked|upgrade|verif/i)

    const ledger = await apiFetch(page, 'GET', '/api/v1/audit-logs?page=0&size=20', { token: ADMIN_TOKEN() })
    const events = (ledger.body as { data: { content: AuditEvent[] } }).data.content
    expect(events.filter((event) => event.eventType === 'TIER_REVOKED')).toHaveLength(1)
  })
})
