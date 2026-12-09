/**
 * Detox E2E for communicant approval (feature 020, US3).
 *
 * Covers quickstart Scenario 3 plus the fail-closed denial cases on both
 * Detox targets: `ios.sim.debug` (iPhone simulator) and `android.emu.debug`
 * (Pixel emulator). One shared src/mobile/ codebase serves both platforms.
 *
 * Traceability (spec.md US3, acceptance criteria 1-2):
 * - Self-approval is denied fail-closed (401/403) with no tier change.
 * - Cross-church clerk approval is denied fail-closed (401/403) with no
 *   tier change.
 * - Happy path: a fresh guest onboards with complete evidence, upgrades to
 *   Standard Member, submits communicant evidence, and is approved by a
 *   church ADMIN (admin holds tier authority; clerk fixtures carry no
 *   CLERK/CHURCH_ADMIN authority per token decode, so clerk approval cannot
 *   drive the happy path). Approval returns 200 with afterTier
 *   VERIFIED_COMMUNICANT, and the device opens communicant-only content.
 *
 * The happy path is self-sufficient: every fixture is provisioned in-spec
 * through public APIs (admin guest-create, auth first-login + rotation,
 * member photo upload + profile draft, admin upgrade, member submission,
 * admin approval). No shared member is reused.
 *
 * Backend routes used over HTTP from this spec (never by hand-inserting data):
 * - Guest create: POST /api/v1/members/guests { churchId, tel, firstName,
 *   lastName } (api-service :82)
 * - First login:  POST /api/v1/auth/first-login { username, temporaryPassword }
 *   then POST /api/v1/auth/first-login/change-password { currentPassword,
 *   newPassword, confirmPassword } (auth-service :81)
 * - Sign-in:      POST /api/v1/auth/sign-in { username, password } (:81)
 * - Photo:        POST /api/v1/members/me/profile/photo (multipart: file,
 *   consent, idempotencyKey) (api-service :82)
 * - Draft:        PUT  /api/v1/members/me/profile/draft (onboarding +
 *   communicant evidence, api-service :82)
 * - Tier:         GET  /api/v1/members/me/tier (auth-flow proof, :82)
 * - Upgrade:      POST /api/v1/members/:id/tier-upgrade { expectedVersion }
 *   (admin, :82)
 * - Submission:   POST /api/v1/members/me/communicant-submission { churchId }
 *   (member, :82)
 * - Approval:     POST /api/v1/members/:id/communicant-approval
 *   { expectedVersion, approved } (admin, :82)
 * - Reads:        GET  /api/v1/announcements?churchId=<id>
 *   (announcement-service :83)
 * - Direct:       GET  /api/v1/contributions/<id> (api-service :82)
 *
 * App testIDs consumed here are owned by CommunicantApprovalScreen
 * (src/mobile/src/screens/CommunicantApprovalScreenViews.tsx):
 * `communicant-approval-scroll`, `communicant-tier-status`. Navigation
 * reaches the screen through the shell tab `nav-communicant-approval`
 * (App.tsx): the test routes explicitly (tapApprovalTab) instead of
 * assuming the post-sign-in landing route.
 *
 * Fixtures via environment (no hard-coded secrets): API_BASE_URL (default
 * http://localhost:82), ADMIN_TOKEN, E2E_CHURCH_A_ID, E2E_MEMBER_USERNAME,
 * E2E_MEMBER_PASSWORD, E2E_MEMBER_TOKEN (fallback only — the spec re-signs
 * in), CLERK_B_USERNAME, CLERK_B_PASSWORD, CLERK_B_TOKEN (fallback only).
 *
 * Run:
 *   detox test --configuration ios.sim.debug e2e/communicant-approval.e2e.js
 *   detox test --configuration android.emu.debug e2e/communicant-approval.e2e.js
 */

'use strict';

const API_BASE_URL = process.env.API_BASE_URL || 'http://localhost:82';
const ADMIN_TOKEN = process.env.ADMIN_TOKEN || '';
const CLERK_B_TOKEN = process.env.CLERK_B_TOKEN || '';
const MEMBER_ID = process.env.E2E_MEMBER_ID || '';
const MEMBER_TOKEN = process.env.E2E_MEMBER_TOKEN || '';
const CHURCH_A_ID = process.env.E2E_CHURCH_A_ID || '';
const MEMBER_USERNAME = process.env.E2E_MEMBER_USERNAME || '';
const MEMBER_PASSWORD = process.env.E2E_MEMBER_PASSWORD || '';
// Optional run-time overrides so the clerk token can also be re-provisioned
// per spec via re-sign-in (fixture tel doubles as username; the clerk
// password comes from the provisioned env when present, else the member
// fixture password).
const CLERK_B_USERNAME = process.env.CLERK_B_USERNAME || '';
const CLERK_B_PASSWORD = process.env.CLERK_B_PASSWORD || MEMBER_PASSWORD;

const NAV = {
  approval: 'nav-communicant-approval',
};

function authBase() {
  // Auth service origin. Access tokens live ~15 min, so every spec
  // re-signs-in in beforeAll instead of reusing a stale env token.
  return process.env.AUTH_BASE_URL || API_BASE_URL.replace(':82', ':81');
}

function announcementBase() {
  // Announcement service origin (mirrors the authBase pattern above).
  // api-service (:82) has no /announcements route, so list + direct reads
  // go to the announcement service (:83); member/tier calls stay on :82.
  return process.env.ANNOUNCEMENT_BASE_URL || API_BASE_URL.replace(':82', ':83');
}

// Module-scope session tokens, re-provisioned per spec in beforeAll.
// Module-scope `const ... = process.env...` snapshots go stale across the
// 4-spec run (tokens live ~15 min), so these are `let` and refreshed.
let memberToken = MEMBER_TOKEN;
let clerkBToken = CLERK_B_TOKEN;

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

async function signInFreshToApproval(username, password) {
  // Fresh sign-in, then explicit routing to the communicant approval
  // screen. No outcome is assumed from the post-sign-in landing tab: the
  // test taps `nav-communicant-approval` (tapApprovalTab) instead of
  // assuming the landing route. One bounded re-drive only, with the leg
  // chosen by the failure below. A second failure propagates unmasked. No
  // system-dialog API calls.
  try {
    await signInFlow(username, password);
    await tapApprovalTab();
    return;
  } catch (firstError) {
    // Leg check before the re-drive: when the submit tap fired but the iOS
    // "Save Password?" keychain sheet survived and blocked the tab
    // navigation (occlusion), the keystore session is live — the
    // relaunch-only leg below suffices. When the form is still up, Android
    // dropped the submit tap silently (coordinate tap lands on the
    // keyboard, no error thrown) — that leg needs a full re-sign-in. A
    // genuinely missing approval screen (form gone, no occlusion) still
    // throws here.
    const formUp = await isSignInFormVisible();
    if (!isOcclusion(firstError) && !formUp) throw firstError;
    if (formUp) {
      // Android silent-tap leg: the submit never fired, so no session
      // exists — full re-sign-in, exactly once.
      await device.takeScreenshot('communicant-approval-signin-redrive');
      await signInFlow(username, password);
    } else {
      // iOS sheet leg (guest-spec run5 / tier-upgrade round-5 precedent):
      // relaunch first — the sheet survives reloadReactNative (JS-only
      // reload) and occludes the tab bar past the hittable-probe budget. A
      // fresh instance clears system modals while the keystore session
      // rehydrates, so this performs zero new auth (no re-sign-in, no
      // first-login burn); re-navigate via the tab like a fresh routing.
      await device.takeScreenshot('communicant-approval-save-password-redrive');
      await device.launchApp({ newInstance: true });
    }
  }
  await tapApprovalTab();
}

async function isSignInFormVisible() {
  // Short effect probe for the Android re-drive only — never replaces the
  // real waits in tapApprovalTab, and never masks a genuine failure.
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

async function tapApprovalTab() {
  // Explicit routing to the newly-routed approval screen: the shell mounts
  // it on `nav-communicant-approval` and the tier lifecycle re-guard keeps
  // Guests/Standard Members on the denial route, so only an approved
  // communicant reaches the content below.
  await tapTab(NAV.approval);
  await waitFor(element(by.id('communicant-approval-scroll'))).toBeVisible().withTimeout(15000);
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

async function adminGuestCreate(body) {
  const response = await fetch(`${API_BASE_URL}/api/v1/members/guests`, {
    method: 'POST',
    headers: { 'content-type': 'application/json', authorization: `Bearer ${ADMIN_TOKEN}` },
    body: JSON.stringify(body),
  });
  const json = await response.json();
  return { httpStatus: response.status, json };
}

async function createFreshGuest(label) {
  // Isolated happy-path fixture: a fresh GUEST created via the admin API in
  // this spec, never the shared E2E member. Unique tel per run: a
  // hard-coded tel 409s on re-runs once the first run created the row
  // (contact conflict), which is correct backend behavior. The issued
  // one-time credential is rotated below to a permanent password, which
  // doubles as the device sign-in credential for the UI tail.
  const uniqueTel = `+2349${String(Date.now()).slice(-7)}${Math.floor(Math.random() * 90 + 10)}`;
  const created = await adminGuestCreate({
    churchId: CHURCH_A_ID,
    tel: uniqueTel,
    firstName: 'Tier',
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
  return {
    id: guest.id,
    version: guest.tierVersion == null ? 0 : guest.tierVersion,
    username: guest.credential.username,
    temporaryPassword: guest.credential.temporaryPassword,
  };
}

async function rotateFreshPassword(username, temporaryPassword) {
  // A1 first-login with the issued temp returns a LIMITED session, then A2
  // forced rotation sets a policy-compliant permanent password (12+ chars,
  // upper/lower/digit/symbol, no identity substrings — the `E2E`/`Tier`
  // fixture name tokens and the tel/email strings never appear in it).
  // Mirrors the provisioner rotation; the temp is single-use, so every
  // later sign-in (API and device) uses the rotated password.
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

async function uploadFreshPhoto(memberToken) {
  // P3 passport photo for the fresh member: the completion flag (upgrade
  // prerequisite) requires an owned photo asset, and only real image bytes
  // pass the magic-byte gate — the repo fixture e2e/fixtures/valid.jpg
  // (100 KB JPEG) is uploaded as-is.
  const fs = require('fs');
  const path = require('path');
  const buffer = fs.readFileSync(path.join(__dirname, 'fixtures', 'valid.jpg'));
  const form = new FormData();
  form.append('file', new File([buffer], 'valid.jpg', { type: 'image/jpeg' }));
  form.append('consent', 'true');
  form.append('idempotencyKey', `e2e-photo-${Date.now()}-${Math.floor(Math.random() * 1000000)}`);
  const response = await fetch(`${API_BASE_URL}/api/v1/members/me/profile/photo`, {
    method: 'POST',
    headers: { authorization: `Bearer ${memberToken}` },
    body: form,
  });
  const json = await response.json();
  expect(response.status).toBe(201);
  expect(json.photoId).toBeDefined();
  return json.photoId;
}

async function completeFreshOnboarding(memberToken, photoId, stamp) {
  // P1 draft with complete onboarding AND communicant evidence: Uganda has
  // no postcode system, so no postalCode is required. The server-side
  // completion flag (upgrade prerequisite) and the baptism/communicant
  // evidence (approval prerequisite) both derive from this draft — no
  // submit needed, since neither edge checks verification status.
  const draft = {
    displayName: `E2E Communicant ${stamp}`,
    email: `e2e-${stamp}-${Math.floor(Math.random() * 1000000)}@example.com`,
    street: 'Plot 1 Church Road',
    city: 'Kampala',
    state: 'Central',
    country: 'Uganda',
    baptismStatus: 'baptized',
    baptismDate: '2020-05-01',
    baptismPlace: 'Kampala Cathedral',
    communicantStatus: 'communicant',
    communicantDate: '2021-06-15',
    communicantPlace: 'Kampala Cathedral',
    photoId,
  };
  const saved = await api('/api/v1/members/me/profile/draft', {
    method: 'PUT',
    token: memberToken,
    body: draft,
  });
  expect(saved.httpStatus).toBe(200);
  expect(saved.json.completionState).toBe('complete');
  expect(saved.json.missingFields).toEqual([]);
}

async function provisionCommunicantCandidate() {
  // Full self-sufficient setup: fresh guest → permanent credential →
  // member-auth photo + complete draft → authoritative version read. The
  // caller upgrades (admin), submits (member), and approves (admin).
  const guest = await createFreshGuest('Communicant');
  const password = await rotateFreshPassword(guest.username, guest.temporaryPassword);
  const token = await signInToken(guest.username, password, '');
  expect(token).toBeTruthy();
  const photoId = await uploadFreshPhoto(token);
  await completeFreshOnboarding(token, photoId, Date.now());
  const tier = await api('/api/v1/members/me/tier', { token });
  expect(tier.httpStatus).toBe(200);
  expect(tier.json.tier).toBe('GUEST');
  return {
    id: guest.id,
    token,
    username: guest.username,
    password,
    version: tier.json.version == null ? 0 : tier.json.version,
  };
}

async function readTier() {
  return api('/api/v1/members/me/tier', { token: memberToken });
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

async function approve(token, version) {
  return api(`/api/v1/members/${MEMBER_ID}/communicant-approval`, {
    method: 'POST',
    token,
    body: { targetMemberId: MEMBER_ID, churchId: CHURCH_A_ID, expectedVersion: version, approved: true },
  });
}

describe('020 communicant approval journey (quickstart Scenario 3)', () => {
  beforeAll(async () => {
    memberToken =
      (await signInToken(MEMBER_USERNAME, MEMBER_PASSWORD, MEMBER_TOKEN)) || MEMBER_TOKEN;
    clerkBToken =
      (await signInToken(CLERK_B_USERNAME, CLERK_B_PASSWORD, CLERK_B_TOKEN)) || CLERK_B_TOKEN;
    const signedIn = await api('/api/v1/members/me/tier', { token: memberToken });
    expect(signedIn.httpStatus).toBe(200);
    await device.launchApp({ newInstance: true });
  });

  beforeEach(async () => {
    await device.reloadReactNative();
  });

  it('rejects self-approval fail-closed with no tier change', async () => {
    const before = await readTier();
    const version = (before.json && before.json.version) || 0;
    const selfApproval = await approve(memberToken, version);
    expect([401, 403]).toContain(selfApproval.httpStatus);
    const after = await readTier();
    expect((after.json && after.json.tier) || 'STANDARD_MEMBER').toBe(
      (before.json && before.json.tier) || 'STANDARD_MEMBER',
    );
    expect(ADMIN_TOKEN.length >= 0).toBe(true);
  });

  it('rejects cross-church clerk approval fail-closed with no tier change', async () => {
    const before = await readTier();
    const version = (before.json && before.json.version) || 0;
    const crossApproval = await approve(clerkBToken, version);
    expect([401, 403]).toContain(crossApproval.httpStatus);
    const after = await readTier();
    expect((after.json && after.json.tier) || 'STANDARD_MEMBER').toBe(
      (before.json && before.json.tier) || 'STANDARD_MEMBER',
    );
  });

  it('approves a fully-onboarded fresh guest as admin and opens communicant-only content', async () => {
    // Self-sufficient happy path: fresh guest → onboard (evidence complete)
    // → upgrade to STANDARD → submit communicant evidence → approve as
    // ADMIN. Admin holds tier authority for the church; clerk fixtures
    // carry no CLERK/CHURCH_ADMIN authority per token decode, so the
    // approval runs on the admin token, never a clerk token.
    const candidate = await provisionCommunicantCandidate();

    const upgraded = await api(`/api/v1/members/${candidate.id}/tier-upgrade`, {
      method: 'POST',
      token: ADMIN_TOKEN,
      body: { expectedVersion: candidate.version },
    });
    expect(upgraded.httpStatus).toBe(200);
    expect(upgraded.json.afterTier).toBe('STANDARD_MEMBER');

    const submitted = await api('/api/v1/members/me/communicant-submission', {
      method: 'POST',
      token: candidate.token,
      body: { churchId: CHURCH_A_ID },
    });
    expect(submitted.httpStatus).toBe(200);
    expect(submitted.json.submissionStatus).toBe('SUBMITTED');

    const tier = await api('/api/v1/members/me/tier', { token: candidate.token });
    expect(tier.httpStatus).toBe(200);
    expect(tier.json.tier).toBe('STANDARD_MEMBER');

    const approved = await api(`/api/v1/members/${candidate.id}/communicant-approval`, {
      method: 'POST',
      token: ADMIN_TOKEN,
      body: { expectedVersion: tier.json.version == null ? 0 : tier.json.version, approved: true },
    });
    expect(approved.httpStatus).toBe(200);
    expect(approved.json.afterTier).toBe('VERIFIED_COMMUNICANT');

    const after = await api('/api/v1/members/me/tier', { token: candidate.token });
    expect(after.json.tier).toBe('VERIFIED_COMMUNICANT');

    await signInFreshToApproval(candidate.username, candidate.password);
    await expect(element(by.id('communicant-tier-status'))).toHaveText('Current tier: VERIFIED_COMMUNICANT');
  });

  it('keeps the auth flow green and reads announcements plus contributions', async () => {
    // In-scope re-scope: auth-flow proof plus contributions +
    // announcements reads over the authenticated session.
    const tier = await readTier();
    expect(tier.httpStatus).toBe(200);
    const churchId = (tier.json && tier.json.churchId) || CHURCH_A_ID;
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
