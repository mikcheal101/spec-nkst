# Tasks: Web-API Hygiene Cleanup

**Input**: Design documents from `/specs/015-web-api-hygiene-cleanup/`
**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/, quickstart.md
**Branch**: `015-web-api-hygiene-cleanup`

**Tests**: Verification tasks are first-class here because the feature specification explicitly requires verification steps (FR-015), acceptance criteria, and release-gate evidence — they are not optional scaffolding.

**Organization**: Tasks are grouped by user story. Each story phase is an independently testable increment. Parallel reviewers work at most 5 at a time across disjoint modules with no two reviewers on the same file (FR-014).

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies)
- **[Story]**: Which user story this task belongs to (e.g., US1, US2)
- Exact file paths are included in every task description

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Inventories, baselines, and toolchain verification before any remediation

- [X] T001 Record web layout/page/component inventory in specs/015-web-api-hygiene-cleanup/audit/web-inventory.md
- [X] T002 [P] Record mobile screen/component inventory in specs/015-web-api-hygiene-cleanup/audit/mobile-inventory.md
- [X] T003 [P] Record backend service inventory (all services under src/api/) in specs/015-web-api-hygiene-cleanup/audit/backend-inventory.md
- [X] T004 Capture before-change baseline (status codes + response shapes per touched route) in specs/015-web-api-hygiene-cleanup/audit/baseline/
- [X] T005 Verify toolchain pins (Node.js 26 LTS, Java 25 LTS, npm ci, backend build) and record versions in specs/015-web-api-hygiene-cleanup/audit/toolchain.md

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Shared targets that all story work depends on — icon homes, convention targets, consolidation scaffold

**⚠️ CRITICAL**: No user story remediation can begin until this phase is complete

- [X] T006 Create approved typed icon module scaffold in src/web/src/components/icons/ (named components, size props, decorative-vs-meaningful marking)
- [X] T007 [P] Create approved typed icon module scaffold in src/mobile/src/components/icons/ (same rules as T006, native rendering)
- [X] T008 Record one Convention Record per backend service in specs/015-web-api-hygiene-cleanup/audit/conventions/ (DTO/validation/error styles + intentional differences, per contracts/convention-record.schema.json)
- [X] T009 Create consolidation record scaffold in specs/015-web-api-hygiene-cleanup/audit/consolidation-record.json (validates against contracts/consolidation-record.schema.json)
- [X] T010 Define theme-token and named-utility homes in src/web/src/theme/ and src/mobile/src/theme/ for relocated magic styles

**Checkpoint**: Foundation ready — icon homes, convention targets, and consolidation scaffold exist; user story work can now begin

---

## Phase 3: User Story 1 — Consistent web pages with clean accessible structure (Priority: P1) 🎯 MVP

**Goal**: One header per viewport, correct landmarks, ordered headings, zero overflow at 375px with multi-locale text

**Independent Test**: Open each in-scope page at desktop and 375px widths, navigate by keyboard/screen-reader landmarks, confirm one header, correct landmarks, ordered headings, stable snapshots (Quickstart Scenario 2)

- [X] T011 [P] [US1] Audit headers, landmarks, and heading order in src/web/src/ and file findings (HYG-*) in specs/015-web-api-hygiene-cleanup/audit/findings-us1-web.md
- [X] T012 [P] [US1] Audit screen structure, landmarks, and heading order in src/mobile/src/ and file findings in specs/015-web-api-hygiene-cleanup/audit/findings-us1-mobile.md
- [X] T013 [US1] Remove duplicate responsive headers in src/web/src/ (exactly one page header landmark per page per viewport; toolbars classified distinctly)
- [X] T014 [US1] Fix landmarks and heading hierarchy in src/web/src/ (exactly one main per page; single page-title level; no skipped levels)
- [X] T015 [US1] Fix screen structure, landmarks, and heading order in src/mobile/src/ (same rules as T013–T014)
- [X] T016 [US1] Relocate magic bracket-hack styles and ad-hoc background patterns in src/web/src/ into src/web/src/theme/ tokens or named utilities (283 swaps, 0 bracket-hacks left in production; font-inherit restored as utility)
- [X] T017 [P] [US1] Relocate magic bracket-hack styles and ad-hoc patterns in src/mobile/src/ into src/mobile/src/theme/ tokens or named utilities
- [X] T018 [US1] Verify US1: run landmark/heading structure scans, 375px overflow checks with expanded-locale text, and critical-journey visual snapshots; record results in specs/015-web-api-hygiene-cleanup/audit/verification-us1.md (12/13 PASS, D-US1-01 double-h1 + D-US1-02 9 unlabelled overlays open; snapshots deferred Node≥22)

---

## Phase 4: User Story 2 — Understandable icons and stable test selectors (Priority: P1)

**Goal**: Zero raw graphic path strings and zero ad-hoc emblems outside the icon modules; stable identifiers; no legacy hook classes as test hooks

**Independent Test**: Search frontend sources for raw path data and emblem characters, audit icon accessible attributes, run selector-based suites (Quickstart Scenario 3)

- [X] T019 [P] [US2] Audit raw graphic path strings and ad-hoc emblem characters in src/web/src/ and file findings in specs/015-web-api-hygiene-cleanup/audit/findings-us2-web.md
- [X] T020 [P] [US2] Audit raw graphic path strings and ad-hoc emblem characters in src/mobile/src/ and file findings in specs/015-web-api-hygiene-cleanup/audit/findings-us2-mobile.md
- [X] T021 [US2] Build web and mobile Icon Catalogs in specs/015-web-api-hygiene-cleanup/audit/icon-catalogs/ (per contracts/icon-catalog-entry.schema.json; new additions approved by specification owner)
- [X] T022 [US2] Replace raw path and emblem usages in src/web/src/ with typed components from src/web/src/components/icons/ (177/177 swapped, 24 new components, R1/R2 unified, R3 variant on 0.125-unit deviation)
- [X] T023 [US2] Replace raw path and emblem usages in src/mobile/src/ with typed components from src/mobile/src/components/icons/ (0 swaps — 5/5 sites verified blocked inside uncompilable RegistrationScreen.tsx per keep-and-document rule)
- [X] T024 [P] [US2] Migrate test hooks in src/web/ (including src/web/e2e/) to stable data-testid identifiers and remove obsolete legacy CSS hook classes (32/32 fixed, 1478/1478 green; global-search-panel hook removed)
- [X] T025 [P] [US2] Migrate test hooks in src/mobile/src/ to stable test identifiers and remove obsolete legacy hook classes (0 added/0 removed — compiling files already stable via roles + icon IDs; 10 entries blocked inside uncompilable files per keep-and-document rule)
- [X] T026 [US2] Verify US2: run path/emblem scans (zero outside icon modules), icon accessibility audit, and unit/component suites for src/web/ and src/mobile/; record results in specs/015-web-api-hygiene-cleanup/audit/verification-us2.md (web 1478/1478 green; D-US2-01 7 emoji sites + D-US2-04 mobile no-suite open)

---

## Phase 5: User Story 3 — Backend behavior unchanged with cleaner internals (Priority: P2)

**Goal**: Dead/duplicated code removed, conventions unified, magic values externalized, leaks redacted — identical routes, contracts, status codes, behavior

**Independent Test**: Before/after response comparison on touched routes plus existing contract/integration suites with zero differences (Quickstart Scenarios 4–5)

- [X] T027 [P] [US3] Audit dead code and duplication per service in src/api/ (reference search incl. config/reflection/generated references) and file findings in specs/015-web-api-hygiene-cleanup/audit/findings-us3-deadcode.md
- [X] T028 [P] [US3] Audit DTO/validation/error convention drift per service in src/api/ against specs/015-web-api-hygiene-cleanup/audit/conventions/ and file findings in specs/015-web-api-hygiene-cleanup/audit/findings-us3-conventions.md
- [X] T029 [P] [US3] Audit hardcoded magic values and log/response boundary leaks per service in src/api/ and file findings in specs/015-web-api-hygiene-cleanup/audit/findings-us3-leaks.md
- [X] T030 [US3] Delete dead code (only with reference search + passing tests + runtime evidence; keep-and-document all uncertain cases) and remove duplication in src/api/ (S1: 0 deletions negative-result + M2 proto kept pending owner legs; S2: INIT_PAGE + 6 dead mapper directions deleted, 3 supports unified; S3: 6 files deleted incl. M1 KafkaConfig; cross-service 016/017/018 referred to coordinated extraction)
- [X] T031 [US3] Unify DTO/validation/error conventions in src/api/ to the recorded Convention Records (S1: CONV-001–003 unified; S2: 004+006 unified, 005/007/008 + message-split recorded intentional 5→9; S3: 010/011/013 unified codes-preserved, 009 barred per ruling, 012 + 500-shape recorded intentional; no silent unification)
- [X] T032 [US3] Externalize environment-dependent values, create single-definition named constants, redact secrets/tokens/credentials from logs and responses in src/api/, and add negative tests per touched boundary (S1: 1 ext + 3 const groups + 2 redacted + 7 tests; S2: full search/dashboard constants + 5 leak redactions + 9 new test classes; S3: AuthPolicyConstants/RedisKeyNamespaces/Redactor + TTL/path ext + 12 tests; IAE-echo revert per FR-010 recorded)
- [X] T033 [US3] Verify US3: run before/after comparison from specs/015-web-api-hygiene-cleanup/audit/baseline/ (valid-path identical; S1-#5 + S2-#76 approved 500→400 PDs), suites S1 36/36 + S2 956/957 + S3 572/572, secret scans clean; record in verification-us3.md (D1 S1 checkstyle unused-import blocks verify; 5 anomalies preserved)

---

## Phase 6: User Story 4 — Single consolidated review across parallel workstreams (Priority: P2)

**Goal**: One conflict-free consolidated specification with full traceability

**Independent Test**: Merge reviewer outputs, validate schemas, confirm zero overlapping ownership and zero unresolved conflicts (Quickstart Scenario 6)

**Dependencies**: Requires completed findings and verification records from Phases 3–5

- [X] T034 [US4] Merge all findings, icon catalogs, and convention records into specs/015-web-api-hygiene-cleanup/audit/consolidation-record.json and validate against specs/015-web-api-hygiene-cleanup/contracts/ (118 findings 1:1, Ajv + structural PASS, 0 unresolvedConflicts)
- [X] T035 [US4] Resolve all overlapping/conflicting findings by single-ownership reassignment with cross-references in specs/015-web-api-hygiene-cleanup/audit/consolidation-record.json (0 reassignments needed; 2 cross-refs fixed reciprocal + 1 rationale correction; schema PASS)
- [X] T036 [US4] Verify traceability (every finding → one owner → one acceptance criterion → one verification result) and record the outcome in specs/015-web-api-hygiene-cleanup/audit/verification-us4.md (118/118 traced, 0 conflicts, 66% pass with 40 pending homed)

---

## Final Phase: Polish & Cross-Cutting Concerns

**Purpose**: Release-gate evidence, governance artifacts, and sign-off

- [X] T037 Assemble gate-evidence index (coverage reports, scan outputs, comparison logs, snapshot reports, threat-model notes) in specs/015-web-api-hygiene-cleanup/audit/gate-evidence.md and write ASD-STE100 status reports (28 entries; PASS-WITH-KNOWN-OPENS, sign-off belongs to T039)
- [X] T038 Record threat-model notes and any exception-ledger entries (sole-owner approved, with owner/rationale/risk/expiry/remediation) in specs/015-web-api-hygiene-cleanup/audit/ for touched auth/scoping surfaces (TM-01–11; EX-015-T038-01/02 expiry 2027-03-06; V-01–V-08 stays under CE-015-01)
- [X] T039 Run full in-scope suites per layer (unit, integration, contract, cross-stack E2E, critical-journey Playwright, mobile E2E on iOS + Android) and record sign-off in specs/015-web-api-hygiene-cleanup/audit/sign-off.md (NOT SIGNED OFF — web 1477/1478 flake-green, S1 D1 blocks verify, S2 956/957 D3-only, S3 572/572 SpotBugs-env, E2E deferred Node≥22; blockers enumerated)

---

## Dependencies & Execution Order

```text
Phase 1 (Setup: T001–T005)
  → Phase 2 (Foundational: T006–T010) ⚠️ blocking gate
      → Phase 3 (US1 P1: T011–T018) ─┐
      → Phase 4 (US2 P1: T019–T026) ─┤ independent after Phase 2
      → Phase 5 (US3 P2: T027–T033) ─┘ (T021 owner-approval may overlap T022–T023 start)
  → Phase 6 (US4 P2: T034 → T035 → T036) — requires Phases 3–5 outputs
  → Final (T037–T039; T039 last)
```

- US1, US2, US3 are mutually independent after Phase 2 (disjoint surfaces: structure/styles, icons/selectors, backend).
- US4 depends on US1–US3 outputs. Final phase depends on US4.
- Within backend (T027–T029) and within audits (T011/T012, T019/T020, T024/T025), tasks run in parallel across disjoint files.

## Parallel Execution Examples

**Setup audits (disjoint inventory files)**:
```text
Parallel: T002 (audit/mobile-inventory.md) + T003 (audit/backend-inventory.md) after T001 starts
Sequential: T004 (baseline capture) after T003; T005 (toolchain) anytime in Phase 1
```

**US1 remediation (disjoint surfaces)**:
```text
Parallel: T011 (web audit) + T012 (mobile audit)
Sequential: T013 → T014 (same web layout files may overlap); T017 parallel with T016 (different trees)
```

**US3 backend audits (per-service disjoint files)**:
```text
Parallel: T027 + T028 + T029 (different finding files; split further per service across reviewers)
Sequential: T030 → T031 → T032 (same service files converge); T033 last
```

## Implementation Strategy

- **MVP scope**: Phases 1–3 (Setup + Foundational + US1) — delivers the uniform accessible page shell and proves the audit→remediate→verify loop.
- **Increment 2**: Phase 4 (US2) — typed icons plus stable selectors; independently shippable.
- **Increment 3**: Phase 5 (US3) — backend cleanup with behavior-parity proof; independently shippable.
- **Close-out**: Phase 6 + Final — single consolidated record and release-gate sign-off.
- **Parallel discipline**: at most 5 reviewers at a time, disjoint module assignment, no two reviewers on the same file, findings merged into one conflict-free record (FR-014).
