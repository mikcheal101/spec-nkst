/**
 * NotificationsScreen tests (020 Group F, notifications surface).
 *
 * Scope: bell-with-dot entry, list/empty/loading states mirroring
 * AnnouncementsScreen, 375 cap + 44px rows, NoticeBanner kit surfaces.
 * UNWIRED: no App.tsx import. Runner: Jest + RNTL. Strict TS.
 */

import { fireEvent, render, screen } from '@testing-library/react-native';

import { NotificationsScreen } from '../../features/announcements';

const ROWS = [
  { id: 'n-1', title: 'Service reminder', body: 'Sunday at 10am.' },
  { id: 'n-2', title: 'Choir practice' },
];

describe('NotificationsScreen (Group F)', () => {
  it('renders rows with the bell entry inside the narrow viewport', () => {
    render(<NotificationsScreen notifications={ROWS} hasUnread />);
    expect(screen.getByTestId('notifications-content')).toBeTruthy();
    expect(screen.getByTestId('notifications-bell')).toBeTruthy();
    expect(screen.getByTestId('notifications-bell-icon')).toBeTruthy();
    expect(screen.getByTestId('notifications-unread-dot')).toBeTruthy();
    expect(screen.getByTestId('notification-row-n-1')).toBeTruthy();
    expect(screen.getByTestId('notification-row-n-2')).toBeTruthy();
    const content = screen.getByTestId('notifications-content');
    expect(content.props.style.maxWidth <= 375).toBe(true);
    const row = screen.getByTestId('notification-row-n-1');
    const flat = Array.isArray(row.props.style) ? Object.assign({}, ...row.props.style) : row.props.style;
    expect(flat.minHeight).toBe(44);
  });

  });

describe('NotificationsScreen 2', () => {
it('hides the unread dot when everything is read', () => {
    render(<NotificationsScreen notifications={ROWS} />);
    expect(screen.queryByTestId('notifications-unread-dot')).toBeNull();
  });

  });

describe('NotificationsScreen 3', () => {
it('renders the empty state with no rows', () => {
    render(<NotificationsScreen notifications={[]} />);
    expect(screen.getByTestId('notifications-empty')).toBeTruthy();
    expect(screen.queryByTestId('notification-row-n-1')).toBeNull();
  });

  });

describe('NotificationsScreen 4', () => {
it('renders loading with no content', () => {
    render(<NotificationsScreen notifications={[]} isLoading />);
    expect(screen.getByTestId('notifications-loading')).toBeTruthy();
    expect(screen.queryByTestId('notifications-content')).toBeNull();
  });

  });

describe('NotificationsScreen 5', () => {
it('renders the success toast and warning banner notices', () => {
    const { rerender } = render(
      <NotificationsScreen notifications={ROWS} notice={{ variant: 'success', message: 'Marked all as read.' }} />,
    );
    expect(screen.getByTestId('notice-banner-success')).toBeTruthy();
    rerender(
      <NotificationsScreen
        notifications={ROWS}
        notice={{ variant: 'warning', message: 'You are offline. Showing saved notices.' }}
      />,
    );
    expect(screen.getByTestId('notice-banner-warning')).toBeTruthy();
    expect(screen.getByTestId('notification-row-n-1')).toBeTruthy();
  });

  });

describe('NotificationsScreen 6', () => {
it('forwards bell, row, and retry presses', () => {
    const onBellPress: jest.Mock = jest.fn();
    const onOpenNotification: jest.Mock = jest.fn();
    const onRetry: jest.Mock = jest.fn();
    render(
      <NotificationsScreen
        notifications={ROWS}
        onBellPress={onBellPress}
        onOpenNotification={onOpenNotification}
        onRetry={onRetry}
      />,
    );
    fireEvent.press(screen.getByTestId('notifications-bell'));
    expect(onBellPress).toHaveBeenCalledTimes(1);
    fireEvent.press(screen.getByTestId('notification-row-n-1'));
    expect(onOpenNotification).toHaveBeenCalledWith('n-1');
    fireEvent.press(screen.getByTestId('notifications-retry-button'));
    expect(onRetry).toHaveBeenCalledTimes(1);
  });
});
