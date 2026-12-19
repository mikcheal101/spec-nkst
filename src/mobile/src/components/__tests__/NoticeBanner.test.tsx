/**
 * NoticeBanner tests (020 Group F, notifications surface).
 *
 * Scope: green Success Toast + amber Warning Banner per the 006 kit,
 * painted with Group A tokens only. Runner: Jest + RNTL. Strict TS.
 */

import { fireEvent, render, screen } from '@testing-library/react-native';

import { NoticeBanner } from '../NoticeBanner';
import { colors } from '../../theme/tokens';

describe('NoticeBanner (notifications surface)', () => {
  it('renders the green success toast with Group A fills and a check badge', () => {
    render(<NoticeBanner variant="success" message="Marked all as read." />);
    expect(screen.getByTestId('notice-banner-success')).toBeTruthy();
    expect(screen.getByTestId('notice-banner-success-message')).toBeTruthy();
    expect(screen.getByText('Marked all as read.')).toBeTruthy();
    expect(screen.getByTestId('notice-banner-success-icon')).toBeTruthy();
    const banner = screen.getByTestId('notice-banner-success');
    const flat = Array.isArray(banner.props.style) ? Object.assign({}, ...banner.props.style) : banner.props.style;
    expect(flat.backgroundColor).toBe(colors.successBg);
    expect(flat.borderColor).toBe(colors.success);
  });

  it('renders the amber warning banner with Group A fills and an alert badge', () => {
    render(<NoticeBanner variant="warning" message="You are offline. Showing saved notices." />);
    expect(screen.getByTestId('notice-banner-warning')).toBeTruthy();
    expect(screen.getByText(/You are offline/)).toBeTruthy();
    expect(screen.getByTestId('notice-banner-warning-icon')).toBeTruthy();
    const banner = screen.getByTestId('notice-banner-warning');
    const flat = Array.isArray(banner.props.style) ? Object.assign({}, ...banner.props.style) : banner.props.style;
    expect(flat.backgroundColor).toBe(colors.warningBg);
    expect(flat.borderColor).toBe(colors.warning);
  });
});

describe('NoticeBanner (dismiss and overrides)', () => {
  it('renders a dismiss control only when onDismiss is provided', () => {
    const onDismiss: jest.Mock = jest.fn();
    const { rerender } = render(<NoticeBanner variant="success" message="Done." />);
    expect(screen.queryByTestId('notice-banner-success-dismiss')).toBeNull();
    rerender(<NoticeBanner variant="success" message="Done." onDismiss={onDismiss} />);
    fireEvent.press(screen.getByTestId('notice-banner-success-dismiss'));
    expect(onDismiss).toHaveBeenCalledTimes(1);
  });

  it('honours a testID override', () => {
    render(<NoticeBanner variant="warning" message="Heads up." testID="custom-notice" />);
    expect(screen.getByTestId('custom-notice')).toBeTruthy();
    expect(screen.getByTestId('custom-notice-message')).toBeTruthy();
  });
});
