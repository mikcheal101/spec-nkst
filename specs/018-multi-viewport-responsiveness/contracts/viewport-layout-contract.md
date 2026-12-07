# Viewport Layout Contract

**Feature**: `018-multi-viewport-responsiveness` | **Date**: 2026-12-07

**Governance**: Hirekaan Micheal Hemen is sole human decision-maker. This file uses ASD-STE100.

## Tier Boundaries

| Tier | Width band | Representative test width | Primary input |
|------|------------|---------------------------|---------------|
| Phone | 320 px to 599 px | 375 px (spot 320 px) | Touch |
| Tablet | 600 px to 1023 px | 768 px | Touch plus pointer |
| Laptop | 1024 px to 1439 px | 1280 px | Pointer plus keyboard |
| Desktop | 1440 px to 1919 px | 1440 px | Pointer plus keyboard |
| Large/TV | 1920 px and above | 1920 px (spot 3840 px) | Pointer plus directional |

## Layout Rules

- Page MUST show zero horizontal overflow at 320, 375, 768, 1280, 1440, 1920, and 3840 px, and at 200% zoom.
- Content MUST cap at 1280 px on large and TV tiers and MUST center.
- Body text line length MUST stay between 60 and 90 characters per line on large and TV tiers.
- Critical controls MUST stay outside a 5% safe-area margin on each TV edge.
- Long text MUST wrap first. Ellipsis with disclosure applies only on failure.
- Touch targets MUST measure 44 px by 44 px or larger with safe spacing.
- Focus MUST stay visible at each stop. Tab order MUST stay logical.
- Contrast MUST meet WCAG 2.1 AA at each breakpoint.

## Component Patterns

- **Wide tables on phones**: stacked cards by default. Each card shows label-value pairs. Each label matches its column header.
- **Phone navigation**: bottom bar by default with primary destinations plus compact menu.
- **Forms on small screens**: steps stack vertically. Controls keep full width.
- **Dialogs and drawers**: stay fully inside the viewport. Close, back, and submit stay reachable. Focus traps and restores.
- **Sticky headers and footers**: never overlap content or each other on short screens.

## Preservation Rules

- Routes and URL shapes MUST NOT change.
- API contracts and response shapes MUST NOT change.
- Semantic DOM and test hooks MUST NOT change for layout reasons.
- Icon catalog rules apply. No raw Unicode emoji. No decorative regression.

## Verification Hooks

- Playwright helpers `expectNoHorizontalPageOverflow`, `expectNoClippedControls`, `expectVisibleFocus`, and contrast checks MUST pass at each tier width.
- Locale matrix MUST cover bundled locales with 40% expansion text.
- Zoom checks MUST cover 200% on phone and laptop tiers.
