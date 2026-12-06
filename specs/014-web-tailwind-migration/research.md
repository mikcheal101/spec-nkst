# Phase 0 Research: Web UI Styling System Migration

**Feature**: `014-web-tailwind-migration`
**Date**: 2026-12-05
**Input**: [spec.md](./spec.md), [plan.md](./plan.md)

All `NEEDS CLARIFICATION` items from the Technical Context are resolved below. Each entry
records the decision, rationale, and what was rejected.

---

## R1. Styling engine and version

**Decision**: Tailwind CSS v4 with the official `@tailwindcss/vite` plugin, configured
CSS-first (no `tailwind.config.js`). Version pinned to the exact `4.x` release used.

**Rationale**: The constitution mandates Tailwind for `src/web/`. v4 is the current major,
integrates as a native Vite plugin (no PostCSS chain), generates a single importable
stylesheet, and exposes `@theme` custom properties that map cleanly onto the palette the
design references require. Its documented browser baseline (Chrome 111+, Safari 16.4+,
Firefox 128+) matches the spec's "latest four browsers" constraint. Vite 6.3 and the
existing build need no other change.

**Alternatives considered**
- *Tailwind v3.4*: requires PostCSS + JS config and a broader legacy baseline; no benefit
  for this project, and would add config surface the repo does not need.
- *CSS Modules per component*: keeps per-file CSS but does not satisfy the mandated stack
  and retains the class-name sprawl the migration exists to remove.
- *vanilla-extract / CSS-in-JS*: adds a runtime or build-time dependency beyond the single
  approved styling system; rejected by SC-010 and the dependency-governance principle.

---

## R2. Design-token architecture

**Decision**: One `@theme` block in `src/styles/theme.css` defines raw scales and semantic
aliases as CSS custom properties; components consume the semantic aliases only (for
example `--color-surface`, `--color-accent`, `--color-nav`, `--color-border`,
`--color-text-muted`, `--radius-card`, `--shadow-card`). The legacy `--color-primary`
family in `src/index.css` is replaced, not duplicated.

**Rationale**: FR-006/FR-010 require a deep navy navigation surface, cyan accent, light
content background, card surfaces, and status colors. A semantic layer means a future
brand adjustment edits one file, and it prevents the current failure mode where the same
visual role is expressed by several near-duplicate hex values. Tailwind's `@theme` makes
each token usable both as a utility and as raw CSS.

**Values are derived from the references** and captured in
[`contracts/design-tokens.md`](./contracts/design-tokens.md); no invented palette.

**Alternatives considered**
- *Utilities with literal hex values in markup*: fastest to write, but guarantees drift and
  makes SC-011's consistency audit impossible to pass.
- *Keeping the existing CSS variables untouched*: they encode the old brand (brick red),
  which contradicts the reference direction.

---

## R3. Class composition and variants

**Decision**: Add a ~15-line local `cx(...)` helper in `src/shared/ui/cx.ts`. Each primitive
(button, field, card, badge, table) owns a small variant map expressed as Tailwind class
strings. No `clsx`, `tailwind-merge`, `class-variance-authority`, or component library.

**Rationale**: Conditional classes are needed in ~70 components; a local helper avoids a
new runtime dependency (SC-010) while keeping markup readable. Per-primitive variant maps
make SC-011 auditable: one place per visual role.

**Alternatives considered**
- *`clsx` + `tailwind-merge`*: better ergonomics, but adds two runtime packages solely for
  string handling; rejected under dependency governance.
- *Inline template literals everywhere*: produces duplicated variant logic and defeats the
  consistency requirement.

---

## R4. Test-hook preservation strategy

**Decision**: Preserve the legacy semantic class names that tests and E2E locators use as
**unstyled hook classes** on the same elements, while styling with Tailwind utilities.
The canonical list is `contracts/test-hooks.md`. New elements use `data-testid`; no new
class-based selectors may be introduced.

Hooks verified in the current suite include: `.mf-input`, `.mf-dialog`, `.mf-header`,
`.mf-footer`, `.church-card`, `.stat-card`, `.stat-card-label`, `.stat-card-value`,
`.stat-card-unavailable`, `.auth-form`, `.spinner`, `.alert-error`.

**Rationale**: 164 unit assertions and multiple Playwright locators (including the
`page.locator('.mf-input')` screenshot mask) depend on these names. Renaming them would
force a large, risk-carrying test rewrite in a purely presentational change and would make
it harder to prove behavior parity (FR-002, FR-021).

**Alternatives considered**
- *Rename everything to `data-testid`*: cleaner long term, but a large simultaneous edit
  across specs and components; deferred to a separate cleanup.
- *Leave hooks in `App.css`*: keeps styling tied to the file being deleted; rejected.

---

## R5. Inline-style policy

**Decision**: Static inline styles move to utilities. Inline `style` stays only for values
computed at runtime: measured widths/heights, progress percentages, skeleton geometry,
dynamic grid templates, and third-party integration props (`toastOptions.style`).

**Rationale**: 444 `style={{...}}` occurrences exist today. A blanket removal would break
dynamic layout; leaving static styles would create a second styling system and undermine
FR-030. The rule is enforceable in review and documented in `contracts/design-tokens.md`.

**Alternatives considered**
- *Convert all inline styles*: not feasible for computed values and would add risk without
  visual benefit.
- *Keep all inline styles*: contradicts the migration goal.

---

## R6. Visual regression and baseline regeneration

**Decision**: Capture pre-migration screenshots first (all 27 route entries × 3 widths). Convert.
Then regenerate the 48 existing Playwright baselines (4 scenarios × 3 viewports ×
4 browser projects) in a dedicated, reviewed step, plus approved baselines for the
critical journeys the spec names (sign-in, shell, dashboard, management, settings).

**Rationale**: Every baseline legitimately changes, so they cannot act as regression
evidence during conversion. Pre-capture + post-capture comparison shows *what* changed and
supports FR-013's correction record and SC-007. Default Playwright tolerances are retained;
no masks are removed without a replacement hook.

**Alternatives considered**
- *Delete snapshots and rely on axe/behavior tests*: loses layout regression coverage.
- *Run `--update-snapshots` incrementally per component*: produces unreviewable churn and
  hides accidental regressions inside intentional ones.

---

## R7. Overlay and third-party theming

**Decision**: Keep SweetAlert2 and react-hot-toast. Theme SweetAlert through its
`customClass`/`buttonsStyling` options and a single scoped override stylesheet authored
with Tailwind; theme toasts through `toastOptions` (surface, text, accent, radius). No
global `!important` overrides.

**Rationale**: FR-017 requires behavior preservation with reference visual language. Both
libraries inject their own styles and inline styles; a documented, narrow integration point
avoids fighting them. Existing `.swal*` rules in `App.css` are replaced by this layer.

**Alternatives considered**
- *Replace with a custom dialog/toast implementation*: changes behavior and accessibility
  that is already tested; out of scope.
- *Leave library defaults*: visually inconsistent with the new design (fails SC-011).

**Open integration check**: SweetAlert's focus trap and z-index must be verified above the
mobile navigation overlay and the ConfirmDialog layer; covered by an E2E stacking scenario.

---

## R8. Content-Security-Policy compatibility

**Decision**: Do not change `index.html`. Ship one built CSS file. Do not add any external
style origin.

**Rationale**: `style-src 'self' 'unsafe-inline'` already permits the built stylesheet and
React inline styles. Tailwind v4 emits `@property` declarations and standard CSS; neither
requires a CSP relaxation. FR-024 makes weakening the policy a failure.

**Verification**: inspect the production `dist/` for injected `<style>` tags and confirm a
single hashed CSS asset; add this to `quickstart.md`.

---

## R9. Payload measurement

**Decision**: Measure the production build's CSS assets (raw and gzip) before and after,
including every stylesheet emitted by the build. Current baseline is recorded in
`quickstart.md` before the first conversion commit; SC-004's ≥50% reduction is computed on
gzip bytes of all emitted CSS.

**Rationale**: "Presentation payload" must be unambiguous to be auditable. Raw bytes flatter
the result for verbose output; gzip reflects transfer. Recording both prevents disputes.

**Alternatives considered**
- *Bundle size of JS*: irrelevant; styling does not change JS meaningfully.
- *Uncompressed only*: overstates improvement and is not what users download.

---

## R10. Focus, motion, and responsive rules

**Decision**: One base-layer `:focus-visible` rule (3px accent ring, 2px offset) replaces
the current global `!important` outline block. `prefers-reduced-motion` disables
transitions/animations in the same base layer. Responsive breakpoints are expressed with
Tailwind's default scale, chosen so the existing 480 / 767 / 768–1024 behaviors are
preserved at 375 / 768 / 1920.

**Rationale**: The current `!important` focus rule exists because Bootstrap suppresses
outlines; once Bootstrap is gone, a single well-scoped rule preserves the accessibility
guarantee (FR-018) without specificity fights. FR-016 requires the three tested widths to
keep their behavior; the exact media-query numbers are an implementation detail as long as
behavior at the tested widths is identical.

**Verification**: keyboard-only walkthrough plus existing axe checks; a component test
asserts the focus-visible utility is present on interactive primitives.

---

## R11. Removal proof for the legacy layer

**Decision**: Add a deterministic check (Vitest test or a small script wired into `test`)
that fails if `bootstrap` appears in `package.json` dependencies, if `App.css`/old
`index.css` is imported anywhere, or if a built CSS asset contains known Bootstrap
fingerprints (for example `.btn-primary` rule definitions).

**Rationale**: FR-030 says no route may depend on leftover legacy styles. A grep-level gate
is cheap, exact, and cannot be bypassed by forgetting to delete one import.

**Alternatives considered**
- *Manual review only*: unverifiable and repeat-offends.
- *Visual inspection*: does not prove absence.

---

## R12. Coverage and test-integrity approach

**Decision**: Keep the existing 95% thresholds and per-file entries. New files
(`src/styles/**` excluded as CSS; `src/shared/ui/cx.ts` included) join the coverage set.
Class-based assertions are converted to role/testid/hook assertions, never deleted.
Targeted Vitest + targeted Playwright runs follow each converted surface.

**Rationale**: Constitution IV/X require exact, executed evidence. Because the conversion
touches nearly every rendered component, coverage will naturally rise; the risk is
weakening assertions to make the suite pass, which is explicitly prohibited.

**Alternatives considered**
- *Snapshot-test whole pages*: broad but low-signal, and brittle against the intentional
  visual change.
