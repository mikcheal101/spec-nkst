# Usability & Accessibility Pass (U5 / SC-009 / SC-014)

**Date**: 2026-12-05
**Method**: an automated keyboard/zoom/focus/target/status pass against the production Docker
build (`evidence/tools/usability-pass.mjs`), axe scans across four browsers, and code-level
verification. The human walkthrough protocol is defined in `spec.md` and is not claimed as
executed.

## Protocol (from `spec.md` Review Protocol)

- **Participants**: 5 per journey, existing church administrators representing the roles that
  use the screen.
- **Journeys**: sign-in; dashboard; member creation; member management (filter → paginate →
  detail → dialog → validation error → success).
- **Conditions**: same scripted tasks on the pre-migration build and the new build, at 1920px
  and 375px, think-aloud, no coaching.
- **Pass thresholds**: median completion time ≤ baseline median; zero new task errors; no
  increase in mis-clicks on primary actions.
- **Recording**: per-participant timings and errors in this file (template below).

### Walkthrough results

| Journey | Participants | Baseline median | New median | New task errors | Mis-clicks on primary actions | Verdict |
|---|---:|---:|---:|---:|---:|---|
| Sign-in | 0 (pending) | — | — | — | — | **Not executed** |
| Dashboard | 0 (pending) | — | — | — | — | **Not executed** |
| Member creation | 0 (pending) | — | — | — | — | **Not executed** |
| Member management | 0 (pending) | — | — | — | — | **Not executed** |

**Owner action required**: recruit the 5 participants and run the script before claiming
SC-009/SC-014. Task T098 records the run. This is a human outcome metric; the agent cannot
fabricate it.

## Automated / code-level checks

**Tool**: `evidence/tools/usability-pass.mjs` (Playwright Chromium against the production
Docker build, 2026-12-05). Raw result: `/tmp/usability-pass.json` (archived below).

| Check | Result | Evidence |
|---|---|---|
| Keyboard-only sign-in | PASS — Tab order reaches Username → Password → Sign In → Forgot Password? → language → profile; Enter on Sign In reaches `/dashboard` | `usability-pass.mjs` step 1 |
| Keyboard focus visibility | PASS — 119 visible/enabled controls across `/login`, `/dashboard`, `/members`, `/settings`, `/profile` each render a non-zero outline or ring after focus (0 failures) | `usability-pass.mjs` step 2 |
| Mobile drawer (keyboard, reduced motion) | PASS — Menu opens the drawer and sets `aria-expanded="true"`; focus moves inside; Escape closes, resets `aria-expanded="false"`, and returns focus to Menu; activating a nav link also dismisses the drawer; reduced-motion transition is ~0.00001 s | `usability-pass.mjs` step 5; `components/Layout.tsx` |
| Target sizes at 375 px | PASS — 0 interactive controls below 24×24 px on `/dashboard`, `/members`, `/settings`, `/profile` | `usability-pass.mjs` step 3 |
| 200% zoom / reflow | PASS — 0 px document overflow on `/login`, `/dashboard`, `/members`, `/settings`, `/profile` at a 960×540 CSS viewport | `usability-pass.mjs` step 4 |
| No color-only status | PASS — all 16 status pills on `/admins` carry their text label (Yes/No/Unavailable/N/A); colour is supplementary | `usability-pass.mjs` step 6 |
| Axe WCAG 2.1 AA | PASS — 28/28 checks across chromium/firefox/webkit/edge (church create confirmation, search, dashboard; three viewports) with zero critical/serious violations | `e2e/church-search-live-sync.accessibility.spec.ts`, `e2e/accessibility-responsive.spec.ts` |
| Reduced motion | `prefers-reduced-motion` overrides in base layer; the drawer transition collapses to ~0 s under the reduced-motion context | `styles/base.css`; `usability-pass.mjs` step 5 |
| Error identification | Inputs use `aria-invalid` + inline message; error border/ring in base layer | `styles/base.css`, form components |

## Findings fixed during the pass

1. **Critical**: language-switcher `<select>` had no accessible name → `aria-label` added.
2. **Serious**: dashboard verse reference failed contrast (4.33:1) → `text-ink-secondary`
   (≥7:1).
3. **Serious (found by this pass)**: programmatic/pointer focus in Firefox/WebKit rendered no
   indicator because the converted base layer styled only `:focus-visible` → restored the
   pre-migration always-visible `:focus` outline for links, buttons, options, and tabbable
   elements (correction 20).
4. **Moderate (found by this pass)**: the mobile drawer left focus on the now-obscured Menu
   control and had no keyboard dismissal → opening moves focus into the drawer, Escape closes
   and restores focus, `aria-expanded` reflects state, and nav activation dismisses it.

All four fixes were verified by re-running their gates (axe 28/28, usability pass 0 failures).

Migration regressions found while re-running the gates after the palette/layout work are
recorded in `corrections.md` entries 22–25 (nav authority gating, roles-panel layout and
AA colour, dialog flex/scroll structure, deterministic permission order). The final combined
screenshot + accessibility run after those fixes is **88/88 passed**; the usability pass was
then re-run against the rebuilt image with 0 focus/target/zoom failures.

## Remaining human steps

- Run the 5-participant walkthroughs (T098) and fill the table above.
- Include keyboard-only and 200% zoom as observed tasks in the same session.
- Attach the task script and any recording consent artifacts to this evidence folder.
