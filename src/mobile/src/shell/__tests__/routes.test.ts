/**
 * Shell route constants: the contributions route falls back to the canonical
 * restricted path when the verification module configures no restricted
 * routes, and the shared constants stay stable.
 *
 * Runner: Jest. Strict TS.
 */

jest.mock('../../hooks/useVerificationStatus', () => ({
  RESTRICTED_ROUTES: [],
  STATUS_ROUTE: '/status',
}));

import {
  ANNOUNCEMENTS_ROUTE,
  CONTRIBUTIONS_ROUTE,
  ONBOARDING_ROUTE,
  SIGN_IN_ROUTE,
  STATUS_ROUTE,
} from '../routes';

describe('shell routes', () => {
  it('falls back to the canonical contributions route when none is configured', () => {
    expect(CONTRIBUTIONS_ROUTE).toBe('/restricted/contributions');
  });

  it('exposes the shared route constants', () => {
    expect(STATUS_ROUTE).toBe('/status');
    expect(ANNOUNCEMENTS_ROUTE).toBe('/announcements');
    expect(SIGN_IN_ROUTE).toBe('/sign-in');
    expect(ONBOARDING_ROUTE).toBe('/onboarding');
  });
});
