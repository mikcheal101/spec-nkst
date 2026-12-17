/**
 * T039 member navigator tests (US1): exactly the 3 MEMBER_TABS destinations,
 * Contributions hiding through the eligibility helper, 44x44 touch targets
 * with tab roles, labels, and selected state, route dispatch, and the
 * injected active-destination content.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS: no `any`.
 */

import { fireEvent, render, screen } from '@testing-library/react-native';
import { StyleSheet, Text } from 'react-native';

import type { TierPrincipal } from '../../security/tierGuard';
import { MEMBER_TABS, MEMBER_TAB_MIN_TOUCH_TARGET, type MemberTab } from '../memberTabs';
import { MemberNavigator, type MemberNavigatorProps } from '../MemberNavigator';

const MEMBER: TierPrincipal = { tier: 'STANDARD_MEMBER', churchId: 'church-a' };
const COMMUNICANT: TierPrincipal = { tier: 'VERIFIED_COMMUNICANT', churchId: 'church-a' };
const GUEST: TierPrincipal = { tier: 'GUEST', churchId: 'church-a' };

const STATUS: MemberTab = MEMBER_TABS[0];
const CONTRIBUTIONS_ROUTE = '/restricted/contributions';

function renderNavigator(props: Partial<MemberNavigatorProps> = {}) {
  return render(
    <MemberNavigator
      activeRoute={STATUS.route}
      onNavigate={jest.fn()}
      principal={MEMBER}
      {...props}
    />,
  );
}

function tabStyle(testID: string) {
  return StyleSheet.flatten(screen.getByTestId(testID).props.style);
}

function expectTabControl(testID: string, label: string) {
  const tab = screen.getByTestId(testID);
  expect(tab.props.accessibilityRole).toBe('tab');
  expect(tab.props.accessibilityLabel).toBe(label);
  expect(tabStyle(testID).minWidth).toBeGreaterThanOrEqual(MEMBER_TAB_MIN_TOUCH_TARGET);
  expect(tabStyle(testID).minHeight).toBeGreaterThanOrEqual(MEMBER_TAB_MIN_TOUCH_TARGET);
}

function expectContributionsHidden(principal: TierPrincipal | null, eligibleStandard = true) {
  renderNavigator({ principal, eligibleStandard });
  expect(screen.queryByTestId('nav-contributions')).toBeNull();
  expect(screen.getAllByRole('tab')).toHaveLength(2);
}

describe('MemberNavigator destinations', () => {
  it('renders exactly the 3 member destinations for an eligible member', () => {
    renderNavigator();
    expect(screen.getAllByRole('tab')).toHaveLength(MEMBER_TABS.length);
    for (const tab of MEMBER_TABS) {
      expect(screen.getByTestId(tab.testID)).toBeTruthy();
    }
  });

  it('keeps Contributions for a Verified Communicant', () => {
    renderNavigator({ principal: COMMUNICANT });
    expect(screen.getByTestId('nav-contributions')).toBeTruthy();
    expect(screen.getAllByRole('tab')).toHaveLength(3);
  });

  it('hides Contributions from a Guest', () => expectContributionsHidden(GUEST));

  it('hides Contributions from a suspended member', () =>
    expectContributionsHidden({ ...MEMBER, suspended: true }));

  it('hides Contributions from a revoked member', () =>
    expectContributionsHidden({ ...COMMUNICANT, revoked: true }));

  it('hides Contributions from an unknown tier', () =>
    expectContributionsHidden({ tier: 'MYSTERY', churchId: 'church-a' }));

  it('hides Contributions from an ineligible Standard Member', () =>
    expectContributionsHidden(MEMBER, false));

  it('hides Contributions without a principal', () => expectContributionsHidden(null));
});

describe('MemberNavigator touch targets and roles', () => {
  it('gives every tab a 44x44-or-larger target with a tab role and label', () => {
    renderNavigator();
    for (const tab of MEMBER_TABS) {
      expectTabControl(tab.testID, tab.label);
    }
  });

  it('marks only the active destination selected', () => {
    renderNavigator({ activeRoute: '/announcements' });
    expect(screen.getByTestId('nav-announcements').props.accessibilityState).toEqual({
      selected: true,
    });
    expect(screen.getByTestId('nav-status').props.accessibilityState).toEqual({
      selected: false,
    });
    expect(screen.getByTestId('nav-contributions').props.accessibilityState).toEqual({
      selected: false,
    });
  });

  it('exposes the bar as a tab list', () => {
    renderNavigator();
    expect(screen.getByTestId('member-tab-bar').props.accessibilityRole).toBe('tablist');
  });
});

describe('MemberNavigator navigation', () => {
  it('routes each press to the destination route', () => {
    const onNavigate = jest.fn();
    renderNavigator({ onNavigate });
    fireEvent.press(screen.getByTestId('nav-announcements'));
    fireEvent.press(screen.getByTestId('nav-contributions'));
    expect(onNavigate.mock.calls).toEqual([['/announcements'], [CONTRIBUTIONS_ROUTE]]);
  });

  it('falls back to the first visible destination when the active route is hidden', () => {
    const renderTab = jest.fn(() => null);
    renderNavigator({
      principal: GUEST,
      activeRoute: CONTRIBUTIONS_ROUTE,
      renderTab,
    });
    expect(renderTab).toHaveBeenCalledTimes(1);
    expect(renderTab).toHaveBeenCalledWith(STATUS);
  });
});

describe('MemberNavigator content slot', () => {
  it('renders the active destination through the slot', () => {
    renderNavigator({
      activeRoute: '/announcements',
      renderTab: (tab) => <Text>{`screen:${tab.key}`}</Text>,
    });
    expect(screen.getByText('screen:announcements')).toBeTruthy();
    expect(screen.queryByText('screen:status')).toBeNull();
  });

  it('switches content when the active route changes', () => {
    const renderTab = (tab: MemberTab) => <Text>{`screen:${tab.key}`}</Text>;
    const { rerender } = renderNavigator({ activeRoute: '/announcements', renderTab });
    expect(screen.getByText('screen:announcements')).toBeTruthy();
    rerender(
      <MemberNavigator
        activeRoute={STATUS.route}
        onNavigate={jest.fn()}
        principal={MEMBER}
        renderTab={renderTab}
      />,
    );
    expect(screen.getByText('screen:status')).toBeTruthy();
    expect(screen.queryByText('screen:announcements')).toBeNull();
  });

  it('renders the bar when no content slot is given', () => {
    renderNavigator();
    expect(screen.getByTestId('member-tab-content')).toBeTruthy();
    expect(screen.getAllByRole('tab')).toHaveLength(3);
  });
});
