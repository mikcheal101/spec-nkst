# UX / QA Coverage — Principle VII PR Evidence

**Feature**: `010-church-search-live-sync` | **Task**: T117 | **Updated**: 2026-12-02

Every row links a critical journey or key UI state to an executed, traceable test. Backend
tests live under `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/`,
component tests under `src/web/src/`, and end-to-end tests under `src/web/e2e/`. A state is
not claimed as covered unless the cited test asserts it.

## 1. Critical journeys

| Journey | Coverage | Test evidence |
| --- | --- | --- |
| Register a church and trust the confirmation | Success | `e2e/church-search-live-sync.spec.ts` — "names and highlights the created church, resets the list, and finds it by name and address within 2 seconds"; `Churches.create-visibility.test.tsx` — "names the created church, announces it, resets controls, and highlights the page-1 card" |
| Find the new church with top-of-page search | Success | `e2e/church-search-live-sync.spec.ts` — US1/US2 specs; `GlobalSearch.test.tsx` — combobox and grouped suggestions |
| Browse full search results | Success | `SearchResults.test.tsx` — "renders group headers, counts, and results"; "moves forward and back through result pages" |
| Create a sub-church and keep parent context | Success | `e2e/church-search-live-sync.spec.ts` — "creates a sub-church and shows its parent context in the list and search"; "creates a sub-church through a scoped CHURCH:CREATE administrator" |
| Dashboard counters update after a mutation | Success | `e2e/church-search-live-sync.spec.ts` — "a successful create updates the churches counter without a manual reload"; `useChurches.test.tsx`; `queryInvalidation.test.ts` |
| Delete/edit a church | Success | `Churches.test.tsx` — "deletes a church", "edit church and save" |

## 2. UI states

| State | Surface | Test evidence |
| --- | --- | --- |
| Loading | Churches list | `Churches.test.tsx` — "shows loading state" |
| Loading | Search suggestions | `GlobalSearch.test.tsx` — "shows a status while a valid query is loading" |
| Loading | Search results page | `SearchResults.test.tsx` — "shows loading skeletons" |
| Loading | Dashboard counters | `Dashboard.live.test.tsx` — "shows skeletons while loading" |
| Empty | Churches list | `Churches.test.tsx` — "shows empty state when no churches"; "shows empty state with search query" |
| Empty | Search | `GlobalSearch.test.tsx` — "closes on Escape and shows an explicit no-results state"; `SearchResults.test.tsx` — "shows an explicit no-results state" |
| Empty (short query) | Search | `GlobalSearch.test.tsx` — "shows the short-query hint and skips result states"; `SearchResults.test.tsx` — "shows the prompt instead of results for a too-short query" |
| Real zero vs unavailable | Dashboard | `Dashboard.live.test.tsx` — "renders a real zero as zero"; "never renders an unavailable counter as a real zero"; "renders an error-state counter as unavailable with its reason" |
| Validation error | Create form | `Churches.test.tsx` — "shows inline field-level feedback for missing required create fields"; `Churches.create-visibility.test.tsx` — "keeps entered values and shows an actionable error without a success toast" |
| Conflict (duplicate) | Create form | `e2e/church-search-live-sync.spec.ts` — "rejects a duplicate name under the same parent exactly once with no duplicate card" |
| Authorization denial | Create action | `Churches.test.tsx` — "permission gating: no create button without permission"; "no permissions hides all action buttons" |
| Authorization denial (cross-principal) | Search | `e2e/church-search-live-sync.spec.ts` — "a second principal cannot see the first principal result set"; "a super-admin-only church never appears for a scoped principal"; `CrossPrincipalScopeTest` |
| Stale authorization | Search selection | `e2e/church-search-live-sync.spec.ts` — "signing out between query and selection applies current authorization"; `CrossPrincipalScopeTest` — "revokedPermissionBetweenQueriesIsRejectedOnTheNextQuery" |
| Deleted-after-load record | Search selection | `e2e/church-search-live-sync.spec.ts` — "a record deleted after results load cannot be opened with stale data"; `CrossPrincipalScopeTest` — "aRecordDeletedAfterResultsLoadIsDroppedByTheAssembler" |
| Timeout / network failure (search) | Search | `GlobalSearch.test.tsx` — "renders an error with a retry action"; `SearchResults.test.tsx` — "shows an error with retry" |
| Timeout / network failure (create) | Create form | `Churches.create-visibility.test.tsx` — "reconciles an ambiguous network failure to the single persisted church without a second POST"; "keeps the form open when an ambiguous failure cannot be reconciled…" |
| Provider timeout | Dashboard | `DashboardServiceImplProviderTest` — slow-provider `PROVIDER_TIMEOUT`; `DashboardPerformanceTest` |
| Keyboard / focus | Create dialog | `Churches.test.tsx` — focus move, focus trap, escape restore, focus recovery |
| Keyboard / focus | Search combobox | `GlobalSearch.test.tsx` — Arrow Down/Up, Enter, Escape, wrap-around |
| Keyboard / focus | Global | `e2e/church-search-live-sync.accessibility.spec.ts` — visible focus for every control |
| Responsive 1920 × 1080 | All three surfaces | `e2e/church-search-live-sync.accessibility.spec.ts` — `Accessibility 1920x1080` |
| Responsive 768 × 1024 | All three surfaces | `e2e/church-search-live-sync.accessibility.spec.ts` — `Accessibility 768x1024` |
| Responsive 375 × 812 | All three surfaces | `e2e/church-search-live-sync.accessibility.spec.ts` — `Accessibility 375x812` |
| No horizontal overflow | All three surfaces | `e2e/church-search-live-sync.accessibility.spec.ts` (all viewports) |
| WCAG 2.1 AA contrast | All three surfaces | `e2e/church-search-live-sync.accessibility.spec.ts` via `e2e/helpers/axe.ts` (zero violations assertion) |
| Toast announcement | Create success | `Churches.create-visibility.test.tsx` — "names the created church, announces it…" `role="status"`/`aria-live` assertion |

## 3. Negative security journeys

| Journey | Test evidence |
| --- | --- |
| Cross-principal search isolation | `CrossPrincipalScopeTest` (own-scope, multi-page, empty-scope fail-closed); E2E cross-principal specs |
| Cross-principal list-search isolation | `ChurchListSearchContractTest`; `e2e` cross-principal specs |
| Cross-principal dashboard counts | `e2e/church-search-live-sync.spec.ts` "a super-admin-only church never appears for a scoped principal"; `DashboardServiceImplTest` scoped principals |
| Signed-out / revoked permission between actions | `CrossPrincipalScopeTest`; E2E sign-out spec |
| Query, sort, pagination injection | `SearchQueryNormalizerTest`; `SearchControllerContractTest`; `SearchQueryBuilderTest` |
| Reindex privilege escalation | `AdminSearchReindexControllerTest` (non-admin rejected) |
| Secret/PII leakage in logs | `LoggingSafetyTest` |
| Secret scan | `security/evidence/gitleaks-report.json` (0 findings) |
| SSRF via provider URLs | `DashboardServiceImplProviderTest` (disabled/unconfigured providers) |

## 4. Release-gate browser results

Populated by T105 after the rebuilt stack is running. Denominator is each corpus/test in
each browser run.

| Browser | `church-search-live-sync.spec.ts` | `church-search-live-sync.accessibility.spec.ts` | `search-latency.spec.ts` | Evidence |
| --- | --- | --- | --- | --- |
| Chromium | 10 passed, 3 skipped | 3 passed | 1 passed — p95 420 ms suggestions / 167 ms results | `src/web/e2e/evidence/search-latency-chromium.json` |
| Firefox | 10 passed, 3 skipped | 3 passed | 1 passed — p95 546 ms / 243 ms | `src/web/e2e/evidence/search-latency-firefox.json` |
| WebKit | 10 passed, 3 skipped | 3 passed | 1 passed — p95 519 ms / 235 ms | `src/web/e2e/evidence/search-latency-webkit.json` |
| Edge | 10 passed, 3 skipped | 3 passed | 1 passed — p95 430 ms / 170 ms | `src/web/e2e/evidence/search-latency-edge.json` |

Aggregate: **56 passed, 12 skipped**, exit 0, across four browsers on 2026-12-02 (5.6 min,
re-run after the self-seeding journey fix; the same gate passed in CI on head `a616574`, run
[46799236676](https://github.com/mikcheal101/spec-nkst/actions/runs/46799236676)). The 12 skipped
tests are the three cross-principal legs on each of the four browsers; they require
`SCOPED_ADMIN_USERNAME`/`SCOPED_ADMIN_PASSWORD`. They are covered by
`CrossPrincipalScopeTest` at the service layer and stay skipped locally until a scoped
principal fixture is provisioned. No executed test is counted as a pass when skipped.
The skip is covered by the time-bound exception in `security/evidence/security-gates.md`
(owner QA Maintainer, expiry 2027-01-31) until the fixture is provisioned in CI/staging.
Pooled SC-003 evidence over all four browsers: 140/140 measured queries (35 per browser,
warm-ups excluded) completed with suggestions and results/no-results within 2 s, pooled
p50/p95 418/506 ms for suggestions and 158/218 ms for results, with zero silent no-ops.

## 5. Links

- Traceability matrix: `traceability.md`
- Security gate evidence: `security/evidence/security-gates.md`
- Coverage baseline: `coverage-baseline.md`
- Usability protocol/results: `usability/protocol.md`, `usability/results.md`
