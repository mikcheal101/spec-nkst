# Research: Web UI Polish Remediation

**Feature**: `017-web-ui-polish-remediation` | **Date**: 2026-12-07

All technical unknowns were resolved during `/speckit.clarify` (5/5 questions answered). No open NEEDS CLARIFICATION items remain. Findings below consolidate the decisions with rationale and alternatives.

## R-01: Primary button token model

- **Decision**: Keep the existing token pipeline (`bg-accent` / `text-on-accent` / `hover:bg-accent-hover` / `active:bg-accent-strong` in `src/web/src/shared/ui/primitives.ts` and page-level equivalents) and enforce white `#FFFFFF` foreground (`text-on-accent` mapped to white, icons inherit `currentColor`) across default, hover, focus-visible, and disabled states. Disabled = same solid fill + white text at reduced opacity (`disabled:opacity-55` already in use) + `not-allowed` cursor. Fix the legacy `.btn-primary` pagination path (e.g., `Churches.tsx`, `Members.tsx`) that omits the accent utilities so it resolves to the same token.
- **Rationale**: Smallest change that satisfies the white-foreground rule everywhere; reuses the established utility chain already present in `Pastors.tsx`/`Deacons.tsx`/`ConfirmDialog.tsx`/`Admins.tsx`; opacity-based disabled state is already the codebase convention (`disabled:opacity-55`).
- **Alternatives considered**: Neutral-gray disabled fill (rejected — breaks brand continuity and needs a second token); outlined disabled style (rejected — reads as secondary action, confuses hierarchy).

## R-02: /members mobile adaptation pattern

- **Decision**: Stacked cards on mobile (<768px), data table on tablet/desktop (per clarify Q1, Option B).
- **Rationale**: Cards give the calmest scan, largest touch targets, and a clean zero-overflow guarantee at 375px; keeps the desktop table balanced-column work intact.
- **Alternatives considered**: Horizontal scroll container (rejected — hides columns, hurts lookup time SC-004); in-table vertical stacking (rejected — cramped, inconsistent with card idiom used elsewhere).

## R-03: /admins create/invite pattern

- **Decision**: Dedicated modal dialog with descriptive title, subtitle, and explicit cancel (per clarify Q2, Option B), reusing existing dialog conventions (`ConfirmDialog` patterns, focus management already tested).
- **Rationale**: Matches codebase dialog conventions, keeps focus-trap behavior simple, fastest to verify with Playwright; subtitle copy distinguishes inviting/creating an account from managing the directory.
- **Alternatives considered**: Inline header CTA + helper text (rejected — still ambiguous at a glance); side drawer with steps (rejected — heavier than the single provisioning action warrants).

## R-04: Password grid breakpoint

- **Decision**: Two inputs per row at ≥768px, one per row below 768px (per clarify Q3, Option B).
- **Rationale**: Aligns with the spec's tablet/mobile split; guarantees two-per-row on tablets and single-column on all phones; makes Playwright viewport assertions deterministic.
- **Alternatives considered**: 640px switch (rejected — large phones keep cramped two-column); 1024px switch (rejected — tablets lose the intended two-column rhythm).

## R-05: Disabled-button legibility treatment

- **Decision**: Solid brand fill + white text at reduced opacity + `not-allowed` cursor (per clarify Q4, Option A).
- **Rationale**: Preserves the white-foreground rule in every state with minimal visual change; remains recognizably disabled via opacity + cursor + `aria-disabled`/disabled semantics.
- **Alternatives considered**: Gray fill (rejected per R-01); outline style (rejected per R-01).

## R-06: Snapshot vs scan verification scope

- **Decision**: Visual-regression snapshots for the five remediated screens only; automated locale/key-leak + contrast scans across every routed page × 3 viewports × all bundled locales (per clarify Q5, Option B).
- **Rationale**: Matches Constitution VII (snapshots limited to critical workflows/key states); full-page snapshots everywhere would bloat artifacts and turn decorative diffs into release blockers.
- **Alternatives considered**: Snapshots for five screens only without full scans (rejected — leaves US-6 audit unverified); full snapshots everywhere (rejected — artifact bloat, brittle).

## R-07: i18n key-leak detection method

- **Decision**: Two-layer check — (1) static scan of locale bundles (`src/web/src/shared/i18n/*.json`) for missing keys referenced by touched pages (`profile.account.*`, `onboarding.fields.*`), with fallback to translated English text never the raw key; (2) Playwright DOM scan asserting no dotted-key pattern (e.g., `/[a-z]+\.[a-z]+\.[a-zA-Z]+/`) is visible on any routed page in any bundled locale (`en/es/fr/ha/ig/tiv/yo`). Existing `locales.test.ts` extended.
- **Rationale**: Static scan catches missing translations at build time; DOM scan catches runtime fallback leaks the user actually sees (Profile tests currently assert raw keys, proving the leak path).
- **Alternatives considered**: Static-only (rejected — misses runtime fallback rendering); DOM-only (rejected — slower feedback than bundle-time check).

## R-08: No-data-model / no-contract-change confirmation

- **Decision**: No `data-model.md` entity mutations, no API/event/schema contracts, no migrations. The "data model" for this feature is UI-state only (surface tokens, screen units, verification evidence — see `data-model.md`). Contracts are UI/visual contracts, not wire contracts (see `contracts/`).
- **Rationale**: Spec FR-015 and Constitution II require zero backend-visible behavior change; confirms plan creates no expand/contract or versioning obligation.
- **Alternatives considered**: None — any wire change would violate the visual-only scope gate.
