# Traceability Matrix

**Feature**: `010-church-search-live-sync` | **Task**: T119 | **Generated**: 2026-12-01

Every acceptance scenario and edge case in `spec.md` maps to at least one automated test. Paths are
repository-relative. Backend tests are under
`src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/`; frontend tests are under
`src/web/src/`; E2E specs are under `src/web/e2e/`.

**Coverage**: 37 / 37 items traceable = **100%** (SC-008 requires ≥95%). There are no uncovered
items and no time-bound traceability exceptions.

## User Story 1 — Church registration confirmation and visibility

| ID | Acceptance scenario | Automated evidence |
| --- | --- | --- |
| US1-1 | Success toast names the church, is announced, highlight persists, form resets | `src/web/src/pages/Churches.create-visibility.test.tsx` — "names the created church, announces it, resets controls, and highlights the page-1 card"; `src/web/e2e/church-search-live-sync.spec.ts` — US1 "names and highlights the created church…" |
| US1-2 | New church rendered on page 1 with correct name/address/hierarchy and scrolled into view | `Churches.create-visibility.test.tsx` — "names the created church…" and "scrolls to the created church without smooth motion when reduced motion is preferred"; `Churches.test.tsx` — "parent church name shows in card" |
| US1-3 | New church returned by churches search on name or address | `src/api/api-service/.../church/application/service/ChurchServiceImplSearchTest.java` — "trimsTheSearchTermAndAppliesDefaultSortForSuperAdmin"; `e2e/church-search-live-sync.spec.ts` — US1 name/address assertion |
| US1-4 | Active filter/sort/later page cleared, page 1 restored, persistent highlight | `Churches.create-visibility.test.tsx` — "keeps the highlight until a search/filter/sort/page change"; `e2e` US1 "names and highlights…" (sets a filter before create) |
| US1-5 | Validation/auth/unexpected failure shows actionable error, no success, keeps data | `Churches.create-visibility.test.tsx` — "keeps entered values and shows an actionable error without a success toast"; `Churches.test.tsx` — inline required/address validation tests; `ChurchControllerTest` |
| US1-6 | Repeated clicks/retries create at most one church and report one outcome | `Churches.create-visibility.test.tsx` — "sends exactly one request when save is clicked repeatedly while pending"; `Churches.test.tsx` — "ignores a submit while a create mutation is already pending"; `churchAdmin/api/MySqlConcurrencyIntegrationTest.java` |

## User Story 2 — Top-of-page search

| ID | Acceptance scenario | Automated evidence |
| --- | --- | --- |
| US2-1 | Live grouped suggestions for a non-empty query | `src/web/src/components/GlobalSearch.test.tsx` — "renders an accessible combobox and grouped suggestions"; `e2e` US2 "shows grouped suggestions…" |
| US2-2 | Enter opens a dedicated full results page | `GlobalSearch.test.tsx` — "opens the full results page on Enter without a highlighted result"; `e2e` US2 same test |
| US2-3 | Results show type/name/context and selecting opens the record | `GlobalSearch.test.tsx` — "opens the clicked result and renders its context line"; `src/web/src/pages/SearchResults.test.tsx` — "renders group headers, counts, and results" / "navigates to the server-computed target path" |
| US2-4 | Explicit no-results state for a non-matching query | `GlobalSearch.test.tsx` — "closes on Escape and shows an explicit no-results state"; `SearchResults.test.tsx`; `e2e` US2 "shows an explicit no-results state" |
| US2-5 | Empty/whitespace query resets state, never leaves stale results | `src/web/src/hooks/useGlobalSearch.test.tsx` — empty/single-char/too-short cases; `GlobalSearch.test.tsx` — "shows the short-query hint and skips result states" |
| US2-6 | Loading indicator and actionable error with retry | `GlobalSearch.test.tsx` — "shows a status while a valid query is loading" and "renders an error with a retry action"; `SearchResults.test.tsx` loading/error cases |
| US2-7 | Leading/trailing spaces, case, punctuation, non-Latin normalized safely | `.../search/application/SearchQueryNormalizerTest.java` — "trimsCollapsesNormalizesAndLowercases", "punctuationAndNonLatinTextPassThrough", "countsUnicodeCodePointsRatherThanUtf16Units"; `e2e/search-latency.spec.ts` Unicode/punctuation corpus |

## User Story 3 — Dashboard counters

| ID | Acceptance scenario | Automated evidence |
| --- | --- | --- |
| US3-1 | Each counter shows the current value for its measure | `src/api/api-service/.../dashboard/application/service/DashboardServiceImplTest.java`; `src/web/src/pages/Dashboard.test.tsx`; `e2e` US3 |
| US3-2 | Successful create/update/delete refreshes counters without reload | `src/web/src/hooks/queryInvalidation.test.ts`; `src/web/src/hooks/useChurches.test.tsx` — invalidation tests; `e2e` US3 "a successful create updates the churches counter without a manual reload" |
| US3-3 | Counters updated after navigating away and back | `src/web/src/hooks/useDashboard.test.tsx` (refetch on mount) ; `e2e` US3 create → dashboard navigation |
| US3-4 | Reload shows authoritative values | `.../dashboard/api/DashboardCountersIntegrationTest.java`; `e2e` US3 create/reload assertion |
| US3-5 | Loading shows placeholders, never misleading zeros | `src/web/src/pages/Dashboard.live.test.tsx` — "shows skeletons while loading"; `Dashboard.test.tsx` |
| US3-6 | Unavailable/error state shown instead of stale zeros | `Dashboard.live.test.tsx` — "never renders an unavailable counter as a real zero", "renders an error-state counter as unavailable with its reason"; `.../dashboard/application/service/DashboardServiceImplProviderTest.java` |
| US3-7 | Failed mutation leaves counters unchanged and shows no false success | `Churches.create-visibility.test.tsx` — actionable-error test; `queryInvalidation.test.ts`; `e2e` US3 "a duplicate create does not change counters…" |

## Edge cases

| ID | Edge case | Automated evidence |
| --- | --- | --- |
| E1 | Create while an active search/filter does not match the new church | `Churches.create-visibility.test.tsx` — resets controls + highlight test |
| E2 | Create while on a later page or non-default sort | `Churches.create-visibility.test.tsx` — "keeps the highlight until a search/filter/sort/page change"; `e2e` US1 resets filters/page |
| E3 | Create while page 1 is cached via placeholder data | `src/web/src/hooks/queryInvalidation.test.ts` — `prependCreatedChurch` missing-cache/prepend/replace cases; `Churches.create-visibility.test.tsx` |
| E4 | Server persisted but the response was lost | `Churches.create-visibility.test.tsx` — "reconciles an ambiguous network failure to the single persisted church without a second POST" and "keeps the form open when an ambiguous failure cannot be reconciled…" |
| E5 | Double-click/retry while the first request is pending | `Churches.create-visibility.test.tsx` — repeated-click test; `Churches.test.tsx` — pending-submit test |
| E6 | Duplicate/conflicting identity rejected once with no side effects | `ChurchServiceImplTest` / `ChurchControllerTest` duplicate-name tests; `e2e` US1 "rejects a duplicate name under the same parent exactly once…"; `e2e` US3 duplicate counter test |
| E7 | Empty/whitespace/extremely long/special search input | `SearchQueryNormalizerTest.java` — "acceptsTwoHundredCodePointsAndRejectsTwoHundredAndOne", "rejectsOutOfRangeLimitsPageAndUnsupportedTypes"; `useGlobalSearch.test.tsx`; `GlobalSearch.test.tsx` — too-short/too-long guidance; `e2e/search-latency.spec.ts` |
| E8 | Multi-type / multi-page results and "more" indication | `src/web/src/pages/SearchResults.test.tsx` — pagination forward/back; `GlobalSearch.test.tsx` — "navigates to the full results page from the more action"; `e2e` US2 grouped suggestions |
| E9 | Result deleted or no longer permitted after results load | `.../search/security/CrossPrincipalScopeTest.java` — "aRecordDeletedAfterResultsLoadIsDroppedByTheAssembler"; `e2e` security "a record deleted after results load cannot be opened with stale data" |
| E10 | Search respects current permissions/organization scope | `CrossPrincipalScopeTest.java` — own-scope-only, multi-page scope, empty scope fail-closed; `e2e` "a super-admin-only church never appears for a scoped principal" |
| E11 | Role/permission change or sign-out in another tab | `CrossPrincipalScopeTest.java` — "revokedPermissionBetweenQueriesIsRejectedOnTheNextQuery", "signedOutPrincipalReceivesNoResults"; `e2e` "signing out between query and selection applies current authorization" |
| E12 | Dashboard with zero records shows a real zero | `Dashboard.live.test.tsx` — "renders a real zero as zero"; `DashboardServiceImplProviderTest.java` — "scopedPrincipalWithoutChurchesReportsRealZero" |
| E13 | Large/fractional monetary values formatted consistently | `src/web/src/pages/Dashboard.test.tsx` — Naira K/M formatting tests (`₦1.0K`, `₦1.0M`, `₦2.5M`); "formats large member counts" |
| E14 | Concurrent external data change reflected on refresh | `DashboardCountersIntegrationTest.java`; `useDashboard.ts` (`refetchOnMount: 'always'`, `refetchOnWindowFocus: true`); `useDashboard.test.tsx` |
| E15 | Multiple rapid mutations settle on final values | `e2e` US3 create/delete sequence; `queryInvalidation.test.ts` ordering/prepend-replace; `MySqlConcurrencyIntegrationTest.java` |
| E16 | Multiple tabs/sessions refresh to the mutation | `useChurches.ts`/`useGlobalSearch.ts`/`useDashboard.ts` focus revalidation; `church-search-live-sync.spec.ts` — "the churches list revalidates when the window regains focus" plus navigation/reload assertions |
| E17 | New sub-church appears under the correct parent with counter update | `e2e` US1 "creates a sub-church and shows its parent context in the list and search" and "creates a sub-church through a scoped CHURCH:CREATE administrator"; `Churches.test.tsx` — parent-church tests |

## Cross-cutting evidence

| Requirement | Evidence |
| --- | --- |
| FR-020 keyboard/AT accessibility | `src/web/e2e/church-search-live-sync.accessibility.spec.ts` at 1920/768/375; `GlobalSearch.test.tsx` combobox/listbox semantics; `Churches.test.tsx` focus-trap tests |
| FR-021 automated verification across layers | Backend unit/integration/contract suites; Vitest; three Playwright specs |
| SC-003 latency | `src/web/e2e/search-latency.spec.ts` (37-query corpus, warm-ups excluded, p50/p95 recorded) |
| SC-008 traceability | This matrix (37/37 = 100%) |
