'use strict';

/**
 * Detox E2E: member-to-API profile update and password change (028
 * platform-stabilization US1, T022).
 *
 * Runs on both Detox targets from src/mobile/.detoxrc.js: `ios.sim.debug`
 * (iPhone simulator) and `android.emu.debug` (Pixel emulator).
 *
 * Traceability (spec.md US1 acceptance scenarios 2-3; FR-015/FR-016; SC-002):
 * - The device edits the profile and the API returns the normalized values
 *   (phone canonical digits, lowercase email, trimmed address).
 * - Invalid input stops locally and changes no server state.
 * - A wrong current password is denied and changes nothing.
 * - A valid password change succeeds and the device session stays active.
 *
 * App testIDs consumed here are owned by ProfileView, SignInScreen, and
 * MemberNavigator: `signin-username`, `signin-temporary-password`,
 * `signin-submit`, `nav-status`, `profile-phone-input`,
 * `profile-email-input`, `profile-address-input`, `profile-phone-error`,
 * `profile-save`, `profile-feedback-title`.
 *
 * Known gap (reported, not patched): the member password-change view does not
 * exist yet. Only useChangePassword and passwordApi are present, with no UI
 * testIDs. The password leg below therefore drives the exact endpoint the
 * adapter owns (POST /api/v1/profile/change-password) with a real step-up
 * token, then proves on the device that the session stays valid. When the view
 * lands, its UI steps belong here in front of the same API assertions.
 *
 * Backend routes used over HTTP from this spec:
 * - GET   /api/v1/members/me/profile (api-service :82)
 * - PATCH /api/v1/members/me/profile (api-service :82)
 * - POST  /api/v1/auth/step-up (auth-service :81)
 * - POST  /api/v1/profile/change-password (auth-service :81)
 * - POST  /api/v1/auth/sign-in (auth-service :81)
 *
 * Fixtures (no secret is hard-coded):
 * - ADMIN_TOKEN and E2E_CHURCH_A_ID provision one Standard Member through
 *   e2e/support/standardMemberFixture.js.
 * - API_BASE_URL (default http://localhost:82); AUTH_BASE_URL defaults to
 *   API_BASE_URL with :82 replaced by :81.
 * - Metro points the app at the same origins.
 *
 * Run from src/mobile:
 *   npx detox test --configuration ios.sim.debug --config e2e/jest.config.js \
 *     e2e/member-profile-api.e2e.js
 *   npx detox test --configuration android.emu.debug --config e2e/jest.config.js \
 *     e2e/member-profile-api.e2e.js
 */

// Detox's Jest environment overrides the global expect with element
// matchers, so value assertions import the Jest expect explicitly.
const { expect: valueExpect } = require('@jest/globals');

const fixture = require('./support/standardMemberFixture');

const NETWORK_TIMEOUT_MS = 20000;
const SIGN_IN_TIMEOUT_MS = 15000;
const API_BASE_URL = process.env.API_BASE_URL || 'http://localhost:82';
const AUTH_BASE_URL = process.env.AUTH_BASE_URL || API_BASE_URL.replace(':82', ':81');
const NAV = { status: 'nav-status' };

function isOcclusion(error) {
  const message = (error && error.message) || String(error);
  return /not hittable|hit-test/i.test(message);
}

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

/**
 * Scrolls the profile form until the target is fully on screen. The form is
 * taller than an iPhone viewport, so a clipped field or action would time out
 * on tap. Detox computes the gesture start point from the ScrollView's full
 * content height, which overflows the visible area: startPositionY 0.1 keeps
 * the gesture inside the viewport. Fields are visited top to bottom, so the
 * search only moves down; the error banner above them gets its own up search.
 */
async function scrollProfileTo(testID) {
  await waitFor(element(by.id(testID)))
    .toBeVisible(30)
    .whileElement(by.id('profile-scroll'))
    .scroll(60, 'down', NaN, 0.1);
}

/** Same checked search towards the top, for content rendered above the fields. */
async function scrollProfileUpTo(testID) {
  await waitFor(element(by.id(testID)))
    .toBeVisible(30)
    .whileElement(by.id('profile-scroll'))
    .scroll(60, 'up', NaN, 0.1);
}

async function reachSignInForm() {
  try {
    await waitFor(element(by.id('sign-in-button'))).toBeVisible().withTimeout(3000);
    await element(by.id('sign-in-button')).tap();
  } catch {
    // No status gate on this launch.
  }
  await waitFor(element(by.id('signin-username'))).toBeVisible().withTimeout(SIGN_IN_TIMEOUT_MS);
}

async function signIn(username, password) {
  await reachSignInForm();
  await element(by.id('signin-username')).typeText(username);
  await element(by.id('signin-username')).tapReturnKey();
  await element(by.id('signin-temporary-password')).typeText(password);
  if (device.getPlatform() === 'android') await device.pressBack();
  await element(by.text('Member sign-in')).tap();
  await tapWhenHittable(() => element(by.id('signin-submit')).tap());
  await waitFor(element(by.id(NAV.status))).toBeVisible().withTimeout(NETWORK_TIMEOUT_MS);
  await device.launchApp({ newInstance: true });
  await waitFor(element(by.id(NAV.status))).toBeVisible().withTimeout(NETWORK_TIMEOUT_MS);
}

async function callJson(url, { method = 'GET', token = null, body } = {}) {
  const headers = { 'content-type': 'application/json' };
  if (token) headers.authorization = `Bearer ${token}`;
  const response = await fetch(url, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await response.text();
  let json = {};
  try {
    json = text ? JSON.parse(text) : {};
  } catch {
    json = { raw: text };
  }
  return { httpStatus: response.status, json };
}

async function readProfile(token) {
  const read = await callJson(`${API_BASE_URL}/api/v1/members/me/profile`, { token });
  valueExpect(read.httpStatus).toBe(200);
  return read.json;
}

/** One step-up token for the deployed password-change guard. */
async function obtainStepUpToken(token, password) {
  const stepped = await callJson(`${AUTH_BASE_URL}/api/v1/auth/step-up`, {
    method: 'POST',
    token,
    body: { password },
  });
  valueExpect(stepped.httpStatus).toBe(200);
  valueExpect(typeof stepped.json.stepUpToken).toBe('string');
  return stepped.json.stepUpToken;
}

async function changePassword(token, currentPassword, newPassword, stepUpToken) {
  const changed = await callJson(`${AUTH_BASE_URL}/api/v1/profile/change-password`, {
    method: 'POST',
    token,
    body: {
      currentPassword,
      newPassword,
      confirmPassword: newPassword,
      stepUpToken,
    },
  });
  return changed.httpStatus;
}

async function signInHttp(username, password) {
  const signed = await callJson(`${AUTH_BASE_URL}/api/v1/auth/sign-in`, {
    method: 'POST',
    body: { username, password },
  });
  return { httpStatus: signed.httpStatus, token: signed.json.accessToken || signed.json.token };
}

/** Policy-valid password that differs from the fixture password. */
function newMemberPassword() {
  return `Qw7!Zx9#Km4$${Math.floor(Math.random() * 900000 + 100000)}`;
}

async function dismissProfileKeyboard() {
  if (device.getPlatform() === 'android') {
    await device.pressBack();
    return;
  }
  // Tap the scroll container's left padding: with keyboardShouldPersistTaps
  // "handled", a tap outside any handler dismisses the keyboard.
  await element(by.id('profile-scroll')).tapAtPoint({ x: 5, y: 5 });
}

describe('028 US1 member profile and password API (iOS + Android)', () => {
  let member;

  beforeAll(async () => {
    member = await fixture.provisionStandardMember('Profile');
    await device.clearKeychain();
    await device.launchApp({ newInstance: true });
  });

  it('updates the profile on the device and the API returns normalized values', async () => {
    await signIn(member.username, member.password);
    await tapWhenHittable(() => element(by.id(NAV.status)).tap());
    await waitFor(element(by.id('profile-phone-input')))
      .toExist()
      .withTimeout(NETWORK_TIMEOUT_MS);
    const stamp = Date.now();
    const phone = `+2348${String(stamp).slice(-8)}`;
    const email = `e2e-profile-${stamp}@example.com`;
    await scrollProfileTo('profile-phone');
    await element(by.id('profile-phone-input')).replaceText(phone);
    await dismissProfileKeyboard();
    await scrollProfileTo('profile-email');
    await element(by.id('profile-email-input')).replaceText(`  ${email.toUpperCase()}  `);
    await dismissProfileKeyboard();
    await scrollProfileTo('profile-address');
    await element(by.id('profile-address-input')).replaceText('  7 Marina Road, Lagos  ');
    await dismissProfileKeyboard();
    await scrollProfileTo('profile-save');
    await tapWhenHittable(() => element(by.id('profile-save')).tap());
    await waitFor(element(by.id('profile-feedback-title')))
      .toExist()
      .withTimeout(NETWORK_TIMEOUT_MS);
    await scrollProfileTo('profile-feedback-title');
    await expect(element(by.id('profile-feedback-title'))).toHaveText('Profile saved');
    const profile = await readProfile(member.token);
    valueExpect(profile.phone).toBe(phone.replace('+', ''));
    valueExpect(profile.email).toBe(email.toLowerCase());
    valueExpect(profile.address).toBe('7 Marina Road, Lagos');
  });

  it('rejects an empty phone locally and leaves the API value unchanged', async () => {
    const before = await readProfile(member.token);
    await scrollProfileTo('profile-phone');
    await element(by.id('profile-phone-input')).clearText();
    await dismissProfileKeyboard();
    await scrollProfileTo('profile-address');
    await scrollProfileTo('profile-save');
    await tapWhenHittable(() => element(by.id('profile-save')).tap());
    await waitFor(element(by.id('profile-phone-error'))).toExist().withTimeout(SIGN_IN_TIMEOUT_MS);
    await scrollProfileUpTo('profile-phone-error');
    await expect(element(by.id('profile-phone-error'))).toHaveText('Phone number is required.');
    const after = await readProfile(member.token);
    valueExpect(after.phone).toBe(before.phone);
  });

  it('denies a wrong current password and changes nothing', async () => {
    const stepUpToken = await obtainStepUpToken(member.token, member.password);
    const denied = await changePassword(member.token, 'Wrong-Current-Pass-0!', newMemberPassword(), stepUpToken);
    valueExpect(denied).toBe(401);
    const stillWorks = await signInHttp(member.username, member.password);
    valueExpect(stillWorks.httpStatus).toBe(200);
  });

  it('changes the password and keeps the device session active', async () => {
    const nextPassword = newMemberPassword();
    const stepUpToken = await obtainStepUpToken(member.token, member.password);
    const changed = await changePassword(member.token, member.password, nextPassword, stepUpToken);
    valueExpect(changed).toBe(204);
    const oldPassword = await signInHttp(member.username, member.password);
    valueExpect(oldPassword.httpStatus).toBe(401);
    const newPassword = await signInHttp(member.username, nextPassword);
    valueExpect(newPassword.httpStatus).toBe(200);
    valueExpect(newPassword.token).toBeDefined();
    // SC-002: the password change keeps the current session valid, so the
    // device still rehydrates into the member shell instead of sign-in.
    await device.reloadReactNative();
    await waitFor(element(by.id(NAV.status))).toBeVisible().withTimeout(NETWORK_TIMEOUT_MS);
    await expect(element(by.id('signin-username'))).not.toBeVisible();
  });
});
