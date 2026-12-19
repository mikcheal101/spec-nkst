/**
 * T023 mobile Guest announcements tests (member classification tiers, US1).
 *
 * Scope: Guest sees only audience-`all` rows plus denial states; deep-link
 * denial renders the denial view with upgrade guidance and no content data
 * (spec US1 scenarios 1-2, N2; tasks.md T023).
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import { fireEvent, render, screen } from '@testing-library/react-native';

import { AnnouncementsScreen } from '../../features/announcements';

const ROWS = [
  { id: 'a-1', title: 'Sunday service', audience: 'all' },
  { id: 'a-2', title: 'Choir practice', audience: 'all' },
];

describe('AnnouncementsScreen Guest gating (US1)', () => {
  it('renders general rows with upgrade guidance inside the narrow viewport', () => {
    render(<AnnouncementsScreen announcements={ROWS} />);
    expect(screen.getByTestId('announcements-content')).toBeTruthy();
    expect(screen.getByTestId('announcement-row-a-1')).toBeTruthy();
    expect(screen.getByTestId('announcement-row-a-2')).toBeTruthy();
    expect(screen.getByTestId('announcements-upgrade-guidance')).toBeTruthy();
    expect(screen.getByText(/Complete onboarding/)).toBeTruthy();
    const content = screen.getByTestId('announcements-content');
    expect(content.props.style.maxWidth <= 375).toBe(true);
  });

  });

describe('AnnouncementsScreen Guest gating 2', () => {
it('renders the empty state when no general rows exist', () => {
    render(<AnnouncementsScreen announcements={[]} />);
    expect(screen.getByTestId('announcements-empty')).toBeTruthy();
    expect(screen.queryByTestId('announcements-denial')).toBeNull();
  });

  });

describe('AnnouncementsScreen Guest gating 3', () => {
it('renders loading with no content and no denial', () => {
    render(<AnnouncementsScreen announcements={[]} isLoading />);
    expect(screen.getByTestId('announcements-loading')).toBeTruthy();
    expect(screen.queryByTestId('announcements-content')).toBeNull();
    expect(screen.queryByTestId('announcements-denial')).toBeNull();
  });

  });

describe('AnnouncementsScreen Guest gating 4', () => {
it('renders the denial view with guidance for deep-link denial and no rows', () => {
    const onRetry: jest.Mock = jest.fn();
    render(<AnnouncementsScreen announcements={[]} denied onRetry={onRetry} />);
    expect(screen.getByTestId('announcements-denial')).toBeTruthy();
    expect(screen.getByText('Access denied')).toBeTruthy();
    expect(screen.getByText(/higher tier/)).toBeTruthy();
    expect(screen.queryByTestId('announcement-row-a-1')).toBeNull();
    fireEvent.press(screen.getByTestId('denial-retry-button'));
    expect(onRetry).toHaveBeenCalledTimes(1);
  });

  });

describe('AnnouncementsScreen Guest gating 5', () => {
it('shows offline guidance while keeping general rows visible', () => {
    render(<AnnouncementsScreen announcements={ROWS} offline />);
    expect(screen.getByTestId('announcements-offline-guidance')).toBeTruthy();
    expect(screen.getByText(/You are offline/)).toBeTruthy();
    expect(screen.getByTestId('announcement-row-a-1')).toBeTruthy();
  });
});
