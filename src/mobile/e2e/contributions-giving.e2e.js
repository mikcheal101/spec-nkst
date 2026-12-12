'use strict';

/**
 * Detox E2E: member giving journey (022 contributions) on iOS.
 *
 * Journey (spec 022 US1/US2, quickstart giving flow):
 * 1. Provision one STANDARD_MEMBER fixture over HTTP and sign in on the device
 *    (the Contributions tab renders only for Standard/Communicant sessions).
 * 2. Open the giving sheet, read the seeded fund pill, pick it, enter 5000.00.
 * 3. Submit checkout and assert the pending phase. The sheet never renders the
 *    gateway reference for a checkout, so the reference is asserted from the
 *    Paystack stub's request journal (the initialize body carries it).
 * 4. From this Node process send one HMAC-SHA512 charge.success webhook to
 *    contributions-service.
 * 5. Assert the receipt settles on the device with the exact amount and
 *    currency, and that the settler verified the same reference through the
 *    stub.
 *
 * The giving calls go through the E2E-only mobile bridge
 * (e2e/contributions/mobile-api-bridge.js, host port 8088): the app points at
 * it via EXPO_PUBLIC_API_BASE_URL and auth stays on EXPO_PUBLIC_AUTH_BASE_URL.
 * A give is attributed to the seeded church-1 test member, not the signed-in
 * member (documented limitation in the runbook).
 *
 * Preconditions (no silent fallbacks):
 * - docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml up -d
 *   (contributions-service :85, Paystack stub :8085, mobile bridge :8088)
 * - ADMIN_TOKEN (church admin of E2E_CHURCH_A_ID) and E2E_CHURCH_A_ID are set.
 * - API_BASE_URL/AUTH_BASE_URL default to http://localhost:82/:81.
 * - Metro started with EXPO_PUBLIC_API_BASE_URL=http://localhost:8088,
 *   EXPO_PUBLIC_AUTH_BASE_URL=http://localhost:81 and
 *   EXPO_PUBLIC_E2E_VERIFICATION_STATUS=verified.
 *
 * Run from src/mobile:
 *   detox test --configuration ios.sim.debug --config e2e/jest.config.js \
 *     e2e/contributions-giving.e2e.js --testNamePattern "contributions giving"
 */

// Detox's Jest environment overrides the global expect with element
// matchers, so value assertions import the Jest expect explicitly.
const { expect: valueExpect } = require('@jest/globals');

const fixture = require('./support/standardMemberFixture');
const giving = require('./support/contributionsBridge');

const AMOUNT_MAJOR = '5000.00';
const AMOUNT_MINOR = 500000;
const CURRENCY = 'NGN';
const RECEIPT_TEXT = `${CURRENCY} 5000.00`;

const NETWORK_TIMEOUT_MS = 20000;
const SIGN_IN_TIMEOUT_MS = 15000;

function isOcclusion(error) {
  const message = (error && error.message) || String(error);
  return /not hittable|hit-test/i.test(message);
}

// Bounded hittability probe (mirrors e2e/tier-upgrade.e2e.js): retries only on
// occlusion, never swallows any other error.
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
 * Status gate (T101): a fresh launch can land on StatusScreen with a
 * `sign-in-button` instead of the sign-in form. If a session already exists
 * the button is absent and the form wait below is the strict assertion.
 */
async function reachSignInForm() {
  try {
    await waitFor(element(by.id('sign-in-button'))).toBeVisible().withTimeout(3000);
    await element(by.id('sign-in-button')).tap();
  } catch {
    // No gate on this launch; the form wait below decides.
  }
  await waitFor(element(by.id('signin-username'))).toBeVisible().withTimeout(SIGN_IN_TIMEOUT_MS);
}

async function signIn(username, password) {
  await reachSignInForm();
  await element(by.id('signin-username')).typeText(username);
  // Return on the username field drops the keyboard (the password field's
  // onSubmitEditing would double-submit, so never return there).
  await element(by.id('signin-username')).tapReturnKey();
  await element(by.id('signin-temporary-password')).typeText(password);
  await element(by.text('Member sign-in')).tap();
  await tapWhenHittable(() => element(by.id('signin-submit')).tap());
}

describe('022 contributions giving (iOS)', () => {
  let member;
  let category;

  beforeAll(async () => {
    // Member fixture and category are provisioned over HTTP before the device
    // runs. The category set is reset first so the sheet shows exactly the
    // spec's pill (the fund row is a single non-wrapping line; old E2E rows
    // would push it off screen). The category name is unique per run.
    member = await fixture.provisionStandardMember();
    await giving.resetCategories();
    category = await giving.seedCategory(`E2E Giving ${Date.now()}`);
    await device.clearKeychain();
    await device.launchApp({ newInstance: true });
  });

  it('settles a giving checkout after a signed charge.success webhook', async () => {
    await signIn(member.username, member.password);

    // STANDARD_MEMBER session: the Contributions tab is visible (Guests never
    // see it). The tab wait is the tier assertion, not a skip condition.
    await waitFor(element(by.id('nav-contributions'))).toBeVisible().withTimeout(30000);
    // The iOS "Save Password?" sheet from the sign-in submit sits above the
    // app and swallows tab taps (e2e/tier-upgrade.e2e.js documents the same
    // behaviour). A fresh instance clears system modals while the keystore
    // session rehydrates; the second tab wait is still a strict assertion.
    await device.launchApp({ newInstance: true });
    await waitFor(element(by.id('nav-contributions'))).toBeVisible().withTimeout(30000);
    await tapWhenHittable(() => element(by.id('nav-contributions')).tap());

    // The seeded fund pill can only render on the giving sheet; the sheet
    // container itself fails Detox's visibility-percent threshold.
    const pill = `contributions-fund-${category.id}`;
    await waitFor(element(by.id(pill))).toBeVisible().withTimeout(NETWORK_TIMEOUT_MS);
    await element(by.id(pill)).tap();

    await element(by.id('contributions-amount-input')).typeText(AMOUNT_MAJOR);
    // The numeric pad has no return key. The E2E-gated header press dismisses
    // the keyboard (production header stays non-interactive), so Give Now is
    // no longer behind the keypad.
    await element(by.id('contributions-amount-header')).tap();

    // Snapshot before submit: only this give may append an initialize call.
    const since = Date.now() - 2000;
    await tapWhenHittable(() => element(by.id('contributions-give-now')).tap());

    // Pending checkout state on the device.
    await waitFor(element(by.id('contributions-status')))
      .toHaveText('pending')
      .withTimeout(SIGN_IN_TIMEOUT_MS);
    await expect(element(by.id('contributions-error'))).not.toBeVisible();

    // Reference assertion from the stub journal (the sheet shows no reference).
    const checkout = await giving.checkoutSince(since);
    valueExpect(checkout.reference).toMatch(/^c-/);
    valueExpect(checkout.amount).toBe(AMOUNT_MINOR);
    valueExpect(checkout.currency).toBe(CURRENCY);

    // Signed charge.success webhook from the spec process.
    const webhook = await giving.sendChargeSuccess({
      reference: checkout.reference,
      amountMinor: AMOUNT_MINOR,
      currency: CURRENCY,
    });
    valueExpect(webhook.httpStatus).toBe(200);

    // Receipt settles with the exact amount and currency.
    await waitFor(element(by.id('contributions-status')))
      .toHaveText('settled')
      .withTimeout(NETWORK_TIMEOUT_MS);
    await expect(element(by.id('contributions-receipt'))).toHaveText(RECEIPT_TEXT);
    await expect(element(by.id('contributions-error'))).not.toBeVisible();

    // The async settler verified the same reference through the stub.
    valueExpect(await giving.verifyPaths()).toContain(`/transaction/verify/${checkout.reference}`);
  });
});
