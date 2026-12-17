/**
 * Status screen guard branch-closure tests (member classification tiers,
 * Decision 2).
 *
 * Scope: the early-return consequents that fireEvent.press cannot reach
 * because React Native Testing Library does not invoke `onPress` on a
 * disabled Pressable. The handlers are invoked here through the rendered
 * `onPress` prop directly, proving the handler itself refuses the request:
 * no transport call, no state flip, no callback. Sign-in coverage pins the
 * T101 null-branch button plus the session-expired branch on both sides of
 * the optional `onSignIn` callback.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import { fireEvent, render, screen } from '@testing-library/react-native';

import { StatusScreen } from '../../features/status';

function pressDirect(testID: string): void {
  // fireEvent.press never reaches `onPress` on a disabled Pressable (RNTL
  // blocks it at the responder level: `onStartShouldSetResponder` returns
  // false while disabled), so the guard body would stay uncovered. Invoking
  // the composite Pressable's `onPress` prop directly runs the real handler
  // while the button is disabled, proving the handler itself refuses the
  // request: no transport call, no state flip, no callback.
  const candidates = screen.UNSAFE_queryAllByProps({ testID: testID });
  const target = candidates.find(
    (instance) => typeof (instance.props as Record<string, unknown>).onPress === 'function',
  );
  if (target === undefined) throw new Error(`No onPress handler found for ${testID}`);
  ((target.props as Record<string, unknown>).onPress as () => void)();
}

describe('StatusScreen sign-in and resubmit guards (T101, Decision 2)', () => {
  it('fires onSignIn from the session-expired branch with no restricted data', () => {
    const onSignIn: jest.Mock = jest.fn();
    render(<StatusScreen status={null} sessionExpired onSignIn={onSignIn} />);
    fireEvent.press(screen.getByTestId('sign-in-button'));
    expect(onSignIn).toHaveBeenCalledTimes(1);
    expect(screen.getByTestId('session-expired')).toBeTruthy();
    expect(screen.queryByTestId('status-loading')).toBeNull();
  });

  it('fires onSignIn from the null-status branch (T101 sign-in button)', () => {
    const onSignIn: jest.Mock = jest.fn();
    render(<StatusScreen status={null} onSignIn={onSignIn} />);
    fireEvent.press(screen.getByTestId('sign-in-button'));
    expect(onSignIn).toHaveBeenCalledTimes(1);
    expect(screen.getByTestId('status-loading')).toBeTruthy();
  });

  it('tolerates a sign-in press with no callback on either branch', () => {
    const { unmount } = render(<StatusScreen status={null} sessionExpired />);
    fireEvent.press(screen.getByTestId('sign-in-button'));
    expect(screen.getByTestId('session-expired')).toBeTruthy();
    unmount();
    render(<StatusScreen status={null} />);
    fireEvent.press(screen.getByTestId('sign-in-button'));
    expect(screen.getByTestId('status-loading')).toBeTruthy();
  });

});

describe('StatusScreen resubmit guard', () => {
  it('ignores a direct resubmit while resubmitting (V5 idempotent intent)', () => {
    const onResubmit: jest.Mock = jest.fn();
    render(
      <StatusScreen
        status={{
          status: 'rejected',
          effectiveTime: '2026-12-07T10:00:00.000Z',
          reasons: ['Too dark.'],
          correctionSteps: ['Retake.'],
          churchId: 'church-019-a',
        }}
        onResubmit={onResubmit}
        isResubmitting
      />,
    );
    expect(screen.getByTestId('resubmit-loading')).toBeTruthy();
    pressDirect('resubmit-button');
    expect(onResubmit).not.toHaveBeenCalled();
  });
});
