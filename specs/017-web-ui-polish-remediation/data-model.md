# Data Model: Web UI Polish Remediation

**Feature**: `017-web-ui-polish-remediation` | **Date**: 2026-12-07

> No persistent-domain changes. No new tables, columns, migrations, API DTOs, events, or protobufs. Entities below are UI-state concepts only, carried over from the spec's Key Entities with validation rules for implementation and test design.

## Entity 1: Surface Design Token

Named visual decision applied consistently from `src/web/src/shared/ui/primitives.ts` and theme CSS.

| Attribute | Type | Validation |
|-----------|------|------------|
| variant | enum: `primary` \| `outline` \| `danger` \| `pagination-active` | MUST cover all primary/blue variants incl. legacy `.btn-primary` path |
| fill | token `bg-accent` (+ `hover:bg-accent-hover`, `active:bg-accent-strong`) | Solid brand fill in every state |
| foreground | `#FFFFFF` (`text-on-accent`), icons inherit `currentColor` | White text/icons; WCAG 2.1 AA vs fill |
| disabled treatment | solid fill + white text + reduced opacity + `not-allowed` cursor | Recognizably disabled AND legible; never blue-on-blue |
| focus ring | `focus-visible:ring-2 ring-accent ring-offset-2` | Visible in keyboard-focus state; forced-colors safe |
| states covered | default / hover / focus-visible / disabled / loading | Each state independently verified |

Relationships: consumed by every Screen Remediation Unit; verified by Verification Evidence (contrast checks).

State transitions: `enabled ↔ disabled` (opacity + cursor change only, fill/foreground constant); `idle → loading` (spinner inherits foreground color, label preserved).

## Entity 2: Screen Remediation Unit

One routed page or tab under remediation.

| Attribute | Type | Validation |
|-----------|------|------------|
| route | string (e.g., `/profile`, `/members`, `/admins`, `/churches/:id`) | MUST be an existing route; no route added/removed/renamed |
| defect classes | subset of {raw-i18n-key, button-contrast, cramped-label-value, half-width-table, overcrowded-list} | Each found instance recorded; each fixed instance re-verified |
| layout contract | reference to `contracts/*.md` | MUST satisfy its contract's acceptance checks |
| viewport coverage | 1920px / 768px / 375px (+200% zoom spot) | Zero horizontal overflow, zero clipped controls at each |
| locale coverage | all bundles in `src/web/src/shared/i18n/` | Zero visible raw keys in each locale |
| hooks preserved | `data-testid` + layout hook inventory per screen | Byte-identical hook set before/after (diff-checked) |

Per-unit layout rules:
- **Profile/password**: account section shows profile-appropriate content only; password group = exactly {Current Password, New Password, Confirm New Password, Step-up confirmation}; grid 2-per-row ≥768px, 1-per-row <768px; lock/shield icons aligned; validation errors never collapse the grid.
- **Church detail**: parent/identity metadata = distinct label-value units with gap separation; tables full container width, balanced columns, aligned headers/cells, empty + loading states in same frame.
- **Members**: generous row padding, primary-name typographic hierarchy, structured filter/action toolbar; table ≥768px, stacked cards <768px.
- **Admins**: members-standard spacing/hierarchy/toolbar; CTA opens dedicated modal dialog (title + subtitle + body + explicit cancel).
- **Remaining pages**: shared bar (FR-014) via audit unit.

## Entity 3: Verification Evidence

Automated check result proving the bar.

| Attribute | Type | Validation |
|-----------|------|------------|
| check type | enum: `visual-snapshot` \| `layout` \| `contrast` \| `locale-scan` \| `responsive` | Snapshots only for 5 remediated screens; scans for all pages |
| scope | screens × viewports × locales matrix | 5 screens × 4 browsers × 3 viewports for snapshots; all pages × 3 viewports × all locales for scans |
| result | pass/fail + artifact path | Artifacts retained (Playwright HTML/JUnit, screenshots, scan logs); failures block merge |
| regression guard | zero-diff on routes/workflows/API/`data-testid` | Existing journey suites green (no regressions per SC-007) |

Volume/scale notes: route inventory ≈ 20 pages; bundled locales = 7 (`en/es/fr/ha/ig/tiv/yo`); browsers = Chromium/Firefox/WebKit/Edge. No production data volume implications (presentation-only).
