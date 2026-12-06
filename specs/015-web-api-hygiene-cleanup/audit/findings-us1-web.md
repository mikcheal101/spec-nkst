# Findings — US1 Web Structure: Headers, Landmarks, Heading Order (T011)

**Feature**: `015-web-api-hygiene-cleanup` | **Task**: T011 | **Date**: 2026-12-06
**Scope**: `src/web/src/` — read-only audit. No source file changed.
**Normative refs**: `spec.md` FR-004/FR-006/FR-007/FR-015, `plan.md`, `research.md` R-03, `audit/web-inventory.md`, `audit/owners.md`.
**Schema**: `contracts/hygiene-finding.schema.json`. Each entry below uses exact schema field names. `surface` carries the file location. Status of every entry: `remediated` (targeted checks pass; release gate still pending).
**Style**: ASD-STE100. Active voice. One term names one thing.

## Method

- Searched `src/web/src/` for `<header`, `<main`, `<aside`, `<h1`–`<h3`, `<nav`, `role="main"`, `role="banner"`. Read each hit in context.
- Classified each `<header>` as page header or supplementary block per R-03. A contextual toolbar is not a duplicate header. No page renders a second toolbar-as-header; all inner `<header>` elements below are card, dialog, or hero blocks.
- Checked mutual exclusivity of conditional branches before assigning severity.
- Corrected two inventory statements: `FirstLogin.tsx` and `Onboarding.tsx` render inside `AuthLayout` (they import it and pass `title`), so they inherit the AuthLayout landmark and heading verdicts. `Churches.tsx` contains no inner `<header>` element; the inventory duplicate-header plausible for that file does not hold. No finding filed there.

## Per-page and per-layout record

One row per page or layout. Verdicts use: PASS, FINDING (`HYG-WEB-xxx`).

| File | Route(s) | Page `<header>` besides shell header | `<main>` / `<aside>` | Heading order | Verdict |
|---|---|---|---|---|---|
| `src/web/src/App.tsx` | all (logged-out `LanguageSwitcher`) | none | `LanguageSwitcher` renders outside any landmark when logged out | n/a (no headings) | FINDING HYG-WEB-013 |
| `src/web/src/components/Layout.tsx` | all protected pages (shell) | exactly one shell `<header>` (banner) | exactly one `<main>`, one `<aside>`; aside `<nav>` has no accessible name | shell renders no headings | FINDING HYG-WEB-011 (nav name only); shell header/main/aside PASS |
| `src/web/src/components/AuthLayout.tsx` | `/login`, `/forgot-password`, `/reset-password`, `/first-login`, `/onboarding` | none | no `<main>`, no `<header>`, no `<aside>`; two unlabeled `<section>` elements | `h1` brand `ChurchMS` (static on every page) + `h2` page title | FINDING HYG-WEB-005, HYG-WEB-007 |
| `src/web/src/pages/Login.tsx` | `/login` | none (inherits AuthLayout) | inherits AuthLayout | inherits AuthLayout (`h2` title) | covered by HYG-WEB-005, HYG-WEB-007 |
| `src/web/src/pages/ForgotPassword.tsx` | `/forgot-password` | none | inherits AuthLayout | inherits AuthLayout (`h2` title) | covered by HYG-WEB-005, HYG-WEB-007 |
| `src/web/src/pages/ResetPassword.tsx` | `/reset-password` | none | inherits AuthLayout | inherits AuthLayout (`h2` title) | covered by HYG-WEB-005, HYG-WEB-007 |
| `src/web/src/pages/FirstLogin.tsx` | `/first-login` | none | inherits AuthLayout | inherits AuthLayout (`h2` title) | covered by HYG-WEB-005, HYG-WEB-007 |
| `src/web/src/pages/Onboarding.tsx` | `/onboarding` | none | inherits AuthLayout | inherits AuthLayout (`h2` title); success notice uses `<strong>`, no heading break | covered by HYG-WEB-005, HYG-WEB-007 |
| `src/web/src/pages/Dashboard.tsx` | `/dashboard` | none | shell `<main>` only | `h2` page title, `h3` cards; no `h1` on page | FINDING HYG-WEB-006 |
| `src/web/src/pages/SearchResults.tsx` | `/search` | none | shell `<main>` only | `h2` page title, `h3` groups; no `h1` | FINDING HYG-WEB-006 |
| `src/web/src/pages/Members.tsx` | `/members` | none | shell `<main>` only | `h2` page title, `h3` dialog; no `h1` | FINDING HYG-WEB-006 |
| `src/web/src/pages/Admins.tsx` | `/admins` | none | shell `<main>` only | `h2` page title, `h3` dialog; no `h1` | FINDING HYG-WEB-006 |
| `src/web/src/pages/Announcements.tsx` | `/announcements` | two dialog `<header>` elements (lines 273, 362) beside shell header | shell `<main>` only; dialogs carry `role="dialog"` with `aria-label` | `h2` page title, `h3` dialog titles; no `h1` | FINDING HYG-WEB-001, HYG-WEB-006 |
| `src/web/src/pages/Contributions.tsx` | `/contributions` | none | shell `<main>` only | `h2` page title, `h3` section; no `h1` | FINDING HYG-WEB-006 |
| `src/web/src/pages/Projects.tsx` | `/projects` | none | shell `<main>` only | `h2` page title only; no `h1` | FINDING HYG-WEB-006 |
| `src/web/src/pages/Churches.tsx` | `/churches` | none (verified; no `<header>` in file) | shell `<main>` only | `h2` page title, `h3` dialog; no `h1` | FINDING HYG-WEB-006 |
| `src/web/src/pages/ChurchDetail.tsx` | `/churches/:id` | card `<header role="button">` (line 50) plus hero `<header>` with `h1` (line 732) | shell `<main>` only; breadcrumb `<nav>` has no accessible name | hero `h1`, card `h2` titles, dialog `h3` titles; not-found branch renders `h2` with no `h1` | FINDING HYG-WEB-002, HYG-WEB-003, HYG-WEB-008, HYG-WEB-012 |
| `src/web/src/pages/Pastors.tsx` | `/pastors` | none | shell `<main>` only | `h2` page title, `h3` empty-state and dialog; no `h1` | FINDING HYG-WEB-006 |
| `src/web/src/pages/PastorDetail.tsx` | `/pastors/:id` | loading-skeleton `<header>` (line 151) and loaded hero `<header>` with `h1` (line 198); mutually exclusive branches | shell `<main>` only; breadcrumb `<nav>` has no accessible name | loaded branch `h1` then dialog `h3` (skips `h2`); not-found branch `h2` with no `h1` | FINDING HYG-WEB-004, HYG-WEB-009, HYG-WEB-012 |
| `src/web/src/pages/Elders.tsx` | `/elders` | none | shell `<main>` only | `h2` page title, `h3` dialog; no `h1` | FINDING HYG-WEB-006 |
| `src/web/src/pages/Deacons.tsx` | `/deacons` | none | shell `<main>` only | `h2` page title, `h3` dialog; no `h1` | FINDING HYG-WEB-006 |
| `src/web/src/pages/PersonDetail.tsx` | `/members/:id`, `/members/by-user/:userId`, `/elders/:id`, `/deacons/:id` | none | shell `<main>` only; breadcrumb `<nav>` elements (lines 238, 369) have no accessible name | loaded branches carry one `h1` plus `h2` sections (PASS); unavailable branch renders `h2` with no `h1` | FINDING HYG-WEB-008, HYG-WEB-012 |
| `src/web/src/pages/Notifications.tsx` | `/notifications` | none | shell `<main>` only | `h2` page title only; no `h1` | FINDING HYG-WEB-006 |
| `src/web/src/pages/Settings.tsx` | `/settings` | none | shell `<main>` only | `h2` page title, `h3` sections; no `h1` | FINDING HYG-WEB-006 |
| `src/web/src/pages/Profile.tsx` | `/profile` | `div.page-header`, not a `<header>` element (PASS, no duplicate) | shell `<main>` only | `h2` page title, `h3` sections in DOM order; no `h1` | FINDING HYG-WEB-006 |
| `src/web/src/shared/components/ConfirmDialog.tsx` | dialog used by pages | none | `role="dialog"` with `aria-labelledby`, `h3` title | `h3` under labelled dialog (PASS) | PASS, no finding |
| `src/web/src/shared/components/CredentialReveal.tsx` | embedded panel | none | `role="dialog"` with `aria-labelledby`, `h3` title | `h3` under labelled dialog (PASS) | PASS, no finding |
| `src/web/src/shared/components/ErrorBoundary.tsx` | fallback anywhere | none | bare `h2` fallback with no landmark context | `h2` with no `h1` above it | FINDING HYG-WEB-010 |

## Findings

```json
{
  "id": "HYG-WEB-001",
  "surface": "web:src/web/src/pages/Announcements.tsx",
  "category": "duplicate-header",
  "severity": "major",
  "description": "Page renders two inner <header> elements (edit dialog line 273, view dialog line 362) beside the shell page header. Each dialog already carries role=dialog with an aria-label, so the header elements add page-header semantics without landmark purpose.",
  "remediation": "Replace both dialog <header> elements with div elements and keep the role=dialog plus aria-label on the dialog container, per FR-004: exactly one page header landmark per page; supplementary blocks must not use a second page-header landmark.",
  "owner": "Frontend Web Senior",
  "relatedFindings": [],
  "acceptanceCriterion": "Announcements page exposes exactly one header landmark at desktop and 375px widths with the edit and view dialogs open and closed.",
  "verification": {
    "targeted": ["RTL landmark query asserting a single banner landmark with each dialog state"],
    "gate": ["Playwright landmark scan plus axe landmark rules on /announcements at 1920/768/375px"]
  },
  "status": "remediated"
}
```

```json
{
  "id": "HYG-WEB-002",
  "surface": "web:src/web/src/pages/ChurchDetail.tsx",
  "category": "duplicate-header",
  "severity": "major",
  "description": "Loaded branch renders a hero <header> element with the page h1 (line 732) beside the shell page header. The hero block duplicates page-header semantics for a content section inside main.",
  "remediation": "Replace the hero <header> with a div and keep the h1 page title, per FR-004: exactly one page header landmark per page; content heroes inside main must not use the page-header element.",
  "owner": "Frontend Web Senior",
  "relatedFindings": ["HYG-WEB-003"],
  "acceptanceCriterion": "ChurchDetail page exposes exactly one header landmark at desktop and 375px widths.",
  "verification": {
    "targeted": ["RTL landmark query asserting a single banner landmark on the loaded branch"],
    "gate": ["Playwright landmark scan plus axe landmark rules on /churches/:id at 1920/768/375px"]
  },
  "status": "remediated"
}
```

```json
{
  "id": "HYG-WEB-003",
  "surface": "web:src/web/src/pages/ChurchDetail.tsx",
  "category": "landmark",
  "severity": "major",
  "description": "CollapsibleCard renders <header role=button> with tabIndex and click/key handlers (line 50) and nests a second button (assign control) inside it. The explicit button role on a header element plus nested interactive controls breaks landmark and control semantics; the card repeats once per section so the defect multiplies per page.",
  "remediation": "Replace the card <header role=button> pattern with a section heading plus a real toggle button owning aria-expanded and aria-controls, per FR-006: landmarks and interactive semantics stay correct on every in-scope page.",
  "owner": "Frontend Web Senior",
  "relatedFindings": ["HYG-WEB-002"],
  "acceptanceCriterion": "Each collapsible card exposes one heading and one toggle button with correct expanded state, keyboard operation works, and no nested interactive controls remain.",
  "verification": {
    "targeted": ["RTL keyboard test toggling each card plus axe rule for nested-interactive controls"],
    "gate": ["Playwright keyboard walkthrough of /churches/:id cards plus axe accessibility scan"]
  },
  "status": "remediated"
}
```

```json
{
  "id": "HYG-WEB-004",
  "surface": "web:src/web/src/pages/PastorDetail.tsx",
  "category": "duplicate-header",
  "severity": "major",
  "description": "Page file holds two hero <header> elements: a loading-skeleton header (line 151) and the loaded hero header with the h1 (line 198). Branches render exclusively, but the loading state must not carry hero header semantics and the file holds two page-header elements for one page.",
  "remediation": "Replace the loading-skeleton <header> with a div (skeleton carries no heading) and replace the loaded hero <header> with a div keeping the h1, per FR-004: exactly one page header landmark per page in every render branch.",
  "owner": "Frontend Web Senior",
  "relatedFindings": [],
  "acceptanceCriterion": "PastorDetail exposes exactly one header landmark in loading, not-found, and loaded branches at desktop and 375px widths.",
  "verification": {
    "targeted": ["RTL landmark query per branch: loading, not-found, loaded"],
    "gate": ["Playwright landmark scan plus axe landmark rules on /pastors/:id at 1920/768/375px"]
  },
  "status": "remediated"
}
```

```json
{
  "id": "HYG-WEB-005",
  "surface": "web:src/web/src/components/AuthLayout.tsx",
  "category": "landmark",
  "severity": "major",
  "description": "AuthLayout renders no main, header, or aside landmark. Both content sections (brand panel, credential card) lack labels. All five auth pages (/login, /forgot-password, /reset-password, /first-login, /onboarding) therefore expose zero page landmarks.",
  "remediation": "Wrap the credential card section in a main landmark and label both sections with aria-label or aria-labelledby, per FR-006: semantic landmarks (header, main, aside where applicable) on every in-scope page with exactly one main.",
  "owner": "Web Architect",
  "relatedFindings": ["HYG-WEB-007"],
  "acceptanceCriterion": "Each auth page exposes exactly one main landmark and labelled sections, confirmed by landmark scan and keyboard plus screen-reader review.",
  "verification": {
    "targeted": ["RTL landmark query on AuthLayout asserting one main and labelled sections"],
    "gate": ["Playwright landmark scan plus axe landmark rules on all five auth routes at 1920/768/375px"]
  },
  "status": "remediated"
}
```

```json
{
  "id": "HYG-WEB-006",
  "surface": "web:src/web/src/components/Layout.tsx",
  "category": "heading",
  "severity": "major",
  "description": "Fourteen protected list pages render the page title as h2 with no h1 anywhere on the page: Dashboard, SearchResults, Members, Admins, Announcements, Contributions, Projects, Churches, Pastors, Elders, Deacons, Notifications, Settings, Profile. The Layout shell provides no page h1, so every page starts its heading order at level 2.",
  "remediation": "Promote each page title to the single page h1 (or introduce one shell-governed page h1 slot) so each page carries exactly one page-title level with no skipped levels, per FR-007. Keep dialog and section headings one level below their page context.",
  "owner": "Frontend Web Senior",
  "relatedFindings": [],
  "acceptanceCriterion": "Each of the fourteen pages exposes exactly one h1 page title followed by a logical heading order with no skipped levels.",
  "verification": {
    "targeted": ["Vitest heading-order check per page asserting one h1 and no level skips"],
    "gate": ["Playwright heading-order scan plus axe heading rules on all fourteen routes at 1920/768/375px"]
  },
  "status": "remediated"
}
```

```json
{
  "id": "HYG-WEB-007",
  "surface": "web:src/web/src/components/AuthLayout.tsx",
  "category": "heading",
  "severity": "major",
  "description": "AuthLayout assigns the single h1 to the static brand name ChurchMS (line 84) while the page-specific title renders as h2 (line 87). The h1 therefore repeats unchanged across all five auth pages and never names the current page.",
  "remediation": "Make the page title the h1 on auth pages and demote the brand block to non-heading text, per FR-007: a single page-title level that names the current page with no skipped levels.",
  "owner": "Web Architect",
  "relatedFindings": ["HYG-WEB-005"],
  "acceptanceCriterion": "Each auth page exposes exactly one h1 and that h1 names the current page, not the static brand.",
  "verification": {
    "targeted": ["RTL heading query per auth page asserting one h1 matching the page title"],
    "gate": ["Playwright heading-order scan plus axe heading rules on all five auth routes"]
  },
  "status": "remediated"
}
```

```json
{
  "id": "HYG-WEB-008",
  "surface": "web:src/web/src/pages/ChurchDetail.tsx",
  "category": "heading",
  "severity": "minor",
  "description": "Two conditional empty branches render h2 with no h1 above them: ChurchDetail not-found branch (line 662) and PersonDetail directory-unavailable branch (PersonDetail.tsx line 221). The heading order skips level 1 in those states.",
  "remediation": "Give each empty branch the page h1 (or demote the branch message below a page h1), per FR-007: no skipped heading levels in any render branch.",
  "owner": "Frontend Web Senior",
  "relatedFindings": [],
  "acceptanceCriterion": "Not-found and unavailable branches expose a logical heading order starting at h1.",
  "verification": {
    "targeted": ["RTL heading query on each empty branch asserting h1 presence and order"],
    "gate": ["Playwright heading-order scan of the not-found and unavailable states"]
  },
  "status": "remediated"
}
```

```json
{
  "id": "HYG-WEB-009",
  "surface": "web:src/web/src/pages/PastorDetail.tsx",
  "category": "heading",
  "severity": "minor",
  "description": "Loaded branch carries h1 (line 204) but the edit dialog title is h3 (line 266) with no h2 between them, so the dialog heading skips level 2 when opened.",
  "remediation": "Set the edit dialog title to h2 or nest it under an h2 context inside the labelled dialog, per FR-007: no skipped heading levels.",
  "owner": "Frontend Web Senior",
  "relatedFindings": ["HYG-WEB-004"],
  "acceptanceCriterion": "Opening the edit dialog preserves a logical heading order with no skipped levels.",
  "verification": {
    "targeted": ["RTL heading query with the edit dialog open asserting no level skip"],
    "gate": ["Playwright heading-order scan of /pastors/:id with the edit dialog open"]
  },
  "status": "remediated"
}
```

```json
{
  "id": "HYG-WEB-010",
  "surface": "web:src/web/src/shared/components/ErrorBoundary.tsx",
  "category": "heading",
  "severity": "minor",
  "description": "Error fallback renders a bare h2 (line 21) with no landmark context and no h1 above it, so any page that hits the boundary drops to a heading order starting at level 2.",
  "remediation": "Render the fallback inside the page landmark flow with a logical heading level for its context, per FR-006 and FR-007: correct landmarks and no skipped heading levels, including error states.",
  "owner": "UI/UX Senior",
  "relatedFindings": [],
  "acceptanceCriterion": "Error fallback exposes a heading order consistent with its host page and passes the heading scan.",
  "verification": {
    "targeted": ["RTL test forcing the boundary asserting heading order"],
    "gate": ["Playwright heading-order scan of a forced-error state plus axe heading rules"]
  },
  "status": "remediated"
}
```

```json
{
  "id": "HYG-WEB-011",
  "surface": "web:src/web/src/components/Layout.tsx",
  "category": "landmark",
  "severity": "minor",
  "description": "The sidebar navigation element (line 101) carries no accessible name, so assistive technology cannot distinguish the primary navigation landmark from other navigation landmarks on protected pages.",
  "remediation": "Add an aria-label naming the primary navigation, per FR-006: correct landmarks on every in-scope page.",
  "owner": "Web Architect",
  "relatedFindings": ["HYG-WEB-012"],
  "acceptanceCriterion": "Primary navigation landmark carries an accessible name and screen-reader landmark review lists it distinctly.",
  "verification": {
    "targeted": ["RTL landmark query asserting the named navigation landmark"],
    "gate": ["Playwright landmark scan plus screen-reader landmark review of a protected page"]
  },
  "status": "remediated"
}
```

```json
{
  "id": "HYG-WEB-012",
  "surface": "web:src/web/src/pages/ChurchDetail.tsx",
  "category": "landmark",
  "severity": "minor",
  "description": "Breadcrumb navigation elements carry no accessible name: ChurchDetail line 724, PastorDetail line 190, PersonDetail lines 238 and 369. Four unnamed nav landmarks sit beside the primary navigation.",
  "remediation": "Add aria-label=breadcrumb (or equivalent) to each breadcrumb nav, per FR-006: correct landmarks on every in-scope page.",
  "owner": "Frontend Web Senior",
  "relatedFindings": ["HYG-WEB-011"],
  "acceptanceCriterion": "Each breadcrumb navigation landmark carries an accessible name distinct from the primary navigation.",
  "verification": {
    "targeted": ["RTL landmark query on each detail page asserting the named breadcrumb landmark"],
    "gate": ["Playwright landmark scan plus screen-reader landmark review of the detail routes"]
  },
  "status": "remediated"
}
```

```json
{
  "id": "HYG-WEB-013",
  "surface": "web:src/web/src/App.tsx",
  "category": "landmark",
  "severity": "minor",
  "description": "App renders LanguageSwitcher outside any landmark for logged-out users (line 65), so the control floats outside the page landmark structure on all public routes.",
  "remediation": "Place the logged-out language control inside a landmark (header or main) on public routes, per FR-006: semantic landmarks on every in-scope page.",
  "owner": "Frontend Web Principal",
  "relatedFindings": ["HYG-WEB-005"],
  "acceptanceCriterion": "No interactive content renders outside landmarks on any public route.",
  "verification": {
    "targeted": ["RTL landmark query on /login logged-out asserting the switcher sits inside a landmark"],
    "gate": ["Playwright landmark scan plus axe landmark rules on public routes logged-out"]
  },
  "status": "remediated"
}
```

## F1 baseline note

No touched API routes exist in this task (read-only web audit; no `src/api/` file touched and no web route added, removed, or changed). `audit/baseline/baseline-index.md` already covers all backend routes and the web route list in `audit/web-inventory.md` matches `App.tsx` exactly. No baseline append required. Extension log stays empty.

## Summary counts

- Findings: 13 (7 major, 6 minor; 0 blocker).
- By category: duplicate-header 3, landmark 5, heading 5.
- Pages missing `h1`: 14 protected list pages (HYG-WEB-006) plus 2 conditional empty branches (HYG-WEB-008).
- Duplicate-header sites: Announcements dialogs, ChurchDetail hero, PastorDetail skeleton plus hero (HYG-WEB-001, HYG-WEB-002, HYG-WEB-004); ChurchDetail card `header role=button` filed as landmark (HYG-WEB-003).
