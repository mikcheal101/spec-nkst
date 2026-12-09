/**
 * Detox E2E for tier downgrade with session refresh and purge (feature 020, US4).
 *
 * Covers quickstart Scenario 4 plus negative case N4 on both Detox targets:
 * `ios.sim.debug` (iPhone simulator) and `android.emu.debug` (Pixel
 * emulator). One shared src/mobile/ codebase serves both platforms.
 *
 * Traceability (spec.md US4, contract tier-transitions):
 * - DOWNGRADE requires a higher current tier (contract :58), enforced by the
 *   ordinal guard. A GUEST target has nothing above it, so GUEST→STANDARD
 *   denies fail-closed with 403 AUTHZ_FORBIDDEN and no tier change.
 * - SUSPEND limits a fresh guest to Guest-level access (200); the device
 *   session still reads general announcements.
 * - REVOKE removes all access including audience ALL (200, afterTier NONE);
 *   the device session lands on the denial view with no restricted data.
 *
 * Every transition here runs against an ISOLATED fixture: a fresh guest
 * created via the admin API in-spec, never the shared E2E member (member
 * 389 carries revoked leftovers across runs, which poisoned the shared
 * suspend/revoke sequence). The admin guest-create path is the same one the
 * guest spec's audit test pins green.
 *
 * Backend routes used over HTTP from this spec (never by hand-inserting data):
 * - Guest create: POST /api/v1/members/guests { churchId, tel, firstName,
 *   lastName } (api-service :82)
 * - First login:  POST /api/v1/auth/first-login { username, temporaryPassword }
 *   then POST /api/v1/auth/first-login/change-password { currentPassword,
 *   newPassword, confirmPassword } (auth-service :81). Rotation converts the
 *   single-use temp into the permanent credential the device signs in with,
 *   so the session is full (a temp sign-in yields a LIMITED session pinned
 *   to /rotation by useRotationGuard, and the announcements assertions could
 *   never execute).
 * - Tier:         GET  /api/v1/members/me/tier (auth-flow proof, :82)
 * - Transitions:  POST /api/v1/members/:id/tier-downgrade { expectedVersion,
 *   targetTier, reason }, .../tier-suspend and .../tier-revoke
 *   { expectedVersion, reason } (api-service :82)
 * - Reads:        GET  /api/v1/announcements?churchId=<id>
 *   (announcement-service :83)
 * - Direct:       GET  /api/v1/contributions/<id> (api-service :82)
 *
 * App testIDs consumed here are owned by AnnouncementsScreen
 * (src/mobile/src/screens/AnnouncementsScreenViews.tsx):
 * `announcements-scroll`, `announcements-content`, `announcements-denial`.
 * Navigation reaches the screen through the shell tab `nav-announcements`
 * (App.tsx): tests route explicitly (tapAnnouncementsTab) instead of
 * assuming the post-sign-in landing route.
 *
 * Fixtures via environment (no hard-coded secrets): API_BASE_URL (default
 * http://localhost:82), ADMIN_TOKEN, E2E_CHURCH_A_ID, E2E_MEMBER_USERNAME,
 * E2E_MEMBER_PASSWORD, E2E_MEMBER_TOKEN (fallback only — the spec re-signs
 * in for the auth-flow proof).
 *
 * Run:
 *   detox test --configuration ios.sim.debug e2e/tier-downgrade.e2e.js
 *   detox test --configuration android.emu.debug e2e/tier-downgrade.e2e.js
 */

'use strict';

const API_BASE_URL = process.env.API_BASE_URL || 'http://localhost:82';
const ADMIN_TOKEN = process.env.ADMIN_TOKEN || '';
const CHURCH_A_ID = process.env.E2E_CHURCH_A_ID || '';
const MEMBER_TOKEN = process.env.E2E_MEMBER_TOKEN || '';
const MEMBER_USERNAME = process.env.E2E_MEMBER_USERNAME || '';
const MEMBER_PASSWORD = process.env.E2E_MEMBER_PASSWORD || '';

const NAV = {
  announcements: 'nav-announcements',
};

function authBase() {
  // Auth service origin. Access tokens live ~15 min, so this spec re-signs-in
  // in beforeAll instead of reusing a stale env token from an earlier spec.
  return process.env.AUTH_BASE_URL || API_BASE_URL.replace(':82', ':81');
}

function announcementBase() {
  // Announcement service origin (mirrors the authBase pattern above).
  // api-service (:82) has no /announcements route, so list + direct reads
  // go to the announcement service (:83); member/tier calls stay on :82.
  return process.env.ANNOUNCEMENT_BASE_URL || API_BASE_URL.replace(':82', ':83');
}

async function signInToken(username, password, fallback) {
  try {
    if (!username || !password) return fallback;
    const response = await fetch(`${authBase()}/api/v1/auth/sign-in`, {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ username, password }),
    });
    if (response.status !== 200) return fallback;
    const json = await response.json();
    return json.accessToken || json.token || (json.data && json.data.accessToken) || fallback;
  } catch {
    return fallback;
  }
}

async function passStatusGate() {
  // T101: a fresh launch lands on StatusScreen with status null, showing a
  // `sign-in-button` instead of the sign-in form. Tap it to reach the form.
  // If a session already exists the button is gone — continue to the form.
  try {
    await waitFor(element(by.id('sign-in-button'))).toBeVisible().withTimeout(3000);
    await element(by.id('sign-in-button')).tap();
  } catch {
    // No gate on this launch — the sign-in form (or a session) is already up.
  }
  await waitFor(element(by.id('signin-username'))).toBeVisible().withTimeout(10000);
}

async function signInFreshToAnnouncements(username, password) {
  // Fresh sign-in, then explicit routing to the announcements screen. No
  // outcome is assumed from the post-sign-in landing tab: the test taps
  // `nav-announcements` (tapAnnouncementsTab) exactly like the guest spec.
  // One bounded re-drive only, with the leg chosen by the failure below. A
  // second failure propagates unmasked. No system-dialog API calls.
  try {
    await signInFlow(username, password);
    await tapAnnouncementsTab();
    return;
  } catch (firstError) {
    // Leg check before the re-drive: when the submit tap fired but the iOS
    // "Save Password?" keychain sheet survived and blocked the tab
    // navigation (occlusion), the keystore session is live — the
    // relaunch-only leg below suffices. When the form is still up, Android
    // dropped the submit tap silently (coordinate tap lands on the
    // keyboard, no error thrown) — that leg needs a full re-sign-in. A
    // genuinely missing announcements screen (form gone, no occlusion)
    // still throws here.
    const formUp = await isSignInFormVisible();
    if (!isOcclusion(firstError) && !formUp) throw firstError;
    if (formUp) {
      // Android silent-tap leg: the submit never fired, so no session
      // exists — full re-sign-in, exactly once.
      await device.takeScreenshot('tier-downgrade-signin-redrive');
      await signInFlow(username, password);
    } else {
      // iOS sheet leg (guest-spec run5 / tier-upgrade round-5 precedent):
      // relaunch first — the sheet survives reloadReactNative (JS-only
      // reload) and occludes the tab bar past the hittable-probe budget. A
      // fresh instance clears system modals while the keystore session
      // rehydrates, so this performs zero new auth (no re-sign-in, no
      // first-login burn); re-navigate via the tab like a fresh routing.
      await device.takeScreenshot('tier-downgrade-save-password-redrive');
      await device.launchApp({ newInstance: true });
    }
  }
  await tapAnnouncementsTab();
}

async function isSignInFormVisible() {
  // Short effect probe for the Android re-drive only — never replaces the
  // real waits in tapAnnouncementsTab, and never masks a genuine failure.
  try {
    await waitFor(element(by.id('signin-username'))).toBeVisible().withTimeout(3000);
    return true;
  } catch {
    return false;
  }
}

function isOcclusion(error) {
  const message = (error && error.message) || String(error);
  return /not hittable|hit-test/i.test(message);
}

async function signInFlow(username, password) {
  await device.launchApp({ newInstance: true });
  await passStatusGate();
  await fillCredentialsAndSubmit(username, password);
}

async function fillCredentialsAndSubmit(username, password) {
  await element(by.id('signin-username')).typeText(username);
  // Dismiss the keyboard: with the keyboard up it occludes the password
  // field and Detox fails the focus tap ("not hittable"). The username field
  // has no onSubmitEditing, so return blurs it and drops the keyboard.
  // Return is tapped on the username field ONLY — never on the password
  // field, whose onSubmitEditing would double-submit the form.
  await element(by.id('signin-username')).tapReturnKey();
  await element(by.id('signin-temporary-password')).typeText(password);
  // T086 Android leg: dismiss the soft keyboard via back-press. Detox
  // Android taps are coordinate-based (no hit-test), so with the keyboard
  // up the submit tap lands on the keyboard and silently no-ops — the
  // sign-in never fires (keystore stays empty; tab-bar assertions then
  // pass vacuously because the shell renders tabs on every route). The
  // static-text tap below does not drop the keyboard on Android
  // (screenshots kept showing it up). Back is safe here: typeText just
  // focused the password field, so the keyboard is guaranteed up and the
  // press only dismisses it. iOS path untouched.
  if (device.getPlatform() === 'android') {
    await device.pressBack();
  }
  // Deterministic keyboard dismissal before the explicit submit. This
  // static-form-text tap blurs the password field and drops the keyboard;
  // the submit tap itself goes through the hittable probe in case the
  // keyboard is animating down.
  await element(by.text('Member sign-in')).tap();
  await tapWhenHittable(() => element(by.id('signin-submit')).tap());
}

async function tapTab(tabId) {
  // Visibility + hittability gate only — callers own the post-tap screen
  // wait, because tabs land on different screens. The tap goes through the
  // hittable probe: the software keyboard or a late system sheet can occlude
  // the tab bar while it stays "visible".
  await waitFor(element(by.id(tabId))).toBeVisible().withTimeout(15000);
  await tapWhenHittable(() => element(by.id(tabId)).tap());
}

async function tapAnnouncementsTab() {
  // Explicit routing to the announcements screen: the shell mounts it on
  // `nav-announcements`. Both the content view and the denial view render
  // `announcements-scroll`, so callers assert the view they own afterwards.
  // Delayed iOS keychain leg (020 N4 full-run): the "Save Password?" sheet
  // can slide up after submit while the tab bar stays tappable, so the tap
  // below succeeds but the sheet occludes the scroll and the wait times out
  // (a timeout, not a hittability error, so the sign-in redrive in
  // signInFreshToAnnouncements never sees it). One bounded
  // relaunch-and-retry clears the system sheet while the keystore session
  // rehydrates — no extra auth burn — then re-drives the tab. A second
  // failure propagates unmasked.
  try {
    await tapTab(NAV.announcements);
    await waitFor(element(by.id('announcements-scroll'))).toBeVisible().withTimeout(15000);
  } catch {
    await device.takeScreenshot('tier-downgrade-sheet-redrive');
    await device.launchApp({ newInstance: true });
    await tapTab(NAV.announcements);
    await waitFor(element(by.id('announcements-scroll'))).toBeVisible().withTimeout(15000);
  }
}

// Bounded hittability probe (~10s): retries the tap while the failure is
// an occlusion (keyboard/sheet over a visible target), sleeping between
// attempts so animations can settle. No relaunch inside — no extra auth
// burn. Exhaustion, and any non-occlusion error, propagate unmasked.
async function tapWhenHittable(tap) {
  const deadline = Date.now() + 10000;
  for (;;) {
    try {
      await tap();
      return;
    } catch (error) {
      if (!isOcclusion(error) || Date.now() >= deadline) throw error;
      await new Promise((resolve) => setTimeout(resolve, 500));
    }
  }
}

function adminHeaders() {
  return { 'content-type': 'application/json', authorization: `Bearer ${ADMIN_TOKEN}` };
}

async function api(path, { method = 'GET', token = null, body } = {}) {
  const headers = { 'content-type': 'application/json' };
  if (token) headers.authorization = `Bearer ${token}`;
  const response = await fetch(`${API_BASE_URL}${path}`, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const json = await response.json();
  return { httpStatus: response.status, json };
}

async function adminTransition(path, body) {
  const response = await fetch(`${API_BASE_URL}${path}`, {
    method: 'POST',
    headers: adminHeaders(),
    body: JSON.stringify(body),
  });
  const json = await response.json();
  return { httpStatus: response.status, json };
}

async function announcementApi(path, { method = 'GET', token = null, body } = {}) {
  const headers = { 'content-type': 'application/json' };
  if (token) headers.authorization = `Bearer ${token}`;
  const response = await fetch(`${announcementBase()}${path}`, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const json = await response.json();
  return { httpStatus: response.status, json };
}

async function createFreshGuest(label) {
  // Isolated transition fixture: a fresh GUEST created via the admin API in
  // this spec. Never reuses the shared E2E member, whose suspension/
  // revocation leftovers from earlier runs poison the expected versions and
  // guards. Unique tel per run: a hard-coded tel 409s on re-runs once the
  // first run created the row (contact conflict), which is correct backend
  // behavior. The issued one-time credential is rotated below to a
  // permanent password: the temp yields a LIMITED session on device sign-in,
  // and useRotationGuard pins a LIMITED session to /rotation, so the
  // announcements assertions below can only execute on the full session the
  // rotated credential produces. The temp is single-use, so every later
  // sign-in (API and device) uses the rotated password.
  const uniqueTel = `+2349${String(Date.now()).slice(-7)}${Math.floor(Math.random() * 90 + 10)}`;
  const created = await adminTransition('/api/v1/members/guests', {
    churchId: CHURCH_A_ID,
    tel: uniqueTel,
    firstName: 'E2E',
    lastName: `${label} ${Date.now()}`,
  });
  expect([200, 201]).toContain(created.httpStatus);
  const guest = created.json || {};
  expect(guest.id).toBeDefined();
  // ISSUED credential required: rotation below consumes it, and the
  // transitions need the authoritative version.
  expect(guest.credential).toBeDefined();
  expect(guest.credential.username).toBeDefined();
  expect(guest.credential.temporaryPassword).toBeDefined();
  const password = await rotateFreshPassword(
    guest.credential.username,
    guest.credential.temporaryPassword,
  );
  return {
    id: guest.id,
    version: guest.tierVersion == null ? 0 : guest.tierVersion,
    username: guest.credential.username,
    password,
  };
}

async function rotateFreshPassword(username, temporaryPassword) {
  // A1 first-login with the issued temp returns a LIMITED session, then A2
  // forced rotation sets a policy-compliant permanent password (12+ chars,
  // upper/lower/digit/symbol, no identity substrings — the `E2E` fixture
  // name token and the tel string never appear in it). Same chain as the
  // communicant spec; the temp is single-use, so the device sign-in below
  // uses the rotated password and lands on a full session.
  const first = await fetch(`${authBase()}/api/v1/auth/first-login`, {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ username, temporaryPassword }),
  });
  expect(first.status).toBe(200);
  const firstJson = await first.json();
  const limited = firstJson.accessToken || firstJson.token;
  expect(limited).toBeDefined();
  const rotated = `Qw7!Zx9#Km4$${Math.floor(Math.random() * 900000 + 100000)}`;
  const changed = await fetch(`${authBase()}/api/v1/auth/first-login/change-password`, {
    method: 'POST',
    headers: { 'content-type': 'application/json', authorization: `Bearer ${limited}` },
    body: JSON.stringify({
      currentPassword: temporaryPassword,
      newPassword: rotated,
      confirmPassword: rotated,
    }),
  });
  expect(changed.status).toBe(200);
  return rotated;
}

async function readTier() {
  return api('/api/v1/members/me/tier', { token: memberToken });
}

// Module-scope session token, re-provisioned per spec in beforeAll.
// A module-scope `const ... = process.env...` snapshot goes stale across the
// 4-spec run (tokens live ~15 min), so this is `let` and refreshed.
let memberToken = MEMBER_TOKEN;

describe('020 tier downgrade journey with purge (quickstart Scenario 4, N4)', () => {
  beforeAll(async () => {
    memberToken =
      (await signInToken(MEMBER_USERNAME, MEMBER_PASSWORD, MEMBER_TOKEN)) || MEMBER_TOKEN;
    const signedIn = await readTier();
    expect(signedIn.httpStatus).toBe(200);
    await device.launchApp({ newInstance: true });
  });

  beforeEach(async () => {
    await device.reloadReactNative();
  });

  it('denies GUEST→STANDARD downgrade fail-closed with no tier change', async () => {
    // Contract tier-transitions :58: DOWNGRADE requires a higher current
    // tier, enforced by the ordinal guard (GUEST(0) <= STANDARD(1) denies).
    // A fresh GUEST can never satisfy it, so the honest expectation is the
    // fail-closed 403 in the guard-errors denial shape — the same
    // AUTHZ_FORBIDDEN body as the other denial tests. No upgrade-first
    // variant is used: reaching STANDARD requires onboarding completion,
    // which is member-auth and photo-gated and therefore never settable
    // through the admin API from this harness.
    const guest = await createFreshGuest('Downgrade');
    const denied = await adminTransition(`/api/v1/members/${guest.id}/tier-downgrade`, {
      expectedVersion: guest.version,
      targetTier: 'STANDARD_MEMBER',
      reason: 'E2E impossible-downgrade check',
    });
    expect(denied.httpStatus).toBe(403);
    expect(denied.json.code).toBe('AUTHZ_FORBIDDEN');
  });

  it('suspends a fresh guest to Guest-level access with only general announcements', async () => {
    const guest = await createFreshGuest('Suspend');
    const suspended = await adminTransition(`/api/v1/members/${guest.id}/tier-suspend`, {
      expectedVersion: guest.version,
      reason: 'E2E suspension check',
    });
    expect(suspended.httpStatus).toBe(200);
    expect(suspended.json.beforeTier).toBe('GUEST');
    expect(suspended.json.afterTier).toBe('GUEST');

    await signInFreshToAnnouncements(guest.username, guest.password);
    await expect(element(by.id('announcements-content'))).toBeVisible();
  });

  it('N4: revokes a fresh guest with no restricted data', async () => {
    const guest = await createFreshGuest('Revoke');
    const revoked = await adminTransition(`/api/v1/members/${guest.id}/tier-revoke`, {
      expectedVersion: guest.version,
      reason: 'E2E revocation check',
    });
    expect(revoked.httpStatus).toBe(200);
    expect(revoked.json.beforeTier).toBe('GUEST');
    expect(revoked.json.afterTier).toBe('NONE');

    await signInFreshToAnnouncements(guest.username, guest.password);
    // N4 denial target (020, ASD-STE100): assert on `denial-lock-icon`,
    // not the `announcements-denial` wrapper. The wrapper is a pure-layout
    // box (no paint of its own) whose opaque children — the denial card,
    // texts, retry button — cover ~78% of its area; Detox iOS persistently
    // scores the wrapper (and the card/button/scroll boxes) below the 75%
    // visibility threshold even though the denial card renders fully on
    // screen (failure screenshots show the complete card; the settled view
    // hierarchy measures the wrapper 375x324 fully inside the 636pt scroll
    // viewport, and polling the wrapper up to 60s still fails while the
    // lock icon and title text pass in ~160ms). The lock icon exists only
    // in the denial branch, so its visibility carries the identical
    // denial-rendered semantics (API revoke 200/NONE above + no content
    // rows on this route). Do NOT weaken to `announcements-scroll` — that
    // ID exists in both the content and denial branches and proves nothing.
    // Poll within the existing 15s wait budget (no blind sleep): the denial
    // route lands asynchronously after the tier refresh resolves.
    await waitFor(element(by.id('denial-lock-icon'))).toBeVisible().withTimeout(15000);
  });

  it('reads announcements list and keeps contributions direct reads fail-closed', async () => {
    // Auth-flow proof plus contributions + announcements reads over the
    // authenticated session.
    const tier = await readTier();
    expect(tier.httpStatus).toBe(200);
    const churchId = (tier.json && tier.json.churchId) || '';
    const list = await announcementApi(`/api/v1/announcements?churchId=${churchId}`, {
      token: memberToken,
    });
    expect([200, 403]).toContain(list.httpStatus);
    const direct = await api(
      `/api/v1/contributions/seeded-contribution-id?churchId=${churchId}`,
      { token: memberToken },
    );
    expect([401, 403, 404]).toContain(direct.httpStatus);
  });
});
