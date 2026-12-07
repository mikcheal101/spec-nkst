/**
 * Detox E2E: first login + forced rotation (feature 019, US1 — T036).
 *
 * Covers quickstart scenarios 1–2 on both Detox targets from `.detoxrc.js`:
 * `ios.sim.debug` (iPhone simulator) and `android.emu.debug` (Pixel emulator).
 * One shared `src/mobile/` codebase serves both platforms, so this single spec
 * runs unchanged under either configuration.
 *
 * Fixture credentials come from the environment (seeded per quickstart
 * section 2 — provision one member in Church A via the admin path and record
 * the one-time temporary password). Nothing secret is hard-coded here:
 *
 * - `E2E_MEMBER_USERNAME` (required) — provisioned member username.
 * - `E2E_MEMBER_TEMP_PASSWORD` (required) — one-time temporary password.
 * - `E2E_MEMBER_NEW_PASSWORD` (optional) — member-chosen rotation password;
 *   defaults to the documented quickstart example. Must satisfy the A2
 *   policy: >= 12 chars with upper-case, lower-case, digit, and special
 *   character, and must differ from the temporary password.
 *
 * Run (simulator/emulator required):
 *
 *   npx detox test --configuration ios.sim.debug e2e/rotation.e2e.js
 *   npx detox test --configuration android.emu.debug e2e/rotation.e2e.js
 *
 * Flow (order-dependent: a single member fixture moves through the gate once):
 *
 * 1. Fresh launch shows the sign-in form (quickstart scenario 1).
 * 2. Wrong credentials are denied with the non-disclosing message and the
 *    app stays on sign-in (contract A1 `INVALID_CREDENTIALS`, FR-013).
 * 3. First login with the temporary password lands on forced rotation and
 *    onboarding stays blocked (contract A1 success, FR-002/FR-003).
 * 4. Reusing the temporary password is rejected and the gate stays active
 *    (contract A2 `VALIDATION_FAILED`, FR-008).
 * 5. A weak password is rejected with a complexity reason and the gate stays
 *    active (contract A2 `VALIDATION_FAILED`, FR-007).
 * 6. App restart before rotation shows the rotation screen again (server-side
 *    gate is authoritative — research R-01, quickstart scenario 2 checklist).
 * 7. A valid 12-character rotation unlocks onboarding (contract A2 success).
 *
 * Rate-limit retry guidance (FR-013/FR-015, contract 2.2) is covered by the
 * backend contract tests, not here: hammering the limiter from E2E would make
 * this spec flaky and would lock the shared fixture.
 */

const E2E_MEMBER_USERNAME = process.env.E2E_MEMBER_USERNAME ?? '';
const E2E_MEMBER_TEMP_PASSWORD = process.env.E2E_MEMBER_TEMP_PASSWORD ?? '';
const E2E_MEMBER_NEW_PASSWORD = process.env.E2E_MEMBER_NEW_PASSWORD ?? 'NewPassw0rd!x';

/** Exact copy from `SignInScreen.NON_DISCLOSING_SIGN_IN_MESSAGE` (FR-013). */
const NON_DISCLOSING_SIGN_IN_MESSAGE =
  'Sign-in failed. Check your username and temporary password and try again.';

/** How long to wait for a network round-trip (A1/A2) before failing. */
const NETWORK_TIMEOUT_MS = 15000;

/** Fill the sign-in form. `replaceText` clears any previous content first. */
async function setSignInCredentials(username, password) {
  await element(by.id('signin-username')).replaceText(username);
  await element(by.id('signin-temporary-password')).replaceText(password);
}

/** Fill the forced-rotation form. */
async function setRotationPasswords(currentPassword, newPassword, confirmPassword) {
  await element(by.id('rotation-current-password')).replaceText(currentPassword);
  await element(by.id('rotation-new-password')).replaceText(newPassword);
  await element(by.id('rotation-confirm-password')).replaceText(confirmPassword);
}

describe('US1 — first login and forced rotation (quickstart scenarios 1–2)', () => {
  beforeAll(async () => {
    if (E2E_MEMBER_USERNAME.length === 0 || E2E_MEMBER_TEMP_PASSWORD.length === 0) {
      throw new Error(
        '[rotation.e2e] missing fixture credentials: set E2E_MEMBER_USERNAME and ' +
          'E2E_MEMBER_TEMP_PASSWORD (provision one member via the admin path per ' +
          'specs/019-member-mobile-onboarding/quickstart.md section 2).',
      );
    }
    // Clean-room start: wipes the secure store so no prior session leaks in.
    await device.launchApp({ newInstance: true, delete: true });
  });

  it('shows the sign-in form on a fresh launch (scenario 1)', async () => {
    await expect(element(by.id('signin-username'))).toBeVisible();
    await expect(element(by.id('signin-temporary-password'))).toBeVisible();
    await expect(element(by.id('signin-submit'))).toBeVisible();
  });

  it('denies wrong credentials without disclosing account existence (scenario 1)', async () => {
    await setSignInCredentials(E2E_MEMBER_USERNAME, 'Wrong-Temp-Pass-0!');
    await element(by.id('signin-submit')).tap();
    await waitFor(element(by.id('signin-error')))
      .toBeVisible()
      .withTimeout(NETWORK_TIMEOUT_MS);
    await expect(element(by.id('signin-error'))).toHaveText(NON_DISCLOSING_SIGN_IN_MESSAGE);
    // The gate holds: still on sign-in, rotation screen is not shown.
    await expect(element(by.id('signin-submit'))).toBeVisible();
    await expect(element(by.id('rotation-current-password'))).not.toBeVisible();
  });

  it('lands on forced rotation after first login and blocks onboarding (scenario 1)', async () => {
    await setSignInCredentials(E2E_MEMBER_USERNAME, E2E_MEMBER_TEMP_PASSWORD);
    await element(by.id('signin-submit')).tap();
    await waitFor(element(by.id('rotation-current-password')))
      .toBeVisible()
      .withTimeout(NETWORK_TIMEOUT_MS);
    await expect(element(by.id('rotation-new-password'))).toBeVisible();
    await expect(element(by.id('rotation-confirm-password'))).toBeVisible();
    await expect(element(by.id('rotation-submit'))).toBeVisible();
    // FR-002/FR-003: every non-rotation route is blocked while the gate holds.
    await expect(element(by.id('onboarding-form'))).not.toBeVisible();
  });

  it('rejects reuse of the temporary password and keeps the gate (scenario 2)', async () => {
    await setRotationPasswords(
      E2E_MEMBER_TEMP_PASSWORD,
      E2E_MEMBER_TEMP_PASSWORD,
      E2E_MEMBER_TEMP_PASSWORD,
    );
    await element(by.id('rotation-submit')).tap();
    await waitFor(element(by.id('rotation-validation-errors')))
      .toBeVisible()
      .withTimeout(NETWORK_TIMEOUT_MS);
    // Still on rotation: the gate stays active after a failed validation.
    await expect(element(by.id('rotation-submit'))).toBeVisible();
    await expect(element(by.id('onboarding-form'))).not.toBeVisible();
  });

  it('rejects a weak password with a complexity reason and keeps the gate (scenario 2)', async () => {
    await setRotationPasswords(E2E_MEMBER_TEMP_PASSWORD, 'short1!A', 'short1!A');
    await element(by.id('rotation-submit')).tap();
    await waitFor(element(by.id('rotation-validation-errors')))
      .toBeVisible()
      .withTimeout(NETWORK_TIMEOUT_MS);
    await expect(element(by.id('rotation-submit'))).toBeVisible();
    await expect(element(by.id('onboarding-form'))).not.toBeVisible();
  });

  it('shows the rotation screen again after a restart before rotation (scenario 2)', async () => {
    // Failed validations change no state (contract 4.5), so the temporary
    // password is still valid and the authoritative server gate still holds.
    await device.launchApp({ newInstance: true });
    await setSignInCredentials(E2E_MEMBER_USERNAME, E2E_MEMBER_TEMP_PASSWORD);
    await element(by.id('signin-submit')).tap();
    await waitFor(element(by.id('rotation-current-password')))
      .toBeVisible()
      .withTimeout(NETWORK_TIMEOUT_MS);
    await expect(element(by.id('onboarding-form'))).not.toBeVisible();
  });

  it('unlocks onboarding after one valid 12-character rotation (scenario 2)', async () => {
    await setRotationPasswords(
      E2E_MEMBER_TEMP_PASSWORD,
      E2E_MEMBER_NEW_PASSWORD,
      E2E_MEMBER_NEW_PASSWORD,
    );
    await element(by.id('rotation-submit')).tap();
    // A2 success (`rotationRequired: false`) opens onboarding.
    await waitFor(element(by.id('onboarding-form')))
      .toBeVisible()
      .withTimeout(NETWORK_TIMEOUT_MS);
  });
});
