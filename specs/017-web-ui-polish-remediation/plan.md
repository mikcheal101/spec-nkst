# Implementation Plan: Web UI Polish Remediation

**Branch**: `017-web-ui-polish-remediation` | **Date**: 2026-12-07 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `/specs/017-web-ui-polish-remediation/spec.md`

## Summary

Remediate visual polish, contrast, and information-architecture defects across all routed screens in `src/web/` while preserving routes, workflows, API behavior, RBAC, and `data-testid`/layout hooks. Work spans six units: (1) global primary-button contrast tokens (white `#FFFFFF` foreground on solid brand fills, all states including disabled at reduced opacity); (2) `/profile` i18n-key cleanup plus password/security two-column grid (2-per-row ≥768px, 1-per-row below); (3) `/churches/:id` metadata separation plus full-width tables; (4) `/members` spacing/hierarchy overhaul with stacked cards on mobile and table on tablet/desktop; (5) `/admins` parity plus dedicated create/invite modal dialog; (6) full-route audit with snapshots for the five remediated screens and locale/contrast scans everywhere. Verification uses Vitest/RTL, Playwright (Chromium/Firefox/WebKit/Edge, 1920/768/375px), locale key-leak scans, and WCAG 2.1 AA contrast checks.

## Technical Context

**Language/Version**: TypeScript 5.x strict mode, React 18+ with Vite build (per `src/web/` conventions)

**Primary Dependencies**: React, Tailwind CSS (theme tokens in `src/web/src/styles/theme.css`, utilities in `utilities.css`, base in `base.css`), shared button primitive in `src/web/src/shared/ui/primitives.ts` (`primary: bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong`), i18n via `src/web/src/shared/i18n/` (`en.json`, `es.json`, `fr.json`, `ha.json`, `ig.json`, `tiv.json`, `yo.json`, `i18n.ts`)

**Storage**: N/A — no persistence changes; visual/IA-only remediation, no migrations

**Testing**: Vitest + React Testing Library (unit/component, ≥95% on touched surfaces); Playwright TypeScript in `src/web/e2e/` (critical journeys + key UI states, 4 browsers × 3 viewports; snapshots limited to 5 remediated screens; locale/contrast scans on all pages); existing suites (`*.test.tsx`, `e2e/design-system.spec.ts`, `e2e/accessibility-responsive.spec.ts`) extended, not replaced

**Target Platform**: Web application served from `src/web/`; verification viewports 1920px desktop / 768px tablet / 375px mobile plus 200%-zoom spot checks; Node.js 26 LTS (`26.14.0` pinned in `engines`/`.nvmrc`)

**Project Type**: Web frontend remediation (no backend/mobile changes)

**Performance Goals**: No new data fetching; remediation MUST NOT add N+1 queries, unbounded retries, or missing pagination; existing list pagination behavior preserved; stacking/card adaptation is CSS-only

**Constraints**: WCAG 2.1 AA contrast and visible focus on all touched surfaces; zero horizontal overflow and zero clipped controls at every viewport; routes, navigation, API contracts, RBAC/authorization, and `data-testid`/layout hooks unchanged; ESLint + TypeScript strict + Semgrep clean; no hardcoded secrets; no raw hardcoded SVG/Unicode icon or arbitrary bracket-hack styling where theme tokens apply (Constitution X)

**Scale/Scope**: ~20 routed pages (dashboard, churches, church detail, members, person detail, pastors/elders/deacons, admins, contributions, announcements, projects, notifications, search, settings, onboarding, login/forgot/reset/first-login, profile); 5 remediated screen units + 1 audit unit; max 10 concurrent workers per constitution (27-role squad defines personas, not concurrency) with disjoint file ownership

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Principle | Status | Evidence / Notes |
|-----------|--------|------------------|
| I. Architecture Boundaries & Stack Integrity | PASS | `src/web/` only; React + TS strict + Tailwind; Node 26 LTS pinned; no new frameworks, runtimes, or storage engines |
| II. Contract-First & Backward Compatibility | PASS | No API, event, schema, or DTO changes; no migrations; FR-015 preserves behavior; visual/IA only |
| III. Zero-Trust, Credentials, RBAC | PASS | No auth/authz logic touched; admin create/invite reuses existing provisioning API and authorization path; client checks remain UX-only |
| IV. 95% Coverage Mandate (TDD, release gate) | PASS | Plan requires Vitest + Playwright evidence per touched surface; release gate runs full in-scope suites before merge; no skipped/disabled tests |
| V. Observability / Data Platform / Attack Surface | PASS | No new integrations, timeouts, or data stores; no port/topology changes; loading/error/empty states preserved and restyled only |
| VI. Supply Chain, Vuln Gates, Linting | PASS | No new third-party dependencies planned; ESLint/TS strict/Semgrep/SCA gates remain enforced; Node 26 LTS pins untouched |
| VII. Scoped Web UX/QA + Mobile-friendly web | PASS | Playwright scoped to 5 remediated screens + key states; WCAG 2.1 AA named; 375px zero-overflow and touch-target rules included; snapshots limited to critical workflows |
| VIII. Cache-Safe Auth / IDOR / Query Scoping | PASS | No caching or scoping logic touched; no client IDs newly trusted; pagination filtering unchanged |
| IX. Transactional Consistency / Domain Validation | PASS | No mutations, events, or audit payloads changed |
| X. Fail-Safe Config, Tooling, Test Integrity | PASS | Semantic HTML + heading hierarchy + aria preserved; `data-testid` hooks preserved; no raw SVG/Unicode icons; no arbitrary bracket-hack styling; theme tokens used |
| XI. Threat Modeling / Zero-Vuln | PASS | Negative auth/RBAC journeys preserved and re-run; no new trust boundaries; CTA-clarity change reduces provisioning-error risk |

**Gate result**: PASS — no violations; no Complexity Tracking entries required.

## Project Structure

### Documentation (this feature)

```text
specs/017-web-ui-polish-remediation/
├── plan.md              # This file (/speckit-plan command output)
├── research.md          # Phase 0 output (/speckit-plan command)
├── data-model.md        # Phase 1 output (/speckit-plan command)
├── quickstart.md        # Phase 1 output (/speckit-plan command)
├── contracts/           # Phase 1 output (/speckit-plan command)
├── tasks.md             # Phase 2 output (/speckit-tasks command - NOT created by /speckit-plan)
├── inventory-buttons.md # Phase 1 working report (T001)
├── inventory-testids.md # Phase 1 working report (T002, diff-checked in T047)
├── inventory-locale.md  # Phase 1 working report (T003)
├── baseline.md          # Phase 1 working report (T004)
├── baseline-verification.md # Phase 2 working report (T009)
└── verification-summary.md  # Phase 9 evidence (T048, T049)
```

### Source Code (repository root)

```text
src/web/
├── src/
│   ├── pages/                    # Unit scope: Profile.tsx, ChurchDetail.tsx, Members.tsx,
│   │                             #   Admins.tsx, Churches.tsx, + remaining routed pages
│   ├── shared/
│   │   ├── ui/primitives.ts      # Button surface tokens (primary variant)
│   │   ├── components/           # ConfirmDialog, SearchableSelect, dialogs/drawers
│   │   └── i18n/                 # en/es/fr/ha/ig/tiv/yo.json + i18n.ts + locales.test.ts
│   ├── components/               # Layout.tsx, CredentialReveal, GlobalSearch, ChurchCombobox
│   └── styles/                   # theme.css, base.css, utilities.css, index.css
├── e2e/                          # design-system.spec.ts, accessibility-responsive.spec.ts,
│                                 #   + new polish snapshot/locale/contrast specs
└── scripts/                      # prepare-e2e-auth.mjs, playwright-browsers.mjs
```

**Structure Decision**: Single-project web frontend layout. All changes live under `src/web/`; no `src/api/` or `src/mobile/` changes. Each screen unit owns disjoint page/component files; shared token changes are confined to `shared/ui/primitives.ts` plus theme/base CSS, owned by exactly one worker.

## Complexity Tracking

> No constitution violations — table intentionally left empty.

| Violation | Why Needed | Simpler Alternative Rejected Because |
|-----------|------------|-------------------------------------|
| — | — | — |
