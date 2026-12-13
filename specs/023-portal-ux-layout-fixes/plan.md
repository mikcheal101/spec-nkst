# Implementation Plan: Portal UX and Layout Fixes

**Branch**: `023-portal-ux-layout-fixes` | **Date**: 2026-12-13 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `/specs/023-portal-ux-layout-fixes/spec.md`

**Language rule**: Write all text in this plan and all Phase 0 and Phase 1 artifacts in ASD-STE100. Use short sentences. Use one instruction in each sentence. Use simple verbs. Do not use idioms. Do not use raw Unicode emojis.

**Decision rule**: Hirekaan Micheal Hemen is the sole human decision-maker. Agents must not approve scope changes. Agents must send all decisions to Hirekaan Micheal Hemen.

**Squad rule**: A 27-agent squad does this work. 5 backend agents (2 principal, 3 senior). 4 frontend web agents (2 principal, 1 web architect, 1 senior). 4 mobile agents stay out of scope. 3 QA agents (1 principal, 2 senior). 2 UI/UX agents (1 principal, 1 senior). 3 principal infra agents. 3 principal DBAs. 6 security agents (3 red team, 3 defensive security). The squad runs up to 10 parallel workers at a time. Workers take disjoint files only. No two workers share one file.

## Summary

The web portal shows six live-testing defect groups. The defects cover post-password navigation, onboarding progress, dashboard states and cards, profile and tier loading, sidebar hover style, and church detail layout. The six groups map to five user stories. US5 covers two groups (sidebar plus church detail). This plan fixes all six groups in `src/web/` plus aligned backend checks. The plan splits work into three disjoint workstreams. The plan keeps Article VIII file hygiene and all verification gates. Phases run P1 stories before P2 stories. Phase numbers do not set story order. No new backend endpoint is required.

## Approach

The primary requirement is clean portal UX across five stories. The technical approach fixes `src/web/` views plus aligned backend authorization checks. Six defect groups map to five stories as noted above. Story numbers do not set run order. P1 stories (US1, US2, US4) run before P2 stories (US3, US5).

## Technical Context

**Language/Version**: TypeScript strict mode (web `src/web/`), Java 25 LTS with Spring Boot 4 (backend `src/api/`).

**Primary Dependencies**: React, Tailwind CSS, React Query or equivalent hooks (web). Spring MVC, Spring Security, JPA (backend).

**Storage**: MySQL (durable truth). No schema change is required. No migration is required.

**Testing**: Web unit and component tests use Vitest and React Testing Library. Web E2E tests use Playwright in TypeScript in `src/web/e2e/`. Backend tests use JUnit, Mockito, JaCoCo, Spring Boot test slices. Coverage gates require >=95% on each required layer.

**Target Platform**: Modern web browsers (Chrome, Firefox, Safari, Edge latest). Viewports 1920 px, 768 px, 375 px.

**Project Type**: Web application plus existing Java microservice backends.

**Performance Goals**: Banner button reaches `/login` in under 10 seconds after refresh failure. Profile page loads cleanly with no added latency budget change. No new timing contract is required.

**Constraints**: Article VIII ceilings (max 180 lines per `*.tsx` excluding imports and type declarations, max 200 lines per `*.ts` / `*.java`, max 35 lines per function or method, max 300 lines per test file). WCAG 2.1 AA contrast and visible focus. Zero raw Unicode emojis. Zero task-ID comment diaries. Fail-closed `403` / `404` on unauthorized and cross-tenant requests with zero data leakage. No new backend endpoint.

**Scale/Scope**: 5 user stories. 18 functional requirements. Touched files stay in `src/web/` plus aligned backend authorization checks. Mobile stays out of scope.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

- **I (Boundaries and stack)**: Pass. Web changes stay in `src/web/` with React, TypeScript, Tailwind CSS. Backend changes stay in owned `src/api/` services. No new framework. No new runtime.
- **II (Contract-first)**: Pass. No new endpoint. No schema change. No migration. Existing contracts stay compatible.
- **III (Zero-trust and RBAC)**: Pass. Fail-closed `403` / `404` stays. Client IDs never grant scope. Denial panel shows no data. Change needs negative security tests for cross-tenant denial.
- **IV (Tests and 95% coverage)**: Pass. Plan requires unit, integration, contract, security regression, and Playwright E2E layers at >=95%. Integration evidence uses backend tier and profile wiring checks plus the Polish full-suite run. Playwright covers 4 browsers and 3 viewports including 375 px.
- **V (Observability)**: Pass. Widget diagnostics move to structured logs only. No secrets in logs.
- **VI (Supply chain and linting)**: Pass. ESLint, TypeScript strict mode, Checkstyle, SpotBugs, Semgrep SAST, SCA scans, secret scans all block on violation. No new dependency is planned.
- **VII (Scoped web QA)**: Pass. Playwright covers the five touched stories and key states. Negative journeys cover denial paths. Reports retained as CI artifacts.
- **VIII (Cache-safe auth and scoping)**: Pass. Scope checks stay server-side and uncached or principal-keyed. No pagination change weakens scope.
- **IX (Consistency)**: Pass. No state mutation change. No event change. Audit behavior stays unchanged.
- **X (Fail-safe config and test integrity)**: Pass. No config change. No migration. Tests assert exact strings and exact codes.
- **XI (Threat model)**: Pass with required evidence. Red team covers IDOR, cross-tenant access, privilege escalation, session weakness after rotation. Defensive security records exact denial codes and zero side effects. Red-team notes live in `contracts/threat-model-notes.md`. The PR body carries the defensive-security summary.
- **XII (Modularity and file hygiene)**: Pass with recorded exception CE-023-01. All split targets respect 180 / 200 / 35 / 300 ceilings. Four named files keep narrow line-scoped edits under CE-023-01. Zero task-ID diaries. Zero raw emojis. Hirekaan Micheal Hemen owns the exception.

Gate result: PASS with exception CE-023-01. Section Exception Record CE-023-01 holds the justification. Complexity Tracking points to that record.

## Project Structure

### Documentation (this feature)

```text
specs/023-portal-ux-layout-fixes/
├── plan.md              # This file (/speckit-plan command output)
├── research.md          # Phase 0 output (/speckit-plan command)
├── data-model.md        # Phase 1 output (/speckit-plan command)
├── quickstart.md        # Phase 1 output (/speckit-plan command)
├── contracts/           # Phase 1 output (/speckit-plan command)
│   ├── i18n-keys.md         # New locale keys and exact copy
│   ├── component-props.md   # New and changed component interfaces
│   ├── tier-profile.md       # Endpoint behavior matrix (existing contracts)
│   └── threat-model-notes.md  # Red-team findings (created in Polish phase)
└── tasks.md             # Phase 2 output (/speckit-tasks command - NOT created by /speckit-plan)
```

### Source Code (repository root)

```text
src/web/src/
├── pages/
│   ├── FirstLogin.tsx            # WS-A: banner button (186 lines, split first)
│   ├── Onboarding.tsx            # WS-A: stepper use (244 lines, split first)
│   ├── Dashboard.tsx             # WS-B: fallback copy, cards (141 lines, OK)
│   ├── Profile.tsx               # WS-B: denial panel (408 lines, split first)
│   └── ChurchDetail.tsx          # WS-C: border, table width (902 lines, split first into ChurchDetailSummary.tsx, ChurchDetailAdminTable.tsx, ChurchDetailAssignModal.tsx, useChurchDetail.ts)
├── components/
│   ├── AuthLayout.tsx            # WS-A: shared shell (93 lines, OK)
│   ├── Layout.tsx                # WS-C: sidebar glow (294 lines, split first)
│   └── OnboardingStepper.tsx     # WS-A: NEW stepper component
├── context/
│   └── AuthContext.tsx           # WS-A: token clear (259 lines, split first)
├── hooks/
│   ├── useSecurityState.ts       # WS-A: onboarding hooks (88 lines, OK)
│   ├── useDashboard.ts           # WS-B: counters hook (13 lines, OK)
│   ├── useAuth.ts                # WS-B: profile hooks (137 lines, OK)
│   ├── useMemberTier.ts          # WS-B: tier container (95 lines, OK)
│   └── useTierSession.ts         # WS-B: tier refresh (44 lines, OK)
├── services/
│   ├── api.ts                    # WS-B ONLY, read-only. No edits without failing test proof. All client changes go in memberTierApi.ts. (1400 lines, split deferred under CE-023-01)
│   └── memberTierApi.ts          # WS-B: tier client (121 lines, OK)
├── styles/
│   ├── theme.css                 # WS-C: glow token (147 lines, OK)
│   ├── base.css                  # WS-C: scoped sidebar rule (225 lines, over, narrow edits only under CE-023-01)
│   └── utilities.css             # WS-C: table scroll utility (239 lines, over, narrow edits only under CE-023-01)
└── shared/i18n/*.json            # WS-A ONLY: all new locale keys (contract in contracts/)

src/api/api-service/src/main/java/.../churchmanagement/
├── member/api/MemberTierController.java        # WS-B (169 lines, OK)
├── member/application/service/MemberTierTransitionService.java  # WS-B (199 lines, OK)
├── member/api/response/MeTierResponse.java     # WS-B (23 lines, OK)
├── profile/api/ProfileController.java          # WS-B (29 lines, OK)
├── profile/domain/service/ProfileService.java  # WS-B (28 lines, OK)
└── shared/security/SecurityUtils.java          # WS-B (336 lines, over, narrow edits only under CE-023-01)
```

**Structure Decision**: Web application plus existing Java backends. Three workstreams own disjoint files. WS-A owns auth and onboarding UX plus all locale files. WS-B owns dashboard, profile, tier, and backend checks. WS-B verifies `api.ts` read-only. WS-C owns sidebar, church detail, and styles. Shared files (`api.ts`, `useAuth.ts`, `Layout.tsx`, locales) have exactly one owner each. Split parts keep the source base name with a role suffix (example: `ProfileAccount.tsx`, `ProfileSecurity.tsx`; `ChurchDetail` parts are named in the tree above). `Churches.tsx` stays a read-only reference. No worker edits outside its list. The plan rule governs over any wider task wording. No worker edits `src/web/src/services/api.ts`. The file stays read-only. An edit needs a failing test that proves the fault. The test must name the fault. Hirekaan Micheal Hemen must approve the edit. The T033 parenthetical on `api.ts` edits is superseded by this lock. The tasks L11 phrase "plus `api.ts`" means verification read-only only. All client changes stay in `memberTierApi.ts` and tier hooks. Contracts name exact files and test homes. Task scope words defer to contract paths.

## Exception Record CE-023-01 (Article VIII narrow-edit exception)

**Owner**: Hirekaan Micheal Hemen is the sole decision-maker. No agent approves scope changes.

**Scoped files**: `src/web/src/services/api.ts` (1400 lines). `src/web/src/styles/base.css` (225 lines). `src/web/src/styles/utilities.css` (239 lines). `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/security/SecurityUtils.java` (336 lines).

**Rationale**: Narrow surgical changes resolve 023-portal-ux-layout-fixes without destabilizing unrelated features in one pass. Full splits wait for a follow-up cycle.

**Risk**: Medium if edits expand beyond scoped lines. Mitigation uses strict line-scoped diffs. Mitigation uses automated tests. Mitigation uses static and security gates.

**Expiry**: This exception ends at the merge and release of branch `023-portal-ux-layout-fixes`. No use extends past that point without a new record.

**Remediation plan**: Run a modularization pass right after this release cycle. Split each scoped file. Remove dead rules. Confirm ceilings with gates.

**Edit rules**: Touch scoped lines only. Add no new responsibilities. Add no raw emojis. Add no task-ID diaries. Keep functions at 35 lines or less in touched blocks.

**Register status**: Signed off by Hirekaan Micheal Hemen on 2026-12-13. Recorded in the Constitution Exception Register as CE-023-01. No use extends past expiry without a new record.

**Tasks reading**: T058 is approved as exception-aware for CE-023-01. CE-023-01 files pass T058 when edits stay line-scoped and all gates pass. Hirekaan Micheal Hemen approved this reading on 2026-12-13.

## Verification Interpretations (binding for this branch)

**SC-002 check**: Use a deterministic automated check. Playwright opens `/onboarding` at 1920 px, 768 px, and 375 px. The DOM must show one active step. The DOM must show one completed step. The DOM must show `aria-current="step"`. The DOM must show text "Step X of Y". No manual user study decides the result.

**FR-014 with SC-007**: Read FR-014 with a 1 px tolerance. The `cd-admin-card` content width must match the `cd-summary` content width within 1 px on desktop and tablet. The contract `component-props.md` governs the measurement.

**Sidebar glow**: Token is `--text-glow-accent` with value `0 0 8px rgba(2, 132, 199, 0.55)` in `theme.css`. Scope is `.sidebar .sidebar-item:hover` and `.sidebar .sidebar-item.active` in `base.css`. Hover text uses `#ffffff` against resting `#c2d2e2`. Underline stays `none`. Global link rules stay unchanged.

**Church border removal**: Targets are `.cd-page` and `.cd-summary` in ChurchDetail view parts. Both targets carry no border. Inner cards keep their own borders. `:focus-visible` stays on controls only.

**VG-002 proof**: Map three explicit suites. Tier wiring suite covers tier route to service wiring. Profile suite covers profile endpoints and service checks. Controller-to-service suite covers wiring in touched api-service modules. The Polish full-suite run confirms all three at >=95% of touched surfaces. Task mapping without task edits: tier wiring draws on T026 plus T031. Profile draws on T027 plus T032. Controller-to-service draws on T031 plus T032 wiring plus T052 verify. Retain suite reports as CI artifacts.

**Binding precedence**: Contract rules govern first. Plan rules govern second. Task wording yields to both. This order settles I1 with no task edits.

## Complexity Tracking

Exception CE-023-01 is recorded above. No other violation needs justification. Gate result stays PASS with CE-023-01.
