import { expect, test, type Page } from '@playwright/test'
import { apiFetchTier, type TierApiResult } from './helpers/member-tier'
import {
  APPROVAL_CORRELATION_ID,
  authenticate,
  buildToken,
  CHURCH_A,
  CLERK_A_TOKEN,
  CLERK_B_TOKEN,
  COMMUNICANT_ANNOUNCEMENT,
  freshState,
  MEMBER_B_ID,
  MEMBER_ID,
  mockApprovalBackend,
  type AuditEvent,
} from './helpers/tier-approval-backend'

/**
 * 020 — Member classification tiers, US3 clerk approval (tasks.md T052).
 *
 * Covers quickstart Scenario 3: a Standard Member submits baptism and
 * communicant details, the same-church clerk approves, and communicant-only
 * content opens. Negative paths prove self-approval fails closed, a
 * cross-church clerk fails closed, and incomplete evidence keeps the member
 * at Standard Member — each denial using the identical 403 contract from
 * contracts/guard-errors.md and each blocked attempt writing one audit event.
 *
 * Route handlers live in e2e/helpers/tier-approval-backend.ts; shared token,
 * fetch and denial primitives live in e2e/helpers/member-tier.ts.
 */

function apiFetch(
  page: Page,
  method: string,
  path: string,
  options: { token?: string | null; body?: unknown; correlationId?: string } = {},
): Promise<TierApiResult> {
  return apiFetchTier(page, method, path, { ...options, fallbackId: APPROVAL_CORRELATION_ID })
}

test.describe('020 same-church clerk approves verified communicant (Scenario 3)', () => {
  test('clerk approval moves the tier and opens communicant-only content', async ({ page }) => {
    const state = freshState()
    const clerkToken = CLERK_A_TOKEN()
    await authenticate(page)
    await mockApprovalBackend(page, state)
    await page.goto('/announcements')

    const before = await apiFetch(page, 'GET', `/api/v1/announcements/${COMMUNICANT_ANNOUNCEMENT.id}`, {
      token: buildToken(),
    })
    expect(before.status).toBe(403)

    const approval = await apiFetch(page, 'POST', `/api/v1/members/${MEMBER_ID}/communicant-approval`, {
      token: clerkToken,
      body: { expectedVersion: 2, approved: true },
    })
    expect(approval.status).toBe(200)
    expect(approval.body).toMatchObject({
      memberId: MEMBER_ID,
      churchId: CHURCH_A,
      beforeTier: 'STANDARD_MEMBER',
      afterTier: 'VERIFIED_COMMUNICANT',
      version: 3,
      correlationId: APPROVAL_CORRELATION_ID,
    })
    expect(state.members[MEMBER_ID]?.tier).toBe('VERIFIED_COMMUNICANT')

    const after = await apiFetch(page, 'GET', `/api/v1/announcements/${COMMUNICANT_ANNOUNCEMENT.id}`, {
      token: buildToken({ memberTier: 'VERIFIED_COMMUNICANT' }),
    })
    expect(after.status).toBe(200)
    expect((after.body as { data: { title: string } }).data.title).toBe(COMMUNICANT_ANNOUNCEMENT.title)

    // T047/T048 render the approval outcome with member status guidance.
    await page.reload()
    await expect(page.getByText('General Notice One')).toBeVisible()
    await expect(page.locator('body')).toContainText(/Verified Communicant/i)

    const ledger = await apiFetch(page, 'GET', '/api/v1/audit-logs?page=0&size=20', { token: clerkToken })
    const events = (ledger.body as { data: { content: AuditEvent[] } }).data.content
    const approvals = events.filter((event) => event.eventType === 'TIER_APPROVED')
    expect(approvals).toHaveLength(1)
    expect(approvals[0]).toMatchObject({
      actorId: 'clerk-a',
      targetMemberId: MEMBER_ID,
      beforeTier: 'STANDARD_MEMBER',
      afterTier: 'VERIFIED_COMMUNICANT',
      correlationId: APPROVAL_CORRELATION_ID,
    })
  })

  test('self-approval fails closed and keeps Standard Member', async ({ page }) => {
    const state = freshState()
    const selfToken = buildToken()
    await authenticate(page)
    await mockApprovalBackend(page, state)
    await page.goto('/announcements')

    const selfApproval = await apiFetch(page, 'POST', `/api/v1/members/${MEMBER_ID}/communicant-approval`, {
      token: selfToken,
      body: { expectedVersion: 2, approved: true },
    })
    expect(selfApproval.status).toBe(403)
    expect(selfApproval.correlationHeader).toBe(APPROVAL_CORRELATION_ID)
    const denial = selfApproval.body as Record<string, unknown>
    expect(denial).toMatchObject({
      status: 403,
      error: 'Forbidden',
      code: 'AUTHZ_FORBIDDEN',
      message: 'Access denied',
      details: null,
    })
    expect(state.members[MEMBER_ID]?.tier).toBe('STANDARD_MEMBER')

    const ledger = await apiFetch(page, 'GET', '/api/v1/audit-logs?page=0&size=20', { token: selfToken })
    const events = (ledger.body as { data: { content: AuditEvent[] } }).data.content
    expect(events.filter((event) => event.eventType === 'TIER_APPROVED')).toHaveLength(0)
    expect(events.filter((event) => event.eventType === 'ESCALATION_BLOCKED')).toHaveLength(1)
  })

  test('cross-church clerk approval fails closed with no tier change', async ({ page }) => {
    const state = freshState()
    const clerkBToken = CLERK_B_TOKEN()
    await authenticate(page)
    await mockApprovalBackend(page, state)
    await page.goto('/announcements')

    const crossApproval = await apiFetch(page, 'POST', `/api/v1/members/${MEMBER_ID}/communicant-approval`, {
      token: clerkBToken,
      body: { expectedVersion: 2, approved: true },
    })
    expect(crossApproval.status).toBe(403)
    expect((crossApproval.body as Record<string, unknown>).code).toBe('AUTHZ_FORBIDDEN')
    expect(state.members[MEMBER_ID]?.tier).toBe('STANDARD_MEMBER')

    // A clerk cannot act on a member of another church either.
    const crossTarget = await apiFetch(page, 'POST', `/api/v1/members/${MEMBER_B_ID}/communicant-approval`, {
      token: CLERK_A_TOKEN(),
      body: { expectedVersion: 1, approved: true },
    })
    expect(crossTarget.status).toBe(403)
    expect(state.members[MEMBER_B_ID]?.tier).toBe('STANDARD_MEMBER')
  })

  test('incomplete evidence keeps the member at Standard Member', async ({ page }) => {
    const state = freshState()
    const target = state.members[MEMBER_ID]
    if (target) target.communicantEvidenceApproved = false
    const clerkToken = CLERK_A_TOKEN()
    await authenticate(page)
    await mockApprovalBackend(page, state)
    await page.goto('/announcements')

    const approval = await apiFetch(page, 'POST', `/api/v1/members/${MEMBER_ID}/communicant-approval`, {
      token: clerkToken,
      body: { expectedVersion: 2, approved: true },
    })
    expect(approval.status).toBe(403)
    expect(state.members[MEMBER_ID]?.tier).toBe('STANDARD_MEMBER')
  })
})
