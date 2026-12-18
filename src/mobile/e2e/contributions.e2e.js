'use strict';

/**
 * Detox E2E: member contributions journey (028-platform-stabilization US2,
 * T052) on both Detox targets from src/mobile/.detoxrc.js:
 * `ios.sim.debug` (iPhone simulator) and `android.emu.debug` (Pixel emulator).
 *
 * Traceability (spec.md US2 acceptance scenarios 1-3):
 * - Active church-scoped categories appear and one is selected.
 * - One submitted contribution is created in NGN and never double-filed.
 * - History shows the row with its status badge and per-currency totals.
 * - The settled receipt opens from history and closes again.
 *
 * App testIDs consumed here are owned by the contributions feature
 * (src/mobile/src/features/contributions), MemberNavigator, and SignInScreen:
 * `nav-contributions`, `contributions-screen`, `contributions-tab-give`,
 * `contributions-tab-history`, `contribution-form`,
 * `contribution-form-categories-item-<id>`, `contribution-form-amount-input`,
 * `contribution-form-submit`, `contribution-form-submit-error`,
 * `history-list`, `history-item-<id>`, `history-status-<id>-label`,
 * `history-totals`, `history-page`, `history-receipt-<id>`, `receipt-detail`,
 * `receipt-status-label`, `receipt-settled-at`, `receipt-close`,
 * `signin-username`, `signin-temporary-password`, `signin-submit`.
 *
 * Wiring precondition (reported, never patched here): the Contributions tab
 * must mount the feature ContributionsScreen with the session principal, so
 * Give and History are reachable on the device.
 *
 * E2E stack (specs/022-contributions-service/e2e-runbook.md, section 8):
 * - docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml up -d
 *   (contributions-service :85, Paystack stub :8085, mobile bridge :8088)
 * - ADMIN_TOKEN and E2E_CHURCH_A_ID provision the Standard Member through
 *   e2e/support/standardMemberFixture.js.
 * - Metro uses EXPO_PUBLIC_API_BASE_URL=http://localhost:8088 so giving calls
 *   pass through the E2E bridge, and EXPO_PUBLIC_AUTH_BASE_URL=http://localhost:81.
 * - CONTRIB_BASE_URL (default http://localhost:85) and
 *   PAYSTACK_WEBHOOK_SECRET (default the public E2E stub value).
 *
 * Run from src/mobile:
 *   npx detox test --configuration ios.sim.debug --config e2e/jest.config.js \
 *     e2e/contributions.e2e.js
 *   npx detox test --configuration android.emu.debug --config e2e/jest.config.js \
 *     e2e/contributions.e2e.js
 */

// Detox's Jest environment overrides the global expect with element
// matchers, so value assertions import the Jest expect explicitly.
const { expect: valueExpect } = require('@jest/globals');
const fs = require('fs');

const fixture = require('./support/standardMemberFixture');
const giving = require('./support/contributionsBridge');

// SC-003 timing: filled when a run starts at category open. A run appends its
// category-open-to-receipt-visible duration to E2E_SC003_FILE when that
// variable is set, so five runs on the reference emulator produce the median.
let categoryOpenedAt = 0;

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

const AMOUNT_MAJOR = '5000.00';
const AMOUNT_MINOR = 500000;
const CURRENCY = 'NGN';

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
 * Scrolls the contributions ScrollView until the target is fully on screen.
 * Give and History share one long scroll area, so every clipped tap or deep
 * assertion first brings its target into view. The search restarts at the top
 * so a leftover offset from the previous step cannot hide the target above it.
 */
async function scrollContributionsTo(testID) {
  await element(by.id('contributions-scroll')).scrollTo('top');
  // 30%: transparent field containers never pass Detox's default 75% pixel
  // threshold even when fully on screen (same reason as the member specs).
  await waitFor(element(by.id(testID)))
    .toBeVisible(30)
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
  // The iOS "Save Password?" sheet can swallow the first tab taps.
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

/** One direct read or write on the contributions service (E2E identity). */
async function contrib(path, { method = 'GET', body } = {}) {
  const headers = { 'content-type': 'application/json', ...MTLS_HEADERS };
  headers.authorization = `Bearer ${MEMBER_TOKEN}`;
  const response = await fetch(`${CONTRIB_API}${path}`, {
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

/** Bounded poll for the row this device just created. */
async function waitForContributionSince(since) {
  const deadline = Date.now() + NETWORK_TIMEOUT_MS;
  for (;;) {
    const listed = await contrib('/contributions?size=50');
    valueExpect(listed.httpStatus).toBe(200);
    const items = Array.isArray(listed.json.items) ? listed.json.items : [];
    // The app parser reads camelCase and snake_case slots; mirror both here.
    const fresh = items.filter((item) => Date.parse(item.createdAt ?? item.created_at) >= since);
    if (fresh.length === 1) return fresh[0];
    if (fresh.length > 1) throw new Error(`expected one new contribution, got ${fresh.length}`);
    if (Date.now() >= deadline) throw new Error('no contribution appeared before the deadline');
    await new Promise((resolve) => setTimeout(resolve, 500));
  }
}

/** Bounded poll until the webhook settlement is visible on the API row. */
async function waitForSettled(id) {
  const deadline = Date.now() + NETWORK_TIMEOUT_MS;
  for (;;) {
    const listed = await contrib('/contributions?size=50');
    valueExpect(listed.httpStatus).toBe(200);
    const items = Array.isArray(listed.json.items) ? listed.json.items : [];
    const row = items.find((item) => String(item.id) === String(id));
    if (row !== undefined && String(row.status).toUpperCase() === 'SETTLED') return row;
    if (Date.now() >= deadline) throw new Error(`contribution ${id} did not settle in time`);
    await new Promise((resolve) => setTimeout(resolve, 500));
  }
}

/** Bounded poll for the checkout journal entry behind the submit. */
async function waitForCheckoutSince(since) {
  const deadline = Date.now() + NETWORK_TIMEOUT_MS;
  for (;;) {
    try {
      return await giving.checkoutSince(since);
    } catch (error) {
      if (Date.now() >= deadline) throw error;
      await new Promise((resolve) => setTimeout(resolve, 500));
    }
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

async function fillAndSubmit(categoryId, amount) {
  await element(by.id('contributions-tab-give')).tap();
  const category = `contribution-form-categories-item-${categoryId}`;
  await waitFor(element(by.id(category))).toExist().withTimeout(NETWORK_TIMEOUT_MS);
  await scrollContributionsTo(category);
  categoryOpenedAt = Date.now();
  await element(by.id(category)).tap();
  await scrollContributionsTo('contribution-form-amount');
  await element(by.id('contribution-form-amount-input')).typeText(amount);
  await dismissKeyboard();
  await scrollContributionsTo('contribution-form-submit', 90);
  await tapWhenHittable(() => element(by.id('contribution-form-submit')).tap());
}

describe('028 US2 member contributions journey (iOS + Android)', () => {
  let member;
  let category;

  beforeAll(async () => {
    member = await fixture.provisionStandardMember('Contrib');
    await giving.resetCategories();
    category = await giving.seedCategory(`E2E Contrib ${Date.now()}`);
    await device.clearKeychain();
    // Android keeps the session in app data that clearKeychain does not
    // touch; deleting the app guarantees the suite starts signed out.
    await device.launchApp({ newInstance: true, delete: true });
  });

  it('discovers a category, submits, and reads history plus the receipt', async () => {
    await signIn(member.username, member.password);
    await openContributions();
    const since = Date.now() - 2000;
    await fillAndSubmit(category.id, AMOUNT_MAJOR);
    const created = await waitForContributionSince(since);
    valueExpect(created.amountMinor).toBe(AMOUNT_MINOR);
    valueExpect(created.currency).toBe(CURRENCY);
    valueExpect(String(created.status).toUpperCase()).toBe('PENDING');

    // Settle the checkout through one signed charge.success webhook.
    const checkout = await waitForCheckoutSince(since);
    const webhook = await giving.sendChargeSuccess({
      reference: checkout.reference,
      amountMinor: AMOUNT_MINOR,
      currency: CURRENCY,
    });
    valueExpect(webhook.httpStatus).toBe(200);
    await waitForSettled(created.id);
    // Asserted after settlement: the app's own receipt poll can time out
    // while the contribution is still pending, which is not a submit error.
    await expect(element(by.id('contribution-form-submit-error'))).not.toBeVisible();

    // History: one row, settled badge, one currency total, one page.
    await element(by.id('contributions-tab-history')).tap();
    await waitFor(element(by.id(`history-item-${created.id}`)))
      .toExist()
      .withTimeout(NETWORK_TIMEOUT_MS);
    await scrollContributionsTo(`history-item-${created.id}`);
    await expect(element(by.id(`history-status-${created.id}-label`))).toHaveText('Settled');
    await scrollContributionsTo('history-totals');
    await expect(element(by.id('history-totals'))).toBeVisible();
    // The page readout is asserted as present only: the shared E2E member
    // keeps older rows, so the page count is not fixed at one.
    await scrollContributionsTo('history-page');
    await expect(element(by.id('history-page'))).toBeVisible();

    // Receipt detail from the settled row, then close.
    await scrollContributionsTo(`history-receipt-${created.id}`, 90);
    await element(by.id(`history-receipt-${created.id}`)).tap();
    await waitFor(element(by.id('receipt-detail')))
      .toExist()
      .withTimeout(NETWORK_TIMEOUT_MS);
    // SC-003: category open to receipt visible, appended per run on request.
    if (process.env.E2E_SC003_FILE) {
      fs.appendFileSync(process.env.E2E_SC003_FILE, `${Date.now() - categoryOpenedAt}\n`);
    }
    await scrollContributionsTo('receipt-status-label');
    await expect(element(by.id('receipt-status-label'))).toHaveText('Settled');
    await scrollContributionsTo('receipt-settled-at');
    await expect(element(by.id('receipt-settled-at'))).toBeVisible();
    await scrollContributionsTo('receipt-close', 90);
    await element(by.id('receipt-close')).tap();
    await waitFor(element(by.id('receipt-detail'))).not.toBeVisible().withTimeout(SIGN_IN_TIMEOUT_MS);
  });
});
