# Implementation Plan: Multi-Viewport Responsiveness

**Branch**: `018-multi-viewport-responsiveness` | **Date**: 2026-12-07 | **Spec**: `specs/018-multi-viewport-responsiveness/spec.md`

**Input**: Feature specification from `specs/018-multi-viewport-responsiveness/spec.md`

**Governance**: Hirekaan Micheal Hemen is sole human decision-maker. All documents use ASD-STE100. Authors use short sentences. Authors use active voice. Authors use one term for one thing.

## Summary

The application must render cleanly on phone, tablet, laptop, desktop, and large/TV viewports. Layouts must adapt across 320 px to 3840 px without reload and without state loss. Tables use stacked cards on phones. Phones use a bottom bar. Long text wraps first. Content caps at 1280 px. TV keeps a 5% safe-area margin. Routes, APIs, workflows, and test hooks stay unchanged. The plan uses the 27-role AI squad with max 10 parallel workers on disjoint files.

## Technical Context

**Language/Version**: TypeScript with strict mode on Node.js 26 LTS for `src/web` and `src/mobile`. Java 25 LTS for `src/api` (no backend change).

**Primary Dependencies**: React plus Tailwind CSS for web. React Native plus Expo for mobile. Spring Boot 4 for backend APIs (untouched).

**Storage**: N/A. No migration. No schema change. MySQL, MongoDB, Redis, and Kafka stay unchanged.

**Testing**: Vitest plus React Testing Library for web units. Playwright with TypeScript for web end-to-end. Jest or Vitest plus approved mobile harness for mobile. JUnit plus JaCoCo for backend only if touched (no backend change planned).

**Target Platform**: Chrome, Firefox, Safari, and Edge latest. Viewports 320 px to 3840 px. iOS and Android through one shared mobile codebase.

**Project Type**: Web responsive upgrade with cross-stack verification. Mobile web-view behavior verified through same suites where in scope.

**Performance Goals**: Layout reflow completes without manual reload. Reflow keeps form and workflow state. No page-level horizontal overflow at any tier. Dialog and drawer open fully inside the viewport.

**Constraints**: Preserve all routes, URL shapes, API contracts, and test hooks. Meet WCAG 2.1 AA at each breakpoint. Keep touch targets at 44 px by 44 px or larger. Cap large and TV content at 1280 px. Keep 5% safe-area margin on each TV edge. Wrap long text first. Use stacked cards for wide tables on phones. Use bottom bar for phone navigation.

**Scale/Scope**: All routed screens plus all modal states. Five tiers. Eight breakpoint boundaries (320, 375, 600, 1024, 1440, 1920, 2560, 3840). Representative regression widths are 375 px, 768 px, 1280 to 1440 px, and 1920 px and above, with spot checks at 320 px and 3840 px.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

- **I. Architecture Boundaries**: Pass. Web changes stay in `src/web`. Mobile checks stay in `src/mobile`. No backend change. No new framework. Tailwind CSS remains the web styling system. Node.js 26 LTS stays pinned.
- **II. Contract-First**: Pass. No API change. No event change. No schema change. Compatibility review confirms additive layout change only.
- **III. Zero-Trust and RBAC**: Pass. No auth change. No scope change. No credential change. Existing denial behavior stays intact.
- **IV. 95% Coverage**: Pass with plan. Each touched layer needs 95% or higher coverage with retained evidence. Targeted runs occur during build. Full suites run at release gate.
- **V. Observability and Data Platform**: Pass. No data platform change. No new integration. No new port or binding.
- **VI. Supply Chain and Linting**: Pass with plan. ESLint plus TypeScript strict mode block violations. Checkstyle and SpotBugs apply only if backend touched. Semgrep SAST blocks CRITICAL and HIGH findings. SCA scans block CRITICAL and HIGH CVEs. Secret scans block committed secrets. Findings need owner-approved time-bound exceptions.
- **VII. Scoped Playwright**: Pass with plan. Suites cover critical journeys at 375 px, 768 px, laptop/desktop, and large/TV. Suites assert overflow, containment, focus, contrast, and keyboard states. Tests live in `src/web/e2e` in TypeScript.
- **VIII. Cache-Safe Authorization**: Pass. No cache change. No pagination logic change. Scope filtering stays in queries.
- **IX. Transactional Consistency**: Pass. No state mutation change. No event publishing change.
- **X. Fail-Safe Configuration**: Pass. No migration. No config format change. No hardcoded secrets. Icon and emblem rules enforced by automated verification. No raw Unicode emoji. No raw hardcoded SVG paths. No bracket-hack styling where theme tokens belong. No duplicate layout headers across breakpoints.
- **XI. Threat Modeling**: Pass. Change is presentation-only. Regression tests assert exact denial codes where auth surfaces render in new layouts. No new trust boundary opens.
- **Workflow (STE100, owner, squad, parallel)**: Pass. Hirekaan Micheal Hemen is sole decision-maker. All artifacts use ASD-STE100. The 27-role AI squad acts as review personas. Max 10 workers run at one time on disjoint files.

Gate result: Pass. No violation needs a Complexity Tracking entry.

## Project Structure

### Documentation (this feature)

```text
specs/018-multi-viewport-responsiveness/
├── plan.md              # This file (/speckit-plan command output)
├── research.md          # Phase 0 output (/speckit-plan command)
├── data-model.md        # Phase 1 output (/speckit-plan command)
├── quickstart.md        # Phase 1 output (/speckit-plan command)
├── contracts/           # Phase 1 output (/speckit-plan command)
│   └── viewport-layout-contract.md
└── tasks.md             # Phase 2 output (/speckit-tasks command - NOT created by /speckit-plan)
```

### Source Code (repository root)

```text
src/
├── web/                 # React + TypeScript + Tailwind; responsive layouts, tokens, e2e
│   ├── src/             # Routes, layout shell, tables, dialogs, forms, theme tokens
│   ├── e2e/             # Playwright multi-viewport regression suites
│   └── tests/           # Vitest component and unit tests
├── mobile/              # React Native + Expo; safe-area and shared responsive checks
│   └── src/             # Shared screens verified where web behavior applies
└── api/                 # Spring Boot 4 services; untouched by this feature
```

**Structure Decision**: Web application responsive upgrade. All layout changes occur in `src/web/src` with theme tokens in the shared theme path. Verification lives in `src/web/e2e` and `src/web/tests`. Mobile verification reuses shared behavior where in scope. Backend stays untouched.

### Squad Workstreams (27 roles, max 10 parallel workers)

- **Web layout crew** (2 principal frontend, 1 web architect, 1 senior): tokens, grids, containers, breakpoints. Files: theme, layout shell, grids.
- **Navigation and controls crew** (part of web crew plus 1 senior mobile): bottom bar, drawers, tabs, toolbars, focus order. Files: navigation components only.
- **Data display crew** (web senior plus QA principal): stacked cards, tables, forms, dialogs. Files: table, card, dialog components only.
- **QA crew** (1 principal, 2 senior): Playwright viewport suites, overflow checks, contrast checks, coverage matrix. Files: `src/web/e2e` only.
- **UI/UX crew** (1 principal, 1 senior): type scale, spacing scale, 1280 px cap, 5% safe-area, wrap-first review. Files: design tokens and review notes only.
- **Infra crew** (3 principal): CI viewport matrix, device and emulator access, artifact retention. Files: workflow files only.
- **DBA crew** (3 principal): Confirm no migration. Files: none touched; review only.
- **Security crew** (3 red-team, 3 defensive): Threat review of layout-only change, auth-surface regression, SAST and SCA gates. Files: review evidence only.
- **Backend crew** (2 principal, 3 senior): Confirm no contract change. Files: none touched; review only.

Workers MUST edit disjoint files only. Two workers MUST NOT edit the same file at the same time.

## Complexity Tracking

> Fill ONLY if Constitution Check has violations that must be justified

| Violation | Why Needed | Simpler Alternative Rejected Because |
|-----------|------------|-------------------------------------|
| None | No violation exists | N/A |
