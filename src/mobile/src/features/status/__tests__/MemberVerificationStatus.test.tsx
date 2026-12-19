/**
 * T036 [US4] Mobile unit test for member status display with rejected reason.
 *
 * Scope: US4 gating surface (spec.md US4 acceptance 2-3; FR-017). States
 * under test: loading (status not yet read), `pending_verification`
 * (clear pending status), `rejected` (clear rejected status plus the
 * rejection reason verbatim) — each inside the 375 px layout contract
 * (FR-021: no horizontal overflow, no clipped controls).
 *
 * Fail-first contract: `../screens/MemberVerificationStatus` (T041) does
 * not exist yet, so this suite MUST FAIL with a module-resolution error
 * ("Cannot find module './MemberVerificationStatus'") until T041 lands.
 * Do NOT implement T041 in this task.
 *
 * Contract this suite drives (T041 implements it; adjust only together):
 * - `MemberVerificationStatus` is a named export taking props (screen
 *   pattern follows `StatusScreen`):
 *   `{ status }` where `status` is a `VerificationStatusObject | null`
 *   (`null` renders the loading state).
 * - Regions: `testID="member-status-loading"` while `status` is null,
 *   `testID="member-status-scroll"` (horizontal scroll disabled),
 *   `testID="member-status-content"` (maxWidth 375).
 * - `pending_verification`: `testID="member-status-pending"` with wait
 *   guidance matching /under review|pending/i; no `member-rejection-reason`.
 * - `rejected`: `testID="member-status-rejected"` plus
 *   `testID="member-rejection-reason"` listing every reason verbatim;
 *   no pending guidance.
 *
 * Runner: Jest plus React Native Testing Library per plan.md; strict TS.
 */

import { render, screen } from '@testing-library/react-native';

import { MemberVerificationStatus } from '../components/MemberVerificationStatus';
import type { VerificationStatusObject } from '../../../api/types';

const NARROW_VIEWPORT_WIDTH = 375;

const EFFECTIVE_TIME = '2026-12-15T10:00:00.000Z';
const CHURCH_ID = 'church-a';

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
  'Baptism date is missing from the submission.',
  'Communicant sponsor name needs 10 or more characters.',
];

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

function expectFitsNarrowViewport(): void {
  const scrollView = screen.getByTestId('member-status-scroll');
  expect(scrollView.props.horizontal === true).toBe(false);
  const content = screen.getByTestId('member-status-content');
  expect(content).toBeDefined();
  const style = mergedStyle(content);
  const maxWidth: unknown = style.maxWidth;
  const fitsNarrowViewport: boolean =
    maxWidth === undefined ||
    maxWidth === null ||
    (typeof maxWidth === 'number' && maxWidth <= NARROW_VIEWPORT_WIDTH)
  expect(fitsNarrowViewport).toBe(true);
}

describe('MemberVerificationStatus (T036, US4 member status display)', () => {
  it('shows the loading state while status is null', () => {
    render(<MemberVerificationStatus status={null} />);
    expect(screen.getByTestId('member-status-loading')).toBeTruthy();
    expect(screen.getByText(/loading/i)).toBeTruthy();
    expect(screen.queryByTestId('member-status-content')).toBeNull();
  });

  });

describe('MemberVerificationStatus 2', () => {
it('shows a clear pending status with wait guidance', () => {
    render(<MemberVerificationStatus status={baseStatus({ status: 'pending_verification' })} />);
    expect(screen.getByTestId('member-status-content')).toBeTruthy();
    expect(screen.getByTestId('member-status-pending')).toBeTruthy();
    expect(screen.getByText(/under review|pending/i)).toBeTruthy();
    expect(screen.queryByTestId('member-rejection-reason')).toBeNull();
    expect(screen.queryByTestId('member-status-rejected')).toBeNull();
    expectFitsNarrowViewport();
  });

  });

describe('MemberVerificationStatus 3', () => {
it('shows a clear rejected status with every rejection reason verbatim', () => {
    render(
      <MemberVerificationStatus
        status={baseStatus({ status: 'rejected', reasons: [...REJECTION_REASONS] })}
      />,
    );
    expect(screen.getByTestId('member-status-content')).toBeTruthy();
    expect(screen.getByTestId('member-status-rejected')).toBeTruthy();
    expect(screen.getByTestId('member-rejection-reason')).toBeTruthy();
    expect(screen.getByText(/rejected/i)).toBeTruthy();
    for (const reason of REJECTION_REASONS) {
      expect(screen.getByText(reason)).toBeTruthy();
    }
    expect(screen.queryByTestId('member-status-pending')).toBeNull();
    expectFitsNarrowViewport();
  });

  });

describe('MemberVerificationStatus 4', () => {
it('keeps rejected reasons visible without leaking pending guidance', () => {
    render(
      <MemberVerificationStatus
        status={baseStatus({ status: 'rejected', reasons: [...REJECTION_REASONS] })}
      />,
    );
    for (const reason of REJECTION_REASONS) {
      expect(screen.getByText(reason)).toBeTruthy();
    }
    expect(screen.queryByText(/under review/i)).toBeNull();
    expectFitsNarrowViewport();
  });

  });

describe('MemberVerificationStatus 5', () => {
it('shows an explicit verified state instead of a blank view', () => {
    render(<MemberVerificationStatus status={baseStatus({ status: 'verified' })} />);
    expect(screen.getByTestId('member-status-content')).toBeTruthy();
    expect(screen.getByTestId('member-status-verified')).toBeTruthy();
    expect(screen.getByText(/verified/i)).toBeTruthy();
    expect(screen.queryByTestId('member-status-pending')).toBeNull();
    expect(screen.queryByTestId('member-status-rejected')).toBeNull();
    expect(screen.queryByTestId('member-status-unknown')).toBeNull();
    expectFitsNarrowViewport();
  });

  });

describe('MemberVerificationStatus 6', () => {
it('shows a safe fallback instead of a blank view for unknown statuses', () => {
    render(<MemberVerificationStatus status={baseStatus({ status: 'onboarding_incomplete' })} />);
    expect(screen.getByTestId('member-status-content')).toBeTruthy();
    expect(screen.getByTestId('member-status-unknown')).toBeTruthy();
    expect(screen.queryByTestId('member-status-pending')).toBeNull();
    expect(screen.queryByTestId('member-status-rejected')).toBeNull();
    expect(screen.queryByTestId('member-status-verified')).toBeNull();
    expectFitsNarrowViewport();
  });

  });

describe('MemberVerificationStatus 7', () => {
it('keeps pending and rejected views inside the 375 px viewport', () => {
    const pending = baseStatus({ status: 'pending_verification' });
    const { unmount } = render(<MemberVerificationStatus status={pending} />);
    expectFitsNarrowViewport();
    unmount();

    render(
      <MemberVerificationStatus
        status={baseStatus({ status: 'rejected', reasons: [...REJECTION_REASONS] })}
      />,
    );
    expectFitsNarrowViewport();
  });
});
