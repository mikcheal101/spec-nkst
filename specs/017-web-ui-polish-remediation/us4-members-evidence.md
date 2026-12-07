# US4 Evidence — Members Directory (T027–T031 + T014)

Date: 2026-12-07. Worker: US4. Sole-owner file: `src/web/src/pages/Members.tsx`.

## Per-task verdicts

| Task | Result | Notes |
|---|---|---|
| T027 `src/web/src/pages/Members.layout.test.tsx` | OK — 8/8 pass; 7/7 failed pre-fix (TDD red confirmed) | Padding, name hierarchy, toolbar groups, column balance, touch targets, token, responsive regions |
| T028 `src/web/e2e/ui-polish-members.spec.ts` | OK — 3/3 pass chromium; 12/12 pass firefox+webkit+edge (with spot-check file) | Viewport matrix (1920/768/375) + button-contrast helpers; populated + forced-empty states |
| T029 toolbar/spacing/hierarchy in `Members.tsx` | OK | `role=toolbar` + filter/sort groups, `px-3 lg:px-5 py-4` cells, `.members-name` (15px semibold) vs `.members-meta` (12px muted), scoped `th` columns |
| T030 stacked cards + T014 pagination in `Members.tsx` | OK | `useNarrowViewport` (`(max-width: 767px)`, change-listener, desktop default); cards with 44px touch targets; active pager `bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong btn-primary` (matches Pastors/Elders/Deacons) |
| T031 suites + spot-check + timings | OK | Vitest 141/141 (8 files); Playwright 16/16 (4 tests × 4 browsers); tsc 0; eslint 0 |
| T014 (folded into overhaul) | OK | Hook classes (`.btn-primary`, `.pagination`, `[aria-label]` navs) preserved; token utilities added |

## Test counts

- Vitest `src/pages/Members*`: 8 files, 141 tests, 141 passed (includes pre-existing 133 + new 8).
- Playwright `ui-polish-members.spec.ts` (3 tests) + `ui-polish-members-spotcheck.spec.ts` (1 test): 4/4 chromium, 12/12 firefox+webkit+edge.
- `npx tsc -b`: exit 0. `npx eslint` (4 touched files, `--max-warnings=0`): exit 0.

## Locate-member spot-check (script: `e2e/ui-polish-members-spotcheck.spec.ts`)

Script: open /members, take first visible member name, search its first 3 chars, time until the matching row is visible — once per viewport.
Seeded rows at trial time: 4 ("few"); forced-empty search covers 0 rows in the main spec; many-rows bounded by `PAGE_SIZE=12` pagination (pager token covered).

| Trial | Viewport | Rows | Probe | Duration |
|---|---|---|---|---|
| chromium desktop | 1920 | 4 | `E2E` | 81 ms |
| chromium tablet | 768 | 4 | `E2E` | 25 ms |
| chromium mobile | 375 | 4 | `E2E` | 25 ms |
| edge desktop | 1920 | 4 | `E2E` | 47 ms |
| edge tablet | 768 | 4 | `E2E` | 28 ms |
| edge mobile | 375 | 4 | `E2E` | 25 ms |

Raw report: `src/web/test-results/locate-member-timings.json`. All trials < 15 s gate.

## Findings for other workers

1. **US1/T012/T019**: `--color-on-accent` is currently navy `#0b2545`, so `text-on-accent` pagers (Members + Pastors/Elders/Deacons + ConfirmDialog) render navy-on-accent. The button-surface contract equates `text-on-accent` with `#FFFFFF`; the absolute token value is US1's call. Members T014 asserts token *alignment* (bg/fg resolve to `--color-accent`/`--color-on-accent`) + WCAG AA (measured ≈ 5.4:1), not whiteness.
2. **Hook inventory (T047)**: `Members.tsx` has zero `data-testid`; all frozen hooks preserved (`.pagination`, `.btn/.btn-sm/.btn-primary/.btn-outline`, `.btn-icon`, `[data-tooltip]`, `.mf-*`, pager `[aria-label]`s). Only additions: `members-*` classes, `role=toolbar`, `scope=col`, `useNarrowViewport`.
3. **Tablet fit**: at 768px the generous `px-5` table needed 787px vs 718px available; cells/headers now use `px-3 lg:px-5` (generous on desktop, fitting on tablet). No inner scroll at any matrix width.
4. **Dual-render → conditional render**: cards + table co-rendered broke 51 pre-existing `getByText` assertions; rendering is now `matchMedia`-conditional (single region per viewport), so legacy suites pass untouched.
