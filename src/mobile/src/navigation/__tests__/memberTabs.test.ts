/**
 * T014 member tab config tests (028-platform-stabilization US1).
 *
 * Contract authority: spec FR-013 and research D5. The member bottom bar has
 * exactly 3 destinations in a fixed order: Status/Profile, Announcements, and
 * Contributions. The config is data plus types only; T039 composes the
 * navigator and reads the shared 44x44 touch-target floor.
 *
 * Runner: Jest per src/mobile/jest.config.js. Strict TS.
 */

import {
  MEMBER_TABS,
  MEMBER_TAB_MIN_TOUCH_TARGET,
  type MemberTab,
  type MemberTabKey,
} from '../memberTabs';

/** Exhaustive key map: a new MemberTabKey fails to compile until listed here. */
const ALL_KEYS: Record<MemberTabKey, true> = {
  status: true,
  announcements: true,
  contributions: true,
};

describe('MEMBER_TABS destinations', () => {
  it('lists exactly 3 destinations in the fixed member order', () => {
    expect(MEMBER_TABS).toHaveLength(3);
    expect(MEMBER_TABS.map((tab) => tab.key)).toEqual(['status', 'announcements', 'contributions']);
  });

  it('covers every declared tab key exactly once', () => {
    expect(MEMBER_TABS.map((tab) => tab.key)).toEqual(Object.keys(ALL_KEYS));
    expect(new Set(MEMBER_TABS.map((tab) => tab.key)).size).toBe(MEMBER_TABS.length);
  });

  it('labels the 3 destinations', () => {
    expect(MEMBER_TABS.map((tab) => tab.label)).toEqual([
      'Status',
      'Announcements',
      'Contributions',
    ]);
  });
});

describe('MEMBER_TABS routes and test ids', () => {
  it('routes each destination to a canonical absolute path', () => {
    expect(MEMBER_TABS.map((tab) => tab.route)).toEqual([
      '/status',
      '/announcements',
      '/restricted/contributions',
    ]);
    for (const tab of MEMBER_TABS) {
      expect(tab.route.startsWith('/')).toBe(true);
      expect(tab.route).not.toMatch(/[?#\s]/);
    }
    expect(new Set(MEMBER_TABS.map((tab) => tab.route)).size).toBe(MEMBER_TABS.length);
  });

  it('gives every destination a unique test id', () => {
    expect(MEMBER_TABS.map((tab) => tab.testID)).toEqual([
      'nav-status',
      'nav-announcements',
      'nav-contributions',
    ]);
    expect(new Set(MEMBER_TABS.map((tab) => tab.testID)).size).toBe(MEMBER_TABS.length);
  });
});

describe('MEMBER_TABS accessibility data', () => {
  it('keeps ASCII-only labels with no raw emoji', () => {
    for (const tab of MEMBER_TABS) {
      expect(tab.label).toMatch(/^[\x20-\x7E]+$/);
      expect(tab.label.trim()).toBe(tab.label);
    }
  });

  it('meets the 44x44 touch-target floor', () => {
    expect(MEMBER_TAB_MIN_TOUCH_TARGET).toBeGreaterThanOrEqual(44);
    expect(MEMBER_TAB_MIN_TOUCH_TARGET).toBe(44);
  });
});

describe('MEMBER_TABS immutability', () => {
  it('freezes the config so no caller can reorder or extend the bar', () => {
    expect(Object.isFrozen(MEMBER_TABS)).toBe(true);
    for (const tab of MEMBER_TABS) {
      expect(Object.isFrozen(tab)).toBe(true);
    }
    expect(() => (MEMBER_TABS as MemberTab[]).push(MEMBER_TABS[0])).toThrow(TypeError);
  });
});
