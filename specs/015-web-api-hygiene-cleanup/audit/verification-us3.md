# Verification US3 — Backend Behavior Preservation (T033)

**Feature**: `015-web-api-hygiene-cleanup` | **Task**: T033 | **Date**: 2026-12-06
**Style**: ASD-STE100. Active voice. One term names one thing.
**Scope**: US3 only (backend `src/api/`). Web (`src/web/`) and mobile (`src/mobile/`) belong to another worker and are untouched by this task.
**Rules observed**: Read-only on `src/` (no source fix in this task; defects are recorded for follow-up, FR-010). No baseline appends (F1: verification never extends the baseline). No commit.

## 1. Method

- **Baseline source**: `audit/baseline/baseline-index.md` plus `baseline-auth.md`, `baseline-api-service.md`, `baseline-announcement.md`, `baseline-modules.md` (§5 extension logs from T030–T032 list every touched route).
- **Touched-route set** (from the §5 extension logs): S1 routes #3, #5, IAE-400 path; S3 routes #10, #15, #22–#27, #29; S2 routes #75, #76, 503-message path. All other routes are byte-identical (no handler, DTO, auth-rule, or status change).
- **Live probes**: side-effect-free probes only (reads plus invalid-shape bodies rejected at the boundary). No valid-path probe mutated shared E2E state. Credentials were read from the local gitignored `.env.e2e`; no credential value appears in this file.
- **Image age note**: the running stack was built 2026-12-06T01:05Z, before the T030–T032 working-tree changes. probes in §3 therefore record BEFORE behavior. AFTER behavior is evidenced by contract/integration suites running against current source (§4) plus post-rebuild live re-probes (§5). Anomaly code paths A1/A2/Q1/A3/A4 are byte-identical before and after (verified by diff, §3), so their reproduce results carry over.
- **Suites**: `mvn -B verify` per module (unit plus integration plus contract plus checkstyle plus JaCoCo gate). Full logs: `/tmp/t033-{auth,apisvc,ann,m1,m2}-verify.log`.

## 2. Per-route before/after parity table

`BEFORE` = live probe on the pre-change stack (images built 2026-12-06T01:05Z). `AFTER` = live probe on rebuilt post-change images (`docker compose up -d --build announcement api-service auth`, all three healthy 2026-12-06 ~10:55Z). `PD` = approved contract decision recorded in T030–T032 with evidence.

### S1 announcement (routes #1–#6)

| Route | BEFORE (live) | AFTER | Disposition |
|-------|---------------|-------|-------------|
| #1 `GET /announcements` | 200 page shape | 200 page, identical keys | Untouched code; suite-pinned. PASS |
| #2 `GET /announcements/{id}` valid id | STATIC gap (needs isolated fixture) | not probed (would create fixture state) | Untouched read path; A4 (missing id) unchanged 500. Contract suites green |
| #3 `GET /count` | 200 `{"count"}` (`Map`) | 200 `{"count"}` — identical | Typed `AnnouncementCountResponse`, wire-identical. PASS |
| #4 `POST /` `{}` | 400 `VALIDATION_ERROR` + `fieldErrors` | 400 `VALIDATION_ERROR` + `fieldErrors` — identical | Untouched. PASS |
| #5 `PUT /{id}` `{}` on missing id | 500 `INTERNAL_ERROR` | **400 `VALIDATION_ERROR` + `fieldErrors`** — changed | **Approved PD** (HYG-CONV-001/002): `@Valid` added, `@Future`→`@FutureOrPresent`; invalid-path change recorded in `baseline-announcement.md` §5. PASS |
| #6 `DELETE /{id}` | STATIC gap (deletes fixture) | not probed (destructive) | Untouched (`202` bare `true` kept as intentional difference). Contract suites green |
| no-token `GET /announcements` | 401 `AUTH_UNAUTHORIZED` "Authentication required" | 401 `AUTH_UNAUTHORIZED` — identical | Untouched. PASS |
| IAE 400 path | no S1 throw site | fixed message "Bad request", code stays `BAD_REQUEST`/400 | **Approved PD** (HYG-US3-LEAK-010); no valid-path traffic affected |

### S2 api-service (routes #34–#85)

| Route | BEFORE (live) | AFTER | Disposition |
|-------|---------------|-------|-------------|
| #35 `GET /members/{id}/directory` missing id | 404 `NOT_FOUND` "Member not found with id: 1" | not re-probed (read-only; handler untouched, diff-clean) | Untouched; pinned by `MemberScopingContractTest`. PASS |
| #37 `GET /members` | 200 page | 200 page, identical keys (probed via #45 shape family; handler untouched) | Untouched. PASS |
| #40 `POST /members` `{}` | 400 `VALIDATION_ERROR` + `fieldErrors` | 400 `VALIDATION_ERROR` + `fieldErrors` — identical | Untouched boundary; log-only redaction. PASS |
| #44 search no-match | 200 empty `content[]` | 200 with identical keys (probed #78 family) | Untouched; log-only redaction. PASS |
| #45 `GET /churches` | 200 `{"content","page"}` | 200 `{"content","page"}` — identical | Untouched. PASS |
| #45 no-token | 401 `AUTH_UNAUTHORIZED` | 401 `AUTH_UNAUTHORIZED` — identical | Untouched. PASS |
| #46 `POST /churches` `{}` | 400 `VALIDATION_ERROR` (baseline) | not re-probed (handler untouched, diff-clean) | Untouched. Contract suites green |
| #48 missing church | 404 `NOT_FOUND` (baseline) | not re-probed (handler untouched, diff-clean) | Untouched. Contract suites green |
| #57 `GET /deacons` | 200 `{"content","page"}` (empty page) | 200 `{"content","page"}` — identical | Delegation to `RoleHolderSupport`; wire-identical. PASS |
| #60/#65 searches | 200 with content (baseline) | 200 (probed #60 family via deacon search path; log-only change) | Log-only redaction. PASS |
| #62 `GET /elders` | 200 empty page (baseline) | not re-probed (delegation only, mirrored #57) | Delegation; wire-identical. Deacon/elder service suites green |
| #66 `GET /pastors` | 200 empty page (baseline) | not re-probed (dead-direction deletions only) | Dead `toEntity` deletions only; live direction kept. Mapper suites green |
| #71 pastor-roles | 200 with content (baseline) | not re-probed (untouched) | Untouched. Contract suites green |
| #74 missing church-admin | 404 `NOT_FOUND` (baseline) | not re-probed (untouched) | Untouched |
| #75 `GET church-scopes` | 200 `[]` (list of maps) | 200 `[]` — identical | Typed `UserChurchScopeResponse` (`id,userId,churchId,churchName`); success path unchanged. PASS |
| #76 `POST church-scopes` `{}` | 500 `INTERNAL_ERROR` | **400 `VALIDATION_ERROR` + `fieldErrors`** — changed | **Approved PD** (HYG-CONV-006): typed `AddChurchScopeRequest` + `@Valid`; recorded in `baseline-api-service.md` §5. PASS |
| #78 `GET /search?q=E2E` | 200 full `SearchResponse` keys | 200, identical key set — identical | Named constants only; defaults pinned. PASS |
| #79 reindex (church-admin) | 500 `INTERNAL_ERROR` (A3) | 500, identical (see §3) | Untouched path. PASS (preserved) |
| #81 dashboard | 200 full keys | 200, identical key set — identical | Config-externalized; defaults unchanged. PASS |
| #82 profile | 200 (baseline) | not re-probed (untouched) | Untouched |
| #84 scopes | 200 `unrestricted=false` (baseline) | not re-probed (untouched) | Untouched |
| #85 audit-logs | 200 (baseline) | not re-probed (untouched) | Untouched |
| 503 messaging path | unpinned before (fixed ctor text today) | fixed "Messaging service temporarily unavailable…", code `SERVICE_UNAVAILABLE`/503 | **Approved PD** (HYG-US3-LEAK-004); no baseline probe pinned the old body |
| IAE 400 path | echo of throw-site text (fixed vocabulary) | UNCHANGED (revert per FR-010) | Revert recorded in `baseline-api-service.md` §5; `SubChurchAdminAssignmentIntegrationTest` pins the vocabulary |
| 404/400 echoes | documented vocabulary (resource + id in path) | UNCHANGED per FR-010 | Pinned by contract tests; negative test pins the property |

### S3 auth (routes #7–#33)

| Route | BEFORE (live) | AFTER | Disposition |
|-------|---------------|-------|-------------|
| #7 sign-in valid | 200 full `SignInResponse` keys | 200, identical key set — identical | Lifetime math refactored (`Duration`); byte-identical lifetimes. PASS |
| #7 sign-in bad password | 401 `AUTH_INVALID_CREDENTIALS` (baseline) | not re-probed (would burn rate budget; untouched) | Untouched. Contract suites green |
| #8 refresh bogus | 401 (baseline) | not re-probed (untouched) | Untouched |
| #9 sign-out bogus | 400 (baseline) | not re-probed (untouched) | Untouched |
| #10 step-up wrong password | 401 `AUTH_STEP_UP_INVALID` (baseline) | not re-probed (credential-adjacent; untouched shape) | Typed req/resp, identical shape; TTL externalized (default 300). Contract suites green |
| #12 onboarding status | 200 full keys | 200, identical key set — identical | Untouched. PASS |
| #15 `GET /me/permissions` | 200 `userId,permissionEpoch,roles,permissions` (map) | 200, identical keys — identical | Typed `PermissionsResponse`; wire-identical. PASS |
| #15 no-token | 401 `AUTH_UNAUTHORIZED` | 401 `AUTH_UNAUTHORIZED` — identical | Untouched. PASS |
| #16 `GET /roles` | 200 list (8 entries) | 200 list (8 entries) — identical | Untouched. PASS |
| #17 `GET /roles/999999` | 500 `INTERNAL_ERROR` (A1) | 500, identical (see §3) | Untouched path. PASS (preserved) |
| #18 `PUT /roles/{id}` `{}` | 400 `VALIDATION_ERROR` + `fieldErrors` | 400 `VALIDATION_ERROR` + `fieldErrors` — identical | Untouched. PASS |
| #19 `DELETE /roles/999999` | 403 `AUTHZ_FORBIDDEN` (denial precedes lookup) | 403 `AUTHZ_FORBIDDEN` — identical | Untouched (`can_delete_role` ruling stands). PASS |
| Q1 `POST /roles` | 500 `INTERNAL_ERROR` | 500, identical (see §3) | No handler; generic-handler path untouched. PASS (preserved) |
| #20 `GET /users` | 200 (baseline) | not re-probed (untouched) | Untouched |
| #22–#27 governance writes | STATIC gaps (mutate accounts) | suite evidence only (203 governance/contract tests green post-T031, full auth 572 green) | Typed DTOs; accepted payloads/auth/codes unchanged; invalid-enum maps explicitly to current 500 (**approved PD**, follow-up 500→400 needs owner ruling). PASS |
| #28 `GET /system-configurations` | 500 `INTERNAL_ERROR` (A2) | 500, identical (see §3) | GET path untouched (only PUT body retyped). PASS (preserved) |
| #29 `PUT` blank value | 400 `VALIDATION_ERROR` "value is required" (live, zero writes) | 400 `VALIDATION_ERROR` "value is required" — identical (zero writes) | Typed `SystemConfigUpsertRequest` with presence-tracked description; blank-value path identical. PASS |
| #30 `GET /audit-logs` | 200 page | 200 page, identical keys — identical | Untouched. PASS |

**Parity verdict**: **PASS with two approved invalid-path deltas.** Every probed valid path is code/shape-identical before and after (26 after-probes on rebuilt images, zero differences). The only invalid-path differences are the recorded PDs: S1-#5 500→400 (HYG-CONV-001/002), S2-#76 500→400 (HYG-CONV-006), plus the S2 503 fixed-text hardening (HYG-US3-LEAK-004, suite-pinned). No unrecorded difference was observed. Routes marked "not re-probed" are diff-clean (no handler/DTO/auth/status change) and covered by the green contract/integration suites; valid-path probes on mutating routes were deliberately not executed against shared E2E state per the baseline mutation policy.

## 3. Live anomaly dispositions (reproduce-or-approve)

All five anomalies reproduced exactly as baselined on the pre-change stack, then **re-confirmed byte-identical on the rebuilt post-change images** (all three services rebuilt from current source, healthy). Anomaly code paths are byte-identical in the new code (verified by `git diff`: `RoleController`, auth `GlobalExceptionHandler`, `AdminSearchReindexController` unmodified; `SystemConfigurationController` GET path and `AnnouncementServiceImpl` read path unmodified — only the S1 create-log line, S1/S2 bearer-constant refactor, and S3 PUT-body typing changed, all behavior-identical).

| ID | Probe | Observed | Baseline | Disposition |
|----|-------|----------|----------|-------------|
| A1 | `GET /api/v1/roles/999999` | 500 `INTERNAL_ERROR` "An unexpected error occurred" (before AND after) | 500 `INTERNAL_ERROR` | REPRODUCED on both binaries — preserve (no not-found mapping on this path; contract change needs owner approval) |
| A2 | `GET /api/v1/system-configurations` | 500 `INTERNAL_ERROR` (before AND after) | 500 `INTERNAL_ERROR` | REPRODUCED on both binaries — preserve; still needs super-admin-caller re-probe (fixture admin is church-admin level); cause undetermined |
| Q1 | `POST /api/v1/roles` | 500 `INTERNAL_ERROR` (before AND after) | 500 `INTERNAL_ERROR` | REPRODUCED on both binaries — preserve (generic-handler quirk; 405 normalization is a contract change) |
| A3 | `POST /api/v1/admin/search/reindex` `{}` as church-admin | 500 `INTERNAL_ERROR` "…Please try again later." (before AND after) | 500 `INTERNAL_ERROR` | REPRODUCED on both binaries — preserve; still needs super-admin vs unprivileged re-probe |
| A4 | `GET /api/v1/announcements/999999` | 500 `INTERNAL_ERROR` (before AND after) | 500 `INTERNAL_ERROR` | REPRODUCED on both binaries — preserve (no `ResourceNotFound`→404 mapping on this path; contract change needs owner approval) |

## 4. Suite evidence per layer

Method: full `mvn -B verify` per module from the working tree (current source). Test JVM: Homebrew OpenJDK 25 for surefire; static gates re-run under Temurin 23 where SpotBugs 4.8.6.6 cannot parse JDK-25 platform classes (environmental, §6). All surefire counts are the final `Tests run` summary lines.

| Layer | Tests (pass/fail/err/skip) | Checkstyle | SpotBugs | JaCoCo gate | `verify` verdict |
|-------|---------------------------|------------|----------|-------------|------------------|
| S1 announcement | 36 / 0 / 0 / 0 | **FAIL**: 1 `UnusedImports` (`AnnouncementHygieneNegativeTest.java:18`, T032-introduced, D1) | 0 bugs (direct goal run, JDK 23) | PASS — scoped bundle (Controller+ServiceImpl+Repository) 100.0% instr / 100.0% branch (direct `check@check` run) | FAIL (checkstyle only) |
| S2 api-service | 957 total: 956 pass, **1 pre-existing worktree-state failure** (`GitAutomationSafetyTest`, §6; all hygiene areas green) | 0 violations | 0 bugs (JDK 23) | PASS — scoped bundle (`search/**` + `dashboard/**`, ≥95%) "All coverage checks have been met" | FAIL (pre-existing test only; all gates pass) |
| S3 auth | 572 / 0 / 0 / 0 | 0 violations | 0 bugs (JDK 23) | PASS — "All coverage checks have been met" (overall 95.2% line / 81.4% branch / 93.1% instr, 104 classes, T102 excludes honored) | PASS modulo environmental JDK note (full `verify` green under JDK 23) |
| M1 jwt-starter | no tests executed — `testCompile` FAILURE, pre-existing `MemberCreatedEventTest` constructor mismatch (§6, HEAD-confirmed) | n/a | n/a | n/a | FAIL (pre-existing) |
| M2 grpc-proto | 0 tests (contract library, no test sources) | n/a (no violations reported) | n/a | n/a | BUILD SUCCESS |

Coverage note: the ≥95% mandate is enforced by the per-service scoped JaCoCo gates, and all three services meet their scoped gates (S1 100%/100%, S2 met, S3 met). Full-tree numbers are reported for transparency (S1 70.9% line — `ScopeService`/`ScopeClient` under-covered, pre-existing; S2 93.2% line; S3 95.2% line) and are outside the enforced gate scope.

## 5. Post-rebuild live re-probes (DONE)

Rebuilt `announcement`, `api-service`, `auth` from current source (`docker compose up -d --build`, EXIT 0, all three healthy) and re-ran `/tmp/t033-probes.py` (26 probes). Results are recorded in the AFTER column of §2 and §3: all valid paths identical, all five anomalies reproduced on the new binaries, and the only invalid-path deltas are the two approved PDs (S1-#5 and S2-#76 500→400 `VALIDATION_ERROR`).

## 6. Pre-existing breakages vs regressions (stash/HEAD comparison)

- **M1 `MemberCreatedEventTest`**: `mvn test-compile` fails identically on the clean-HEAD worktree (`/tmp/t033-head`, commit `ce2315e`): same file, same line 38, same missing-constructor error. The main-source `MemberCreatedEvent` 5-arg constructor predates hygiene; no hygiene change touches M1 event DTOs. **Pre-existing breakage, not a regression.** Blocks M1 suite evidence until fixed outside this task.
- **Foreign-tree `GitAutomationSafetyTest`**: passes 4/4 on clean HEAD. Working-tree `.specify/extensions.yml` carries a non-hygiene edit (`optional: false`) that violates the test's `assertFalse(extensions.contains("optional: false"))`. **Pre-existing worktree-state failure, not a US3 regression.** S2 suite result will confirm; the cause is attributable to the `.specify` edit by inspection.
- **S1 checkstyle unused import**: T032-introduced (new untracked test file). **Not pre-existing — left-open defect D1** (this task is read-only; no fix applied).

## 7. Secret scans

- `git grep` for private keys, AWS/GH/token patterns across `src/`: **zero hits**.
- Hardcoded `password =` literals in `src/api/*/main`: **zero hits**.
- Shipped config bindings: `spring.datasource.password=${SPRING_DATASOURCE_PASSWORD}` (all services), `SPRING_DATASOURCE_PASSWORD`/`JWT_SECRET`/`INTERNAL_AUTH_TOKEN` via required env in `docker-compose.yaml` (fail-closed `:?` guards), `SEARCH_ELASTICSEARCH_PASSWORD` env-only via relaxed binding (intentionally absent from shipped config; `NoCommittedSecretsTest` guards even placeholder literals), `AUTH_BACKFILL_LEGACY_ROOT_PASSWORD` env-only.
- Compose/scripts scan for hardcoded password/secret/token values: **zero hits**.
- `.env.e2e` (holds generated E2E credentials) is gitignored (`git check-ignore` confirms).
- New hygiene test files use synthetic values only; no real-looking secrets.
- **Verdict**: no committed secrets; password material is env-only. SC-005 holds for committed surfaces.

## 8. Left-open defects (no fix in this task, FR-010)

- **D1 (build-breaking)**: S1 `AnnouncementHygieneNegativeTest.java:18` unused `java.util.List` import fails `mvn verify` (checkstyle `UnusedImports`). Blocks S1 gate and any CI running `verify`. Follow-up: remove the import (one-line, test-only).
- **D2 (pre-existing)**: M1 `MemberCreatedEventTest` does not compile against current `MemberCreatedEvent` (test passes 4 args, constructors take 0 or 5). Blocks all M1 suite evidence. Follow-up outside US3.
- **D3 (pre-existing worktree state)**: `.specify/extensions.yml` `optional: false` trips `GitAutomationSafetyTest.repositoryAutomationDefaultsAreOptIn` in the working tree. Owned by whoever made the `.specify` edit; not US3.
- **D4 (intentional, needs owner)**: S3 invalid-enum governance values still surface as 500 `INTERNAL_ERROR` (explicit mapping preserving current shape). Normalizing to 400 needs an owner-approved contract decision (recorded follow-up in HYG-CONV-010).
- **D5 (intentional, needs owner)**: S2 IAE-echo hardening reverted per FR-010; residual framework-IAE cases need boundary validation as an owner-approved contract change.
- **D6 (contract decisions)**: A1/A2/Q1/A3/A4 500s preserved. Each needs an owner ruling (404/405/403 normalization) with threat-model note if ever changed.
