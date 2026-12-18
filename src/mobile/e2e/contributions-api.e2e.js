'use strict';

/**
 * Detox E2E: member contributions API cross-check (028-platform-stabilization
 * US2, T053) on both Detox targets from src/mobile/.detoxrc.js:
 * `ios.sim.debug` (iPhone simulator) and `android.emu.debug` (Pixel emulator).
 *
 * The device drives the flow. This spec then asserts the service state that
 * the app's own API calls must produce:
 * - A double-tap submit files exactly one contribution and starts exactly one
 *   Paystack checkout (the hook holds one idempotency key per attempt).
 * - The category filter narrows history to the seeded row.
 * - The receipt is gated while the row is pending (API 409, no UI action) and
 *   opens after settlement with the API reference (API 200).
 *
 * App testIDs consumed here are owned by the contributions feature and
 * SignInScreen: `nav-contributions`, `contributions-screen`,
 * `contributions-tab-give`, `contributions-tab-history`,
 * `contribution-form-categories-item-<id>`, `contribution-form-amount-input`,
 * `contribution-form-submit`, `history-filters-category-<id>`,
 * `history-filters-status-PENDING`, `history-filters-status-SETTLED`,
 * `history-item-<id>`, `history-status-<id>-label`, `history-receipt-<id>`,
 * `receipt-detail`, `receipt-status-label`, `receipt-close`,
 * `signin-username`, `signin-temporary-password`, `signin-submit`.
 *
 * Wiring precondition (reported, never patched here): the Contributions tab
 * must mount the feature ContributionsScreen with the session principal.
 *
 * E2E stack (specs/022-contributions-service/e2e-runbook.md, section 8):
 * - docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml up -d
 * - ADMIN_TOKEN and E2E_CHURCH_A_ID provision the Standard Member through
 *   e2e/support/standardMemberFixture.js.
 * - Metro uses EXPO_PUBLIC_API_BASE_URL=http://localhost:8088 (E2E bridge) and
 *   EXPO_PUBLIC_AUTH_BASE_URL=http://localhost:81.
 * - CONTRIB_BASE_URL (default http://localhost:85) and
 *   PAYSTACK_WEBHOOK_SECRET (default the public E2E stub value).
 *
 * Run from src/mobile:
 *   npx detox test --configuration ios.sim.debug --config e2e/jest.config.js \
 *     e2e/contributions-api.e2e.js
 *   npx detox test --configuration android.emu.debug --config e2e/jest.config.js \
 *     e2e/contributions-api.e2e.js
 */

// Detox's Jest environment overrides the global expect with element
// matchers, so value assertions import the Jest expect explicitly.
const { expect: valueExpect } = require('@jest/globals');

const fixture = require('./support/standardMemberFixture');
const giving = require('./support/contributionsBridge');

// The simulator host settles slowly after a relaunch (bundle load plus the
// post-auth tier read), so UI/network waits allow a full minute before failing.
const NETWORK_TIMEOUT_MS = 60000;
const SIGN_IN_TIMEOUT_MS = 30000;
const CONTRIB_BASE_URL = (process.env.CONTRIB_BASE_URL || 'http://localhost:85').replace(/\/+$/, '');
const CONTRIB_API = `${CONTRIB_BASE_URL}/api/v1`;
const MEMBER_TOKEN = process.env.CONTRIB_MEMBER_TOKEN || 'test-member-token';
const MTLS_HEADERS = {
  'x-ssl-client-verified': 'SUCCESS',
  'x-ssl-client-cn': 'mobile-e2e-spec',
};
const AMOUNT_MAJOR = '2500.00';
const AMOUNT_MINOR = 250000;

function sleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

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
      await sleep(500);
    }
  }
}

/**
 * Scrolls the contributions ScrollView until the target is fully on screen.
 * Give and History share one long scroll area, so every clipped tap or deep
 * assertion first brings its target into view. The search restarts at the top
 * so a leftover offset from the previous step cannot hide the target above it.
 */
async function scrollContributionsTo(testID, visiblePercent = 30) {
  await element(by.id('contributions-scroll')).scrollTo('top');
  // 30%: transparent field containers never pass Detox's default 75% pixel
  // threshold even when fully on screen (same reason as the member specs).
  // Opaque taps (chips, buttons) pass 90 so the target is not left clipped
  // at the bottom edge, which makes tap() fail as "not hittable".
  await waitFor(element(by.id(testID)))
    .toBeVisible(visiblePercent)
    .whileElement(by.id('contributions-scroll'))
    .scroll(120, 'down', NaN, 0.3);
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
  await waitFor(element(by.id('nav-contributions')))
    .toBeVisible()
    .withTimeout(NETWORK_TIMEOUT_MS);
  await device.launchApp({ newInstance: true });
  await waitFor(element(by.id('nav-contributions')))
    .toBeVisible()
    .withTimeout(NETWORK_TIMEOUT_MS);
}

async function openContributions() {
  await tapWhenHittable(() => element(by.id('nav-contributions')).tap());
  // Detox iOS scores visibility by pixels painted behind the tested view; a
  // screen container stays below the 75% threshold even when mounted. The
  // same quirk is documented in tier-downgrade.e2e.js. Existence plus the
  // control waits below is the meaningful gate.
  await waitFor(element(by.id('contributions-screen')))
    .toExist()
    .withTimeout(NETWORK_TIMEOUT_MS);
}

/** One direct read on the contributions service (E2E member identity). */
async function contrib(path) {
  const headers = { ...MTLS_HEADERS, authorization: `Bearer ${MEMBER_TOKEN}` };
  const response = await fetch(`${CONTRIB_API}${path}`, { headers });
  const text = await response.text();
  let json = {};
  try {
    json = text ? JSON.parse(text) : {};
  } catch {
    json = { raw: text };
  }
  return { httpStatus: response.status, json };
}

async function historyItems() {
  const listed = await contrib('/contributions?size=50');
  valueExpect(listed.httpStatus).toBe(200);
  return Array.isArray(listed.json.items) ? listed.json.items : [];
}

function freshSince(items, since) {
  // The app parser reads camelCase and snake_case slots; mirror both here.
  return items.filter((item) => Date.parse(item.createdAt ?? item.created_at) >= since);
}

/** Bounded poll for exactly the one row this device created. */
async function waitForOneContributionSince(since) {
  const deadline = Date.now() + NETWORK_TIMEOUT_MS;
  for (;;) {
    const fresh = freshSince(await historyItems(), since);
    if (fresh.length === 1) return fresh[0];
    if (fresh.length > 1) throw new Error(`expected one new contribution, got ${fresh.length}`);
    if (Date.now() >= deadline) throw new Error('no contribution appeared before the deadline');
    await sleep(500);
  }
}

async function waitForCheckoutSince(since) {
  const deadline = Date.now() + NETWORK_TIMEOUT_MS;
  for (;;) {
    try {
      return await giving.checkoutSince(since);
    } catch (error) {
      if (Date.now() >= deadline) throw error;
      await sleep(500);
    }
  }
}

/** Bounded poll until the webhook settlement is visible on the API row. */
async function waitForSettled(id) {
  const deadline = Date.now() + NETWORK_TIMEOUT_MS;
  for (;;) {
    const row = (await historyItems()).find((item) => String(item.id) === String(id));
    if (row !== undefined && String(row.status).toUpperCase() === 'SETTLED') return row;
    if (Date.now() >= deadline) throw new Error(`contribution ${id} did not settle in time`);
    await sleep(500);
  }
}

/**
 * Amount entry opens the numeric keypad (no return key). Tapping the amount
 * field's label area is a non-interactive hit, so the ScrollView's
 * keyboardShouldPersistTaps ("handled") dismisses the keyboard.
 */
async function dismissKeyboard() {
  if (device.getPlatform() === 'android') {
    await device.pressBack();
    return;
  }
  // The amount container can be clipped when this runs, so the tap is
  // best-effort: keyboardShouldPersistTaps="handled" still lets the submit
  // button receive its tap with the keyboard up.
  try {
    await element(by.id('contribution-form-amount')).tapAtPoint({ x: 5, y: 5 });
  } catch {
    // Keyboard stays up; the next handled tap dismisses it.
  }
}

async function pickCategoryAndAmount(categoryId, amount) {
  await element(by.id('contributions-tab-give')).tap();
  const category = `contribution-form-categories-item-${categoryId}`;
  await waitFor(element(by.id(category))).toExist().withTimeout(NETWORK_TIMEOUT_MS);
  await scrollContributionsTo(category);
  await element(by.id(category)).tap();
  await scrollContributionsTo('contribution-form-amount');
  await element(by.id('contribution-form-amount-input')).typeText(amount);
  await dismissKeyboard();
}

describe('028 US2 member contributions API cross-check (iOS + Android)', () => {
  let member;
  let category;
  let created;
  let checkout;

  beforeAll(async () => {
    member = await fixture.provisionStandardMember('ContribApi');
    await giving.resetCategories();
    category = await giving.seedCategory(`E2E Contrib API ${Date.now()}`);
    await device.clearKeychain();
    // Android keeps the session in app data that clearKeychain does not
    // touch; deleting the app guarantees the suite starts signed out.
    await device.launchApp({ newInstance: true, delete: true });
  });

  it('files exactly one contribution on a double-tap submit', async () => {
    await signIn(member.username, member.password);
    await openContributions();
    const since = Date.now() - 2000;
    await pickCategoryAndAmount(category.id, AMOUNT_MAJOR);
    await scrollContributionsTo('contribution-form-submit');
    await tapWhenHittable(() => element(by.id('contribution-form-submit')).multiTap(2));
    created = await waitForOneContributionSince(since);
    valueExpect(created.amountMinor).toBe(AMOUNT_MINOR);
    valueExpect(String(created.status).toUpperCase()).toBe('PENDING');
    // One settle window later the count must not have grown: the second tap
    // reused the in-flight intent instead of minting a second key.
    await sleep(1500);
    valueExpect(freshSince(await historyItems(), since)).toHaveLength(1);
    checkout = await waitForCheckoutSince(since);
    valueExpect(checkout.amount).toBe(AMOUNT_MINOR);
  });

  it('mirrors the receipt gate and the history filter in the API', async () => {
    await element(by.id('contributions-tab-history')).tap();
    const categoryFilter = `history-filters-category-${category.id}`;
    await waitFor(element(by.id(categoryFilter))).toExist().withTimeout(NETWORK_TIMEOUT_MS);
    await scrollContributionsTo(categoryFilter, 90);
    await element(by.id(categoryFilter)).tap();
    await waitFor(element(by.id(`history-item-${created.id}`)))
      .toExist()
      .withTimeout(NETWORK_TIMEOUT_MS);
    await scrollContributionsTo(`history-item-${created.id}`);

    // Pending: the API answers 409 and the row offers no receipt action.
    await scrollContributionsTo('history-filters-status-PENDING', 90);
    await element(by.id('history-filters-status-PENDING')).tap();
    await waitFor(element(by.id(`history-status-${created.id}-label`)))
      .toHaveText('Pending')
      .withTimeout(NETWORK_TIMEOUT_MS);
    await expect(element(by.id(`history-receipt-${created.id}`))).not.toBeVisible();
    const gated = await contrib(`/contributions/${created.id}/receipt`);
    valueExpect(gated.httpStatus).toBe(409);

    // Settle, then re-read through the settled filter.
    const webhook = await giving.sendChargeSuccess({
      reference: checkout.reference,
      amountMinor: AMOUNT_MINOR,
      currency: created.currency,
    });
    valueExpect(webhook.httpStatus).toBe(200);
    await waitForSettled(created.id);
    await scrollContributionsTo('history-filters-status-SETTLED', 90);
    await element(by.id('history-filters-status-SETTLED')).tap();
    await waitFor(element(by.id(`history-receipt-${created.id}`)))
      .toExist()
      .withTimeout(NETWORK_TIMEOUT_MS);
    await scrollContributionsTo(`history-receipt-${created.id}`, 90);

    const receipt = await contrib(`/contributions/${created.id}/receipt`);
    valueExpect(receipt.httpStatus).toBe(200);
    valueExpect(receipt.json.amountMinor).toBe(AMOUNT_MINOR);
    valueExpect(String(receipt.json.status).toUpperCase()).toBe('SETTLED');

    await element(by.id(`history-receipt-${created.id}`)).tap();
    await waitFor(element(by.id('receipt-detail')))
      .toExist()
      .withTimeout(NETWORK_TIMEOUT_MS);
    await scrollContributionsTo('receipt-status-label');
    await expect(element(by.id('receipt-status-label'))).toHaveText('Settled');
    // The bare reference renders only in the receipt; history prefixes it.
    await expect(element(by.text(receipt.json.reference))).toBeVisible();
    await scrollContributionsTo('receipt-close', 90);
    await element(by.id('receipt-close')).tap();
    await waitFor(element(by.id('receipt-detail'))).not.toBeVisible().withTimeout(SIGN_IN_TIMEOUT_MS);
  });
});
