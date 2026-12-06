# Verification — US1 Web Structure, Landmarks, Heading Order (T018)

**Feature**: `015-web-api-hygiene-cleanup` | **Task**: T018 | **Date**: 2026-12-06
**Scope**: `src/web/src/` remediated pages, layouts, shared components. Read-only. No source file changed.
**Normative refs**: `spec.md` FR-004/FR-006/FR-007/FR-015 SC-001/SC-002, `plan.md`, `quickstart.md` Scenario 2, `audit/findings-us1-web.md` (13 findings), `audit/findings-us1-mobile.md` (5 findings, recorded only), `audit/web-inventory.md`.
**Style**: ASD-STE100. Active voice. One term names one thing.

## Method

- Grepped `src/web/src/` for `<header`, `<main`, `<aside`, `<h1`–`<h3`, `<nav`, `role="dialog"`, `aria-label`, `aria-labelledby`. Read each hit in context, including conditional branches.
- Classified each `<header>` as page banner or section-scoped block. A `<header>` inside `<section>` is a section header, not a banner. Only a top-level `<header>` maps to the banner landmark.
- Checked heading order per render branch, dialogs open and closed, including empty and loading states.
- Ran executed checks on Node v20.19.5: `vitest run` for `AuthLayout`, `ErrorBoundary`, `Members.dialog`, `Churches` suites. Listed Playwright gate specs without running them.
- Did not run a device or browser pass. Section 4 records the overflow method. Section 5 records the snapshot deferral and its reason.

## Gate verdict

US1 web structure is **not signed off**. Thirteen of thirteen web findings verify as PASS in the default render state. One left-open defect blocks sign-off (D-US1-04). D-US1-01, D-US1-02, and D-US1-03 stand VERIFIED (sections 7 and delta re-verification). Full gate scans (Playwright landmark plus axe, 375px device pass, critical-journey snapshots) are deferred to the gate owner for the toolchain reason in section 5.

## 1 — Landmark scan (FR-004, FR-006)

| Page or layout | Banner count | `main` count | Result |
|---|---|---|---|
| Shell `Layout.tsx` (all protected pages) | 1 (`<header>`, sticky top bar) | 1 | PASS |
| `AuthLayout.tsx` (5 auth routes) | 0 here; 1 on page (App logged-out `<header>`) | 1 (`aria-labelledby="auth-page-title"`) | PASS |
| `App.tsx` logged-out | 1 (`<header>` wraps `LanguageSwitcher`) | 0 here; AuthLayout supplies `main` | PASS (HYG-WEB-013) |
| `Announcements.tsx` (dialogs open and closed) | 0 in file; shell only | shell only | PASS (HYG-WEB-001) |
| `ChurchDetail.tsx` (all branches) | 0 page-level in file; one section `<header>` inside `CollapsibleCard` `<section>` (not a banner) | shell only | PASS (HYG-WEB-002, HYG-WEB-003, see note N1) |
| `PastorDetail.tsx` (loading, not-found, loaded) | 0 in file (skeleton and hero are `<div>`) | shell only | PASS (HYG-WEB-004) |
| All other protected pages | 0 in file | shell only | PASS |
| `Layout` aside and nav | `aside` 1; `nav aria-label="Primary"` 1 | — | PASS (HYG-WEB-011) |
| Breadcrumb navs (`ChurchDetail`, `PastorDetail`, `PersonDetail` ×2) | each carries `aria-label="Breadcrumb"` | — | PASS (HYG-WEB-012) |
| `AuthLayout` sections | brand panel `section aria-label`; credential card is `main` | 1, sections labelled | PASS (HYG-WEB-005) |

N1 — `ChurchDetail` keeps one `<header>` (line 37) inside `CollapsibleCard`. The card root is `<section>`, so this header is section-scoped and does not create a second banner. The old `<header role="button">` pattern is gone: the card title is `h2`, the toggle is a real `<button type="button" aria-expanded aria-controls>`, and the assign control is a separate sibling button. No nested interactive controls remain. This satisfies FR-004 literally (exactly one page header landmark) although the remediation kept the `<header>` element instead of replacing it with a `<div>`. No change required.

## 2 — Heading scan (FR-007)

All fourteen protected list pages expose exactly one `h1` page title in the default state. Auth pages expose exactly one `h1` naming the page. Detail branches expose one `h1` each.

| Check | Result |
|---|---|
| 14 protected pages: `Dashboard`, `SearchResults`, `Members`, `Admins`, `Announcements`, `Contributions`, `Projects`, `Churches`, `Pastors`, `Elders`, `Deacons`, `Notifications`, `Settings`, `Profile` each carry one `h1` | PASS (HYG-WEB-006, default state) |
| Auth pages: brand `ChurchMS` is plain text; `{title}` is the single `h1` | PASS (HYG-WEB-007) |
| `ChurchDetail` not-found branch renders `h1`; `PersonDetail` unavailable and not-found branches render `h1`; `PastorDetail` not-found renders `h1` | PASS (HYG-WEB-008) |
| `PastorDetail` loaded branch: `h1` then dialog `h2`, then `h3` sections; no skip | PASS (HYG-WEB-009) |
| `ErrorBoundary` fallback renders `h1` inside `role="alert"` | PASS static; runtime N/A, see D-US1-04 (HYG-WEB-010) |
| `Pastors` empty state `h2` sits under page `h1` | PASS |
| `Profile` account panel `h2` renders below page `h1` in DOM order (component defined above its use; order at render is `h1` then `h2`) | PASS |

### H3-in-dialog census

Labelled dialogs (role plus name) containing `h3` titles: **8 verified PASS** — `ConfirmDialog` (`aria-labelledby`), `CredentialReveal` (`aria-labelledby`), `Announcements` edit and view (`aria-label`), `ChurchDetail` assign and edit (`aria-label`), `Churches` create/edit (`aria-label`), `Members` add/edit (`aria-labelledby`). Each keeps its `h3` under a labelled dialog, consistent with the audit convention.

Unlabelled overlay dialogs containing `h3` titles: **8 plus one `h2` case, all remediated as D-US1-02 (VERIFIED delta re-verification)** — `Admins` create, `Pastors` add/edit, `Elders` add, `Deacons` add, `Contributions` new, `PersonDetail` edit, `Settings` add-user, `Settings` step-up (`h3`); `PastorDetail` edit uses `h2`/`h3` in correct order with its overlay now carrying the dialog role. Each overlay now carries `role="dialog"` plus an accessible name, and the `h3` titles sit under labelled dialogs. The per-finding targeted checks missed this because they read pages with dialogs closed.

## 3 — Per-finding verification (HYG-WEB-001 through HYG-WEB-013)

| Finding | Targeted check | Result |
|---|---|---|
| HYG-WEB-001 Announcements dialog headers | File holds zero `<header>`; both overlays use `role="dialog"` plus `aria-label`; `h3` under labelled dialog | PASS |
| HYG-WEB-002 ChurchDetail hero header | Hero is `div.cd-hero`; page `h1` kept; single shell banner | PASS |
| HYG-WEB-003 ChurchDetail card header-button | Real toggle button owns `aria-expanded`/`aria-controls`; no nested controls; section header is not a banner | PASS with note N1 |
| HYG-WEB-004 PastorDetail skeleton plus hero headers | Loading branch is heading-free `div`; loaded hero is `div` plus `h1`; zero `<header>` in file | PASS |
| HYG-WEB-005 AuthLayout landmarks | One `main` (`aria-labelledby`); brand section labelled; no bare sections | PASS |
| HYG-WEB-006 Fourteen pages start at `h2` | Each page now carries one `h1`; order holds in default state | PASS (D-US1-01 VERIFIED: editing branch renders `h2` panel title) |
| HYG-WEB-007 Auth brand `h1` | Page title is the single `h1`; brand is non-heading text | PASS |
| HYG-WEB-008 Empty branches skip `h1` | `ChurchDetail` not-found, `PersonDetail` unavailable and not-found branches each render `h1` | PASS |
| HYG-WEB-009 PastorDetail dialog skips `h2` | Edit dialog title is `h2` under page `h1`; inner `h3` sections follow | PASS (D-US1-02 VERIFIED: overlay carries dialog role and name) |
| HYG-WEB-010 ErrorBoundary bare `h2` | Fallback renders `h1` in `role="alert"` | PASS static; runtime deferred, D-US1-04 |
| HYG-WEB-011 Sidebar nav unnamed | `nav aria-label="Primary"` present | PASS |
| HYG-WEB-012 Breadcrumb navs unnamed | Four breadcrumb navs carry `aria-label="Breadcrumb"` | PASS |
| HYG-WEB-013 Switcher outside landmarks | Logged-out switcher sits inside App `<header>` banner | PASS |

Mobile findings HYG-M1-001 through HYG-M3-001: all five remain **open** per `findings-us1-mobile.md` (three structure findings plus two keep-and-document compile breaks). No mobile file changed in this task. Mobile verification belongs to the mobile and runtime remediation specification, not to this record.

## 4 — 375px overflow with expanded-locale text (SC-003)

Method: static class scan plus reasoning plus executed unit evidence. No device run performed; reason recorded in section 5.

- Tables: every data table sits inside `overflow-x-auto` (`Members`, `Admins`, `Churches`, `Elders`, `Deacons`, `Announcements`, `Settings`, `ChurchDetail` search tables). Wide content scrolls inside the table, not the page.
- `whitespace-nowrap` occurs only on badges, date cells, and counters inside scroll containers or beside ellipsis-truncated names (`Members`, `Settings`, `Pastors`, `Announcements`), or on a sort button inside a `flex-wrap` row that wraps (`Pastors` line 185). No page-level horizontal lock found.
- Page headers use `flex-wrap`; tab rows use `flex-wrap` (`Settings`, `Profile`); form grids collapse to one column below `sm` (`grid gap-4 sm:grid-cols-2`); detail hero grids use `sm:grid-cols-2 lg:grid-cols-4`.
- Dialogs: overlays use `p-4` viewport padding; panels use `w-full max-w-*` with `min-w-0`; tall panels (`Members`, `Churches`, `PastorDetail`, `PersonDetail`) use `max-h-dialog flex-col overflow-hidden` with a scrollable body region, so long translated strings grow vertically and scroll inside the panel.
- Expanded-locale reasoning: locale set is en/es/fr/ha/ig/tiv/yo. French quotation marks are punctuation, not layout risks. Longer translations wrap in `flex-wrap` rows, truncate with ellipsis in name cells, or scroll inside table and dialog regions. No fixed-pixel page-width locks found; `min-w-50` search field sits in a wrapping flex row.
- Executed evidence (T018): `AuthLayout` suite 7/7 pass; `ErrorBoundary` plus `Churches` suites pass; `Members.dialog` 9/10 pass. The one failure asserted the removed magic class `max-h-[90vh]` while the source correctly used the `max-h-dialog` token (D-US1-03). Fix verification 2026-12-06: `Members.dialog` 10/10 pass; `Members` 103/103 pass; `tsc --noEmit` exits clean. The assertion now checks the `max-h-dialog` token, which matches the production panel class. Dialog bounding behavior is preserved through the token.

Result: **static PASS**. Device confirmation at 375px with expanded locales remains a gate-owner step (section 5).

## 5 — Critical-journey visual snapshots

**Deferred to the gate owner.** Reasons:

1. The active runtime is Node v20.19.5. The pinned E2E toolchain (`@axe-core/playwright` 4.14.1) requires Node `>=22.12.0` (verified from the installed package engines field). The accessibility scans that accompany snapshots cannot execute here. This matches toolchain violation V-01 in `audit/toolchain.md`.
2. The CI gate shape (`test:e2e:ci`: `church-search-live-sync`, `church-search-live-sync.accessibility`, `search-latency` across chromium, firefox, webkit, edge) requires the E2E stack rebuild, fresh volumes, and `prepare:e2e` seeding per the repository gate procedure. That run owns the snapshot evidence, not this read-only task.
3. Existing snapshot sets are inventoried and untouched: `church-hierarchy-admin` (48 PNG) and `design-system` (28 PNG) under `src/web/e2e/`.
4. The stale class assertion (D-US1-03) now passes after the token update (section 7); snapshots still carry no parity claim here.

`playwright test --list` parses the gate specs correctly (12 listed cases in `church-search-live-sync.spec.ts` for chromium alone). No spec ran.

## 6 — Executed evidence index

- `npx vitest run src/components/AuthLayout.test.tsx` → 7 passed.
- `npx vitest run ErrorBoundary Members.dialog Churches` → 85 passed, 1 failed (the stale `max-h-[90vh]` assertion in `Members.dialog.test.tsx` line 176, fixed 2026-12-06).
- Fix verification 2026-12-06: `npx vitest run src/pages/Members.dialog.test.tsx src/pages/Members.test.tsx` → 2 files passed, 113 tests passed (Members.dialog 10/10; Members 103/103). `npx tsc --noEmit` → clean. Only `Members.dialog.test.tsx` line 176 changed (`max-h-[90vh]` → `max-h-dialog`); zero production files changed.
- `npx playwright test --list` on the gate spec → parses, no execution.
- `node scripts/playwright-browsers.mjs verify` → four browsers report OK (does not lift the Node 22 axe-engine block).

## 7 — Left-open defects (follow-up owners)

- **D-US1-01** (major, VERIFIED 2026-12-06 delta re-verification): `Settings.tsx` editing-role panel title is `h2` (line 247); visible text and classes unchanged. `rg -c '<h1' src/web/src/pages/Settings.tsx` returns exactly 1 (page title, line 118) in both default and editing states — the editing branch (`if (editingRole)`, line 238) renders the `h2` panel title under the page `h1`; card-name `h2`s (line 298) and config `h2`s (lines 714, 730) are likewise subordinate to the single page `h1`. Branch read confirms no second `h1` in any render path.
- **D-US1-02** (major, VERIFIED 2026-12-06 delta re-verification): all nine overlays carry `role="dialog"` plus `aria-modal="true"` plus an accessible name on the inner panel — branch-read confirmed per file/line: `Admins` create ("Create Auth Account"), `Pastors` add/edit (dynamic "Add Pastor"/"Edit Pastor"), `Elders` add ("Add Elder"), `Deacons` add ("Add Deacon"), `Contributions` new (`t('contributions.newContribution')`), `PersonDetail` edit (dynamic `Edit ${entityLabel}`), `Settings` add-user (`t('settings.addUser')`), `Settings` step-up ("Step-up Confirmation"), `PastorDetail` edit ("Edit Pastor"). The `h3` titles stay under the now-labelled dialogs per the kept-h3 precedent (PASS). The four previously unnamed dialog close buttons (`Pastors` line 286, `Elders` line 274, `Deacons` line 269, `PastorDetail` edit line 251) now carry `aria-label="Close"` — re-verified by branch read (`rg -n 'aria-label="Close"'` hits exactly those four sites plus the pre-existing labelled closes in `Admins` line 227, `PersonDetail` line 505, `Announcements` lines 270/357). `rg 'role="dialog"'` counts 15 panel sites (6 pre-existing PASS plus 9 new). Title levels hold: eight dialogs keep `h3` under the now-labelled dialog per the kept-h3 precedent (PASS); `PastorDetail` edit orders page `h1` (line 186) → dialog `h2` (line 248) → section `h3`s (lines 256, 303) with no skip (PASS).
- **D-US1-03** (minor, test-only, FIXED/VERIFIED 2026-12-06): `Members.dialog.test.tsx` line 176 asserted the removed magic class `max-h-[90vh]`; the source uses the `max-h-dialog` token. The assertion now checks `max-h-dialog`, which matches the production panel class in `Members.tsx` line 953 and the `max-h-dialog` utility in `styles/utilities.css` line 34. Proof: one test line changed, zero production files changed; `npx tsc --noEmit` exits clean; `Members.dialog` 10/10 pass; `Members` 103/103 pass. Product behavior is preserved.
- **D-US1-04** (minor): `ErrorBoundary` is not mounted anywhere in the app tree (`main.tsx` renders `App` with no boundary), so the fixed fallback cannot be reached at runtime. Mount the boundary at the gate-owner-approved level, then run the forced-error heading scan.
- Mobile HYG-M1-001 through HYG-M3-001 stay open under the mobile and runtime remediation specification. No statement made here changes them.
- Dashboard card `h2` elements carry emoji prefixes (e.g. line 116–128). Heading order holds; the characters belong to the US2 emblem cleanup, recorded here as a cross-reference only.

## 8 — Sign-off

US1 web verification is **incomplete**. Sections 1–4 verify thirteen of thirteen web findings in reachable render states. D-US1-04 plus the deferred gate scans (Playwright landmark plus axe at 1920/768/375px, 375px device overflow pass, critical-journey snapshots) must close before the SC-001/SC-002 sign-off (D-US1-01, D-US1-02, D-US1-03 VERIFIED, section 7). One test assertion updated in the D-US1-03 fix (section 7). No commit made.
