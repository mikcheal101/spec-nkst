# Data Model: Multi-Viewport Responsiveness

**Feature**: `018-multi-viewport-responsiveness` | **Date**: 2026-12-07

**Governance**: Hirekaan Micheal Hemen is sole human decision-maker. This file uses ASD-STE100.

No database change occurs. No migration occurs. Entities below are layout constructs and test contracts only.

## Entity 1: Viewport Tier

- **What it is**: A named width band with expected input modes.
- **Values**: phone 320 to 599; tablet 600 to 1023; laptop 1024 to 1439; desktop 1440 to 1919; large/TV 1920 and above.
- **Attributes**: minimum width; maximum width; orientation behavior; primary input mode; representative test width.
- **Rules**: Each routed screen MUST map to all five tiers. Rotation and split-screen MUST keep state. Boundary widths (600, 1024, 1440, 1920) MUST behave deterministically and MUST be covered by tests.

## Entity 2: Layout Grid

- **What it is**: The fluid column system for page content.
- **Attributes**: column count per tier; gutter size; margin size; container maximum width.
- **Rules**: Columns MUST grow and shrink with viewport width. Gutters and margins MUST scale proportionally. Large and TV tiers MUST cap content at 1280 px and MUST center content. No grid rule MAY force page-level horizontal overflow.

## Entity 3: Spacing and Type Token

- **What it is**: A named proportional value for spacing or type size.
- **Attributes**: base value; scale factor per tier; minimum bound; maximum bound.
- **Rules**: Tokens MUST live in `src/web/src/styles/theme.css` and `utilities.css`. Type MUST stay legible at 320 px. Type MUST stay readable at TV viewing distance. No raw pixel hack MAY replace a token where a token belongs.

## Entity 4: Navigation Control

- **What it is**: A menu, drawer, tab bar, or toolbar that moves users between screens.
- **Attributes**: tier variant; target size; focus order; collapsed state.
- **Rules**: Phones MUST use a bottom bar by default. Tablets MUST use a drawer or bottom bar. Laptops and desktops MUST use persistent or collapsible navigation. Each target MUST measure 44 px by 44 px or larger. Tab order MUST stay continuous across tiers.

## Entity 5: Dialog and Drawer

- **What it is**: A modal layer above page content.
- **Attributes**: size limits per tier; scroll behavior; focus trap; close control position; containment guarantee.
- **Rules**: Sizes MUST reuse `dialog-narrow` 420 px and `dialog-wide` 800 px patterns with tier caps. Scroll region MUST stay inside the viewport at 90vh or less. Focus MUST trap inside while open. Focus MUST return to the opener on close. Escape MUST close the top layer. Nested layers MUST stay fully inside the viewport on phones.

## Entity 6: Responsive Test Hook

- **What it is**: A stable selector or landmark that tests use to find controls.
- **Attributes**: hook name; host element; tier independence.
- **Rules**: Hooks MUST stay stable across tiers. Existing `data-testid` values, landmarks, and hook classes (for example `mf-dialog`, `members-card`, `admin-card`, `stat-card`) MUST NOT change for layout reasons. New hooks MUST follow the same naming pattern.

## State Transitions

- Viewport change (resize, rotate, split-screen): layout reflows; state persists; focus stays coherent; no reload occurs.
- Dialog open and close: focus moves in and restores out; body scroll locks and unlocks; no background interaction occurs while open.
