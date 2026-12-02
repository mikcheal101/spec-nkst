# Threat Model: Church Search, Confirmation, and Live Counters

**Feature**: `010-church-search-live-sync` | **Task**: T112 | **Owner**: Platform Security Guild
**Last reviewed**: 2026-12-01 | **Review trigger**: any change to search, dashboard providers, reindex, or outbox

This document is adversarial evidence for the surfaces touched by the feature. Each trust boundary is
modelled with STRIDE, every threat is mapped to an existing negative test, and any residual risk is
recorded in `evidence/security-gates.md` with an owner and expiry. A threat without a test or an
approved time-bound risk acceptance is a release blocker.

## 1. Trust boundaries and data flow

```
Browser (untrusted)
  │ HTTPS, bearer JWT, session cookies
  ▼
api-service (trusted application boundary)
  ├── MySQL (authoritative; trusted network, credentials from secret store)
  ├── Elasticsearch (derived read model; loopback/compose network, rebuildable)
  ├── announcement service (internal HTTP, JWT forwarded)
  └── optional contribution/project providers (operator-configured URLs)
```

Assumptions:

- Users are authenticated and authorized before reaching search, church creation, or dashboard routes.
- The gateway terminates TLS; the browser and any operator-configured provider URL are untrusted.
- MySQL is the only authority. Losing or poisoning Elasticsearch must degrade, never corrupt, data.
- No secret, raw token, or PII beyond the caller's own authorization scope is returned or logged.

## 2. STRIDE by trust boundary

### 2.1 Browser → api-service

| STRIDE | Threat | Control | Negative test |
| --- | --- | --- | --- |
| Spoofing | Stolen or replayed bearer token used to read another principal's results | Spring Security JWT validation on every request; the principal is derived from the token, never from a request field; tests assert two principals receive disjoint result sets | `search/security/CrossPrincipalScopeTest`, `e2e/church-search-live-sync.spec.ts` ("a second principal cannot see the first principal result set") |
| Spoofing | Signed-out or role-changed session keeps seeing protected records | Every search/dashboard request re-resolves permissions; the client sends the current token and revalidates on navigation/refocus | `e2e/church-search-live-sync.spec.ts` ("signing out between query and selection applies current authorization") |
| Tampering | Client supplies `types`, `page`, `limit`, `sort`, or scope fields to widen the query | Server-side normalization and allow-lists; scope filters are applied before pagination; unknown types are rejected | `SearchQueryNormalizerTest`, `SearchControllerContractTest`, `SearchQueryServiceTest` |
| Tampering | Cross-church scope bypass via a forged `churchId` or parent id | Scope is resolved from the authenticated principal and applied inside the query/gateway; list and counter queries use the same resolver | `CrossPrincipalScopeTest`, `ChurchServiceScopeGovernanceTest`, `ChurchListSearchContractTest` |
| Repudiation | Operator denies creating/updating a church or running a reindex | Mutations are audited; reindex requires a privileged role and is recorded | `churchAdmin/application/service/SubChurchAdminAssignmentAuditServiceTest`, `AdminSearchReindexControllerTest` |
| Information disclosure | Search results leak records outside the caller's organization | Permission-filtered query and response assembly; no client-side filtering as the only control | `CrossPrincipalScopeTest`, `SearchPermissionResolverTest`, `e2e` cross-principal test |
| Information disclosure | Error bodies or logs expose tokens, passwords, query internals, or another user's PII | Central exception handler returns generic messages; structured logging redacts sensitive fields; a dedicated test scans captured logs | `search/security/LoggingSafetyTest`, `GlobalExceptionHandler` tests |
| Denial of service | Unbounded `q`, `limit`, `page`, or deeply nested query exhausts the service or Elasticsearch | `q`/`search` capped at 200 code points, `limit` 1–50, `page` ≥ 0, allow-listed types, timeouts and a circuit breaker | `SearchQueryNormalizerTest`, `SearchFallbackIntegrationTest`, `SearchCircuitBreakerTest`, `performance/SearchPerformanceTest` |
| Elevation of privilege | A scoped church admin runs a global reindex or reads global counters | Reindex endpoint is role-gated; counter scope follows the caller | `AdminSearchReindexControllerTest`, `ChurchAdminRolePermissionGateTest`, `SubChurchAdminAssignmentSecuritySliceTest` |

### 2.2 api-service → Elasticsearch

| STRIDE | Threat | Control | Negative test |
| --- | --- | --- | --- |
| Spoofing | Rogue endpoint impersonates Elasticsearch | URL is operator configuration, not user input; TLS/credentials supported; timeouts bound the blast radius | `ElasticsearchClientConfigTest` |
| Tampering | Alias poisoning or a stale write overwrites a newer document | Versioned writes use `external_gte`; the alias swap is atomic after a successful rebuild; stale outbox rows become no-ops | `SearchOutboxDispatcherTest`, `SearchReindexServiceTest`, `ElasticsearchSearchGatewayTest` |
| Tampering | Direct index writes bypass MySQL authority | Only the outbox dispatcher and reindex write; the index is documented as derived and rebuildable | `SearchOutboxServiceTest`, `SearchIndexInitializerTest` |
| Information disclosure | Index is exposed beyond the compose/loopback network | Compose binds `127.0.0.1:9200`; security is enabled when credentials are configured; no index dump endpoint | `docker-compose.yaml` review (T100), `SearchIndexHealthIndicatorTest` |
| Denial of service | Index outage or slow shard stalls requests | 1 s connect / 2 s socket timeouts, circuit breaker, MySQL fallback | `SearchFallbackIntegrationTest`, `SearchGatewayRouterTest`, `SearchCircuitBreakerTest` |
| Elevation of privilege | Non-admin triggers reindex or index deletion | Reindex is a privileged endpoint; destructive index actions are not exposed through search | `AdminSearchReindexControllerTest` |

### 2.3 api-service → announcement service (and optional providers)

| STRIDE | Threat | Control | Negative test |
| --- | --- | --- | --- |
| Spoofing | Forged internal response supplies a false counter | Internal call forwards the caller's JWT and validates the response schema; failures become `UNAVAILABLE`, never `0` | `AnnouncementClientTest`, `AnnouncementClientForbiddenTest` |
| Tampering | Announcement service returns out-of-scope counts | Scope/authorization is enforced on the announcement side and the caller treats non-2xx as unavailable | `AnnouncementServiceScopeTest`, `AnnouncementCountServiceTest` |
| Information disclosure | Counter call leaks the bearer token to an arbitrary host | Provider URLs are operator configuration; tokens are only sent to configured internal hosts; failures do not echo headers | `AnnouncementClientForbiddenTest`, `LoggingSafetyTest` |
| SSRF | Operator or attacker sets a provider URL to a metadata/internal admin endpoint | Providers default to disabled; URLs come from server-side configuration, never request input; the shipped compose leaves them unset | `DashboardServiceImplProviderTest` (disabled/unconfigured paths) |
| Denial of service | Slow provider blocks the dashboard | 250 ms per-provider budget, 1 s total deadline, parallel fetch, circuit-break-style fallback to `UNAVAILABLE` | `DashboardServiceImplProviderTest`, `performance/DashboardPerformanceTest` |
| Tampering | Failed mutation still changes counters | Invalidation runs only in `onSuccess`; failed mutations never invalidate caches | `useChurches.test.tsx`, `queryInvalidation.test.ts`, `e2e` duplicate-create counter test |

### 2.4 Outbox and reindex lifecycle

| STRIDE | Threat | Control | Negative test |
| --- | --- | --- | --- |
| Tampering / replay | Duplicate outbox dispatch applies a write twice | Version guard plus idempotent document ids; a lower version is acknowledged as a stale no-op | `SearchOutboxDispatcherTest`, `SearchOutboxDispatcherBranchesTest` |
| Lost response | MySQL commit succeeds but the client sees a timeout and retries | The client reconciles by re-reading the scoped list before reporting failure; duplicates are rejected by the parent-scoped normalized-name constraint | `Churches.create-visibility.test.tsx`, `MySqlConcurrencyIntegrationTest`, `e2e` duplicate-create test |
| Elevation of privilege | Reindex dry-run moves aliases or a failed reindex drops the live index | Dry-run never swaps; the swap happens only after a successful build; the old index is retained for rollback | `SearchReindexServiceTest`, `SearchReindexServiceIntegrationTest`, `AdminSearchReindexControllerTest` |
| Information disclosure | Reindex logs document bodies or PII | Reindex logs counts/ids only; `LoggingSafetyTest` scans captured output | `search/security/LoggingSafetyTest` |
| Denial of service | Outbox retry storm or unbounded batch | Batch size, attempts, lease, and jittered backoff are configured and bounded | `SearchOutboxServiceTest`, `SearchOutboxDispatcherBranchesTest`, `performance/ApiServicePerformanceBudgetTest` |

## 3. Injection and input handling

| Vector | Control | Test |
| --- | --- | --- |
| Elasticsearch query injection through `q`/`search` | Query is built with the typed Java client, not string concatenation; user text is escaped/normalized and capped | `SearchQueryBuilderTest`, `SearchQueryNormalizerTest` |
| Sort/field injection | Sort allow-list mapped to known fields; unknown values rejected | `SearchControllerContractTest`, `SearchQueryServiceTest` |
| Pagination abuse | `page ≥ 0`, `limit` 1–50, total result windows bounded | `SearchQueryNormalizerTest`, `performance/SearchPerformanceTest` |
| Unicode / punctuation / script characters | Normalization is code-point aware and never throws; a 30+ query E2E corpus includes Unicode and punctuation | `SearchQueryNormalizerTest`, `e2e/search-latency.spec.ts` |
| XSS through result metadata | React escapes rendered strings; no `dangerouslySetInnerHTML` on result fields | `SearchResults.test.tsx`, `GlobalSearch.test.tsx` |
| Log injection | Newlines/control characters are stripped or encoded before logging | `LoggingSafetyTest` |

## 4. Privacy and logging

- Search and dashboard logs contain request ids, outcome, latency, and counts, never bearer tokens,
  passwords, full query text at INFO, or another principal's PII.
- `LoggingSafetyTest` captures application logs for the search, dashboard, outbox, and fallback paths
  and fails on token/password/email/phone patterns.
- Error responses are generic; stack traces and provider URLs are not returned to the browser.

## 5. Residual risks and exceptions

| Risk | Severity | Status | Owner | Expiry | Mitigation / remediation |
| --- | --- | --- | --- | --- | --- |
| Elasticsearch has no authentication in the local single-node compose profile | Medium | Accepted (local only) | Platform Security Guild | 2027-03-01 | Bound to `127.0.0.1`; production profile must enable security and credentials; reindex is rebuildable |
| Optional contribution/project providers are not implemented and default to disabled | Low | Accepted | Dashboard Owner | 2027-03-01 | Counters render `UNAVAILABLE / NO_PROVIDER_CONFIGURED`; no false zero |
| Mobile dependency advisories (Expo/React Navigation transitives) | High | Accepted, time-bound | Mobile Maintainer | 2027-01-31 | Tracked in `evidence/security-gates.md`; upgrade path requires Expo/React Navigation major upgrade |
| Semgrep/Wiz/Dependency-Check unavailable in the local build host | Medium | Accepted, time-bound | DevSecOps Owner | 2027-01-31 | CI workflow runs them on every PR; compensating evidence recorded in `evidence/security-gates.md` |

No unresolved **HIGH** finding lacks a time-bound acceptance with an owner, rationale, expiry, and
remediation plan.
