# Phase 1 Data Model: Web UI Styling System Migration

**Feature**: `014-web-tailwind-migration`
**Date**: 2026-12-05

This feature has no persistence. The "data model" here is the UI domain that the migration
must preserve and re-express: surfaces, visual tokens, interaction states, baselines, and
test hooks. Nothing in this document changes a server contract.

---

## 1. UI Surface

A routed screen or shared component that users see. Every surface has a route/entry point,
a priority, the states it can display, the hooks tests rely on, and the reference that
governs its appearance.

| Field | Type | Rules |
|---|---|---|
| `id` | slug | Unique; matches the page/component file name in kebab-case |
| `path` | string | Must exist today and remain unchanged (FR-001) |
| `component` | file path | Existing file; may be edited, never replaced with a new route |
| `priority` | P1 / P2 / P3 | From the spec's user stories |
| `states` | InteractionState[] | Non-empty; every state must be styled (FR-015) |
| `hooks` | TestHook[] | Must equal the current hook set (contracts/test-hooks.md) |
| `reference` | reference id | One of `001`–`006` |
| `baselineIds` | string[] | Approved captures covering the surface |

**Relationships**: one Surface has many InteractionStates, many TestHooks, and many
VisualBaselines. A Surface references exactly one primary Design Reference (auth surfaces →
`003`, shell/dashboard → `001`, narrow-viewport composition → `002`).

**Invariants**
- No surface may be removed, renamed, or re-routed.
- Every surface must render with zero unstyled regions (FR-005).
- Every surface must appear in at least one approved baseline (FR-026).

### Surface inventory

| Path | Component | Priority | Reference | Critical hooks |
|---|---|---|---|---|
| `/login` | `pages/Login.tsx` | P1 | 003 | `.auth-form`, `.alert-error`, `#login-*` |
| `/forgot-password` | `pages/ForgotPassword.tsx` | P1 | 003 | `.auth-form`, `[role=alert]` |
| `/reset-password` | `pages/ResetPassword.tsx` | P1 | 003 | `.auth-form`, `[role=alert]` |
| `/first-login` | `pages/FirstLogin.tsx` | P1 | 003 | `.auth-form`, `#currentPassword`, `#newPassword` |
| `/onboarding` | `pages/Onboarding.tsx` | P1 | 003 | `#onboarding-*`, `[role=alert]` |
| `/` (shell) | `components/Layout.tsx` | P1 | 001 | `nav`, active item, `.sidebar-*` |
| `/dashboard` | `pages/Dashboard.tsx` | P1 | 001 | `.stat-card`, `.stat-card-label`, `.stat-card-value`, `.stat-card-unavailable` |
| `/search` | `pages/SearchResults.tsx` | P3 | 001 | `.church-card`, search result hooks |
| `/members` | `pages/Members.tsx` | P2 | 001 | `.mf-dialog`, `.mf-input`, `#member-*` |
| `/members/:id`, `/members/by-user/:userId` | `pages/PersonDetail.tsx` | P2 | 001 | detail headings, actions |
| `/admins` | `pages/Admins.tsx` | P2 | 001 | assignment table, role chips |
| `/churches` | `pages/Churches.tsx` | P2 | 001 | `.church-card`, create dialog |
| `/churches/:id` | `pages/ChurchDetail.tsx` | P2 | 001 | `.cd-*` detail sections |
| `/pastors`, `/pastors/:id` | `pages/Pastors.tsx`, `PastorDetail.tsx` | P2 | 001 | `.mf-*`, member dropdown |
| `/elders`, `/elders/:id` | `pages/Elders.tsx`, `PersonDetail.tsx` | P2 | 001 | `.mf-*` |
| `/deacons`, `/deacons/:id` | `pages/Deacons.tsx`, `PersonDetail.tsx` | P2 | 001 | `.mf-*` |
| `/contributions` | `pages/Contributions.tsx` | P3 | 001 | tables, currency cells |
| `/projects` | `pages/Projects.tsx` | P3 | 001 | list/cards |
| `/announcements` | `pages/Announcements.tsx` | P3 | 001 | `.announcement-*`, priority control |
| `/notifications` | `pages/Notifications.tsx` | P3 | 001 | unread markers |
| `/settings` | `pages/Settings.tsx` | P3 | 001 | tabs, permission table, `.settings-*` |
| `/profile` | `pages/Profile.tsx` | P3 | 001 | profile form, `.mf-*` |
| `*` | redirect to `/login` | P1 | — | unchanged redirect |
| global | `components/GlobalSearch.tsx` | P2 | 001 | combobox roles |
| global | `components/ChurchCombobox.tsx` | P2 | 001 | `#member-church-combobox` |
| global | `components/CredentialReveal.tsx` | P3 | 001 | reveal toggle, `aria-pressed` |
| global | `shared/components/ConfirmDialog.tsx` | P1 | 001 | `.mf-dialog`, `.mf-header`, `.mf-footer` |
| global | `shared/components/SearchableSelect.tsx` | P2 | 001 | listbox roles |
| global | `shared/components/DataTable.tsx` | P2 | 001 | table roles |
| global | `shared/components/Skeleton.tsx` | P2 | 001 | `.skeleton*` |
| global | `shared/components/LoadingSpinner.tsx` | P2 | 001 | `.loading-spinner`, `.spinner` |
| global | `shared/components/LanguageSwitcher.tsx` | P1 | 003 | select label |

---

## 2. Design Token Set

One authoritative token per visual decision. Components may use semantic tokens only.

| Token group | Tokens | Rules |
|---|---|---|
| Navigation | `nav-bg`, `nav-item`, `nav-item-hover`, `nav-item-active-bg`, `nav-item-active-text`, `nav-muted` | Navy surface, cyan active state; active item must also differ by weight/indicator, not color alone |
| Brand/accent | `accent`, `accent-hover`, `accent-contrast`, `primary` | One accent per screen for the primary action (FR-007) |
| Surfaces | `surface`, `surface-muted`, `surface-raised`, `border`, `border-strong` | White cards on light neutral page background |
| Text | `text`, `text-secondary`, `text-muted`, `text-inverse` | Contrast ≥ 4.5:1 for body text, ≥ 3:1 for large text |
| Status | `success`, `warning`, `danger`, `info` + `*-surface` + `*-text` | Badge text readable on its surface; never color-only |
| Typography | `font-sans`, `text-xs…text-3xl`, `weight-normal/medium/semibold/bold`, `leading-tight/normal` | Heading hierarchy must match reference proportions |
| Space | `space-1…space-16` | 4px base scale; card padding and page gutters from the scale |
| Radius/elevation | `radius-sm/md/lg/card/pill`, `shadow-sm/card/overlay` | Cards use `radius-card` + `shadow-card` |
| Motion | `duration-fast/base`, `ease-standard` | Removed entirely under `prefers-reduced-motion` |

**Invariants**
- No component may define a literal color outside this set (except third-party overlay
  integration points documented in research R7).
- Tokens are declared once in `src/styles/theme.css`; the legacy `--color-primary` family in
  `src/index.css` is superseded, never duplicated.
- Every token used in markup must appear in `contracts/design-tokens.md`.

---

## 3. Visual Language Element

A reusable appearance decision the references mandate. The consistency audit (SC-011) is
performed element by element.

| Element | Required appearance | Applies to |
|---|---|---|
| Navigation surface | Deep navy panel, icon + label, one clearly active item with cyan background and contrasting text | `Layout` sidebar, mobile overlay |
| Primary action | Solid cyan, white/near-black contrast-compliant label, medium radius, icon optional | Login submit, page primary buttons, dialog save |
| Secondary action | Neutral surface with border, same height/radius as primary | Cancel, secondary filters |
| Card surface | White, 1px subtle border, `radius-card`, `shadow-card`, consistent padding | Stat cards, panels, dialogs, table wrappers |
| KPI card | Label above, large numeric value, optional context line | Dashboard counters |
| Status badge | Pill, semantic surface + text, text label always present | Member/person status, availability |
| Data table | Header row with muted uppercase-ish labels, row separators, comfortable row height, horizontal containment | Members, churches, admins, settings |
| Auth split panel | Branded gradient/pattern panel + product identity on one side, credential card on the other | Login, forgot/reset, first-login, onboarding |
| Top bar | Context selector, search field, icon actions, account affordance | Shell header |
| Field | Label above control, visible border, inline error text below, required marker | All forms |

**Invariants**: every element must appear identically on every surface where it applies;
deviations require a recorded correction entry (FR-013).

---

## 4. Interaction State

| State | Trigger | Required presentation |
|---|---|---|
| `default` | Initial render | Token-defined surface/border/text |
| `hover` | Pointer over interactive element | Defined hover token; no layout shift |
| `active` | Mouse down | Defined active token |
| `focus-visible` | Keyboard focus | 3px accent ring, 2px offset, always visible |
| `selected`/`current` | Active nav item, selected tab, chosen option | Distinct surface **and** indicator |
| `disabled` | Business rule / scope denial | Muted, non-interactive, still readable, `disabled`/`aria-disabled` preserved |
| `loading` | Pending request | Skeleton/spinner occupying stable space |
| `empty` | Successful request, zero rows | Message + optional action, no phantom table |
| `validation-error` | Client validation | Inline message, `aria-invalid`, `role=alert` where currently used |
| `error` | Failed request | Alert surface + retry where currently available |
| `success` | Successful mutation | Toast/dialog confirmation, unchanged placement |

**Transitions preserved from today**: `loading → empty|success|error`; `default → hover →
active`; `default → focus-visible`; `dialog closed → open → closed` with focus restore;
`revealed → concealed` for credentials (must never persist revealed).

---

## 5. Visual Baseline

| Field | Value |
|---|---|
| `id` | `{scenario}-{viewport}-{browser}` |
| `scenario` | `assignments-table`, `duplicate-conflict`, `create-church-form`, `create-dialog-ux` |
| `viewport` | `desktop-1920`, `tablet-768`, `mobile-375` |
| `browser` | `chromium`, `firefox`, `webkit`, `edge`, `chromium-darwin` suffix per Playwright |
| `approval` | Reviewer name + date recorded in the release evidence |
| `tolerance` | Playwright defaults; changes require written justification |

**Registry**: 48 existing files under `e2e/church-hierarchy-admin.spec.ts-snapshots/`.
All 48 are replaced; each replacement is grouped by scenario in the review. Additional
baselines are added for the sign-in, shell, dashboard, settings/governance journeys as the
spec requires.

**Invariant**: no baseline may be deleted to make a run pass. A deleted baseline is a
failure of SC-007.

---

## 6. Locale Bundle

| Field | Type | Rules |
|---|---|---|
| `locale` | `en, es, fr, ha, ig, tiv, yo` | Exact set; no additions or removals |
| `keys` | i18n records | Unchanged key set (FR-004) |
| `expansionRisk` | derived | Longest label per key must not clip at 375px (FR-020) |

No new translation keys are introduced; existing keys may gain no new styling-only keys.
Chart/metric terminology is **not** added (dashboard is restyle-only). Two labels may be
added only if a purely presentational control needs a new accessible name, and then in all
7 locales.

---

## 7. Test Hook

| Field | Type | Rules |
|---|---|---|
| `kind` | `data-testid` / `hook-class` / `accessible-role` / `id` | Stable across the migration |
| `selector` | string | Exact current value |
| `usedBy` | unit / e2e / both | Must cover every current consumer |
| `lifecycle` | preserved / re-expressed | `re-expressed` requires equivalent behavioral assertion |

**Invariants**
- 36 existing `data-testid` values unchanged.
- Hook classes listed in `contracts/test-hooks.md` remain on their elements.
- Element ids used by form tests (`#member-first-name`, `#currentPassword`, …) unchanged.
- No test may be deleted, skipped, or weakened (FR-021, Principle X).

---

## 8. Validation Rules Derived from Requirements

| Rule | Source | Check |
|---|---|---|
| Route set identical | FR-001 | `App.routes.test.tsx` + route inventory diff |
| Zero styling-class removal breakage | FR-021 | unit suite green with hooks preserved |
| No network request changes | FR-002 | existing hook tests + E2E request assertions |
| All 7 locales render | FR-004, FR-020 | locale suites + 375px screenshots |
| All 3 widths styled | FR-005 | Playwright projects + screenshots |
| Tokens only | FR-006 | lint/review + token contract |
| States distinct | FR-015 | component tests per primitive |
| AA contrast and focus | FR-018 | axe helper + keyboard walkthrough |
| Legacy layer gone | FR-022 | deterministic removal gate (R11) |
| Payload reduced ≥50% | SC-004 | build measurement (R9) |
| Baselines approved | FR-026 | 48 replacements + review evidence |
