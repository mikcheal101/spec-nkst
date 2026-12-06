# Release-Gate Sign-Off — 015 Web-API Hygiene Cleanup (T039)

**Feature**: `015-web-api-hygiene-cleanup` | **Task**: T039 (depends on T034–T038) | **Date**: 2026-12-06
**Style**: ASD-STE100. Active voice. One term names one thing.
**Scope**: Full in-scope suites per layer, secret scans, E2E/critical-journey disposition, overall verdict.
**Normative refs**: `spec.md` SC-001–SC-006/FR-015, `plan.md`, `audit/gate-evidence.md` (T037),
`audit/verification-us1.md` (T018), `audit/verification-us2.md` (T026), `audit/verification-us3.md` (T033),
`audit/verification-us4.md` (T036), `audit/threat-model.md` (T038), `audit/exception-ledger.md` (T038),
`audit/consolidation-record.json`, `.specify/memory/constitution.md` CE-015-01.
**Rules observed**: Read-only on `src/` except running suites. No source fix applied. No commit made.

## Verdict

**NOT SIGNED OFF.** The gate stays closed. This refresh records seven cleared fronts and withholds
sign-off on the exact remaining blockers in section 6. Cleared since the prior verdict: D1 is
FIXED (S1 checkstyle 0, 36/36 pass, SpotBugs 0 bugs under Temurin 23; the residual
default-JDK SpotBugs/JDK-25 plugin crash is environmental, section 3); D-US1-01 and D-US1-02
are VERIFIED (`verification-us1.md` §7 delta, branch re-verification); D-US2-01 is VERIFIED
(`verification-us2.md` §6 delta: fresh production emblem scan zero hits plus fresh full web
suite 116 files / 1478 tests pass, 0 failed — SC-001 stands unblocked on the emoji front);
D-US1-03 is FIXED/VERIFIED (test-only `max-h-dialog` token assertion; Members.dialog 10/10,
Members 103/103, full web suite 116 files / 1478 tests pass, 0 failed, tsc clean);
D-US2-02 is FIXED/VERIFIED (9 stale glyph finds migrated to role/name selectors;
Churches 71 pass, Pastors 54 pass, full web suite 116 files / 1478 tests pass, 0 failed,
tsc clean, zero glyph hits remain);
D4/D5/D6 are RULED (owner rulings D4-A, D5-A, D6-preserve-all 2026-12-06 in
`exception-ledger.md`: preserve current shapes, follow-up hardening queued, no contract change
in this feature). Remaining blockers withhold full sign-off: D-US1-04 (unmounted boundary),
D-US2-03 (catalog drift) plus D-US2-04 (mobile zero-suite plus uncompilable adoption files),
D2/D3 (pre-existing M1 compile break / worktree-state trip), deferred E2E plus device plus
snapshot passes (Node ≥22 block plus rebuild/seeding, mobile E2E blocked), CE-015-01 toolchain
deferral (expiry 2026-12-20, owned by the dedicated Java 25 / Node 26 LTS migration
specification), and EX-015-T038-01/02 (expiry 2027-03-06, hardening follow-ups owned by the
dedicated API hardening specification). No waiver is granted
by this record.

## 1 — Web unit suite (T039 fresh run)

| Check | Observed | Standing |
|---|---|---|
| Full `npm run test` (`vitest run`), Node v20.19.5, Vitest v4.1.12 | 116 test files, 1478 tests: **1477 pass, 1 fail** (`PastorDetail.test.tsx:359`, prev-pagination `findByText('1 / 3')` timeout, 110.6s) | 1 failure recorded, dispositioned below |
| Isolated re-run `npx vitest run src/pages/PastorDetail.test.tsx` | **39/39 pass** (13.0s) | Timing flake, not a regression: the sibling next-pagination test passed in the full run and the pager resolves through stable `getByRole('button', { name })` names |
| Post-cleanup fresh full run (D-US1-03 + D-US2-02, 2026-12-06) | 116 test files, **1478 tests pass, 0 failed** (38.68s); `npx tsc --noEmit` exits clean | PASS: D-US1-03 and D-US2-02 FIXED/VERIFIED; suite stands green |

The single full-run failure above is a timing flake in a pagination test that passes in isolation
and exercises the remediated stable-selector pager. The post-cleanup fresh run stands green at
1478/1478 with tsc clean. The former test-only caveats D-US1-03 (stale
`max-h-[90vh]` assertion) and D-US2-02 (two pagination suites passing vacuously through
raw-glyph guards) are now FIXED/VERIFIED (sections 6–7).

## 2 — Mobile suite-existence check plus typecheck (T039 fresh run)

| Check | Observed | Standing |
|---|---|---|
| `package.json` scripts; `find src -name '*.test.*' -o -name '*.spec.*'` | No `test` script; **0 suite files, 0 tests** | OPEN (**D-US2-04**); mobile suite coverage belongs to the remediation spec plus gate owner |
| `npx tsc --noEmit` | **21 errors: 5 in `src/hooks/useBaptism.ts`, 16 in `src/screens/RegistrationScreen.tsx`** — identical file distribution to the T026 21-before/21-after record; zero new errors | PASS no-regression; compile breaks stay owned by the remediation spec |

## 3 — Backend per-service verify (T039 fresh runs)

| Service | Tests (pass/fail) | Checkstyle | SpotBugs | JaCoCo gate | `verify` verdict |
|---|---|---|---|---|---|
| S1 announcement | **36 / 0** | **0 violations (D1 FIXED — T032-introduced unused import removed; T039 refresh)** | 0 bugs (direct goal run, Temurin 23, T039) | PASS, scoped bundle 100.0% instr / 100.0% branch (T033 direct-goal evidence, source unchanged) | PASS modulo environmental note: default-JDK-25 `verify` still stops at the SpotBugs/JDK-25 plugin crash (environmental; green run uses Temurin 23, see section 5 of `verification-us3.md` method note) |
| S2 api-service | **957 total: 956 pass, 1 fail** — the failure is `GitAutomationSafetyTest.repositoryAutomationDefaultsAreOptIn` (**D3**, worktree-state, passes 4/4 on clean HEAD) | 0 violations (T039 minus-D3 `verify` run) | 0 bugs (direct goal run, Temurin 23, T039) | PASS, "All coverage checks have been met" (T039 minus-D3 run) | FAIL (D3 only); minus-D3 run: **953/953 pass**, all static gates green |
| S3 auth | **572 / 0** | 0 violations (T033, source unchanged) | 0 bugs (direct goal run, Temurin 23, T039) | PASS, "All coverage checks have been met", overall 95.2% line (T033) | PASS modulo environmental note: default-JDK-25 `verify` stops at the SpotBugs/JDK-25 plugin crash (see section 5) |
| M1 jwt-starter | No tests executed — `testCompile` FAILURE, `MemberCreatedEventTest.java:38` constructor mismatch, error text identical to HEAD-confirmed record | n/a | n/a | n/a | FAIL pre-existing (**D2**) |
| M2 grpc-proto | 0 tests (contract library, no test sources) | n/a | n/a | n/a | BUILD SUCCESS (T039) |

Pre-existing versus foreign failures, distinguished by evidence: D2 is pre-existing
(identical error on clean-HEAD worktree `/tmp/t033-head`, commit `ce2315e`; no hygiene change
touches M1 event DTOs). D3 is a foreign worktree-state failure (passes 4/4 on clean HEAD;
the working-tree `.specify/extensions.yml` carries a non-hygiene `optional: false` edit that
trips the test's opt-in assertion). D1 was T032-introduced (unused import in a new test
file) and stands FIXED in this refresh (section 3 S1 row: checkstyle 0 violations).

## 4 — Secret scans (T039 fresh runs)

| Check | Observed | Standing |
|---|---|---|
| `git grep` private keys, AWS/GH/token patterns across `src/` | Zero hits | PASS |
| Hardcoded `password =` literals in `src/api/*/src/main` | Zero hits | PASS |
| Hardcoded password/secret/token values in compose files plus scripts (excluding env/placeholder/ChangeMe-style/template references) | Zero hits | PASS |

Shipped config binds passwords through required env (`${SPRING_DATASOURCE_PASSWORD}`,
fail-closed `:?` guards); `.env.e2e` is gitignored. SC-005 holds for committed surfaces.

## 5 — E2E and critical-journey Playwright plus mobile E2E: DEFERRED (not attempted)

E2E is recorded as **DEFERRED**, never green. Exact blockers plus owners:

1. **Node toolchain block** (owner: dedicated runtime migration specification under
   CE-015-01, Active, expiry 2026-12-20). Active runtime is Node v20.19.5. The pinned E2E
   toolchain `@axe-core/playwright@4.14.1` declares engines `node >=22.12.0` (verified from
   the installed package manifest, T039). The accessibility scans that accompany snapshots
   cannot execute here. Matches toolchain violations V-01–V-04/V-06.
2. **E2E stack rebuild plus seeding block** (owner: gate owner). The CI gate shape
   (`test:e2e:ci`: `church-search-live-sync`, `.accessibility`, `search-latency` across
   chromium/firefox/webkit/edge; script verified present in `src/web/package.json`, T039)
   requires the E2E throughput overrides rebuild, fresh volumes, and `prepare:e2e` seeding
   per the repository gate procedure. That run owns the snapshot evidence, not this task.
3. **Mobile E2E on iOS plus Android** (owner: mobile and runtime remediation specification):
   blocked by the uncompilable `RegistrationScreen.tsx` plus `useBaptism.ts` (section 2)
   and zero device targets in this environment.

Inventory note: existing snapshot sets (`church-hierarchy-admin` 48 PNG, `design-system`
28 PNG under `src/web/e2e/`) are inventoried and untouched. No parity claim is signed here.

## 6 — Blocking items (why the gate is NOT SIGNED OFF)

Cleared fronts (no longer blockers, evidence cited): **D1 FIXED** (S1 checkstyle 0, 36/36,
SpotBugs 0 Temurin 23; residual default-JDK SpotBugs/JDK-25 crash is environmental);
**D-US1-01 VERIFIED** (`verification-us1.md` §7 delta: single `h1` in default and
editing-role branches, branch-read confirmed); **D-US1-02 VERIFIED** (`verification-us1.md`
§7 delta: all 9 overlays carry `role="dialog"` plus `aria-modal` plus accessible name, 15
panel sites, close buttons labelled, kept-`h3`-under-labelled-dialog precedent holds);
**D-US1-03 FIXED/VERIFIED** (1 test line `max-h-[90vh]` → `max-h-dialog`; Members.dialog
10/10, Members 103/103; full suite 116/1478 green, tsc clean);
**D-US2-01 VERIFIED** (`verification-us2.md` §6 delta: 7 emoji sites render approved typed
components, fresh production emblem scan zero hits, fresh suite 1478/1478 — SC-001 unblocked
on the emoji front); **D-US2-02 FIXED/VERIFIED** (9 stale glyph finds migrated to
role/name selectors in `Churches` + `Pastors` tests; 71 + 54 pass; full suite 116/1478
green, tsc clean, zero glyph hits remain);
**D4/D5/D6 RULED** (owner rulings D4-A, D5-A, D6-preserve-all
2026-12-06 in `exception-ledger.md`: KEEP current 500 shapes / framework-IAE vocabulary /
all five anomalies byte-identical; normalization queued for the API hardening follow-up;
threat notes TM-02–TM-08; EX-01/EX-02 Active to 2027-03-06).

Exact remaining blockers (each explicitly deferred to its owning follow-up specification):

- **D-US1-04** (minor): `ErrorBoundary` fallback is fixed but the boundary is not mounted
  anywhere in the app tree, so the fixed fallback is unreachable at runtime. Mount at the
  gate-owner-approved level, then run the forced-error heading scan. Deferred to the
  follow-up UI hardening pass (not a migration-spec item; listed here for completeness).
- **D-US2-03** (minor, catalog accuracy): `StarIcon` catalog meaning ("favorite toggle,
  label required") drifts from the live decorative `Admin` badge use (`Members.tsx:799`).
  Restore a labelled use or amend the catalog entry. Deferred to the follow-up UI hardening pass.
- **D-US2-04** (major): `src/mobile/` ships 0 suite files / 0 tests and all five catalog
  adoption sites sit in uncompilable files (`RegistrationScreen.tsx`, `useBaptism.ts`,
  21 tsc errors, section 2). Mobile suite coverage plus compile breaks belong to the
  remediation spec plus gate owner.
- **D2/D3 plus D4/D5/D6 follow-ups**: D2 (pre-existing M1 break) and D3 (worktree-state trip)
  ride with their owning fixes. D4/D5/D6 hardening (invalid-enum 400, IAE boundary validation,
  404/405/403 normalization) is explicitly deferred to the dedicated API hardening follow-up
  specification per owner rulings D4-A, D5-A, D6-preserve-all.
- **E2E plus critical-journey Playwright plus snapshots: DEFERRED** (section 5): Node ≥22
  toolchain block, E2E stack rebuild plus fresh volumes plus `prepare:e2e` seeding, and
  mobile E2E on iOS plus Android (blocked by section 2 compile breaks and zero device
  targets). No parity claim signed here.
- **Toolchain V-01–V-08** (CE-015-01, Active, expiry 2026-12-20): Node 20 active (26 LTS
  required), missing `.nvmrc`/`engines` pins, Node 20 web image, Java 21 backend pins,
  CI Node 22/Java 21 pins, Temurin 23 shell default. Lint/typecheck/Semgrep/SCA/secret scans
  must re-run under Node 26 plus Java 25 at the migration gate. Explicitly deferred to the
  dedicated Java 25 / Node 26 LTS migration specification.
- **E2E plus device plus snapshot passes**: Node ≥22 toolchain block, E2E stack rebuild plus
  fresh volumes plus `prepare:e2e` seeding, and mobile E2E on iOS plus Android (blocked by
  section 2 compile breaks and zero device targets). Explicitly deferred to the dedicated
  Java 25 / Node 26 LTS migration specification (web E2E) and the mobile/runtime remediation
  specification (mobile E2E). No parity claim signed here.
- **40 pending findings with assigned homes** (`verification-us4.md` §6): 10 mobile plus
  runtime remediation specification; 1 auth plus security follow-up (HYG-CONV-009);
  D4–D6 ruled-preserve items with hardening follow-ups; 29 owner-acceptance or
  coordinated follow-up items.
- **EX-015-T038-01 plus EX-015-T038-02** (Active, expiry 2027-03-06): CONV-009 singular
  authority check keep-and-document; invalid-enum 500 preservation on governance writes.
  Threat notes TM-01 plus TM-02 in `audit/threat-model.md` record the attacker view.

## 7 — Status reports (ASD-STE100)

- **US1 — Web structure, landmarks, heading order: INCOMPLETE.** D-US1-01 plus D-US1-02
  now VERIFY per the `verification-us1.md` §7 delta (branch re-verification; stale
  `gate-evidence.md` §6 S5 lines on those two points are superseded). 13/13 web findings
  verify PASS in reachable render states. Remaining: test-only D-US1-03; unmounted-boundary
  D-US1-04; deferred gate scans plus device pass plus snapshots (section 5). SC-002
  sign-off withheld on D-US1-04 plus the deferred passes.
- **US2 — Icons, emblems, selectors: INCOMPLETE.** All 22 web findings verify remediated;
  D-US2-01 now VERIFIES per the `verification-us2.md` §6 delta (fresh emblem scan zero hits
  plus fresh suite 116 files / 1478 tests pass — SC-001 unblocked on the emoji front);
  mobile surface re-verifies zero violations outside the approved module. Web suite 1477/1478
  full-run with the section 1 timing flake (39/39 isolated green); delta fresh run 1478/1478
  cited in `verification-us2.md` §5. Remaining: D-US2-02/D-US2-03 test-only plus catalog
  drift, major D-US2-04, plus deferred release-gate passes. SC-001 full sign-off withheld
  on those opens.
- **US3 — Backend behavior preservation: PASS-WITH-OPENS.** Valid-path parity holds on all
  26 post-rebuild probes; 5 anomalies preserved byte-identical; 2 approved invalid-path deltas
  plus 503 hardening recorded; secret scans clean (T039). S1 36/36 with D1 FIXED
  (checkstyle 0; SpotBugs 0 bugs under Temurin 23; default-JDK SpotBugs/JDK-25 crash is
  environmental), S2 956/957
  (D3-gated; 953/953 minus-D3 with all static gates green), S3 572/572 with SpotBugs 0 bugs
  re-evidenced under Temurin 23. Opens: D2/D3 pre-existing/foreign; D4/D5/D6 RULED preserve
  (owner rulings D4-A, D5-A, D6-preserve-all 2026-12-06; hardening follow-ups queued;
  EX-01/EX-02 Active to 2027-03-06). SC-004/SC-005 evidence holds for committed/touched surfaces.
- **US4 — Traceability: COMPLETE (structural).** 118/118 findings trace to one owner, one
  acceptance criterion, one verification result; 0 unresolved conflicts; schema PASS; catalogs
  approved; conventions gated. Disposition: 78 pass / 40 pending with assigned homes.

## 8 — Sign-off

This record assembles the T039 full-layer evidence and records the verdict above. It changes
no source, approves no contract delta beyond the PDs recorded in `verification-us3.md` §2,
and grants no waiver. No source file changed in this task. No commit made.

**Overall verdict: NOT SIGNED OFF.** The release gate stays closed until every blocking item
in section 6 clears through its named owner (D-US1-03, D-US1-04, D-US2-02, D-US2-03,
D-US2-04, D2, D3, deferred E2E plus device plus snapshot passes, CE-015-01 toolchain
migration, EX-01/EX-02 follow-ups), the deferred E2E plus device passes execute
under the pinned runtimes, and a follow-up T039-equivalent run records green counts.
Cleared fronts stand recorded: D1 FIXED; D-US1-01/D-US1-02 plus D-US2-01 VERIFIED;
D4/D5/D6 RULED preserve with follow-ups queued.
