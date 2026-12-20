/**
 * T081 residual — AnnouncementsScreen row-branch coverage.
 *
 * Scope: the audience pill warning side plus the row-meta branches
 * (lines 76-86 and 149). One meta-rich restricted-audience row and one
 * bare general row close every missed branch in this file.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import { render, screen } from '@testing-library/react-native';

import { AnnouncementsScreen } from '../../features/announcements';

const ROWS = [
  {
    id: 'v-1',
    title: 'Members meeting',
    audience: 'verified',
    author: 'Pastor Jane',
    publishedAt: '2026-12-01',
  },
  { id: 'g-1', title: 'Sunday service', audience: 'all' },
];

describe('AnnouncementsScreen row branches (residual)', () => {
  it('renders the warning pill for a restricted audience with author and date meta', () => {
    render(<AnnouncementsScreen announcements={ROWS} />);
    expect(screen.getByTestId('announcement-row-v-1')).toBeTruthy();
    expect(screen.getByText('verified')).toBeTruthy();
    expect(screen.getByText('Pastor Jane · 2026-12-01')).toBeTruthy();
  });

  it('renders the general pill with no meta line for a bare general row', () => {
    render(<AnnouncementsScreen announcements={ROWS} />);
    expect(screen.getByTestId('announcement-row-g-1')).toBeTruthy();
    expect(screen.getByText('General')).toBeTruthy();
    expect(screen.queryAllByText('Pastor Jane · 2026-12-01')).toHaveLength(1);
  });
});
