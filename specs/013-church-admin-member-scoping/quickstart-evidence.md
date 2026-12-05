# 013 Quickstart & Release Evidence

**Feature**: `013-church-admin-member-scoping`
**Recorded**: 2026-12-04
**Environment**: macOS (darwin), branch `013-church-admin-member-scoping`

This file records the evidence collected for the release gate (T080, T083, T084, T098, T104). It
separates **executed** evidence from **dated exceptions** so a reviewer can see exactly what ran and
what did not.

---

## 1. Executed release gate

### Backend

| Module | Command | Result |
|--------|---------|--------|
| `api-service` | `cd src/api/api-service && ./mvnw -q verify` | see §1.1 |
| `auth` | `cd src/api/auth && ./mvnw -q verify` | see §1.1 |

### Web

| Gate | Command | Result |
|------|---------|--------|
| Lint | `cd src/web && npm run lint` | exit `0` (`eslint src --max-warnings=0`) |
| Unit tests | `cd src/web && npm test` | `111` files / `1424` tests passed |
| Build | `cd src/web && npm run build` | exit `0` (`tsc -b && vite build`) |
| Coverage | `cd src/web && npx vitest run --coverage` | statements `98.15%`, branches `95.24%`, functions `99.01%`, lines `98.76%` — all above the 95% gate |

### Playwright (scoping + SC-008 instrumentation)

The 013 journey spec and the SC-008 measurement run against deterministic mocked API responses, so
they do not depend on the shared Docker seed. The app was served on `http://127.0.0.1:3000` by the
same web build used for the live stack. SAST/SCA/Wiz results are in
`security/evidence/security-gates.md`.

| Project | Browser / viewport | Tests | Result |
|---------|--------------------|-------|--------|
| `chromium` | Chromium, 1920×1080 | 22 scoping + 1 SC-008 | pass |
| `firefox` | Firefox, 1920×1080 | 22 scoping + 1 SC-008 | pass |
| `webkit` | WebKit/Safari, 1920×1080 | 22 scoping + 1 SC-008 | pass |
| `edge` | Microsoft Edge, 1920×1080 | 22 scoping + 1 SC-008 | pass |
| `chromium-tablet` | Chromium, 768×1024 | 22 scoping (spec also loops 3 widths) | pass |
| `chromium-mobile` | Chromium, 375×812 | 22 scoping (spec also loops 3 widths) | pass |

Commands:

```bash
cd src/web
npx playwright test e2e/church-admin-member-scoping.spec.ts --project=chromium
npx playwright test e2e/sc-008-add-member-first-attempt.spec.ts --project=chromium
npx playwright test e2e/church-admin-member-scoping.spec.ts e2e/sc-008-add-member-first-attempt.spec.ts --project=firefox --project=webkit
npx playwright test e2e/church-admin-member-scoping.spec.ts e2e/sc-008-add-member-first-attempt.spec.ts --project=edge
npx playwright test e2e/church-admin-member-scoping.spec.ts --project=chromium-tablet --project=chromium-mobile
```

### 1.1 Backend verify results

- `auth`: `./mvnw -q verify` exit `0`; `532` tests, `0` failures, `0` errors, `0` skipped; JaCoCo
  `check` passed (the module keeps the `010` pre-existing class exclusions; the new
  `UserDirectoryService` measures **100.0% instruction / 100.0% branch**).
- `api-service`: `./mvnw -q verify` exit `0`; `933` tests, `0` failures, `0` errors, `0` skipped;
  JaCoCo `check` passed. See `coverage-baseline.md` for the measured touched-class table and the
  single time-bound exception.
- Convergence coverage (T112/T113): `DeaconElderScopingContractTest` (8 tests) asserts the
  deacon/elder page envelope, `roleAuditProvenance` on holder rows, no marker on prospective rows,
  404 parity, `403 SELF_TARGET_FORBIDDEN`, permission keys, and the unchanged management detail
  schema; `AuditLogQueryFilterTest` (3 tests) covers the new `actorUserId` filter while keeping the
  actor-username filter and pre-pagination totals.
- Scale evidence (`MemberScopeScaleTest`, T076/T114): `SCALE_EVIDENCE firstPageMs=19 secondPageMs=19
  searchMs=27 scopeResolutionMs=4 total=10000 firstPage=20` on MySQL 8 with 100 churches / 10,000
  in-scope members and 100 peer rows; scoped search, second-page shape, and 100-church scope
  resolution all stayed far inside the 2-second SC-009 target; no out-of-scope row appeared and the
  second page did not repeat the first.

Final aggregate: `933 + 532` backend tests, `1424` web unit tests, `136` scoping/SC-008 Playwright
executions (`22` scoping journeys × `6` projects plus `1` SC-008 measurement × `4` desktop browsers),
and `45` live `009`/`010`/`011` regression executions (`42` passed, `3` skipped), all green.

Both verify runs execute Checkstyle, SpotBugs/FindSecBugs, the layered test suites, and the JaCoCo
`check` rule. The full test count per module and the final run timestamps are in the CI log
attachments for the release gate.

---

## 2. SC-008 first-attempt measurement (T104)

`src/web/e2e/sc-008-add-member-first-attempt.spec.ts` replays the canonical add-member path 20 times
across the managed hierarchy (`A`, `A1`, `A1a`), records whether the **first** Save carried the
selected church id, attaches `sc-008-first-attempt.json`, prints a `SC008_EVIDENCE` line, and fails
below 95%.

Measured result (chromium, firefox, webkit, edge):

```text
SC008_EVIDENCE attempts=20 successes=20 percentage=100.00 threshold=95
```

**Interpretation / dated exception**: this is an automated proxy for the human usability measure in
SC-008 — it proves the UI and server contract land the correct church on the first Save with no
retry, but it is not a moderated human study. A moderated human study remains outstanding; see
§4. Owner: Web Maintainer. Expiry: 2027-01-31. Remediation: run the same spec with a live compose
stack plus 20 moderated attempts across three administrators and attach the moderated tally.

---

## 3. T098 drift and terminology reconciliation

`/speckit.analyze` is not installed in this repository (no `.opencode/command/analyze*` or
`.claude/commands/analyze*`), so the reconciliation was performed manually over `spec.md`,
`plan.md`, `research.md`, `data-model.md`, `quickstart.md`, and `tasks.md`.

| Check | Result |
|-------|--------|
| `management viewer` | Defined once in `spec.md` glossary and used consistently; `data-model.md` uses it for the self-exclusion predicate |
| `directory viewer` | Added to the `spec.md` glossary to match `quickstart.md` §elder-a and the read-only projection language |
| `governance list` | Added to the `spec.md` glossary to match `plan.md` / `research.md` / `quickstart.md` |
| T028 vs T030 duplicate intent | Disambiguated in `tasks.md`: T028 owns the empty-*scope* state and submission block; T030 owns only the empty-*field* validation (focus, `aria-invalid`, preserved values) |
| SC-008 mapping | `spec.md` SC-008 → T104 (SC-008 instrumentation), confirmed |
| SC-012 mapping | `spec.md` SC-012 → T084 security-review sign-off, confirmed |
| Export wording | No export surface exists; FR-009/FR-040 do not reference export |

No unresolved terminology or requirement-duplication finding remains from the manual pass.

---

## 4. Live compose-stack execution (T080, T083, T110)

The dated live-stack exception is **closed**. The stack was built and started with
`docker compose up -d --build` on 2026-12-04; web, auth, api-service, MySQL, Redis, Kafka, and
Elasticsearch reported healthy. Ports: web `http://127.0.0.1:3000`, auth `:81`, api-service `:82`.
Fixtures were provisioned with `npm run prepare:e2e` (parent church `6`, linked users `3`/`4`,
super admin user `2`).

### 4.1 Live 013 scenarios

`src/web/scripts/verify-013-live.mjs` created a disjoint hierarchy (`A` → `A1` → `A1a`, peer `B`)
through public APIs, created a real scoped `CHURCH_ADMIN` in `A` with a rotated credential, and
asserted **44/44 checks**:

| Area | Observed result |
|------|-----------------|
| Scoped list/search | `200`; `A1a` present, peer `B` absent, self row absent; peer-only search total `0` |
| Direct identifier / parity | out-of-scope and missing both `404 NOT_FOUND` with matching bodies |
| Deprecated church-member route | out-of-scope `404` with the same body as member detail |
| Read-only directory | out-of-scope `404`; in-scope `200` with `readOnly=true` and no `userId` |
| Deacon/elder scope | holder list scoped with `roleAuditProvenance`; peer holder absent; detail `404` parity |
| Selector scope | `A1a` present, peer church absent |
| Out-of-scope create | `403 AUTHZ_FORBIDDEN`, zero rows written |
| Self-target | self deacon self-role `403 SELF_ROLE_CHANGE_FORBIDDEN`; self update/delete/make-admin `403 SELF_TARGET_FORBIDDEN`; record unchanged |
| Dashboard and scope change | scoped count lower than the global count and `availability.members = AVAILABLE`; after moving `A1a` the member disappears on the next request; after removing scope total `0` |

Artifact: `live-evidence.json`. These checks cover `quickstart.md` §3.1–§3.6 plus the deacon/elder
and selector legs.

### 4.2 `009`/`010`/`011` regression journeys

Command (live compose stack, no network mocking):

```bash
cd src/web
npx playwright test e2e/church-hierarchy-admin.spec.ts \
  e2e/church-search-live-sync.spec.ts e2e/church-search-live-sync.accessibility.spec.ts \
  e2e/search-latency.spec.ts e2e/church-selector-performance.spec.ts \
  e2e/member-onboarding-hardening.spec.ts --project=chromium --reporter=line
```

**Result: 42 passed, 3 skipped, 0 failed (45 total), exit 0** on 2026-12-04.

The three skips are the pre-existing `010` scoped-principal legs that require
`SCOPED_ADMIN_USERNAME`/`SCOPED_ADMIN_PASSWORD`; the live 013 script compensates by provisioning a
real scoped `CHURCH_ADMIN` and asserting cross-principal isolation at the API boundary. The suite
covers hierarchy create/duplicate recovery/assign/change/remove, scoped dashboard and global search,
search/a11y/latency, church-selector performance, add-member onboarding, one-time credential, and
first-login rotation.

Two `009` test-harness fragilities surfaced on the long-lived shared stack and were fixed rather than
suppressed:

- The parent selector now targets the intended parent by name instead of the first option, removing
  dependence on run ordering while keeping the duplicate-conflict probe (`409 SUBCHURCH_DUPLICATE`).
- The combobox keyboard assertions wait for the church list to stop refetching and normalize with
  `Home` before checking `ArrowDown`/`End`/`Home`, so query-cache churn cannot masquerade as an ARIA
  regression.
- The `assignments-table` desktop baseline was refreshed after the Playwright viewport moved to
  1920×1080; the assertion still masks the active row and hides historical rows.

---

## 5. SC-012 security-review sign-off (T084)

Reviewed against the 17 threats in `threat-model.md`, the negative tests listed there, and the
denial-audit assertions. The controls cover cross-church IDOR, scope widening, self-elevation through
every api-service and auth path, self-lockout, non-disclosure (status/body), internal-endpoint
spoofing, stale scope, and TOCTOU, with zero unauthorized side effects asserted per denial.

**Sign-off**: no unresolved high or critical finding related to cross-church visibility,
self-elevation, or unauthorized profile access. The live-stack regression exception is closed (§4).
Residual items are the moderated SC-008 study (§2), the time-bound SCA/Wiz exceptions in
`security/evidence/security-gates.md`, and the pre-existing coverage exclusions recorded in
`coverage-baseline.md`.

---

## 6. Constitution exception register

`CE-013-01` (Tailwind CSS migration deferred for `src/web/`, effective 2026-12-04, expires
2027-06-30) is the **only** registered constitution exception for this feature. It does not waive
the coverage gate, the layered test evidence, or any security control.

The unrelated `EC-002` harness rule (batch several edits per shell invocation instead of one file per
call) is an agent-efficiency rule, not a product exception, and is not claimed here.

---

## 7. Commit / push

No commit or push was performed while producing this evidence. Any commit requires explicit,
per-instance approval.
