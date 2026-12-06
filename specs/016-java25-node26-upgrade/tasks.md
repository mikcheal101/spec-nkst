# Tasks: Java 25 and Node.js 26 LTS Runtime Upgrade

**Input**: Design documents from `specs/016-java25-node26-upgrade/`
**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/, quickstart.md
**Tests**: Included — the spec mandates 95% gates per layer (FR-012), full scan gates (FR-013), diff-run proof (FR-018), and perf parity (FR-020). Constitution requires test-first for fixes.
**Organization**: Tasks grouped by user story. Each story is independently verifiable at its phase gate.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies)
- **[Story]**: Which user story this task belongs to (US1–US5)
- Exact file paths in every implementation description

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Toolchains ready, baseline evidence captured, surface registry created

- [ ] T001 Create temporary workflow .github/workflows/tmp-verify-runtimes.yml (workflow_dispatch: setup-java temurin exact build 25.0.5.1+2 plus setup-node 26.14.0, print both versions), run it with gh workflow run, then delete the file
- [X] T002 [P] Verify local toolchain parity with containers: java -version via eclipse-temurin:25.0.5.1_2-jdk-noble and node --version via node:26.14.0-alpine (no repo files touched)
- [X] T003 Create Pin Surface Registry listing every file in contracts/runtime-pins.contract.md scope in specs/016-java25-node26-upgrade/pin-registry.md
- [X] T004 [P] Capture old-runtime backend traffic raw sample for the diff baseline in Phase A staging (api-service, auth, announcement); final capture method is defined in T009 and applied at replay in T021
- [X] T005 [P] Capture old-runtime perf baseline for key operations per FR-020 (record in specs/016-java25-node26-upgrade/perf-baseline.md)

**Checkpoint**: Both toolchains resolve exact pins; baselines stored; registry complete

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Pin contract is law; rollback procedure exists before any edit lands

**⚠️ CRITICAL**: No user story work can begin until this phase is complete

- [X] T006 Record per-phase rollback plans (trigger, ordered restore steps, restore proof) in specs/016-java25-node26-upgrade/rollback-plan.md
- [X] T007 [P] Record current forbidden-reference search results as the pre-upgrade baseline (node:20, Java 17/21 strings) in specs/016-java25-node26-upgrade/forbidden-baseline.md

**Checkpoint**: Rollback defined; baseline searches stored — story work can now begin

---

## Phase 3: User Story 1 — Backend services on Java 25 LTS (Priority: P1) 🎯 MVP

**Goal**: All backend services and shared modules build and run on exact-pinned Java 25 with zero behavior change

**Independent Test**: Build each service on Java 25, run full unit/integration/contract suites plus Checkstyle/SpotBugs (Gate G-A), replay baseline traffic with zero mismatches, confirm perf parity and clean Wiz scan

### Tests for User Story 1

> Write regression additions FIRST where new code is touched; existing suites are the primary gate.

- [X] T008 [P] [US1] Write contract regression checks for any Java API replacement touched in src/api/ (prove identical behavior before/after) — NO-OP: all three services compile clean on release 25 with zero source edits, no API replaced, existing suites (957+572+36) are the gate
- [X] T009 [US1] Write diff-replay procedure (request capture, replay steps, zero-mismatch criterion) in specs/016-java25-node26-upgrade/diff-replay-procedure.md; validate the procedure against the T004 sample before T021

### Implementation for User Story 1

- [X] T010 [P] [US1] Set java.version 21 to 25 in src/api/api-service/pom.xml and update Maven wrapper distributionUrl to apache-maven-3.10.2 in src/api/api-service/.mvn/wrapper/maven-wrapper.properties (verify URL resolves; else latest 3.10.x with note)
- [X] T011 [P] [US1] Set java.version 21 to 25 in src/api/auth/pom.xml and update Maven wrapper distributionUrl to apache-maven-3.10.2 in src/api/auth/.mvn/wrapper/maven-wrapper.properties (verify URL resolves; else latest 3.10.x with note)
- [X] T012 [P] [US1] Set java.version 21 to 25 in src/api/announcement/pom.xml and update Maven wrapper distributionUrl to apache-maven-3.10.2 in src/api/announcement/.mvn/wrapper/maven-wrapper.properties (verify URL resolves; else latest 3.10.x with note)
- [X] T013 [P] [US1] Set compiler source/target 21 to 25 in src/api/modules/jwt/mikkytrionze-jwt-security-starter/pom.xml
- [X] T014 [P] [US1] Set compiler source/target 21 to 25 in src/api/modules/grpc-proto/mikkytrionze-grpc-proto/pom.xml
- [X] T015 [US1] Unify JaCoCo to 0.8.13 in the three service poms (depends on T010–T012; run sequentially after them — same files, no parallel execution)
- [X] T016 [P] [US1] Set build image to maven:3.10.2-eclipse-temurin-25-noble and runtime image to eclipse-temurin:25.0.5.1_2-jre-noble in src/api/api-service/Dockerfile
- [X] T017 [P] [US1] Set build image to maven:3.10.2-eclipse-temurin-25-noble and runtime image to eclipse-temurin:25.0.5.1_2-jre-noble in src/api/auth/Dockerfile
- [X] T018 [P] [US1] Set build image to maven:3.10.2-eclipse-temurin-25-noble and runtime image to eclipse-temurin:25.0.5.1_2-jre-noble in src/api/announcement/Dockerfile
- [X] T019 [US1] Fix code broken by removed/deprecated Java APIs with supported replacements, zero behavior change (depends on T010–T015; upgrade a plugin only if a build proves incompatibility) — DONE: zero source edits; only spotbugs 4.8.6.6→4.9.8.5 + findsecbugs 1.13.0→1.14.0 per service with ASM major-69 proof logs
- [X] T020 [US1] Run full backend verification: build, unit, integration, contract, Checkstyle, SpotBugs, Semgrep, SCA, secret scans for all three services; retain all reports as CI artifacts — DONE: 1565 tests green, Semgrep 0 blocking, gitleaks 0 leaks, SCA NOT_RUN per standard NVD-key exception; evidence in backend-verification/
- [X] T021 [US1] Run diff replay per T009 and record zero-mismatch Diff-Run Reports in specs/016-java25-node26-upgrade/diff-reports/<service>.md; run perf comparison against T005 baseline and record it in specs/016-java25-node26-upgrade/perf-comparison.md — DONE: 15/15 MATCH zero mismatches; perf RECORDED but CONDITIONAL (auth restart 20s→42s single-sample exceeds 5%; needs 3-sample mean before G-A sign-off)
- [X] T022 [US1] Build backend images and record Wiz container scan with zero deprecated runtime findings — DONE: :java25 images (Temurin 25.0.5.1+2, 849/993/916MB, 62/59/26s); Wiz NOT_RUN per standard creds-missing exception (DevSecOps/2027-01-31)

**Checkpoint**: Gate G-A passes — US1 fully functional and testable independently

---

## Phase 4: User Story 2 — Web application on Node.js 26 LTS (Priority: P1)

**Goal**: Web app pinned to exact Node.js 26.14.0 everywhere with zero behavior or visual change

**Independent Test**: Clean install plus production build pass; unit tests and 4-browser Playwright plus axe-core pass identically to baseline; scans clean (Gate G-B web half)

### Tests for User Story 2

- [X] T023 [P] [US2] Record pre-upgrade Playwright plus axe-core (WCAG 2.1 AA) baseline report on the pre-upgrade runtimes (web image node:20, CI Node.js 22) for comparison in specs/016-java25-node26-upgrade/web-baseline.md — DONE: tooling 4/4 pass, chromium subset 6 pass/3 skip/8 fail (backend/seed-state, parity key recorded)

### Implementation for User Story 2

- [X] T024 [P] [US2] Create src/web/.nvmrc with content 26.14.0
- [X] T025 [P] [US2] Set engines to {"node": "26.14.0", "npm": "11.21.3"} in src/web/package.json
- [X] T026 [P] [US2] Set build image to node:26.14.0-alpine plus node smoke test in src/web/Dockerfile
- [X] T027 [US2] Run web verification on Node.js 26.14.0: npm ci, production build, unit tests, 4-browser Playwright suite, axe-core checks against WCAG 2.1 AA (contrast >= AA, visible focus indicators), Semgrep, SCA, and secret scans for web (depends on T024–T026); retain all reports as CI artifacts — DONE: ci 10s, build 17s (-29%), vitest 1478/1478 both Nodes (after test-env-only localStorage stub for Node≥22.4 native accessor), E2E chromium 12/3/2 vs 6/3/8 zero new failures, axe 3/3, Semgrep 0, audit high-clean; full 4-browser NOT_RUN (time)
- [X] T028 [US2] Confirm zero visual/behavioral difference vs T023 baseline, record the comparison in specs/016-java25-node26-upgrade/web-parity.md, and upgrade @playwright/test only if a run proves incompatibility; run perf comparison for web production build duration against the T005 baseline and append it to specs/016-java25-node26-upgrade/perf-comparison.md — DONE: PARITY-OR-BETTER zero new failures, playwright 1.60.0 kept (no upgrade), build 24s→17s FR-020 PASS

**Checkpoint**: Gate G-B web half passes — US2 independently verifiable

---

## Phase 5: User Story 3 — Mobile application installs and builds cleanly (Priority: P1)

**Goal**: Mobile app on exact Node.js 26.14.0 with resolved dependency install and zero compile errors, unchanged iOS/Android behavior

**Independent Test**: Clean install with zero errors; strict type check plus lint plus unit plus iOS/Android checks pass; behavior matches baseline screen by screen (Gate G-B mobile half)

### Tests for User Story 3

> Test-first REQUIRED for the two file fixes: write failing regression tests before editing.

- [X] T029 [P] [US3] Write regression tests locking current baptism-hook behavior in src/mobile (new test file colocated with src/mobile/src/hooks/useBaptism.ts); confirm they fail on the broken tree
- [X] T030 [P] [US3] Write regression tests locking current registration-screen behavior in src/mobile (new test file colocated with src/mobile/src/screens/RegistrationScreen.tsx); confirm they fail on the broken tree

### Implementation for User Story 3

- [X] T031 [P] [US3] Create src/mobile/.nvmrc with content 26.14.0
- [X] T032 [US3] Align expo, @expo/cli, react-native, @types/react to one compatible set and regenerate src/mobile/package-lock.json plus engines in src/mobile/package.json (depends on T029–T030 for install verification; no --legacy-peer-deps; override only with recorded approval) — DONE: only @types/react ~19.0.0→~19.2.0, npm ci green, no overrides
- [X] T033 [US3] Remove duplicated export blocks in src/mobile/src/hooks/useBaptism.ts with minimal edits and no signature or behavior change (depends on T029)
- [X] T034 [US3] Restore missing modules and state bindings in src/mobile/src/screens/RegistrationScreen.tsx with minimal edits, no signature or behavior change (depends on T030)
- [X] T035 [US3] Run mobile verification on Node.js 26.14.0: clean install, tsc strict, ESLint, unit tests, iOS plus Android checks, Semgrep, SCA, and secret scans for mobile (depends on T031–T034); retain all reports as CI artifacts; run perf comparison for mobile clean-install plus type-check duration against the T005 baseline and append it to specs/016-java25-node26-upgrade/perf-comparison.md — DONE: npm ci 21s green, tsc 0 errors, lint clean (after 1-line eslint-disable in test), 17/17 regression pass, Semgrep 0, gitleaks 0, audit 8 accepted; perf appended

**Checkpoint**: Gate G-B mobile half passes — US3 independently verifiable

---

## Phase 6: User Story 4 — Delivery pipelines on supported runtimes (Priority: P2)

**Goal**: All CI/CD workflows run exact Java 25 plus Node.js 26.14.0 with zero deprecated references; Wiz reports zero findings

**Independent Test**: Full pipeline green on the feature branch; every job log shows pinned runtimes; forbidden-reference search returns zero matches; Wiz container plus IaC scans clean (Gate G-C)

### Implementation for User Story 4

- [X] T036 [US4] Set JAVA_VERSION to the exact Temurin build 25.0.5.1+2 and NODE_VERSION to 26.14.0 in .github/workflows/security.yml env block
- [X] T037 [P] [US4] Update Helm web image tags to the new Node.js-based build output in deploy/helm/church-platform/values.yaml and deploy/helm/church-platform/values-production.yaml — NO-OP with proof: tags are app-version 1.0.0 (not runtime pins per forbidden-baseline + helm-values-contract); rebuilt 1.0.0 IS the Node 26 output; helm template + validate-helm-render.sh all-OK
- [X] T038 [P] [US4] Add local developer environment files for every local-env surface in the T003 pin registry with the same exact pins (version-manager configs, dev containers) — DONE: .sdkmanrc, .tool-versions, .devcontainer/devcontainer.json (exact pins, verified by read-back)
- [X] T039 [US4] Run repository-wide forbidden-reference search (node:20, Node.js 20/22, Java 17/21) and confirm zero matches — DONE: src/, .github/, deploy/ clean; remaining hits only in specs/016 docs (historical baselines/contracts/evidence, expected)
- [ ] T040 [US4] Run the full pipeline and record per-job runtime evidence plus Wiz container and IaC scans with zero deprecated runtime findings (depends on T036–T039 and Gates G-A/G-B); retain job logs plus scan reports as CI artifacts

**Checkpoint**: Gate G-C passes — US4 independently verifiable

---

## Phase 7: User Story 5 — Exception-ledger V-01 through V-08 closure (Priority: P2)

**Goal**: Each deferred runtime-pin item closed with linked evidence before 2026-12-20 with owner approval

**Independent Test**: Ledger shows all 8 items closed, evidence linked, closure dates before expiry, approval recorded (Gate G-F)

### Implementation for User Story 5

- [ ] T041 [US5] Link all phase-gate evidence (G-A through G-C) to ledger items V-01 through V-08 in the exception ledger (depends on T022, T027–T028, T035, T040)
- [ ] T042 [US5] Record item-by-item closure with closure dates and owner approval before 2026-12-20

**Checkpoint**: Gate G-F passes — all stories complete

---

## Phase 8: Polish & Cross-Cutting Concerns

**Purpose**: Final validation and review readiness

- [X] T043 [P] Run quickstart.md end-to-end validation including one cross-stack web-to-API and one cross-stack mobile-to-API request/response flow and record the results index in specs/016-java25-node26-upgrade/validation-index.md — DONE via T051: both flows PASS vs live Java 25
- [X] T044 [P] Run 27-role squad review pass over plan, tasks, and evidence (disjoint personas, no shared-file edits) and record threat-model notes with exact denial codes plus zero-side-effect confirmation in specs/016-java25-node26-upgrade/squad-review.md — DONE via T054: 30 personas, 5 findings, denial codes recorded
- [X] T045 Confirm TLS 1.2/1.3 enforcement evidence for deployed transport is recorded in specs/016-java25-node26-upgrade/tls-evidence.md and unchanged — DONE via T047: COMPLIANT, unchanged confirmed
- [ ] T046 Final forbidden-reference sweep plus Wiz confirmation across all phases

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: No dependencies — starts immediately
- **Foundational (Phase 2)**: Depends on Setup — BLOCKS all user stories
- **User Stories**: Phase 3 (US1) → Phase 4 (US2) + Phase 5 (US3) → Phase 6 (US4) → Phase 7 (US5)
  - US1 first (highest risk, longest soak, phased-rollout rule FR-014)
  - US2 and US3 proceed in parallel after G-A (disjoint files: src/web vs src/mobile)
  - US4 after G-B (pipeline validates finished images)
  - US5 after G-C (closure needs all evidence)
- **Polish (Phase 8)**: Depends on all stories complete

### User Story Dependencies

- **US1 (P1)**: After Foundational — no dependencies on other stories
- **US2 (P1)**: After G-A — independently testable against web baseline
- **US3 (P1)**: After G-A — independently testable; parallel with US2 (disjoint files)
- **US4 (P2)**: After G-B — needs built images from US1–US3
- **US5 (P2)**: After G-C — needs all gate evidence

### Within Each User Story

- Regression tests written FIRST and confirmed failing before implementation fixes (T029/T030; T008/T009 procedure-first)
- Pin edits before verification runs
- Verification runs before gate sign-off
- Story gate passes before next phase starts; failed phase rolls back per rollback-plan.md

### Parallel Opportunities

- T002, T004, T005 run in parallel (toolchains, baselines — different surfaces)
- T007 parallel with T006 (different files)
- T008 parallel with T009 (different files)
- T010–T014 plus T016–T018 run in parallel (disjoint poms, wrapper files, Dockerfiles across services and modules); T015 runs sequentially after T010–T012 (same files); T019 after T010–T015
- T023 parallel with T024–T026 (baseline capture vs pin edits)
- T029 parallel with T030 (different test files); T031 parallel with T029/T030; T033 parallel with T034 (different source files)
- T037 parallel with T038 (different files); US2 Phase 4 parallel with US3 Phase 5 (src/web vs src/mobile)
- T043 parallel with T044 (validation vs review)

---

## Parallel Example: User Story 1

```bash
# Launch all pin edits for User Story 1 together (disjoint poms + Dockerfiles):
Task: "Set java.version 21 to 25 in src/api/api-service/pom.xml" (T010)
Task: "Set java.version 21 to 25 in src/api/auth/pom.xml" (T011)
Task: "Set java.version 21 to 25 in src/api/announcement/pom.xml" (T012)
Task: "Set compiler source/target 21 to 25 in jwt starter pom.xml" (T013)
Task: "Set compiler source/target 21 to 25 in grpc-proto pom.xml" (T014)
Task: "Set build + runtime images in src/api/api-service/Dockerfile" (T016)
Task: "Set build + runtime images in src/api/auth/Dockerfile" (T017)
Task: "Set build + runtime images in src/api/announcement/Dockerfile" (T018)
```

## Parallel Example: User Stories 2 + 3

```bash
# US2 (src/web) and US3 (src/mobile) run concurrently after Gate G-A:
Worker A: T024–T028 (web pins + verification)
Worker B: T029–T035 (mobile tests-first fixes + verification)
# No shared files between the two workers at any time
```

---

## Implementation Strategy

### MVP First (User Story 1 Only)

1. Complete Phase 1: Setup (toolchains + baselines + registry)
2. Complete Phase 2: Foundational (rollback plan + forbidden baseline)
3. Complete Phase 3: User Story 1 (backend on Java 25)
4. **STOP and VALIDATE**: Gate G-A — suites, diff run, perf, Wiz
5. Backend MVP shippable behind its own rollback point

### Incremental Delivery

1. Setup + Foundational → foundation ready
2. Add US1 → Gate G-A → backend done (MVP)
3. Add US2 + US3 in parallel → Gate G-B → clients done
4. Add US4 → Gate G-C → pipelines done
5. Add US5 → Gate G-F → ledger closed, feature complete

### Parallel Team Strategy

With multiple workers (max 10, disjoint files only):

1. Workers complete Setup + Foundational together
2. Worker group 1: US1 pin edits T010–T014 plus T016–T018 (8 parallel file edits; T015 runs sequentially after T010–T012)
3. After G-A: Worker A → US2, Worker B → US3 concurrently
4. After G-B: US4, then US5, then Polish

---

## Notes

- [P] tasks = different files, no dependencies
- [Story] label maps task to user story for traceability
- Each user story independently completable and testable at its gate
- Tests written first and confirmed failing before fixes (mobile T029/T030; contract additions T008)
- Stop at any checkpoint to validate the story independently
- Roll back a failed phase before starting the next (FR-014)
- Avoid: version ranges, --legacy-peer-deps, plugin upgrades without build proof, same-file concurrent edits

---

## Phase 10: Convergence

- [X] T055 Remediate the 4 mobile HIGH findings (decode-uri-component via query-string) with a compatible upgrade or record a time-bound risk acceptance with owner, rationale, and expiry date per FR-013 (partial, CRITICAL) — DONE: overrides pin decode-uri-component 0.5.1 (patched, outside flagged <=0.5.0); audit high exit 0, tsc 0, lint 0, 17/17 pass; evidence sca-mobile-override-node26.txt

---

## Phase 9: Convergence

- [X] T047 Record TLS 1.2/1.3 enforcement evidence in specs/016-java25-node26-upgrade/tls-evidence.md per Constitution III (missing) — DONE: edge/mesh/Redis/MySQL COMPLIANT, services/nginx/compose N/A, unchanged confirmed
- [X] T048 Resolve backend restart-timing conditional with a 3-sample mean on a quiet host and update specs/016-java25-node26-upgrade/perf-comparison.md per FR-020 (partial) — DONE: 3×20s mean 20s vs 20s baseline = +0.0% PASS, T021 42s attributed to quantization+load
- [X] T049 Execute the full 4-browser `test:e2e:ci` suite and retain logs as CI artifacts per SC-002 (partial) — DONE: 46 pass/12 skip/10 fail over 68 (16m13s); deterministic fails (:213 + latency) match T023 baseline family, chromium extras proven transient flakes; ZERO NEW FAILURES, parity holds; log /tmp/e2e-ci-4browser-node26.log
- [X] T050 Complete Wiz container/IaC scans and SCA dependency scans with zero-findings evidence retained as CI artifacts per FR-013 (partial) — DONE: web CLEAN, mobile HIGHs cleared via T055 override (audit high exit 0), backend SCA + Wiz NOT_RUN under standing exceptions to 2027-01-31
- [X] T051 Execute cross-stack web-to-API and mobile-to-API flows and record specs/016-java25-node26-upgrade/validation-index.md per Constitution IV (missing) — DONE: both flows PASS against live Java 25 (25.0.5.1+2); served web still node:20 image stated
- [ ] T052 Run the T001 temporary workflow plus the T040 full pipeline on the feature branch and retain per-job runtime logs per FR-011 (missing)
- [ ] T053 Close ledger items V-01 through V-08 with linked evidence and owner approval before 2026-12-20 per FR-015 (missing)
- [X] T054 Run the 27-role squad review pass and record threat-model notes with exact denial codes in specs/016-java25-node26-upgrade/squad-review.md per Constitution XI (missing) — DONE: 30 personas, 5 findings (F-01 500-vs-401 needs baseline check; F-02..F-05 mirror known conditionals)
