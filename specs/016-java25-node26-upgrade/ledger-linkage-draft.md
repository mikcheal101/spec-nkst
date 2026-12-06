# Ledger Linkage Draft — V-01 through V-08 to Phase-Gate Evidence (T041)

**Date**: 2026-12-06
**Feature**: `016-java25-node26-upgrade`
**Task**: T041 (US5). Draft only. No closure is granted here.
**Style**: ASD-STE100. Active voice. One term names one thing.
**Rule**: Full closure needs owner approval (T042/T053, expiry 2026-12-20) and T040 pipeline logs (push-gated, missing). This file links evidence only.

## Ledger location

No `exception-ledger.md` exists yet under `specs/016-java25-node26-upgrade/`.
The authoritative V-01–V-08 definitions live in `specs/015-web-api-hygiene-cleanup/audit/toolchain.md` (T005, § Violation list).
The constitution cites them in CE-015-01 (`.specify/memory/constitution.md`, Active, expiry 2026-12-20).
Gate definitions live in `specs/016-java25-node26-upgrade/contracts/verification-gates.contract.md` (G-A, G-B, G-C, G-F).
Pin targets live in `specs/016-java25-node26-upgrade/pin-registry.md` and `contracts/runtime-pins.contract.md`.

## Per-item linkage

| Item | Violation (from 015 toolchain.md) | Gate | Evidence (path) | Closure date | Approval |
|---|---|---|---|---|---|
| V-01 | Active Node.js was v20.19.5 (plus nvm v25.5.0 non-LTS). Required: 26 LTS. | G-B | PRESENT: `backend-verification/web-verify.log` § Runtime method (node v26.14.0, npm 11.21.3 via nvm). PRESENT: `backend-verification/mobile-verify.log` §0 (nvm install 26.14.0, verified). | [YYYY-MM-DD, before 2026-12-20] | [Owner: Hirekaan Micheal Hemen — pending T042/T053] |
| V-02 | `.nvmrc` absent at repo root, `src/web/`, `src/mobile/`. Required: pinned `26`. | G-B | PRESENT: `squad-review.md` Infra-2 (`.nvmrc` files read `26.14.0` in `src/web` and `src/mobile`). PRESENT: `backend-verification/mobile-verify.log` §1 (`npm ci` green on Node 26.14.0). | [YYYY-MM-DD, before 2026-12-20] | [Owner — pending T042/T053] |
| V-03 | `engines` field absent in `src/web/package.json` and `src/mobile/package.json`. Required: pinned Node range. | G-B | PRESENT: `backend-verification/web-verify.log` § Runtime method (npm 11.21.3 matches engines pin). PRESENT: `backend-verification/mobile-verify.log` §0 (node/npm match engines). | [YYYY-MM-DD, before 2026-12-20] | [Owner — pending T042/T053] |
| V-04 | `src/web/Dockerfile:1` used `node:20-alpine`. Required: Node 26 LTS image. Node 20 is forbidden. | G-B | PRESENT (pin applied): `pin-registry.md` (target `node:26.14.0-alpine`). PARTIAL (serving proof): `web-parity.md` caveat records the served `church-web` image was still the `node:20` build during T027 E2E. Node-26-served page E2E is still pending (see `squad-review.md` F-03). Zero-deprecated-runtime Wiz proof: MISSING (see Missing section). | [YYYY-MM-DD, before 2026-12-20] | [Owner — pending T042/T053] |
| V-05 | Backend Dockerfiles built on `maven:3.9-eclipse-temurin-21` and ran on `eclipse-temurin:21-jre`. Required: Java 25 LTS. | G-A | PRESENT: `backend-verification/image-builds.md` (all three `:java25` builds exit 0; in-image `java -version` is `25.0.5.1+2`). PRESENT: `validation-index.md` (live containers report Temurin 25.0.5.1+2 on ports 81/82/83). Zero-deprecated-runtime Wiz proof: MISSING (see Missing section). | [YYYY-MM-DD, before 2026-12-20] | [Owner — pending T042/T053] |
| V-06 | `.github/workflows/security.yml` pinned `NODE_VERSION: '22'` and `JAVA_VERSION: '21'`. Required: Node 26, Java 25. | G-C | MISSING (push-gated): T040 full pipeline run has not executed. No per-job runtime logs exist. G-C needs the T040 run on the feature branch. Pre-work exists: `forbidden-baseline.md` (T007 pre-upgrade search method for the T039/T046 zero-match re-run). | [YYYY-MM-DD, before 2026-12-20] | [Owner — pending T042/T053] |
| V-07 | `<java.version>21</java.version>` in `auth`, `api-service`, `announcement` POMs. Required: 25. | G-A | PRESENT: `backend-verification/api-service-build.log`, `auth-build.log`, `announcement-build.log` (each holds `BUILD SUCCESS`, exit 0; api-service: 957 tests, 0 failures). PRESENT: `diff-reports/auth.md`, `diff-reports/api-service.md`, `diff-reports/announcement.md` (15/15 MATCH, 0 mismatches). PRESENT: `perf-comparison.md` §§1–6 (FR-020 verdict recorded). | [YYYY-MM-DD, before 2026-12-20] | [Owner — pending T042/T053] |
| V-08 | Default-PATH `java` was Temurin 23. Required: 25 LTS. | G-A | PRESENT: `backend-verification/image-builds.md` (in-image `java -version` is `25.0.5.1+2` on all three services). PRESENT: `validation-index.md` (live `docker exec` proof on all services). Shell-default move itself is an operator step and needs owner confirmation at closure. | [YYYY-MM-DD, before 2026-12-20] | [Owner — pending T042/T053] |

## Supporting gate evidence (present, linked)

- G-A builds and tests: `backend-verification/api-service-build.log`, `auth-build.log`, `announcement-build.log` (all `BUILD SUCCESS`, exit 0).
- G-A behavior parity: `diff-reports/auth.md`, `diff-reports/api-service.md`, `diff-reports/announcement.md` (0 mismatches each).
- G-A perf parity: `perf-comparison.md` §§1–6.
- G-B web: `backend-verification/web-verify.log` (npm ci exit 0, build exit 0, tooling 4/4, chromium subset 12/3/2 with zero new failures, Semgrep 0 findings, npm audit HIGH=0/CRITICAL=0); `web-baseline.md` (T023 baseline); `web-parity.md` (T028 comparison).
- G-B mobile: `backend-verification/mobile-verify.log` (npm ci PASS, tsc 0 errors, 17/17 regression tests, Semgrep 0 findings, gitleaks `[]`); `backend-verification/sca-mobile-override-node26.txt` (T055 override clears 4 HIGH to HIGH=0/CRITICAL=0; uncommitted, needs owner confirmation at merge).
- G-B secrets: `backend-verification/gitleaks-api.json` (`[]`); `backend-verification/gitleaks-mobile.json` (`[]`). Web gitleaks has 1 pre-existing test-fixture hit recorded in `web-verify.log` §6 (expired-token fixture, not a secret).
- G-A SAST: `backend-verification/semgrep-api.sarif` (10 informational notes, level unset, no ERROR-level blocking finding); `backend-verification/semgrep-mobile.sarif` (0 results). Web Semgrep ran clean inside `web-verify.log` §6 (0 findings, no separate SARIF retained).
- Cross-stack: `validation-index.md` (Flow W PASS, Flow M PASS).
- Squad and TLS: `squad-review.md` (30 personas, findings F-02/F-03/F-04/F-05 open); `tls-evidence.md` (runtime upgrade changes no TLS configuration).

## Missing evidence (blocks closure, does not block this draft)

- G-C pipeline logs: MISSING. T040 has not run. The run is push-gated. Each job log must show the exact pinned runtime. The forbidden-reference re-search (T039/T046, method in `forbidden-baseline.md`) must return zero matches.
- Wiz container and IaC scans: NOT_RUN. Files `backend-verification/wiz-container-node26.json` and `backend-verification/wiz-iac-node26.txt` record missing CLI plus missing credentials. Standing exception: `backend-verification/wiz-exception.json` (expiry 2027-01-31). Zero-deprecated-runtime proof is still missing (`squad-review.md` F-04).
- Backend SCA (OWASP Dependency-Check): NOT_RUN. File `backend-verification/sca-backend-node26.txt` records missing `NVD_API_KEY`. Standing exception: `backend-verification/dependency-check-exception.json` (expiry 2027-01-31).
- Full 4-browser `test:e2e:ci`: NOT_RUN (`web-verify.log` §5, `squad-review.md` F-05).
- Device iOS/Android builds: NOT_RUN (no signing identity, no simulator; `mobile-verify.log` §5).
- Node-26-served page E2E: pending web image rebuild (`web-parity.md` caveat, `squad-review.md` F-03).

## Closure rule

No V-01–V-08 item closes on this draft.
Each item closes only when its evidence links above are verified, the Missing section is cleared or covered by a recorded owner decision, the closure date precedes 2026-12-20, and the owner signs in T042/T053.
