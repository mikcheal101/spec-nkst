# Gate-Evidence Index — 015 Web-API Hygiene Cleanup (T037)

**Feature**: `015-web-api-hygiene-cleanup` | **Task**: T037 | **Date**: 2026-12-06
**Scope**: Evidence index only. Read-only. No source file changed. No commit made.
**Normative refs**: `spec.md` SC-001–SC-006/FR-015, `plan.md`, `audit/verification-us1.md` (T018),
`audit/verification-us2.md` (T026), `audit/verification-us3.md` (T033),
`audit/verification-us4.md` (T036), `audit/consolidation-record.json` (`gateEvidence` arrays),
`audit/toolchain.md` (T005).
**Style**: ASD-STE100. Active voice. One term names one thing.

## Gate verdict

The release gate is **not signed off**. Evidence below is **PASS-with-known-opens**:
verified sections hold; the known-opens in section 6 block SC-001/SC-002 sign-off.
Full sign-off belongs to T039, not to this index.

## 1 — Coverage reports

| # | Pointer | Observed | Standing |
|---|---|---|---|
| C1 | `verification-us2.md` §5 | `src/web/` Vitest: **116 files, 1478 tests, 1478 pass, 0 fail** | PASS |
| C2 | `verification-us3.md` §4 | S1 announcement: **36/36 pass**; scoped JaCoCo bundle (Controller+ServiceImpl+Repository) **100.0% instruction / 100.0% branch**; full-tree line 70.9% reported for transparency (pre-existing `ScopeService`/`ScopeClient` under-coverage, outside gate scope) | PASS tests and gate; `mvn verify` FAILS on checkstyle only — **D1** (unused `java.util.List` import, `AnnouncementHygieneNegativeTest.java:18`, T032-introduced) |
| C3 | `verification-us3.md` §4 | S2 api-service: **956/957 pass**; the 1 failure is `GitAutomationSafetyTest`, a **pre-existing worktree-state failure** (working-tree `.specify/extensions.yml` carries non-hygiene `optional: false`; passes 4/4 on clean HEAD); checkstyle 0 violations; SpotBugs 0 bugs (JDK 23); scoped JaCoCo bundle (`search/**` + `dashboard/**`, ≥95%) "All coverage checks have been met"; full-tree line 93.2% | PASS gates; suite FAIL explained, not a US3 regression |
| C4 | `verification-us3.md` §4 | S3 auth: **572/572 pass**; checkstyle 0 violations; SpotBugs 0 bugs (JDK 23); JaCoCo "All coverage checks have been met" — overall **95.2% line / 81.4% branch / 93.1% instruction**, 104 classes, T102 excludes honored; full `verify` green under JDK 23 | PASS (modulo environmental JDK note: surefire ran on Homebrew OpenJDK 25, SpotBugs re-run under Temurin 23 because SpotBugs 4.8.6.6 cannot parse JDK-25 platform classes) |
| C5 | `verification-us3.md` §4 | M1 jwt-starter: no tests executed — `testCompile` FAILURE, pre-existing `MemberCreatedEventTest` constructor mismatch (HEAD-confirmed, §6) | FAIL pre-existing (**D2**); blocks M1 evidence until fixed outside this task |
| C6 | `verification-us3.md` §4 | M2 grpc-proto: 0 tests (contract library, no test sources) | BUILD SUCCESS |
| C7 | `verification-us1.md` §6 | `AuthLayout` suite 7/7 pass; `ErrorBoundary` + `Churches` + `Members.dialog` 85 pass with **1 stale-assertion failure** (`Members.dialog.test.tsx:176` asserts removed `max-h-[90vh]`; source uses `max-h-dialog` token) — **D-US1-03**, test-only | PASS with one test-only caveat |
| C8 | `verification-us2.md` §5 | `src/mobile/`: **no unit or component suite exists** — no `test` script, no `*.test.*`/`*.spec.*` files (0 files, 0 tests) | OPEN (**D-US2-04**); mobile suite coverage belongs to the gate owner / remediation spec |
| C9 | `findings-us1-mobile.md` verification; `verification-us2.md` §5 | `npx tsc --noEmit` in `src/mobile/`: **21 errors before, 21 errors after — identical sets**; zero new errors; zero errors name `App.tsx` or `src/theme/tokens.ts` | PASS no-regression (compile breaks stay owned by the remediation spec) |
| C10 | Static scans in `verification-us1.md` §§1–3, `verification-us2.md` §§1–2 | `src/web/` typecheck: no new type errors introduced by remediation; all remediated files compile under the web suite run | PASS (web tsc clean) |

Suite logs: `/tmp/t033-{auth,apisvc,ann,m1,m2}-verify.log` (per `verification-us3.md` §4).

## 2 — Scan outputs

| # | Pointer | Observed | Standing |
|---|---|---|---|
| S1 | `verification-us2.md` §1 | FR-002 raw graphic path scan: **zero** `<svg`/`<path`/`<Path`/`<circle`/`<rect`/`<line`/`<polyline`/`<polygon`/`react-native-svg`/`data:image`/`base64`/`d="` hits outside the allowlisted icon modules on both clients; `iconPaths` record gone (`navIconMap` typed components); `swal.ts` vectors live inside allowlisted `EmblemIcons.tsx` | PASS |
| S2 | `verification-us2.md` §2 | FR-003 emblem scan: **zero** catalogued emblem characters (`✝ × ‹ › « » ✓ ✗`) in web production outside icons/i18n/tests; **zero** emblem characters in mobile component data | PASS on catalogued set; **7 emoji-as-icon residuals stay OPEN (D-US2-01)**: `Projects.tsx:96` `⏳`, `:97` `📋`, `Pastors.tsx:194` `🙏`, `Dashboard.tsx:116` `👥`, `:120` `💰`, `:124` `⛪`, `:128` `📋` — no catalog entry, no marking |
| S3 | `verification-us2.md` §2 | Test-file residuals: `Pastors.test.tsx` (lines 515–546) and `Churches.test.tsx` (lines 543–567) locate pagers by raw-glyph `textContent`; guards skip so tests pass vacuously | OPEN test-only (**D-US2-02**); migrate to `getByRole('button', { name })` |
| S4 | `verification-us2.md` §4 | Icon accessibility audit: decorative icons render `aria-hidden`; meaningful sites carry labels at the right layer (button `aria-label`, or explicit `decorative={false}` + label); no site relies on a bare icon for meaning alone | PASS with notes: **N1** (`XIcon`/`CheckIcon` default decorative vs catalog label-required; outcome correct, lint check recommended); **D-US2-03** (`StarIcon` catalog meaning "favorite toggle" vs live decorative `Admin` badge use — catalog accuracy drift) |
| S5 | `verification-us1.md` §§1–3 | Landmark scan: **12/13 web findings PASS** in default render states (single shell banner, one `main`, labelled navs, section-scoped `ChurchDetail` header per note N1); heading scan: one `h1` per page, no skips in default states | PASS with branch exceptions **D-US1-01** (`Settings.tsx` second `h1` in editing-role branch) and **D-US1-02** (9 overlay dialogs lack `role="dialog"` + name; 8 `h3` titles skip from page `h1`) |
| S6 | `verification-us3.md` §7 | Secret scans: `git grep` private keys / AWS / GH / token patterns **zero hits**; hardcoded `password =` literals in `src/api/*/main` **zero hits**; compose/scripts hardcoded password/secret/token values **zero hits**; shipped config binds passwords via required env (`${SPRING_DATASOURCE_PASSWORD}`, fail-closed `:?` guards); `.env.e2e` gitignored; hygiene test files use synthetic values only | PASS — SC-005 holds for committed surfaces |
| S7 | `verification-us1.md` §4 | 375px static overflow scan: tables inside `overflow-x-auto`; `whitespace-nowrap` only inside scroll containers or beside ellipsis; headers/tabs `flex-wrap`; grids collapse below `sm`; dialogs bounded (`max-h-dialog`, scrollable body) | Static PASS with caveat **D-US1-03**; device confirmation deferred (section 4) |

## 3 — Comparison logs (before/after parity)

| # | Pointer | Observed | Standing |
|---|---|---|---|
| P1 | `verification-us3.md` §2, S1 table | Routes #1–#6 + no-token + IAE-400 path: every probed valid path identical; route #3 `GET /count` wire-identical under new typed `AnnouncementCountResponse` | **PASS with 1 approved PD**: S1-#5 `PUT /{id}` `{}` on missing id 500→400 `VALIDATION_ERROR` + `fieldErrors` (HYG-CONV-001/002: `@Valid` added, `@Future`→`@FutureOrPresent`; recorded in `baseline-announcement.md` §5) |
| P2 | `verification-us3.md` §2, S2 table | Routes #35–#85 + 503/IAE/404 paths: every probed valid path identical (26 post-rebuild probes, zero differences); delegation/named-constant/config-externalization changes wire-identical | **PASS with 2 approved PDs**: S2-#76 `POST church-scopes` `{}` 500→400 `VALIDATION_ERROR` (HYG-CONV-006: typed `AddChurchScopeRequest` + `@Valid`); S2 503 fixed-text hardening (HYG-US3-LEAK-004; no baseline probe pinned the old body). S2 IAE-echo hardening **reverted per FR-010** (HYG-US3-LEAK-005; suite-pinned vocabulary) |
| P3 | `verification-us3.md` §2, S3 table | Routes #7–#30: every probed valid path identical (sign-in lifetimes byte-identical under `Duration` refactor; #15, #16, #19, #29, #30 probed identical) | **PASS with recorded follow-up**: #22–#27 invalid-enum values map explicitly to current 500 (**approved PD**, 500→400 normalization needs owner ruling — **D4**) |
| P4 | `verification-us3.md` §3 | **5 anomalies preserved byte-identical on pre-change AND post-change binaries**: A1 `GET /roles/999999` 500; A2 `GET /system-configurations` 500; Q1 `POST /roles` 500; A3 `POST /admin/search/reindex` 500; A4 `GET /announcements/999999` 500. Anomaly code paths byte-identical by diff | PASS (preserved per FR-010); each needs an owner ruling for any 404/405/403 normalization (**D6**) |

**Parity verdict**: PASS with two approved invalid-path deltas (S1-#5, S2-#76 500→400) plus S2-503 fixed-text hardening. No unrecorded difference observed.

## 4 — Snapshot reports

| # | Pointer | Observed | Standing |
|---|---|---|---|
| N1 | `verification-us1.md` §5 | Existing snapshot sets inventoried and untouched: `church-hierarchy-admin` (48 PNG) + `design-system` (28 PNG) under `src/web/e2e/` | Inventoried; no parity claim signed here |
| N2 | `verification-us1.md` §5 | Critical-journey snapshots **deferred to the gate owner**: (1) active runtime Node v20.19.5 vs `@axe-core/playwright` 4.14.1 engine requirement Node `>=22.12.0` (matches toolchain violation V-01); (2) CI gate shape (`test:e2e:ci`: `church-search-live-sync`, `.accessibility`, `search-latency` × chromium/firefox/webkit/edge) needs the E2E stack rebuild, fresh volumes, `prepare:e2e` seeding; (3) one stale unit assertion open (D-US1-03). `playwright test --list` parses (12 cases chromium) — no spec ran | DEFERRED |
| N3 | `verification-us1.md` §4 | 375px device pass with expanded locales (en/es/fr/ha/ig/tiv/yo) **deferred to the gate owner**; static reasoning + executed unit evidence recorded | DEFERRED (static PASS only) |
| N4 | `verification-us1.md` §5; `verification-us2.md` §7 | Playwright landmark + axe scans at 1920/768/375px, Playwright selector checks, axe/device review **deferred** (Node ≥22 block; release-gate passes) | DEFERRED |

## 5 — Threat-model notes

| # | Pointer | Observed | Standing |
|---|---|---|---|
| T1 | `verification-us4.md` §5; `findings-us3-conventions.md` | HYG-CONV-009 keep-and-document per owner ruling 2026-12-06 (Option A): singular `can_delete_role` check vs plural grants; fail-closed deny-by-default preserved; no runtime change | Recorded; defect-or-intended ruling owned by the auth and security follow-up specification with threat-model note + exception-ledger entry |
| T2 | `verification-us3.md` §8 | **D4**: S3 invalid-enum 500→400 normalization needs an owner-approved contract decision. **D5**: S2 residual framework-IAE cases need boundary validation as an owner-approved contract change. **D6**: A1/A2/Q1/A3/A4 500s preserved pending owner ruling (404/405/403 normalization) with threat-model note if ever changed | Recorded; all need owner rulings |
| T3 | `verification-us4.md` §5 | Dual authority-string styles (`DOMAIN:ACTION` vs `can_verb_domain`) recorded as active runtime aliases; unification forbidden in this task | PASS (gated) |
| T4 | `verification-us4.md` §5 | Applied unifications cite approved contract decisions (S1-#5, S2-#76, S2-503); the reverted S2 IAE-echo hardening proves the FR-010 gate holds (suite broke → reverted → recorded) | PASS |
| T5 | T038 owns the follow-up | Touched auth/scoping surfaces threat-model notes + any exception-ledger entries (sole-owner approved, with owner/rationale/risk/expiry/remediation) belong to T038, not to this index | REFERRED to T038 |

## 6 — Known opens (block sign-off; honest list, no green claims)

**US1 web structure** (`verification-us1.md` §7): D-US1-01 (major — `Settings.tsx` second `h1`);
D-US1-02 (major — 9 overlay dialogs lack `role="dialog"` + name); D-US1-03 (minor test-only —
stale `max-h-[90vh]` assertion); D-US1-04 (minor — `ErrorBoundary` unmounted, fallback
unreachable at runtime). Mobile HYG-M1-001–HYG-M3-001 stay open under the mobile/remediation
specification.

**US2 icons/selectors** (`verification-us2.md` §6): D-US2-01 (major — 7 emoji-as-icon sites,
blocks SC-001); D-US2-02 (minor test-only — 2 pagination suites pass vacuously);
D-US2-03 (minor — `StarIcon` catalog drift); D-US2-04 (major — mobile 0 suites, adoption
sites in uncompilable files).

**US3 backend** (`verification-us3.md` §6, §8): D1 S1 checkstyle unused import (build-breaking,
blocks S1 gate); D2 M1 `MemberCreatedEventTest` pre-existing compile break; D3
`.specify/extensions.yml` worktree-state trip of `GitAutomationSafetyTest`; D4/D5/D6
intentional items needing owner rulings (section 5, T2).

**Toolchain** (`toolchain.md` V-01–V-08): active Node v20.19.5 (26 LTS required; Node 20
forbidden); no Node 26 installed; `.nvmrc`/`engines` pins absent; `src/web/Dockerfile`
Node 20; backend Dockerfiles/POMs/CI pins Java 21 (25 LTS required); default-PATH java
Temurin 23. Lint/typecheck/Semgrep/SCA/secret scans must re-run under Node 26 + Java 25
at the T033/T039 gate. **Playwright/axe scans require Node ≥22** — cannot execute here.

**Deferred to the gate owner / T039**: full in-scope suites per layer, cross-stack E2E,
critical-journey Playwright (1920/768/375px), mobile E2E on iOS + Android, 375px device
pass with expanded locales, critical-journey snapshots, mobile suite coverage.

## 7 — Status reports (ASD-STE100)

**US1 — Web structure, landmarks, heading order: INCOMPLETE.** 12/13 web findings verify
PASS in default render states (`verification-us1.md` §§1–4). Blockers: D-US1-01, D-US1-02,
D-US1-04; test-only D-US1-03; deferred gate scans + device pass + snapshots (section 4).
SC-001/SC-002 sign-off withheld.

**US2 — Icons, emblems, selectors: INCOMPLETE.** All 22 web findings verify remediated
against targeted checks; mobile surface re-verifies zero violations outside the approved
module (`verification-us2.md` §§1–4). Evidence: web suite 1478/1478; mobile 0/0 with
21→21 tsc delta. Blockers: D-US2-01–D-US2-04 plus deferred release-gate passes.
SC-001 sign-off withheld.

**US3 — Backend behavior preservation: PASS-WITH-OPENS.** Valid-path parity holds on all
26 post-rebuild probes; 5 anomalies preserved byte-identical; 2 approved invalid-path
deltas + 503 hardening recorded; secret scans clean; S1 36/36 + gate JaCoCo 100/100,
S2 956/957 (foreign-tree failure noted), S3 572/572 + 95.2% line
(`verification-us3.md` §§2–4, §7). Opens: D1 (build-breaking), D2/D3 pre-existing,
D4/D5/D6 owner rulings. SC-004/SC-005 evidence holds for committed/touched surfaces;
S1 gate blocked by D1.

**US4 — Traceability: COMPLETE (structural).** 118/118 findings trace to one owner, one
acceptance criterion, one verification result; 0 unresolved conflicts; 0 asymmetric
links after fix; schema PASS; catalogs approved; conventions gated
(`verification-us4.md` §§1–5). Disposition: 78 pass / 40 pending with assigned homes
(§6). Feature sign-off stays pending; belongs to T039.

## 8 — Sign-off

This index assembles the gate evidence and records the verdict above. It changes no
source, approves no contract delta beyond the PDs recorded in `verification-us3.md` §2,
and grants no waiver. Full release-gate sign-off belongs to T039
(`audit/sign-off.md`). No source file changed in this task. No commit made.
