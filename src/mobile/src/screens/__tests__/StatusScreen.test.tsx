/**
 * T051 [P] [US3] Mobile component tests for the verification status screens
 * (FR-303 through FR-305; FR-122 / SC-008 readability at 375 px).
 *
 * Scope: US3 verification gating and status screens (spec.md US3; quickstart
 * scenarios 6-9; verification-contract V1/V5). States under test: loading
 * (status not yet read), `onboarding_incomplete` (start guidance),
 * `pending_verification` (wait guidance, FR-304), `rejected` (reasons plus
 * correction steps plus resubmit, FR-305), `verified` (restricted-feature
 * access), resubmit in flight, and resubmit error — each rendered inside the
 * 375 px layout contract (FR-122: no horizontal overflow, no clipped controls,
 * accessible-size touch targets).
 *
 * Fail-first contract: `../StatusScreen` (T055) does not exist yet, so this
 * suite MUST FAIL with a module-resolution error ("Cannot find module
 * '../StatusScreen'") until T055 lands. That failure IS the T051 gate proof.
 * Do NOT implement T055 in this task.
 *
 * Contract this suite drives (T055 implements it; adjust only together):
 * - `StatusScreen` is a named export taking props (screen pattern follows
 *   `OnboardingScreen`):
 *   `{ status, onResubmit?, onStartOnboarding?, isResubmitting?, resubmitError? }`
 *   where `status` is a `VerificationStatusObject | null` (`null` renders the
 *   loading state while the V1 status read is in flight; data fetching itself
 *   lives in `useVerificationStatus`, T056).
 * - Regions: `testID="status-loading"` while `status` is null,
 *   `testID="status-scroll"` (horizontal scroll disabled),
 *   `testID="status-content"` (maxWidth 375).
 * - `onboarding_incomplete`: heading matching /complete your onboarding/i plus
 *   `testID="start-onboarding-button"` (label /start onboarding/i) invoking
 *   `onStartOnboarding` once per press.
 * - `pending_verification`: `testID="status-pending-guidance"` with wait
 *   guidance matching /your profile is under review/i; no resubmit and no
 *   start buttons.
 * - `rejected`: `testID="rejection-reasons"` listing every reason,
 *   `testID="correction-steps"` listing every correction step, plus
 *   `testID="resubmit-button"` (label /resubmit for review/i) invoking
 *   `onResubmit` once per press. While `isResubmitting`, the button reports
 *   disabled with `testID="resubmit-loading"`. A `resubmitError` string
 *   renders verbatim.
 * - `verified`: `testID="verified-access"` naming restricted features
 *   (contributions per FR-310); no resubmit and no start buttons.
 *
 * T087 (test-only; no version gate is introduced): an old-app-version proof
 * that is version-agnostic — restricted access depends only on the exact
 * `verified` status, so an outdated build that never sees a version field
 * still blocks restricted features for every other status (spec Edge).
 *
 * Runner: Jest plus React Native Testing Library per plan.md (R-08); strict
 * TS; Node 26. Real Jest globals come from `@types/jest` (T003, installed).
 */

import { fireEvent, render, screen } from '@testing-library/react-native';

import { StatusScreen } from '../StatusScreen';
import type { VerificationStatusObject } from '../../api/types';
import {
  canAccessRestricted,
  RESTRICTED_ROUTES,
  shouldRedirectToStatus,
  STATUS_ROUTE,
} from '../../hooks/useVerificationStatus';

// --- Narrow-viewport layout contract (FR-122, SC-008). ---
const NARROW_VIEWPORT_WIDTH = 375;
const MIN_TOUCH_TARGET = 44;

// --- Fixtures (shapes mirror verification-contract 2.1 status object). ---
const CHURCH_ID = 'church-019-a';
const EFFECTIVE_TIME = '2026-12-07T10:00:00.000Z';

function baseStatus(overrides: Partial<VerificationStatusObject>): VerificationStatusObject {
  return {
    status: 'pending_verification',
    effectiveTime: EFFECTIVE_TIME,
    reasons: [],
    correctionSteps: [],
    churchId: CHURCH_ID,
    ...overrides,
  };
}

const REJECTION_REASONS: readonly string[] = [
  'Passport photo is too dark to identify you.',
  'Residential address is missing the street number.',
];

const CORRECTION_STEPS: readonly string[] = [
  'Upload a new passport photo taken in daylight.',
  'Add the street number to your residential address, then resubmit.',
];

// --- UI helpers (RNTL handles flow unannotated; strict TS keeps domain types precise). ---
function pressButton(testID: string): void {
  fireEvent.press(screen.getByTestId(testID));
}

function mergedStyle(element: unknown): Record<string, unknown> {
  const props = (element as { props: Record<string, unknown> }).props;
  const merged: Record<string, unknown> = {};
  const raw = props.style;
  const entries: unknown[] = Array.isArray(raw) ? raw : [raw];
  for (const entry of entries) {
    if (typeof entry === 'object' && entry !== null) {
      Object.assign(merged, entry);
    }
  }
  return merged;
}

function numericStyle(style: Record<string, unknown>, key: string): number | null {
  const value = style[key];
  return typeof value === 'number' ? value : null;
}

function expectFitsNarrowViewport(): void {
  const scrollView = screen.getByTestId('status-scroll');
  expect(scrollView.props.horizontal === true).toBe(false);
  const content = screen.getByTestId('status-content');
  expect(content).toBeDefined();
  const maxWidth = numericStyle(mergedStyle(content), 'maxWidth');
  expect(maxWidth === null || maxWidth <= NARROW_VIEWPORT_WIDTH).toBe(true);
}

function expectAccessibleTouchTarget(testID: string): void {
  const target = screen.getByTestId(testID);
  const minHeight = numericStyle(mergedStyle(target), 'minHeight');
  expect(minHeight !== null && minHeight >= MIN_TOUCH_TARGET).toBe(true);
}

// --- Tests. ---
describe('StatusScreen (T051, US3 verification status screens)', () => {
  describe('loading state (V1 status read in flight)', () => {
    it('shows the loading indicator while status is null', () => {
      render(<StatusScreen status={null} />);
      expect(screen.getByTestId('status-loading')).toBeTruthy();
      expect(screen.getByText(/loading your status/i)).toBeTruthy();
      expect(screen.queryByTestId('status-content')).toBeNull();
    });

    it('takes sessionExpired above loading: null + expired requires sign-in with no restricted data (T109, FR-303)', () => {
      render(<StatusScreen status={null} sessionExpired />);
      expect(screen.getByTestId('session-expired')).toBeTruthy();
      expect(screen.getByTestId('sign-in-button')).toBeTruthy();
      expect(screen.getByText(/session expired/i)).toBeTruthy();
      expect(screen.queryByTestId('status-loading')).toBeNull();
      expect(screen.queryByTestId('status-pending-guidance')).toBeNull();
      expect(screen.queryByTestId('rejection-reasons')).toBeNull();
      expect(screen.queryByTestId('correction-steps')).toBeNull();
      expect(screen.queryByTestId('verified-access')).toBeNull();
      expect(screen.queryByTestId('resubmit-button')).toBeNull();
      expect(screen.queryByTestId('start-onboarding-button')).toBeNull();
    });
  });

  describe('onboarding_incomplete state (FR-303)', () => {
    it('shows start guidance with a start action inside the narrow viewport', () => {
      const onStartOnboarding: jest.Mock = jest.fn();
      render(
        <StatusScreen
          status={baseStatus({ status: 'onboarding_incomplete' })}
          onStartOnboarding={onStartOnboarding}
        />,
      );
      expect(screen.getByTestId('status-content')).toBeTruthy();
      expect(screen.getByText(/complete your onboarding/i)).toBeTruthy();
      expect(screen.getByTestId('start-onboarding-button')).toBeTruthy();
      expectFitsNarrowViewport();
      expectAccessibleTouchTarget('start-onboarding-button');
    });

    it('invokes the start action once per press', () => {
      const onStartOnboarding: jest.Mock = jest.fn();
      render(
        <StatusScreen
          status={baseStatus({ status: 'onboarding_incomplete' })}
          onStartOnboarding={onStartOnboarding}
        />,
      );
      pressButton('start-onboarding-button');
      expect(onStartOnboarding).toHaveBeenCalledTimes(1);
    });
  });

  describe('pending_verification state (FR-303, FR-304)', () => {
    it('shows wait guidance with no resubmit or start action', () => {
      render(
        <StatusScreen
          status={baseStatus({
            status: 'pending_verification',
            correctionSteps: ['Your profile is under review. We will notify you once a decision is made.'],
          })}
        />,
      );
      expect(screen.getByTestId('status-content')).toBeTruthy();
      expect(screen.getByTestId('status-pending-guidance')).toBeTruthy();
      expect(screen.getByText(/your profile is under review/i)).toBeTruthy();
      expect(screen.queryByTestId('resubmit-button')).toBeNull();
      expect(screen.queryByTestId('start-onboarding-button')).toBeNull();
      expectFitsNarrowViewport();
    });
  });

  describe('rejected state (FR-303, FR-305)', () => {
    it('lists every rejection reason and correction step with a resubmit action', () => {
      const onResubmit: jest.Mock = jest.fn();
      render(
        <StatusScreen
          status={baseStatus({
            status: 'rejected',
            reasons: [...REJECTION_REASONS],
            correctionSteps: [...CORRECTION_STEPS],
          })}
          onResubmit={onResubmit}
        />,
      );
      expect(screen.getByTestId('status-content')).toBeTruthy();
      expect(screen.getByTestId('rejection-reasons')).toBeTruthy();
      for (const reason of REJECTION_REASONS) {
        expect(screen.getByText(reason)).toBeTruthy();
      }
      expect(screen.getByTestId('correction-steps')).toBeTruthy();
      for (const step of CORRECTION_STEPS) {
        expect(screen.getByText(step)).toBeTruthy();
      }
      expect(screen.getByTestId('resubmit-button')).toBeTruthy();
      expectFitsNarrowViewport();
      expectAccessibleTouchTarget('resubmit-button');
    });

    it('invokes the resubmit action once per press (V5 idempotent intent)', () => {
      const onResubmit: jest.Mock = jest.fn();
      render(
        <StatusScreen
          status={baseStatus({
            status: 'rejected',
            reasons: [...REJECTION_REASONS],
            correctionSteps: [...CORRECTION_STEPS],
          })}
          onResubmit={onResubmit}
        />,
      );
      pressButton('resubmit-button');
      expect(onResubmit).toHaveBeenCalledTimes(1);
      expect(screen.queryByText(/your profile is under review/i)).toBeNull();
    });

    it('disables resubmit with a loading indicator while resubmitting', () => {
      const onResubmit: jest.Mock = jest.fn();
      render(
        <StatusScreen
          status={baseStatus({
            status: 'rejected',
            reasons: [...REJECTION_REASONS],
            correctionSteps: [...CORRECTION_STEPS],
          })}
          onResubmit={onResubmit}
          isResubmitting
        />,
      );
      expect(screen.getByTestId('resubmit-loading')).toBeTruthy();
      expect(
        screen.getByTestId('resubmit-button').props.accessibilityState.disabled,
      ).toBe(true);
      for (const reason of REJECTION_REASONS) {
        expect(screen.getByText(reason)).toBeTruthy();
      }
      expectFitsNarrowViewport();
    });

    it('shows the resubmit error verbatim while keeping reasons and steps', () => {
      render(
        <StatusScreen
          status={baseStatus({
            status: 'rejected',
            reasons: [...REJECTION_REASONS],
            correctionSteps: [...CORRECTION_STEPS],
          })}
          resubmitError="Too many requests. Try again shortly."
        />,
      );
      expect(screen.getByText('Too many requests. Try again shortly.')).toBeTruthy();
      for (const reason of REJECTION_REASONS) {
        expect(screen.getByText(reason)).toBeTruthy();
      }
      for (const step of CORRECTION_STEPS) {
        expect(screen.getByText(step)).toBeTruthy();
      }
      expect(screen.queryByText(/your profile is under review/i)).toBeNull();
      expectFitsNarrowViewport();
    });
  });

  describe('verified state (FR-306, restricted features)', () => {
    it('confirms restricted-feature access with no resubmit or start action', () => {
      render(<StatusScreen status={baseStatus({ status: 'verified' })} />);
      expect(screen.getByTestId('status-content')).toBeTruthy();
      expect(screen.getByTestId('verified-access')).toBeTruthy();
      expect(screen.getByText(/verified/i)).toBeTruthy();
      expect(screen.getByText(/contributions/i)).toBeTruthy();
      expect(screen.queryByTestId('resubmit-button')).toBeNull();
      expect(screen.queryByTestId('start-onboarding-button')).toBeNull();
      expectFitsNarrowViewport();
    });
  });

  describe('old-app-version fail-closed gate (T087, spec Edge/old-app-version)', () => {
    // Version-agnostic proof (test-only; no version gate is introduced): an
    // outdated build never sees a version field, so restricted access must
    // depend only on the exact `verified` status. Unknown, legacy, or
    // missing status values — including anything a future server version
    // might add — fail closed, and restricted routes redirect to the status
    // screen instead of opening.
    const LEGACY_STATUS_VALUES: readonly string[] = [
      'legacy',
      'v0',
      'grandfathered',
      'VERIFIED',
      'Verified',
      'verified_pending',
      '',
    ];

    it('grants nothing to legacy, unknown, or missing statuses (only exact verified passes)', () => {
      for (const legacy of LEGACY_STATUS_VALUES) {
        expect(canAccessRestricted(legacy)).toBe(false);
      }
      expect(canAccessRestricted(null)).toBe(false);
      expect(canAccessRestricted(undefined)).toBe(false);
      expect(canAccessRestricted('verified')).toBe(true);
    });

    it('redirects every restricted route to the status screen for outdated clients', () => {
      for (const route of RESTRICTED_ROUTES) {
        for (const legacy of LEGACY_STATUS_VALUES) {
          expect(shouldRedirectToStatus(legacy, route)).toBe(true);
        }
        expect(shouldRedirectToStatus(null, route)).toBe(true);
        expect(shouldRedirectToStatus(undefined, route)).toBe(true);
        expect(shouldRedirectToStatus('verified', route)).toBe(false);
      }
      expect(shouldRedirectToStatus('legacy', STATUS_ROUTE)).toBe(false);
    });

    it('renders no restricted-feature access for any non-verified status', () => {
      const nonVerified: readonly VerificationStatusObject['status'][] = [
        'onboarding_incomplete',
        'pending_verification',
        'rejected',
      ];
      for (const status of nonVerified) {
        const { unmount } = render(
          <StatusScreen
            status={baseStatus({
              status,
              reasons: status === 'rejected' ? [...REJECTION_REASONS] : [],
              correctionSteps: status === 'rejected' ? [...CORRECTION_STEPS] : [],
            })}
          />,
        );
        expect(screen.queryByTestId('verified-access')).toBeNull();
        unmount();
      }
    });
  });

  describe('375 px layout contract (FR-122, SC-008)', () => {
    it('keeps every status inside the narrow viewport with accessible touch targets', () => {
      const rejected = baseStatus({
        status: 'rejected',
        reasons: [...REJECTION_REASONS],
        correctionSteps: [...CORRECTION_STEPS],
      });
      const pending = baseStatus({ status: 'pending_verification' });
      const incomplete = baseStatus({ status: 'onboarding_incomplete' });

      const { unmount } = render(<StatusScreen status={rejected} />);
      expectFitsNarrowViewport();
      expectAccessibleTouchTarget('resubmit-button');
      unmount();

      render(<StatusScreen status={pending} />);
      expectFitsNarrowViewport();
      unmount();

      render(<StatusScreen status={incomplete} />);
      expectFitsNarrowViewport();
      expectAccessibleTouchTarget('start-onboarding-button');
      unmount();
    });
  });
});
