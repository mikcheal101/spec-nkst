'use strict';

/**
 * Detox E2E: member core journey (028-platform-stabilization US1, T021).
 *
 * Runs unchanged on both Detox targets from src/mobile/.detoxrc.js:
 * `ios.sim.debug` (iPhone simulator) and `android.emu.debug` (Pixel emulator).
 * One shared src/mobile/ codebase serves both platforms.
 *
 * Traceability (spec.md US1 acceptance scenarios 1-4, FR-013/FR-015/FR-016):
 * - A provisioned member signs in.
 * - Exactly the 3 member tabs render (Status/Profile, Announcements,
 *   Contributions) from src/mobile/src/navigation/memberTabs.ts. The removed
 *   tier-upgrade, communicant-approval, and notifications entries stay absent.
 * - Announcements open with the scoped live feed.
 * - The profile edits phone, email, and address, and uploads a passport photo.
 *
 * App testIDs consumed here are owned by existing components. No testID is
 * invented in this spec:
 * - Sign-in: `sign-in-button`, `signin-username`, `signin-temporary-password`,
 *   `signin-submit` (SignInScreen and StatusScreenViews).
 * - Tabs: `member-tab-bar`, `nav-status`, `nav-announcements`,
 *   `nav-contributions` (MemberNavigator + memberTabs.ts).
 * - Announcements: `announcements-list`, `announcement-row-<id>`,
 *   `announcement-audience-<id>-label` (AnnouncementsView).
 * - Profile: `profile-phone-input`, `profile-email-input`,
 *   `profile-address-input`, `profile-save`, `profile-feedback-title`,
 *   `profile-photo-pick`, `profile-photo-preview`, `profile-photo-upload`,
 *   `profile-photo-error` (ProfileView).
 *
 * Wiring preconditions (reported as gaps, never patched here):
 * - The shell must mount MemberNavigator, the ProfileView on the Status tab,
 *   and the live AnnouncementsView.
 * - The member password-change view has no UI or testIDs yet (only
 *   useChangePassword and the password adapter exist). That leg lives in
 *   member-profile-api.e2e.js at the API level.
 * - ProfileView's ScrollView carries the `profile-scroll` testID, so every
 *   clipped field or action is scrolled into view before it is tapped.
 *
 * Fixtures (no secret is hard-coded):
 * - ADMIN_TOKEN and E2E_CHURCH_A_ID provision one Standard Member through
 *   e2e/support/standardMemberFixture.js, the same chain as the giving spec.
 * - API_BASE_URL (default http://localhost:82); ANNOUNCEMENT_BASE_URL
 *   defaults to API_BASE_URL with :82 replaced by :83.
 * - The seeded announcement needs an admin with ANNOUNCEMENTS CREATE.
 * - Metro points the app at the same origins (EXPO_PUBLIC_API_BASE_URL and
 *   EXPO_PUBLIC_AUTH_BASE_URL).
 *
 * Run from src/mobile:
 *   npx detox test --configuration ios.sim.debug --config e2e/jest.config.js \
 *     e2e/member-core.e2e.js
 *   npx detox test --configuration android.emu.debug --config e2e/jest.config.js \
 *     e2e/member-core.e2e.js
 */

// Detox's Jest environment overrides the global expect with element
// matchers, so value assertions import the Jest expect explicitly.
const { expect: valueExpect } = require('@jest/globals');

const fixture = require('./support/standardMemberFixture');

const NETWORK_TIMEOUT_MS = 20000;
const SIGN_IN_TIMEOUT_MS = 15000;
const API_BASE_URL = process.env.API_BASE_URL || 'http://localhost:82';
const ANNOUNCEMENT_BASE_URL =
  process.env.ANNOUNCEMENT_BASE_URL || API_BASE_URL.replace(':82', ':83');
const ADMIN_TOKEN = process.env.ADMIN_TOKEN || '';

/** The 3 member destinations from memberTabs.ts. */
const NAV = {
  status: 'nav-status',
  announcements: 'nav-announcements',
  contributions: 'nav-contributions',
};

/** Entries the member-only scope removed; their absence is asserted. */
const REMOVED_NAV = ['nav-tier-upgrade', 'nav-communicant-approval', 'nav-notifications'];

function isOcclusion(error) {
  const message = (error && error.message) || String(error);
  return /not hittable|hit-test/i.test(message);
}

// Bounded hittability probe: retries only on occlusion, never swallows any
// other error (same helper shape as contributions-giving.e2e.js).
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
 * Scrolls the profile form until the target is on screen before it is tapped.
 * The form is taller than an iPhone viewport, so a clipped field or action
 * would otherwise make its tap wait and time out. Detox computes the gesture
 * start point from the ScrollView's full content height, which overflows the
 * visible area: startPositionY 0.1 keeps the gesture inside the viewport.
 * Fields are visited top to bottom, so the search only moves down.
 */
async function scrollProfileTo(testID) {
  await waitFor(element(by.id(testID)))
    .toBeVisible(30)
    .whileElement(by.id('profile-scroll'))
    .scroll(60, 'down', NaN, 0.1);
}

/** Scrolls the announcements feed until the target row content is on screen. */
async function scrollAnnouncementsTo(testID) {
  await waitFor(element(by.id(testID)))
    .toBeVisible()
    .whileElement(by.id('announcements-list'))
    .scroll(120, 'down', NaN, 0.3);
}

/**
 * A fresh launch can land on StatusScreen with a `sign-in-button` instead of
 * the sign-in form. If a session already exists the button is absent and the
 * form wait below is the strict assertion.
 */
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
  // Return on the username field drops the keyboard. Never return on the
  // password field: its onSubmitEditing would double-submit.
  await element(by.id('signin-username')).tapReturnKey();
  await element(by.id('signin-temporary-password')).typeText(password);
  if (device.getPlatform() === 'android') {
    // Detox Android taps are coordinate based: with the keyboard up the
    // submit tap can land on the keyboard and silently no-op.
    await device.pressBack();
  }
  await element(by.text('Member sign-in')).tap();
  await tapWhenHittable(() => element(by.id('signin-submit')).tap());
  await waitFor(element(by.id(NAV.status))).toBeVisible().withTimeout(NETWORK_TIMEOUT_MS);
  // The iOS "Save Password?" sheet can swallow tab taps. A fresh instance
  // clears system modals while the keystore session rehydrates; the second
  // tab wait stays a strict assertion.
  await device.launchApp({ newInstance: true });
  await waitFor(element(by.id(NAV.status))).toBeVisible().withTimeout(NETWORK_TIMEOUT_MS);
}

async function tapTab(tabId) {
  await waitFor(element(by.id(tabId))).toBeVisible().withTimeout(SIGN_IN_TIMEOUT_MS);
  await tapWhenHittable(() => element(by.id(tabId)).tap());
}

/** Seeds one audience-ALL announcement the signed-in member must see. */
async function createAnnouncement() {
  const response = await fetch(`${ANNOUNCEMENT_BASE_URL}/api/v1/announcements`, {
    method: 'POST',
    headers: { 'content-type': 'application/json', authorization: `Bearer ${ADMIN_TOKEN}` },
    body: JSON.stringify({
      title: `E2E member core ${Date.now()}`,
      content: 'Seeded by member-core.e2e.js.',
      priority: 'MEDIUM',
      rolesAllowed: ['MEMBER', 'MEMBER_BAPTISED', 'MEMBER_UNBAPTISED'],
      expiresAt: '2030-01-01T00:00:00',
      audience: 'ALL',
    }),
  });
  const json = await response.json();
  valueExpect(response.status).toBe(201);
  valueExpect(json.id).toBeDefined();
  return json;
}

async function readProfile(token) {
  const response = await fetch(`${API_BASE_URL}/api/v1/members/me/profile`, {
    headers: { authorization: `Bearer ${token}` },
  });
  const json = await response.json();
  valueExpect(response.status).toBe(200);
  return json;
}

/** Bounded poll: the photo upload is async and has no success testID. */
async function waitForPhotoId(token) {
  const deadline = Date.now() + NETWORK_TIMEOUT_MS;
  for (;;) {
    const profile = await readProfile(token);
    if (profile.photoId !== null && profile.photoId !== undefined) return profile.photoId;
    if (Date.now() >= deadline) throw new Error('the profile photo was not stored before the deadline');
    await new Promise((resolve) => setTimeout(resolve, 500));
  }
}

/**
 * Dismisses the keyboard so it cannot cover the next field or action. On iOS,
 * tapping the scroll container's left padding dismisses it because the
 * ScrollView uses keyboardShouldPersistTaps="handled".
 */
async function dismissProfileKeyboard() {
  if (device.getPlatform() === 'android') {
    await device.pressBack();
    return;
  }
  await element(by.id('profile-scroll')).tapAtPoint({ x: 5, y: 5 });
}

describe('028 US1 member core (iOS + Android)', () => {
  let member;
  let announcement;

  beforeAll(async () => {
    member = await fixture.provisionStandardMember('Core');
    announcement = await createAnnouncement();
    await device.clearKeychain();
    await device.launchApp({ newInstance: true });
  });

  it('signs in and shows exactly the 3 member tabs', async () => {
    await signIn(member.username, member.password);
    await expect(element(by.id('member-tab-bar'))).toBeVisible();
    for (const tabId of Object.values(NAV)) {
      await expect(element(by.id(tabId))).toBeVisible();
    }
    for (const removed of REMOVED_NAV) {
      await waitFor(element(by.id(removed))).not.toBeVisible().withTimeout(2000);
    }
  });

  it('opens announcements and renders the seeded scoped row', async () => {
    await tapTab(NAV.announcements);
    await waitFor(element(by.id('announcements-list')))
      .toBeVisible()
      .withTimeout(NETWORK_TIMEOUT_MS);
    await waitFor(element(by.id(`announcement-row-${announcement.id}`)))
      .toExist()
      .withTimeout(NETWORK_TIMEOUT_MS);
    await scrollAnnouncementsTo(`announcement-row-${announcement.id}`);
    await expect(element(by.id(`announcement-audience-${announcement.id}-label`))).toHaveText(
      'General',
    );
  });

  it('updates phone, email, and address with success feedback', async () => {
    await tapTab(NAV.status);
    await waitFor(element(by.id('profile-phone-input')))
      .toExist()
      .withTimeout(NETWORK_TIMEOUT_MS);
    const stamp = Date.now();
    const phone = `+2348${String(stamp).slice(-8)}`;
    const email = `e2e-core-${stamp}@example.com`;
    await scrollProfileTo('profile-phone');
    await element(by.id('profile-phone-input')).replaceText(phone);
    await dismissProfileKeyboard();
    await scrollProfileTo('profile-email');
    await element(by.id('profile-email-input')).replaceText(email.toUpperCase());
    await dismissProfileKeyboard();
    await scrollProfileTo('profile-address');
    await element(by.id('profile-address-input')).replaceText('12 Adeola Odeku Street, Lagos');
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
    valueExpect(profile.address).toBe('12 Adeola Odeku Street, Lagos');
  });

  it('uploads a passport photo from the E2E picker stub', async () => {
    await tapTab(NAV.status);
    await waitFor(element(by.id('profile-photo-pick')))
      .toExist()
      .withTimeout(NETWORK_TIMEOUT_MS);
    await scrollProfileTo('profile-photo-pick');
    await tapWhenHittable(() => element(by.id('profile-photo-pick')).tap());
    await waitFor(element(by.id('profile-photo-preview')))
      .toBeVisible()
      .withTimeout(SIGN_IN_TIMEOUT_MS);
    await tapWhenHittable(() => element(by.id('profile-photo-upload')).tap());
    const photoId = await waitForPhotoId(member.token);
    valueExpect(photoId).toBeGreaterThan(0);
    await expect(element(by.id('profile-photo-error'))).not.toBeVisible();
  });
});
