# Research: Church Creation Confirmation and Live Search/Counter Sync

**Feature**: `010-church-search-live-sync` | **Date**: 2026-11-30 | **Plan**: [plan.md](./plan.md)

This document records the technical decisions, alternatives, and constraints that shape the implementation. Each decision resolves an open question in the plan and is referenced by the tasks that implement it.

## Decision 1 — Search platform: direct Elasticsearch Java client with custom indices

**Decision**: Add Elasticsearch 9.x as a derived search read model inside `api-service`, using the Spring Boot 4.0.6-managed `co.elastic.clients:elasticsearch-java` client directly. Do not use Spring Data Elasticsearch repositories or entity mapping.

**Rationale**:

- The feature needs prefix, exact, and bounded-fuzzy matching over a small, explicitly ranked field set. Custom mappings and query construction give deterministic control that repository-derived mappings cannot.
- Spring Data Elasticsearch is not currently on the classpath; adding it would bring repository scanning, entity mapping, and a second abstraction layer for no functional gain.
- The Boot BOM pins `elasticsearch-java` 9.2.8, so version alignment is already guaranteed and no extra dependency management is required.
- A thin `SearchGateway` port keeps Elasticsearch replaceable and makes the MySQL fallback a peer implementation rather than an exception path.

**Alternatives considered**:

- **MySQL `LIKE` only** — rejected: no relevance ordering, no typo tolerance, and full scans degrade with tens of thousands of members.
- **Spring Data Elasticsearch repositories** — rejected: less control over analyzers, aliases, versioned mappings, and `external_gte` versioning.
- **OpenSearch / Solr** — rejected: no existing operational footprint; Elasticsearch client is already BOM-managed.

## Decision 2 — Index naming, aliases, and versioned mappings

**Decision**: Use one physical index per entity type and mapping version, plus stable read/write aliases:

| Entity | Physical index | Read alias | Write alias |
| --- | --- | --- | --- |
| Church | `<prefix>-churches-v1` | `<prefix>-churches-search` | `<prefix>-churches-write` |
| Member | `<prefix>-members-v1` | `<prefix>-members-search` | `<prefix>-members-write` |

`<prefix>` is `search.index.prefix` (default `nkst`); every name is derived at runtime from that
property, so a non-default prefix such as `staging` produces `staging-churches-v1` and its matching
aliases. Aliases are created atomically with the physical index and are the only names application code uses. A mapping change creates `<prefix>-churches-v2`, reindexes from MySQL, and atomically swaps the aliases in one `indices.updateAliases` request. Startup bootstrap modes (`create`, `reindex-if-empty`, `reindex`) and the super-admin reindex endpoint cover both automated first-run bootstrap and controlled maintenance.

**Rationale**: Index aliases decouple code from mapping versions and make full reindex/rollback safe. Splitting read and write aliases allows the administrative reindex to backfill a new index while continuing to serve the old read alias until the swap.

**Alternatives considered**:

- **Single mutable index** — rejected: mapping updates require downtime or destructive reindex.
- **One index per church/tenant** — rejected: unnecessary index sprawl for the current corpus; scope is a query filter, not an index boundary.

## Decision 3 — Analyzers and field mappings

**Decision**: Each index uses a shared `nkst_search` settings block:

- `autocomplete_index` analyzer: `standard` tokenizer, `lowercase`, `asciifolding`, `edge_ngram` (min 2, max 20).
- `autocomplete_search` analyzer: `standard` tokenizer, `lowercase`, `asciifolding`.
- `lowercase_normalizer` normalizer: `lowercase`, `asciifolding` (for exact keyword fields).

**Church document fields**:

| Field | Type | Purpose |
| --- | --- | --- |
| `id` | `long` | Document identity / hydration key |
| `name` | `text` (`autocomplete_index` / `autocomplete_search`) | Prefix and partial matching |
| `name.keyword` | `keyword` (`lowercase_normalizer`) | Exact-match boost and deterministic sort |
| `address` | `text` (`autocomplete_index` / `autocomplete_search`) | Location matching |
| `address.keyword` | `keyword` (`lowercase_normalizer`) | Exact-address boost |
| `status` | `keyword` | Filter (deleted/inactive excluded at index time) |
| `churchType` | `keyword` | Result context (`PARENT` / `SUB_CHURCH`) |
| `parentChurchId` | `long` | Scope filter and context |
| `parentChurchName` | `keyword` | Result context and exact boost |
| `pathIds` | `long` | Ancestor path for context and future hierarchy queries |
| `updatedAt` | `date` (epoch millis) | Version/debug context |
| `documentVersion` | `long` | `external_gte` version guard |

**Member document fields**:

| Field | Type | Purpose |
| --- | --- | --- |
| `id` | `long` | Identity / hydration key |
| `fullName` | `text` (`autocomplete_index` / `autocomplete_search`) | Prefix/partial matching |
| `fullName.keyword` | `keyword` (`lowercase_normalizer`) | Exact boost |
| `tel` | `keyword` with `lowercase_normalizer` | Exact identifier matching |
| `emailAddress` | `keyword` with `lowercase_normalizer` | Exact identifier matching |
| `firstName`, `lastName`, `middleName` | `text` (`autocomplete_index` / `autocomplete_search`) | Component matching |
| `churchId` | `long` | Scope filter |
| `churchName` | `keyword` | Result context |
| `roles` | `keyword` | Facets: `MEMBER`, `PASTOR`, `ELDER`, `DEACON`, `ADMIN` |
| `isBaptised` | `boolean` | Filter/context |
| `updatedAt` | `date` (epoch millis) | Version/debug context |
| `documentVersion` | `long` | `external_gte` version guard |

**Query shape** (per type, after server-side type/permission/scope filtering):

1. `bool.filter`: `terms` on `scopeChurchIds` (churches) or `churchId` (members), plus optional `terms` on `roles`/`status`.
2. `bool.should`:
   - `term` on `name.keyword` / `fullName.keyword` (boost 10)
   - `match_phrase_prefix` on `name` / `fullName` (boost 5)
   - `match` on `name` / `fullName` (boost 3)
   - `multi_match` on component/address fields with `fuzziness: AUTO`, `prefix_length: 1`, `max_expansions: 20` (boost 1)
3. `minimum_should_match: 1`.
4. Sort by `_score` desc, then exact keyword ascending, then `id` ascending for deterministic pagination.

**Rationale**: `edge_ngram` gives fast prefix behavior for short queries without `wildcard`; `fuzziness: AUTO` adds bounded typo tolerance; keyword subfields provide the exact-match tier. Deterministic tie-breaking prevents duplicate/missing results across pages.

**Alternatives considered**:

- `search_as_you_type` field — rejected: strong prefix support but no typo tolerance on the same field and larger index footprint.
- `wildcard`/`regexp` queries — rejected: expensive and vulnerable to pathological input.
- `n-gram` at search time — rejected: unpredictable scoring and higher CPU.

## Decision 4 — What is indexed vs. hydrated from MySQL

**Decision**: Elasticsearch stores identity, ranking, and scope fields only. Display data (full name components, address, parent name, church name, status) is hydrated from MySQL in one batch query per result group after the search returns. Documents whose source row no longer exists or is soft-deleted are dropped from the response and removed from the index asynchronously.

**Rationale**: MySQL remains authoritative. Hydration prevents stale display names and prevents leaked data when a record is deleted or its scope changes between indexing and query. Batching avoids N+1 queries.

**Alternatives considered**:

- **Fully denormalized documents** — rejected: stale names/scope after unrelated updates; requires reindex for every field change.
- **Hydrate one row at a time** — rejected: N+1 latency.

## Decision 5 — Scope and permission enforcement

**Decision**: Resolve the principal's authorized church ids server-side with `SecurityUtils.getScopedChurchIds()` (super admins get an explicit `ALL` sentinel handled without a `terms` filter) and apply them to the Elasticsearch query **before** pagination. Determine searchable types from the same permission evaluator used by the owning endpoints:

| Result type | Required permission | Navigation target |
| --- | --- | --- |
| `CHURCH` | `CHURCH:VIEW` (list) and `CHURCH:READ` (detail) | `/churches/{id}` |
| `MEMBER` | `MEMBERS:VIEW` / `MEMBERS:READ` | `/members/{id}` |
| `PASTOR` facet on member | `PASTORS:VIEW` (if configured) | `/pastors/{id}` when the result is a pastor record; otherwise `/members/{id}` |
| `ELDER` facet on member | `ELDERS:VIEW` | `/elders/{id}` |
| `DEACON` facet on member | `DEACONS:VIEW` | `/deacons/{id}` |

If scope resolution fails or returns no ids for a non-super-admin, the response is an empty result set with `degraded: false` — never an unfiltered query. Types the principal cannot read are excluded from the index query, not filtered after pagination.

**Rationale**: Constitution III and VIII require server-derived scope and query-level filtering. Filtering after pagination leaks counts and produces missing pages. Permission-based type filtering avoids returning result shells the user cannot open.

**Alternatives considered**:

- **Fetch broadly and filter in Java** — rejected: leaks totals, wastes work, and violates fail-closed scope.
- **Client-supplied scope** — rejected by zero-trust rules.

## Decision 6 — Write path: transactional outbox plus post-commit dispatch

**Decision**: Add `search_index_outbox` written in the same transaction as every indexable mutation (church create/update/delete, member create/update/delete, and member role changes). Each row is an upsert or delete intent. After commit, an `afterCommit` synchronization dispatches that row immediately; a scheduled dispatcher retries any `PENDING`/expired `IN_PROGRESS` rows with exponential backoff and jitter. Dispatch reads the current MySQL row, builds the document, and applies an idempotent `index`/`delete` with `version_type=external_gte` and `documentVersion`.

**Rationale**: Indexing must never roll back a committed business action. The outbox pattern already exists in this codebase (`ChurchAdminEventOutbox`), so it matches established conventions. `external_gte` plus a monotonic document version prevents a late retry from overwriting a newer document.

**Alternatives considered**:

- **Synchronous dual write in the request transaction** — rejected: Elasticsearch failure would roll back or fail a valid MySQL mutation.
- **Kafka hop** — rejected for v1: adds broker latency and another moving part for a requirement that is "immediate" (≤2 s); the outbox dispatcher is sufficient and already operationally familiar.
- **Debezium/CDC** — rejected: new infrastructure and operational surface for a small corpus.

## Decision 7 — Refresh policy and failure semantics

**Decision**: Interactive mutations dispatch with `Refresh.WaitFor` and a bounded client timeout (2 s). The after-commit dispatch is offloaded to a dedicated worker so the refresh wait never blocks the mutation's HTTP response. If the refresh times out or Elasticsearch is unavailable, the mutation still succeeds; the outbox row remains `PENDING` for retry, and the response includes the created/updated entity so the frontend can prepend/highlight it. Background retries and the full reindex use the default refresh interval. Full-index `refresh=true` is never used.

**Implementation note (2026-12-01)**: the final implementation runs the after-commit cycle on a
lazy, per-dispatcher daemon worker. This preserves the ≤2 s discoverability target while keeping
the governed mutation p95 within its 300 ms budget; the durable outbox row is committed before the
worker starts, so any failure is retried by the scheduled dispatcher. The interactive upsert sends
`refresh=wait_for&timeout=<search.elasticsearch.refresh-wait-timeout-ms>ms`, so the configured
refresh wait is enforced by Elasticsearch as well as by the client socket timeout.

**Rationale**: `wait_for` makes the created church searchable almost immediately without the cost of a forced refresh on every write. Bounded timeout prevents Elasticsearch latency from becoming API latency.

**Alternatives considered**:

- **`refresh=true`** — rejected: expensive and can stall under load.
- **No refresh wait** — rejected: violates the "immediately discoverable" acceptance criterion.

## Decision 8 — Fallback: circuit-breaker-guarded scoped MySQL search

**Decision**: Implement `MySqlSearchGateway` behind the same `SearchGateway` port. A lightweight circuit breaker (closed/open/half-open) plus an actuator health indicator tracks Elasticsearch failures; when open, search routes to MySQL with the same query normalization, scope predicates, type permissions, ordering, and pagination limits. Responses carry `searchBackend: "ELASTICSEARCH" | "MYSQL_FALLBACK"` and `degraded: true` for fallback. The breaker half-opens after a configurable cooldown and closes on a successful probe.

**Rationale**: The spec requires visible results even when the index is degraded. A scoped SQL fallback preserves authorization and correctness at lower relevance. A custom breaker avoids adding a resilience dependency for one integration.

**Alternatives considered**:

- **Resilience4j** — rejected for now: new dependency and configuration surface; a small state machine is sufficient and testable.
- **Fail the search** — rejected: violates the no-silent-no-op and availability requirements.

## Decision 9 — Search corpus v1 and result-type registry

**Decision**: v1 indexes **churches** and **members**. Member documents carry role facets derived from `pastors`, `elders`, and `deacons` associations so a person can surface with their role context. Announcements, contributions, and projects are excluded until their owning services publish index events; the `SearchEntityType` registry and grouped response shape are extensible.

**Rationale**: `api-service` owns churches and members; it does not own announcements (separate service) or contributions/projects (no owning backend in this repository). Indexing only owned data avoids cross-service database reads.

**Alternatives considered**:

- **Index announcements from the separate service database** — rejected: violates service boundaries and would require a second outbox/dispatcher implementation outside this feature.
- **Return placeholder results** — rejected: misleading.

## Decision 10 — Dashboard counters: live aggregates with explicit availability

**Decision**: Extend the dashboard response with per-counter availability while keeping the existing numeric fields backward-compatible:

- `members`: live count from `MemberRepository`, scoped.
- `churches`: live count from `ChurchRepository`, scoped.
- `announcements`: live count from the announcement service's new `GET /api/v1/announcements/count` endpoint, scoped by the same principal.
- `contributions` and `projects`: supplied by optional `DashboardAggregateProvider` beans (configured URLs/clients). When no provider is configured or the provider fails, the counter returns `available: false`, `value: null`, and a reason; the UI renders an unavailable state instead of zero.

**Rationale**: The existing repository has no contributions/projects backend, so hardcoded zeros are false data. Explicit availability is truthful and keeps the contract additive.

**Alternatives considered**:

- **Hardcode zeros** — rejected by the spec.
- **Read another service's database** — rejected: boundary violation.
- **Remove the counters** — rejected: breaks the existing dashboard layout and user expectations.

## Decision 11 — Frontend search and cache synchronization

**Decision**:

- Replace the inert header input with an accessible combobox (`role="combobox"`, `aria-expanded`, `aria-controls`, `aria-activedescendant`, `aria-live` status). Debounce input at 250 ms, cancel in-flight requests, require ≥2 non-whitespace characters, show grouped suggestions with type labels and context, support Arrow Up/Down/Enter/Escape, and navigate on selection. Enter opens `/search?q=...`.
- `SearchResults` page reuses the same hook without debounce, shows loading skeletons, explicit empty and error/retry states, group headers, and "more results" indicators.
- `useCreateChurch.onSuccess` invalidates `['churches']`, `['church']`, `['sub-churches']`, `['dashboard','counters']`, and `['search']`; the churches page clears search/filter/sort, resets to page 1, prepends/highlights the created church, closes the form, and shows an auto-dismissing toast naming the church plus an `aria-live` announcement.
- `useDashboardCounters` uses `refetchOnMount: 'always'`, `refetchOnWindowFocus: true`, and a `staleTime` of 0; all counted mutations invalidate `['dashboard','counters']`. No polling.

**Rationale**: Server state remains authoritative; TanStack Query invalidation gives immediate consistency without a custom store. Accessible combobox patterns avoid a silent no-op and satisfy FR-020.

**Alternatives considered**:

- **Client-side filtering of a preloaded list** — rejected: cannot search all types/scopes and breaks at scale.
- **Polling** — rejected by the clarified requirement.
- **Global state duplication** — rejected: cache invalidation is simpler and less error-prone.

## Decision 12 — Testing and observability

**Decision**: Use the existing layered approach:

- Unit tests for query normalization, permission/type mapping, outbox state transitions, version guards, circuit breaker, dashboard availability.
- Integration tests with Testcontainers MySQL 8 and Elasticsearch 9 for mappings, upsert/delete idempotency, `external_gte` stale-write rejection, scope filtering, fallback, retry, and full reindex. Where Docker is unavailable, H2 + mocked gateway tests still assert exact invariants, and the limitation is recorded rather than skipped silently.
- Contract tests for the OpenAPI shapes and the outbox JSON schema.
- Vitest/RTL for the combobox, results page, church creation reset/highlight, and dashboard availability rendering.
- Playwright cross-stack for create → toast/highlight → list → top-of-page search (`GlobalSearch`) → full results → dashboard counter, plus authorization denial and degraded-state smoke.

Metrics: `search.query.duration`, `search.query.fallback`, `search.index.outbox.pending`, `search.index.dispatch.failure`, `search.index.dispatch.terminal`, `search.reindex.duration`. Logs include correlation id and entity ids but never query text with PII or credentials.

**Rationale**: Constitution IV and VII require layer-appropriate coverage with exact assertions and negative security tests.

**Alternatives considered**:

- **Mock-only integration** — rejected: mapping/version/analyzer behavior must be proven against a real engine.

## Open questions resolved / deferred

| Question | Resolution |
| --- | --- |
| Should Elasticsearch be authoritative? | No — MySQL is authoritative; the index is rebuildable. |
| Should indexing use Kafka? | No for v1; direct outbox dispatcher. |
| Should announcements be in search v1? | No — separate service ownership. |
| Should dashboard poll? | No — mutation invalidation + mount/focus refetch. |
| Should search rank with a learned model? | No — deterministic prefix/exact/fuzzy tiers. |
| What happens on Elasticsearch outage? | Scoped MySQL fallback with degraded metadata. |
| How are stale events prevented from overwriting newer data? | `documentVersion` + `external_gte`. |
| How is a new index rolled out? | Versioned physical index + aliases + administrative reindex. |
