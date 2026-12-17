/**
 * Member bottom-bar configuration (FR-013, research D5). Exactly 3
 * destinations in a fixed order: Status/Profile, Announcements, and
 * Contributions. Data plus types only: no screens, no components, and no
 * imports. T039 composes the navigator from this config and renders each
 * touch target at least MEMBER_TAB_MIN_TOUCH_TARGET square.
 *
 * The route strings mirror the canonical shell routes today. Navigation owns
 * them from T039 on, and the shell re-exports them in one direction.
 *
 * One shared src/mobile/ codebase serves iOS and Android. Strict TS.
 */

/** The 3 member destinations. */
export type MemberTabKey = 'status' | 'announcements' | 'contributions';

/** One bottom-bar destination: stable key, visible label, route, test id. */
export interface MemberTab {
  readonly key: MemberTabKey;
  readonly label: string;
  readonly route: string;
  readonly testID: string;
}

/** Minimum square touch target in logical pixels (FR-013: at least 44x44). */
export const MEMBER_TAB_MIN_TOUCH_TARGET = 44;

/** The complete member bottom bar in display order (typed before freezing). */
const TABS: readonly MemberTab[] = [
  { key: 'status', label: 'Status', route: '/status', testID: 'nav-status' },
  { key: 'announcements', label: 'Announcements', route: '/announcements', testID: 'nav-announcements' },
  {
    key: 'contributions',
    label: 'Contributions',
    route: '/restricted/contributions',
    testID: 'nav-contributions',
  },
];

/**
 * The frozen member bottom bar: no caller can reorder, relabel, or extend it
 * at runtime.
 */
export const MEMBER_TABS: readonly MemberTab[] = Object.freeze(TABS.map((tab) => Object.freeze(tab)));
