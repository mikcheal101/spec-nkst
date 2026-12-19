/**
 * T017 announcements state tests (US1): the view renders loading, empty,
 * error, and data states from the live feed, and the T036 API adapter carries
 * pagination only. Church and tier scope are resolved by the announcement
 * service from the session principal, so no scope override may leave the
 * client.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import { fireEvent, render, screen } from '@testing-library/react-native';

import { ApiClient, type ApiRequestInit, type ApiFetcher } from '../../../api/client';
import { AnnouncementsView } from '../components/AnnouncementsView';
import {
  ANNOUNCEMENTS_PATH,
  announcementsPageOf,
  createAnnouncementsApi,
  type Announcement,
} from '../api/announcementsApi';

const ROW_GENERAL: Announcement = {
  id: 7,
  title: 'Sunday service',
  content: 'Service moves to 10:00.',
  priority: 'HIGH',
  expiresAt: '2027-01-01T00:00:00',
  audience: 'ALL',
  eligibleStandard: false,
  rolesAllowed: [],
};

const ROW_TARGETED: Announcement = {
  id: 8,
  title: 'Choir practice',
  content: 'Choir practice is cancelled.',
  priority: 'LOW',
  expiresAt: null,
  audience: 'TARGETED',
  eligibleStandard: true,
  rolesAllowed: ['MEMBER'],
};

const ROWS: readonly Announcement[] = [ROW_GENERAL, ROW_TARGETED];

const SERVER_PAGE = {
  content: [ROW_GENERAL, ROW_TARGETED],
  number: 0,
  size: 20,
  totalElements: 2,
  totalPages: 1,
};

interface RecordedCall {
  readonly url: string;
  readonly init?: ApiRequestInit;
}

function stubClient(body: unknown): { client: ApiClient; calls: RecordedCall[] } {
  const calls: RecordedCall[] = [];
  const fetcher: ApiFetcher = async (url, init) => {
    calls.push({ url, init });
    return { status: 200, body };
  };
  const client = new ApiClient({
    baseUrl: 'https://api.example',
    fetcher,
    onRotationRequired: jest.fn(),
  });
  return { client, calls };
}

describe('AnnouncementsView loading and empty', () => {
  it('renders loading with no feed and no empty state', () => {
    render(<AnnouncementsView announcements={[]} isLoading />);
    expect(screen.getByTestId('announcements-loading')).toBeTruthy();
    expect(screen.getByTestId('announcements-loading-spinner')).toBeTruthy();
    expect(screen.queryByTestId('announcements-list')).toBeNull();
    expect(screen.queryByTestId('announcements-empty')).toBeNull();
  });

  it('renders the empty state when the scoped feed has no rows', () => {
    render(<AnnouncementsView announcements={[]} />);
    expect(screen.getByTestId('announcements-empty')).toBeTruthy();
    expect(screen.queryByTestId('announcements-loading')).toBeNull();
    expect(screen.queryByTestId('announcements-list')).toBeNull();
  });
});

describe('AnnouncementsView error', () => {
  it('renders the error state as an alert and retries on press', () => {
    const onRetry = jest.fn();
    render(
      <AnnouncementsView announcements={[]} error="Announcements are unavailable." onRetry={onRetry} />,
    );
    expect(screen.getByTestId('announcements-error')).toBeTruthy();
    expect(screen.getByTestId('announcements-error-title').props.accessibilityRole).toBe('alert');
    expect(screen.getByText('Announcements are unavailable.')).toBeTruthy();
    fireEvent.press(screen.getByTestId('announcements-error-action'));
    expect(onRetry).toHaveBeenCalledTimes(1);
  });

  it('omits the retry action when no handler is given', () => {
    const { rerender } = render(
      <AnnouncementsView announcements={[]} error="Announcements are unavailable." onRetry={jest.fn()} />,
    );
    expect(screen.getByTestId('announcements-error-action')).toBeTruthy();
    rerender(<AnnouncementsView announcements={[]} error="Announcements are unavailable." />);
    expect(screen.queryByTestId('announcements-error-action')).toBeNull();
  });
});

describe('AnnouncementsView data', () => {
  it('renders the scoped rows with audience badges and priority', () => {
    render(<AnnouncementsView announcements={ROWS} />);
    expect(screen.getByTestId('announcements-list')).toBeTruthy();
    expect(screen.getByText('Sunday service')).toBeTruthy();
    expect(screen.getByText('Choir practice')).toBeTruthy();
    expect(screen.getByTestId('announcement-row-7')).toBeTruthy();
    expect(screen.getByTestId('announcement-audience-7-label')).toHaveTextContent('General');
    expect(screen.getByTestId('announcement-audience-8-label')).toHaveTextContent('Targeted');
    expect(screen.getByTestId('announcement-priority-7')).toBeTruthy();
    expect(screen.queryByTestId('announcements-empty')).toBeNull();
  });

  it('labels unknown audiences and hides an absent priority', () => {
    render(
      <AnnouncementsView
        announcements={[{ ...ROW_TARGETED, id: 10, title: 'Mystery notice', audience: 'MYSTERY', priority: '' }]}
      />,
    );
    expect(screen.getByTestId('announcement-audience-10-label')).toHaveTextContent('Announcement');
    expect(screen.queryByTestId('announcement-priority-10')).toBeNull();
  });

  it('renders untrusted content as capped plain text', () => {
    render(
      <AnnouncementsView
        announcements={[{ ...ROW_GENERAL, id: 9, content: '<script>alert(1)</script>' }]}
      />,
    );
    const content = screen.getByText('<script>alert(1)</script>');
    expect(content.props.numberOfLines).toBeGreaterThan(0);
  });
});

describe('announcementsApi scope', () => {
  it('requests the scoped feed with pagination only', async () => {
    const { client, calls } = stubClient(SERVER_PAGE);
    const page = await createAnnouncementsApi(client).list({ page: 0, size: 20 });
    expect(page.items).toHaveLength(2);
    expect(calls).toHaveLength(1);
    const call = calls[0];
    expect(call.url).toBe(`https://api.example${ANNOUNCEMENTS_PATH}?page=0&size=20`);
    expect(call.url).not.toMatch(/church|tier|role/i);
    expect(call.init?.method).toBe('GET');
    expect(call.init?.body).toBeUndefined();
    expect(call.init?.headers ?? {}).toEqual({});
  });

  it('reads the full scoped feed with no query when none is given', async () => {
    const { client, calls } = stubClient(SERVER_PAGE);
    await createAnnouncementsApi(client).list();
    expect(calls[0].url).toBe(`https://api.example${ANNOUNCEMENTS_PATH}`);
  });
});

describe('announcementsApi row normalization', () => {
  it('drops rows without a numeric id and a title', () => {
    const page = announcementsPageOf({ content: [ROW_GENERAL, { id: 'x' }, null, { id: 1 }] });
    expect(page.items).toHaveLength(1);
    expect(page.items[0].id).toBe(ROW_GENERAL.id);
  });

  it('defaults absent fields and filters non-string roles', () => {
    const page = announcementsPageOf({
      content: [
        { id: 3, title: 'Bare', rolesAllowed: ['MEMBER', 4] },
        { id: 4, title: 'No roles' },
      ],
    });
    expect(page.items[0]).toEqual({
      id: 3,
      title: 'Bare',
      content: '',
      priority: '',
      expiresAt: null,
      audience: '',
      eligibleStandard: false,
      rolesAllowed: ['MEMBER'],
    });
    expect(page.items[1].rolesAllowed).toEqual([]);
  });
});

describe('announcementsApi page metadata', () => {
  it('keeps the page metadata', () => {
    const page = announcementsPageOf({
      content: [ROW_GENERAL],
      number: 2,
      size: 10,
      totalElements: 4,
      totalPages: 1,
    });
    expect(page.page).toBe(2);
    expect(page.size).toBe(10);
    expect(page.totalElements).toBe(4);
    expect(page.totalPages).toBe(1);
  });

  it('defaults metadata for an empty or non-numeric page', () => {
    expect(announcementsPageOf({ content: [], number: Number.NaN })).toEqual({
      items: [],
      page: 0,
      size: 0,
      totalElements: 0,
      totalPages: 0,
    });
  });
});

describe('announcementsApi malformed body', () => {
  it('fails closed to an empty page', () => {
    expect(announcementsPageOf({ nope: true })).toEqual({
      items: [],
      page: 0,
      size: 0,
      totalElements: 0,
      totalPages: 0,
    });
    expect(announcementsPageOf(null)).toEqual({
      items: [],
      page: 0,
      size: 0,
      totalElements: 0,
      totalPages: 0,
    });
  });
});
