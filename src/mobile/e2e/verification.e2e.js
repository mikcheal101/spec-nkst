/**
 * Detox E2E for verification gating and status screens (feature 019, T057).
 *
 * Covers quickstart scenarios 6-9 (specs/019-member-mobile-onboarding/quickstart.md
 * sections 8-11) on both Detox targets from src/mobile/.detoxrc.js:
 * `ios.sim.debug` (iPhone simulator) and `android.emu.debug` (Pixel emulator).
 * One shared src/mobile/ codebase serves both platforms. File order is
 * 6 -> 8 -> 7 -> 9 so the member walks one valid chain
 * (pending -> rejected -> pending -> verified); there is no valid
 * verified -> pending transition.
 *
 * Traceability:
 * - Scenario 6 (pending denial): FR-306/FR-307, verification-contract V1/V2.
 * - Scenario 7 (approve -> verified access): V3, verification-contract section 5.
 * - Scenario 8 (reject with reason + resubmit -> pending): V4/V5, sections 6-7.
 * - Scenario 9 (cross-church denial): FR-310, V2 section 4.4 CROSS_CHURCH_DENIED.
 *
 * App testIDs consumed here are owned by StatusScreen (T055,
 * src/mobile/src/screens/StatusScreen.tsx): `status-loading`, `status-scroll`,
 * `status-content`, `status-pending-guidance`, `rejection-reasons`,
 * `correction-steps`, `resubmit-button`, `resubmit-loading`,
 * `start-onboarding-button`, `verified-access`.
 *
 * Navigation testIDs (`nav-contributions`, `nav-directory-restricted`,
 * `nav-workflows-restricted`) are the contract this suite expects from the app
 * navigation shell (T056 gate redirects non-verified members to STATUS_ROUTE
 * `/status`; only `verified` opens restricted routes). If the shell names them
 * differently, update the NAV object below — assertions stay unchanged.
 *
 * Backend routes referenced (seed/admin transitions performed over HTTP from
 * this spec, never by hand-inserting credentials):
 * - V1 read:   GET  /api/v1/members/me/verification/status (api-service :82)
 * - V2 gate:   POST /api/v1/members/me/verification/access
 *              { feature: contributions|directory_restricted|workflows_restricted, churchId }
 * - V3 approve: POST /api/v1/members/verification/approve
 *              { memberId, churchId, note?, idempotencyKey? }
 * - V4 reject:  POST /api/v1/members/verification/reject
 *              { memberId, churchId, reasons[], correctionSteps?, idempotencyKey? }
 * - V5 resubmit: POST /api/v1/members/me/verification/resubmit
 *              { profileData, photoId?, idempotencyKey }
 *
 * Fixtures (quickstart section 1): Church A + Church B, one member in Church A
 * (rotated credentials, submitted profile -> pending_verification), one admin
 * token. Supplied via environment so no secret is hard-coded here:
 *   API_BASE_URL (default http://localhost:82), ADMIN_TOKEN,
 *   E2E_MEMBER_USERNAME, E2E_MEMBER_PASSWORD (rotated password),
 *   E2E_MEMBER_ID, E2E_CHURCH_A_ID, E2E_CHURCH_B_ID.
 *
 * Run:
 *   detox test --configuration ios.sim.debug e2e/verification.e2e.js
 *   detox test --configuration android.emu.debug e2e/verification.e2e.js
 */

'use strict';

const API_BASE_URL = process.env.API_BASE_URL || 'http://localhost:82';
const AUTH_BASE_URL = process.env.AUTH_BASE_URL || 'http://localhost:81';
const ADMIN_TOKEN = process.env.ADMIN_TOKEN || '';
const MEMBER_ID = process.env.E2E_MEMBER_ID || '';
const CHURCH_A_ID = process.env.E2E_CHURCH_A_ID || '';
const CHURCH_B_ID = process.env.E2E_CHURCH_B_ID || '';
const MEMBER_USERNAME = process.env.E2E_MEMBER_USERNAME || '';
const MEMBER_PASSWORD = process.env.E2E_MEMBER_PASSWORD || '';

const REJECT_REASONS = ['Photo is not legible'];
const REJECT_STEPS = ['Upload a clear JPG passport photo'];

/** Navigation testIDs expected from the app shell (see header). */
const NAV = {
  contributions: 'nav-contributions',
  directory: 'nav-directory-restricted',
  workflows: 'nav-workflows-restricted',
};

const RESTRICTED_NAV_IDS = [NAV.contributions, NAV.directory, NAV.workflows];

/** V2 feature names in navigation order (verification-contract section 4.2). */
const RESTRICTED_FEATURES = [
  'contributions',
  'directory_restricted',
  'workflows_restricted',
];

function adminHeaders() {
  return {
    'content-type': 'application/json',
    authorization: `Bearer ${ADMIN_TOKEN}`,
  };
}

async function api(path, { method = 'GET', token = null, body } = {}) {
  const headers = { 'content-type': 'application/json' };
  if (token) headers.authorization = `Bearer ${token}`;
  const response = await fetch(`${API_BASE_URL}${path}`, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  // Strict (Constitution X, T102): every backend reply in this chain is
  // JSON by contract — a non-JSON body fails loudly here instead of
  // degrading to `null` and masking the breakage downstream.
  const json = await response.json();
  return { httpStatus: response.status, json };
}

async function adminApi(path, { method = 'GET', body } = {}) {
  const response = await fetch(`${API_BASE_URL}${path}`, {
    method,
    headers: adminHeaders(),
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  // Strict (Constitution X, T102): same JSON-by-contract rule as `api`
  // above — no silent `null` on a broken admin reply.
  const json = await response.json();
  return { httpStatus: response.status, json };
}

async function readMemberStatus(memberToken) {
  return api('/api/v1/members/me/verification/status', { token: memberToken });
}

async function restrictedAccess(memberToken, feature, churchId) {
  return api('/api/v1/members/me/verification/access', {
    method: 'POST',
    token: memberToken,
    body: { feature, churchId: Number(churchId) },
  });
}

async function approveMember(idempotencyKey) {
  return adminApi('/api/v1/members/verification/approve', {
    method: 'POST',
    body: {
      memberId: Number(MEMBER_ID),
      churchId: Number(CHURCH_A_ID),
      idempotencyKey,
    },
  });
}

async function rejectMember(reasons, correctionSteps, idempotencyKey) {
  return adminApi('/api/v1/members/verification/reject', {
    method: 'POST',
    body: {
      memberId: Number(MEMBER_ID),
      churchId: Number(CHURCH_A_ID),
      reasons,
      correctionSteps,
      idempotencyKey,
    },
  });
}

async function signInFresh() {
  await device.launchApp({ newInstance: true });
  await waitFor(element(by.id('signin-username')))
    .toBeVisible()
    .withTimeout(10000);
  await element(by.id('signin-username')).typeText(MEMBER_USERNAME);
  await element(by.id('signin-temporary-password')).typeText(`${MEMBER_PASSWORD}\n`);
  await element(by.id('signin-submit')).tap();
  await waitFor(element(by.id('status-scroll')))
    .toBeVisible()
    .withTimeout(15000);
}

/**
 * Rotated-credential sign-in over HTTP (auth service A3, port 81) to obtain
 * the member bearer token used for direct-API assertions. UI sign-in above
 * covers the app path; this covers the backend path in the same session.
 */
async function fetchMemberToken() {
  const response = await fetch(`${AUTH_BASE_URL}/api/v1/auth/sign-in`, {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ username: MEMBER_USERNAME, password: MEMBER_PASSWORD }),
  });
  const json = await response.json();
  const token = json.accessToken || json.token;
  if (response.status !== 200 || !token) {
    throw new Error(`E2E member sign-in failed with HTTP ${response.status}`);
  }
  return token;
}

async function openRestrictedFromNav(navId) {
  await element(by.id(navId)).tap();
}

async function expectBlockedOnStatusScreen() {
  await waitFor(element(by.id('status-scroll')))
    .toBeVisible()
    .withTimeout(10000);
  await expect(element(by.id('status-content'))).toBeVisible();
}

describe('019 verification gating and status screens (quickstart scenarios 6-9)', () => {
  let memberToken;

  beforeAll(async () => {
    memberToken = await fetchMemberToken();
    await device.launchApp({ newInstance: true });
  });

  beforeEach(async () => {
    await device.reloadReactNative();
  });

  describe('Scenario 6 — restricted-feature denial while pending_verification', () => {
    it('shows wait guidance and blocks every restricted route in app navigation', async () => {
      await signInFresh();

      await expect(element(by.id('status-pending-guidance'))).toBeVisible();
      await expect(element(by.id('status-pending-guidance'))).toHaveText(
        'Your profile is under review. We will notify you once a decision is made.',
      );

      for (const navId of RESTRICTED_NAV_IDS) {
        await openRestrictedFromNav(navId);
        await expectBlockedOnStatusScreen();
        await expect(element(by.id('verified-access'))).toBeNotVisible();
      }
    });

    it('denies every restricted feature with 403 STATUS_GATED on direct API access', async () => {
      const status = await readMemberStatus(memberToken);
      expect(status.httpStatus).toBe(200);
      expect(status.json.status).toBe('pending_verification');

      for (const feature of RESTRICTED_FEATURES) {
        const denied = await restrictedAccess(memberToken, feature, CHURCH_A_ID);
        expect(denied.httpStatus).toBe(403);
        expect(denied.json.code).toBe('STATUS_GATED');
        expect(JSON.stringify(denied.json)).not.toMatch(/contribution|directory|workflow/i);
      }
    });
  });

  // NOTE: scenarios run in file order 6 -> 8 -> 7 -> 9 so the member walks
  // one valid chain: pending -> rejected -> pending -> verified. There is
  // no valid verified -> pending transition, so the approve scenario comes
  // after the reject/resubmit cycle.
  describe('Scenario 8 — admin reject with reason leads to correction and resubmit', () => {
    it('rejects a reasonless rejection and keeps pending_verification', async () => {
      const reasonless = await rejectMember([], [], `e2e-reasonless-${Date.now()}`);
      expect(reasonless.httpStatus).toBe(422);
      expect(reasonless.json.code).toBe('VALIDATION_FAILED');

      const status = await readMemberStatus(memberToken);
      expect(status.json.status).toBe('pending_verification');
    });

    it('shows reasons plus correction steps plus resubmit, then resubmits to pending', async () => {
      const rejected = await rejectMember(REJECT_REASONS, REJECT_STEPS, `e2e-reject-${Date.now()}`);
      expect(rejected.httpStatus).toBe(200);
      expect(rejected.json.newStatus).toBe('rejected');

      await signInFresh();
      await expect(element(by.id('rejection-reasons'))).toBeVisible();
      await expect(element(by.id('rejection-reasons'))).toHaveText(REJECT_REASONS[0]);
      await expect(element(by.id('correction-steps'))).toBeVisible();
      await expect(element(by.id('correction-steps'))).toHaveText(REJECT_STEPS[0]);
      await expect(element(by.id('resubmit-button'))).toBeVisible();

      await element(by.id('resubmit-button')).tap();
      await waitFor(element(by.id('status-pending-guidance')))
        .toBeVisible()
        .withTimeout(15000);

      const status = await readMemberStatus(memberToken);
      expect(status.json.status).toBe('pending_verification');
    });

    it('is double-tap safe: one resubmit intent yields one pending request', async () => {
      await rejectMember(REJECT_REASONS, REJECT_STEPS, `e2e-reject-dt-${Date.now()}`);
      await signInFresh();

      await element(by.id('resubmit-button')).multiTap(2);
      await waitFor(element(by.id('status-pending-guidance')))
        .toBeVisible()
        .withTimeout(15000);

      const status = await readMemberStatus(memberToken);
      expect(status.json.status).toBe('pending_verification');
    });
  });

  describe('Scenario 7 — admin approve moves the member to verified and grants access', () => {
    it('approves pending_verification -> verified and opens restricted features', async () => {
      const approved = await approveMember(`e2e-approve-${Date.now()}`);
      expect(approved.httpStatus).toBe(200);
      expect(approved.json.priorStatus).toBe('pending_verification');
      expect(approved.json.newStatus).toBe('verified');

      await signInFresh();
      await expect(element(by.id('verified-access'))).toBeVisible();

      for (const navId of RESTRICTED_NAV_IDS) {
        await openRestrictedFromNav(navId);
        await waitFor(element(by.id(navId)))
          .toBeVisible()
          .withTimeout(10000);
        await expect(element(by.id('status-pending-guidance'))).toBeNotVisible();
      }

      for (const feature of RESTRICTED_FEATURES) {
        const granted = await restrictedAccess(memberToken, feature, CHURCH_A_ID);
        expect(granted.httpStatus).toBe(200);
        expect(granted.json.granted).toBe(true);
      }
    });

    it('rejects the invalid verified -> pending_verification transition with status unchanged', async () => {
      const invalid = await rejectMember(REJECT_REASONS, REJECT_STEPS, `e2e-invalid-${Date.now()}`);
      expect(invalid.httpStatus).toBe(422);
      expect(invalid.json.code).toBe('INVALID_TRANSITION');

      const status = await readMemberStatus(memberToken);
      expect(status.json.status).toBe('verified');
    });
  });

  describe('Scenario 9 — cross-church access denial', () => {
    it('denies Church B member data and contributions with 403 CROSS_CHURCH_DENIED', async () => {
      await signInFresh();

      const memberScope = await api(`/api/v1/churches/${CHURCH_B_ID}/members`, {
        token: memberToken,
      });
      expect(memberScope.httpStatus).toBe(403);
      expect(memberScope.json.code).toBe('CROSS_CHURCH_DENIED');

      const contributionsScope = await api(`/api/v1/churches/${CHURCH_B_ID}/contributions`, {
        token: memberToken,
      });
      expect(contributionsScope.httpStatus).toBe(403);
      expect(contributionsScope.json.code).toBe('CROSS_CHURCH_DENIED');

      for (const feature of RESTRICTED_FEATURES) {
        const denied = await restrictedAccess(memberToken, feature, CHURCH_B_ID);
        expect(denied.httpStatus).toBe(403);
        expect(denied.json.code).toBe('CROSS_CHURCH_DENIED');
        expect(JSON.stringify(denied.json)).not.toMatch(/church.?b/i);
      }

      await expectBlockedOnStatusScreen();
    });
  });
});
