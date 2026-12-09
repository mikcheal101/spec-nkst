/**
 * T081-C mobile global-coverage slice for `useVerificationStatus`.
 *
 * The pure matchers (`canAccessRestricted`, `isRestrictedRoute`,
 * `shouldRedirectToStatus`, `isVerificationGatedError`) are covered by
 * `useVerificationStatus.test.ts`. This suite covers the route-guard effect
 * itself (`useVerificationStatus` hook): the navigate branch plus both
 * sides of the redirect decision.
 */

import { renderHook } from '@testing-library/react-native';

import {
  STATUS_ROUTE,
  useVerificationStatus,
} from '../useVerificationStatus';

describe('useVerificationStatus hook effect (T081-C)', () => {
  it('navigates to the status route for a non-verified member on a restricted route', () => {
    const navigate = jest.fn();
    renderHook(() => useVerificationStatus('pending_verification', '/restricted/contributions', navigate));
    expect(navigate).toHaveBeenCalledTimes(1);
    expect(navigate).toHaveBeenCalledWith(STATUS_ROUTE);
  });

  it('navigates to the status route for a missing status on a restricted route (fail closed)', () => {
    const navigate = jest.fn();
    renderHook(() => useVerificationStatus(null, '/restricted/contributions', navigate));
    expect(navigate).toHaveBeenCalledTimes(1);
    expect(navigate).toHaveBeenCalledWith(STATUS_ROUTE);
  });

  it('never navigates for a verified member on a restricted route', () => {
    const navigate = jest.fn();
    renderHook(() => useVerificationStatus('verified', '/restricted/contributions', navigate));
    expect(navigate).not.toHaveBeenCalled();
  });

  it('never navigates on a non-restricted route, even when non-verified', () => {
    const navigate = jest.fn();
    renderHook(() => useVerificationStatus('pending_verification', '/announcements', navigate));
    expect(navigate).not.toHaveBeenCalled();
  });

  it('never navigates while already on the status route (no redirect loop)', () => {
    const navigate = jest.fn();
    renderHook(() => useVerificationStatus('pending_verification', STATUS_ROUTE, navigate));
    expect(navigate).not.toHaveBeenCalled();
  });
});
