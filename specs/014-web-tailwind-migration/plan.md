# Implementation Plan: Web UI Styling System Migration to Tailwind CSS

**Branch**: `014-web-tailwind-migration` | **Date**: 2026-12-05 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `specs/014-web-tailwind-migration/spec.md`

## Summary

Replace the web application's styling foundation — Bootstrap 4.6.2 plus the 3,005-line
`src/App.css` (343 custom classes) — with Tailwind CSS, and restyle all 27 route entries
(22 routed pages) and 15 shared/layout components to the supplied design references
(`reference/001.jpeg`–`reference/006.jpeg`): navy navigation, cyan
accent, light content surface, card-based composition, pill status badges, and a
split-panel auth layout.

Routing, route guards, data fetching, API calls, form logic, i18n, and test-visible hooks
stay unchanged. The dashboard keeps its current five counters, restyled as KPI cards, with
no chart and no new data request. Known visual inconsistencies are corrected, not
reproduced, and each correction is recorded in `evidence/corrections.md`. The change ships
as one coordinated release with no deferred styling phase and closes constitution
exceptions `CE-011-01` and `CE-013-01`.

Every finding raised by the `/speckit.analyze` review is resolved inside this same release:
dashboard scope (C1), performance evidence (C2), a shared loading primitive (C3),
implementation/detail items I1–I6, UI items U1–U5, accessibility item A1, and process items
P1–P3.

## Technical Context

**Language/Version**: TypeScript 5.8, React 19, Node 20 (build image `node:20-alpine`)

**Primary Dependencies**: Vite 6.3, `@vitejs/plugin-react`, react-router-dom 7,
`@tanstack/react-query` 5, react-i18next 15, react-hot-toast 2, sweetalert2 11.
Removed: `bootstrap` 4.6.2. Added: `tailwindcss` 4.x + `@tailwindcss/vite` (single styling
system; no other runtime styling dependency).

**Storage**: N/A — browser-only change; no persistence, no server state changes

**Testing**: Vitest 4 + React Testing Library (jsdom, `css: true`) with V8 coverage and
95% thresholds; targeted per-file runs during implementation and the full suite as the
completion gate; Playwright 1.60 across `chromium`, `firefox`, `webkit`, `edge` plus
`chromium-tablet` (768px) and `chromium-mobile` (375px) projects; `@axe-core/playwright`
for WCAG 2.1 AA scans

**Target Platform**: Latest Chrome, Firefox, Safari, Edge; viewports 1920 / 768 / 375;
browser zoom to 200%

**Project Type**: Web frontend (single project, `src/web/`)

**Performance Goals**: Dashboard primary content within 2.5 s on simulated fast 3G/4G;
CLS ≤ 0.1; shipped CSS reduced ≥ 50% versus the current combined styling payload

**Constraints**: CSP unchanged (`style-src 'self' 'unsafe-inline'`, no new style origin);
no added/removed/reordered network requests; no API or database changes; WCAG 2.1 AA;
`prefers-reduced-motion` respected; no new runtime dependency beyond Tailwind

**Scale/Scope**: 27 route entries (22 page components), 6 layout/framework components + 9 shared components, 70 non-test
source files, ~1,000 class-name usages, 444 inline-style occurrences, 164 class-based unit
assertions, 48 Playwright visual baselines (4 scenarios × 3 viewports × 4 browsers),
7 locales, 36 `data-testid` hooks

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Principle | Gate | Status |
|---|---|---|
| I. Architecture Boundaries & Stack Integrity | `src/web/` MUST use React + TypeScript + Tailwind CSS | **PASS** — Tailwind is the single styling system; `App.css`, `index.css`, and Bootstrap are removed, so the mandate is satisfied rather than deferred. `CE-011-01` and `CE-013-01` are closed. |
| II. Contract-First Evolution & Backward Compatibility | No breaking API/event/schema change | **PASS** — no API, event, schema, or persistence change. Existing fetch calls and payloads are untouched. |
| III. Zero-Trust Security & RBAC | No weakening of auth, scoping, or secret handling | **PASS** — route guards, permission checks, and credential reveal behavior are unchanged; CSP is not relaxed; no secrets or new origins introduced. Adversarial checks cover credential reveal and scope-denial UI. |
| IV. Test Execution & 95% Coverage | Targeted tests during build; full gate at completion | **PASS** — per-file targeted runs were used during implementation; the full suite is green (112 files, 1432 tests) and `tsc -b` is clean. Coverage thresholds are unchanged and verified by the completion run. |
| V. Observability & Attack Surface | No new ports, services, or data stores | **PASS** — static asset and stylesheet change only. |
| VI. Supply Chain & Linting | Pinned deps, SCA, SAST, strict lint | **PASS** — one pinned styling dependency added, Bootstrap removed; `npm run lint` and the production build are green; ESLint/TS strict and Semgrep/npm audit gates remain blocking. |
| VII. Scoped Web UX/QA Automation | Playwright critical journeys, key states, 3 widths, 4 browsers, AA | **PASS** — full critical-journey suite plus a new design-system spec; all 48 baselines regenerated under review at three widths. |
| VIII. Cache-Safe Authorization & IDOR Defense | No authorization/caching change | **PASS** — no data path touched. |
| IX. Transactional Consistency | No state transition or outbox change | **PASS** — not applicable to presentation-only work. |
| X. Fail-Safe Configuration & Test Integrity | Exact invariants, no weakened assertions | **PASS** — assertions are re-expressed against hooks/roles, never deleted or loosened; legacy-style removal is enforced by a deterministic check. |
| XI. Adversarial Threat Modeling | Threat model + negative evidence for touched surfaces | **PASS** — threat model covers credential reveal, overlay stacking, focus leakage, and CSP; negative tests assert exact denial/state outcomes elsewhere in the app are unaffected. |

**Exception register**: no new exception required. `CE-011-01` and `CE-013-01` are closed by
the amendment entry approved by the governance owner; that edit is a delivery artifact of
this feature, not a deviation.

**Result**: No violations. Complexity Tracking is intentionally empty.

## Project Structure

### Documentation (this feature)

```text
specs/014-web-tailwind-migration/
├── plan.md              # This file
├── research.md          # Phase 0 output
├── data-model.md        # Phase 1 output
├── quickstart.md        # Phase 1 output
├── contracts/           # Phase 1 output
│   ├── design-tokens.md
│   ├── test-hooks.md
│   └── ui-surfaces.md
├── checklists/
│   └── requirements.md
├── spec.md
└── tasks.md             # Phase 2 output (/speckit.tasks)
```

### Source Code (repository root)

```text
src/web/
├── index.html                       # unchanged (CSP preserved)
├── package.json                     # remove bootstrap, add tailwindcss + @tailwindcss/vite
├── vite.config.ts                   # add tailwind vite plugin
├── src/
│   ├── main.tsx                     # imports new global stylesheet
│   ├── App.tsx                      # drop `./App.css` import
│   ├── styles/
│   │   ├── theme.css                # @theme tokens (palette, spacing, type, radii, elevation)
│   │   ├── base.css                 # resets, body, focus-visible ring, reduced motion
│   │   └── index.css                # @import "tailwindcss" + theme + base (entry stylesheet)
│   ├── shared/
│   │   ├── ui/cx.ts                 # tiny class-composition helper (no new dependency)
│   │   └── components/              # ConfirmDialog, DataTable, Skeleton, LoadingSpinner,
│   │                                # LoadingScreen, SearchableSelect, LanguageSwitcher,
│   │                                # ErrorBoundary, ProtectedRoute, PermissionRoute
│   ├── components/                  # Layout, AuthLayout, GlobalSearch, ChurchCombobox,
│   │                                # CredentialReveal, SecurityGate
│   └── pages/                       # 22 routed pages + auth/ substructure
├── e2e/
│   ├── design-system.spec.ts        # new: token/visual-language conformance + a11y
│   ├── helpers/                     # existing axe/scoping/search/profile helpers
│   └── church-hierarchy-admin.spec.ts-snapshots/   # 48 regenerated baselines
├── src/App.css                      # DELETED after the last screen is converted
└── src/index.css                    # DELETED (content folded into src/styles/)
```

**Structure Decision**: Single frontend project. Styling is centralized in
`src/styles/` (tokens + base) and consumed as utilities throughout `src/`. No component
library, no CSS-in-JS, no duplicate stylesheet layer.

## Migration Sequence (single release, internal ordering)

1. **Baseline capture** — record current CSS payload (raw + gzip), route screenshots at
   3 widths, and a class-usage inventory so removals are provable.
2. **Toolchain and tokens** — add Tailwind v4 + Vite plugin, author `theme.css` and
   `base.css`, mount `styles/index.css`, and stop importing the Bootstrap stylesheet.
   Conversion and legacy-block deletion happen per surface in the same task, so the cascade
   never has two owners for one element; the release completes with `App.css` and
   `src/index.css` deleted and Bootstrap uninstalled. There is no deferred styling phase and
   no in-branch transitional styling. The only approved exception is the foundational
   `Loading`/`Skeleton`/`Alerts`/`Form Elements`/`Buttons`/`Dialog`/`SweetAlert2` block removal
   in T022, because those blocks are consumed by every surface and are replaced by the Phase 2
   primitives before any story starts.
3. **Shared primitives** — Skeleton, LoadingSpinner, ConfirmDialog, DataTable,
   SearchableSelect, LanguageSwitcher, ErrorBoundary, dialogs, toasts, SweetAlert theme.
4. **Auth journeys (P1)** — Login, ForgotPassword, ResetPassword, FirstLogin, Onboarding,
   AuthLayout.
5. **Shell, dashboard, and guards (P1)** — Layout (sidebar/header/global search), Dashboard
   KPI cards, SecurityGate, and the ProtectedRoute/PermissionRoute `LoadingScreen` fallback.
6. **Management screens (P2)** — Members, PersonDetail, Churches, ChurchDetail, Admins,
   Pastors, PastorDetail, Elders, Deacons.
7. **Finance, communications, projects (P3)** — Contributions, Projects, Announcements,
   Notifications, SearchResults.
8. **Settings, profile, governance (P3)** — Settings, Profile, CredentialReveal.
9. **Removal and proof** — delete `App.css` and `src/index.css`, uninstall `bootstrap`,
   purge dead classes, run lint/typecheck/unit/build.
10. **Release gate** — regenerate 48 baselines with review, run the full 4-browser E2E and
    accessibility suites, measure payload, update the exception register.

## Risks and Mitigations

| Risk | Impact | Mitigation |
|---|---|---|
| Recreating 343 legacy classes by hand drifts from the references | Inconsistent UI, rework | Token contract first; build a small primitive set (button, field, card, badge, table) and reuse it everywhere; no ad-hoc one-off styling. |
| 164 unit assertions and many E2E locators depend on legacy class names | Broken suites masking real regressions | Preserve the hook classes listed in `contracts/test-hooks.md` as unstyled markers; never "fix" a failing test by deletion. |
| 48 visual baselines all change at once | Review fatigue, unreviewed visual regressions | Regenerate in one dedicated step, reviewed against references at 3 widths; each diff grouped by surface and documented. |
| CSP or injected `style` attributes conflict with Tailwind output | Broken styling in production only | Keep `style-src` unchanged; ship a built stylesheet; verify production build has no runtime style injection; keep inline styles limited to computed values. |
| SweetAlert2 / react-hot-toast ship their own styles and inline styles | Inconsistent overlays, stacking bugs | Theme via documented `customClass`/`toastOptions`, keep a single scoped override file, test layering above dialogs and mobile nav. |
| Tailwind v4 modern-browser baseline | Older browsers unaffected? | Baseline matches the stated "latest four browsers"; verify all four Playwright projects and document the minimum versions in `research.md`. |
| Static inline styles (444 occurrences) left behind | Hybrid styling, future drift | Policy: dynamic values stay inline; static declarations move to utilities. Review rule in PR checklist. |
| Tailwind in jsdom/Vitest | Unit tests silently lose CSS | `css: true` retained; smoke test asserts computed layout-critical classes exist; visual assertions stay in Playwright. |

## Complexity Tracking

> No constitution violations. No entries.

## Post-Design Constitution Re-evaluation

Re-checked after Phase 1 artifacts (`research.md`, `data-model.md`, `contracts/`,
`quickstart.md`) were produced:

| Principle | Post-design result |
|---|---|
| I | Compliant — Tailwind is the single styling system; removal gate enforced absence of the legacy layer (no `App.css`, no `index.css`, no Bootstrap dependency). |
| II | Compliant — `contracts/ui-surfaces.md` freezes every route, guard, permission string, and request path; no server contract is touched. |
| III | Compliant — no auth or scoping logic changes; CSP preserved; credential-reveal state contract frozen. |
| IV | Compliant — 95% thresholds retained and verified; per-file targeted runs during implementation and the full suite at the completion gate. |
| VI | Compliant — one pinned dependency added, Bootstrap removed; lint/build/SAST/SCA gates unchanged. |
| VII | Compliant — Playwright coverage extended, not reduced: all 48 baselines regenerated under review plus a new design-system spec. |
| X | Compliant — hook contract makes every selector change explicit; removal gate is deterministic. |
| XI | Compliant — threat model covers overlay stacking, credential reveal, focus visibility, and CSP; negative evidence recorded in quickstart §8. |

No new gate failures introduced by the design. No exception entries required beyond closing
the two existing Tailwind deferrals, which are now closed.

## Phase 0 → Phase 1 Outputs

- `research.md` — decisions for version, tokens, class composition, hook preservation,
  inline-style policy, baseline regeneration, overlay theming, CSP, and payload measurement.
- `data-model.md` — surface inventory, design-token set, visual-language elements,
  interaction-state matrix, baseline registry, locale bundles.
- `contracts/design-tokens.md` — canonical token names, semantic roles, values, usage rules.
- `contracts/test-hooks.md` — stable selector/role/testid contract consumed by unit and E2E.
- `contracts/ui-surfaces.md` — route/surface inventory with states, hooks, and reference coverage.
- `quickstart.md` — runnable validation guide mapping commands to the spec's success criteria.
