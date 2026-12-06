# Squad Review (T054): 27-Role Pass as Personas

**Date**: 2026-12-06.
**Feature**: `016-java25-node26-upgrade`.
**Task**: T054 per Constitution XI.
**Rule**: Attacker perspective. Exact denial codes. Zero-side-effect confirmation.
**Method**: Live probes against staging on ports 81/82/83 plus read-back of `backend-verification/` logs, `web-parity.md`, and `diff-reports/`. No speculation.

**Count note (R-COUNT)**: The task asks for 27 roles. The listed groups sum to 30 (5+4+4+3+2+3+3+6). All listed groups are covered below (30 personas). The mismatch is recorded, not hidden.

## Backend (5: 2 principal, 3 senior)

| Persona | Checks run | Finding |
|---|---|---|
| Principal BE-1 (contracts) | Read `diff-reports/auth.md`, `diff-reports/api-service.md`, `diff-reports/announcement.md`: 15/15 MATCH, 0 mismatches | No finding |
| Principal BE-2 (failure modes) | Read `perf-comparison.md` FR-020 verdict | **F-02**: auth restart 20s to 42s on single samples. Verdict is CONDITIONAL. A 3-sample mean on a quiet host is still due. |
| Senior BE-1 (build) | Read `backend-verification/*-build.log` heads: suites green on Java 25 (957+572+36 per tasks T020) | No finding |
| Senior BE-2 (static analysis) | `semgrep-api.sarif` clean per T020; `gitleaks-api.json` is `[]` | No finding |
| Senior BE-3 (images) | `backend-verification/image-builds.md`: all three `:java25` builds exit 0; live `java -version` is `25.0.5.1+2` on all services | No finding |

## Web (4)

| Persona | Checks run | Finding |
|---|---|---|
| Senior Web-1 (toolchain) | `web-parity.md`: tooling 4/4 on Node 26.14.0, Playwright 1.60.0 kept | No finding |
| Senior Web-2 (E2E) | `web-parity.md` chromium subset: 12 pass / 3 skip / 2 fail, zero new failures vs baseline | **F-05**: full 4-browser `test:e2e:ci` is NOT_RUN. The 2 remaining failures carry the pre-existing timeout signature. |
| Web-3 (a11y) | `web-parity.md`: axe 3/3 viewports PASS (was 0/3 at baseline) | No finding |
| Web-4 (serving) | `web-parity.md` caveat plus this run: served `church-web` on port 3000 is still the `node:20` image | **F-03**: Node-26-served page E2E is still pending. Parity verdict covers toolchain plus Java 25 backend only. |

## Mobile (4)

| Persona | Checks run | Finding |
|---|---|---|
| Senior Mob-1 (install) | `backend-verification/mobile-verify.log`: `npm ci` green on Node 26.14.0, `tsc` 0 errors (was 21) | No finding |
| Senior Mob-2 (regression) | 17/17 baptism plus registration tests pass; Semgrep 0; `gitleaks-mobile.json` is `[]` | No finding |
| Mob-3 (client logic) | `validation-index.md` Flow M replays `RegistrationScreen.tsx` request shape with a mobile UA: `401 AUTH_UNAUTHORIZED` | No finding |
| Mob-4 (device) | `mobile-verify.log` blockers: device iOS/Android builds NOT_RUN (no signing/simulator) | No finding against the upgrade. Device run stays open work. |

## QA (3)

| Persona | Checks run | Finding |
|---|---|---|
| QA-1 (diff replay) | `diff-reports/`: 15/15 MATCH across services, exclusions limited to `timestamp` and `correlationId` | No finding |
| QA-2 (parity) | `web-parity.md` test table: 6 fixes, 0 new failures, 2 pre-existing failures with unchanged signatures | No finding |
| QA-3 (perf) | `perf-comparison.md`: web build 24s to 17s (PASS); mobile install FAIL to PASS; backend latencies inconclusive on single samples | **F-02** (same as BE-2): backend timing gate needs the 3-sample mean. |

## UI/UX (2)

| Persona | Checks run | Finding |
|---|---|---|
| UX-1 (visual) | `web-parity.md`: zero new E2E failures; axe 3/3 | No finding. No visual change is the passing state. |
| UX-2 (journeys) | Chromium journey tests unchanged or fixed; no journey behaves differently per T028 | No finding |

## Infra (3)

| Persona | Checks run | Finding |
|---|---|---|
| Infra-1 (containers) | Live `docker ps`: all services healthy except auth was mid-restart at probe start, then healthy; `java -version` proves Temurin 25 in every backend container | No finding |
| Infra-2 (pins) | `.nvmrc` files read `26.14.0` in `src/web` and `src/mobile`; images pinned per `image-builds.md` | No finding |
| Infra-3 (scans) | `backend-verification/wiz-exception.json` and `dependency-check-exception.json` | **F-04**: Wiz container/IaC scans NOT_RUN (no client secret, exception to 2027-01-31). SCA/NVD NOT_RUN (no API key). Zero-findings proof is still missing. |

## DBA (3)

| Persona | Checks run | Finding |
|---|---|---|
| DBA-1 (schema) | Plan confirms no data or schema change; MySQL/MongoDB/Redis/Kafka untouched | No finding |
| DBA-2 (probes) | Anonymous probes in this pass returned denials only; no write path was exercised | No finding. Zero side effects by construction. |
| DBA-3 (consistency) | No state-transition change in scope; transaction behavior untouched | No finding |

## Security (6, incl 3 red-team)

Trust boundaries crossed in every probe below: anonymous internet caller to auth (81), api-service (82), announcement (83).

| Persona | Checks run | Finding |
|---|---|---|
| Sec-1 (authn) | `GET /` on 81/82/83 without token: all `401`, code `AUTH_UNAUTHORIZED`, message `Authentication required` | No finding. Denial codes verified exact on all three services. Zero side effects (read-only denial, no token issued). |
| Sec-2 (least error) | Compared denial bodies across ports: same `status`, `error`, `code`, `message`, `path` fields; only `timestamp` and `correlationId` differ | No finding. No stack trace or secret leaks in any denial body. |
| Sec-3 (supply chain) | Semgrep 0 findings (api, mobile); gitleaks `[]` (api, mobile); `npm audit --audit-level=high` exit 0 per `web-parity.md` | **F-04** (same as Infra-3): Wiz and SCA scans NOT_RUN. Scanner verdicts are exception-based, not evidence-based. |
| Red-1 (bad login) | `POST /api/v1/auth/login` on 81 with a nonexistent user and wrong password | **F-01 (RT-02)**: returns `500` with `code: INTERNAL_ERROR`, not a `401` denial. Zero side effects confirmed (nonexistent user, no token or session in the response, redacted IDs only). Needs a Java 21 baseline comparison to rule the upgrade in or out. |
| Red-2 (IDOR/anon) | `GET /api/members/current` and `GET /api/health` without credentials (Flow M and Flow W) | No finding. Both denied with `401 AUTH_UNAUTHORIZED`. Zero side effects (no data returned). |
| Red-3 (CORS/origin) | `GET /api/health` on 82 with forged `Origin: http://127.0.0.1:3000`: still `401 AUTH_UNAUTHORIZED`, no CORS bypass | No finding. Origin header buys nothing without credentials. |

## Finding list

| ID | Severity | Statement |
|---|---|---|
| F-01 (RT-02) | Medium | Bad-credential login returns `500 INTERNAL_ERROR` instead of a `401` denial. Baseline comparison due. |
| F-02 | Medium | FR-020 backend timing is CONDITIONAL. 3-sample mean on a quiet host is due. |
| F-03 | Low | Served web image is still `node:20`. Node-26-served E2E is pending. |
| F-04 | Medium | Wiz and SCA scans are NOT_RUN (credential exceptions). Zero-findings proof is missing. |
| F-05 | Low | Full 4-browser `test:e2e:ci` is NOT_RUN. Chromium leg only. |

**Finding count**: 5 findings. 25 of 30 personas record an explicit no-finding.
