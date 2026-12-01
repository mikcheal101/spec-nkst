# Implementation Plan: Church Creation Confirmation and Live Search/Counter Sync

**Branch**: `010-church-search-live-sync` | **Date**: 2026-11-30 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `/specs/010-church-search-live-sync/spec.md` and the technical direction to use Elasticsearch for global/church search while keeping MySQL as the source of truth.

## Summary

Deliver a trustworthy church-creation experience and make search/counters genuinely live. The implementation adds an Elasticsearch-backed, permission-scoped search read model for churches and members; keeps MySQL authoritative; publishes church/member mutations through a new transactional search outbox with idempotent versioned upserts and bounded `refresh=wait_for` indexing; and falls back to scoped MySQL queries when Elasticsearch is unavailable. The web app gains a working top-of-page search with debounced suggestions, keyboard navigation, and a full results page; church creation shows a toast plus a list-session highlight, resets hiding filters, prepends the created church into the page-1 cache (or awaits the refetch) before scrolling/highlighting, and invalidates church/search/dashboard caches. Dashboard counters switch from hardcoded zeros to live, scoped aggregates, with explicit unavailable states for domains that have no owning backend in this repository (contributions, projects) instead of misleading zeros.

## Technical Context

**Language/Version**: Java 21, Spring Boot 4.0.6 (`api-service` and the untouched `auth` module, which is still covered by the repository-wide quality gates) and Spring Boot 4.1.0 (`announcement`); TypeScript 5.x, React 19, Vite (web)

**Primary Dependencies**: Spring Web/Security/Validation/Data JPA/Liquibase/Actuator/Micrometer, Elasticsearch Java API client 9.2.8 managed by the `api-service` Spring Boot 4.0.6 BOM (via `spring-boot-starter-data-elasticsearch`, client used directly without Spring Data repositories); the announcement service keeps its own Spring Boot 4.1.0-managed dependencies. Also Jackson, Lombok; TanStack Query 5, React Router 7, react-hot-toast, i18next; Vitest/React Testing Library, Playwright; JUnit 5/Mockito/MockMvc/Testcontainers (MySQL + Elasticsearch)

**Storage**: MySQL 8 remains the system of record for churches, members, scopes, outbox, and audit data. Elasticsearch 9.x is a derived, rebuildable search read model (versioned indices + aliases) and never the source of truth. Redis and Kafka retain their existing non-authoritative/integration roles; the search outbox dispatches directly to Elasticsearch rather than adding a Kafka hop.

**Testing**: Maven/JUnit/Mockito/Spring Boot test slices/Testcontainers in `src/api/api-service` and `src/api/announcement`; Vitest + RTL and Playwright in `src/web`, including cross-stack E2E against the real API/MySQL/Elasticsearch stack.

**Target Platform**: Linux/Docker-hosted Spring Boot microservices + modern desktop/mobile browsers for the web app.

**Project Type**: Web application (microservice backend `src/api/*`, React frontend `src/web`).

**Performance Goals**: Global search p95 under 500 ms server-side for typical queries and low-thousands church / tens-of-thousands member corpora; interactive church creation indexes with `refresh=wait_for` and returns within 2 s; dashboard counters respond within 1 s end-to-end, with announcements and optional providers called in parallel and each bounded by a 250 ms per-provider budget.

**Constraints**: MySQL is authoritative; Elasticsearch is rebuildable and may be degraded. Scope and permission filters must be applied in the search query before pagination and never after. Interactive indexing must not use full-index `refresh=true`. Elasticsearch outages must fall back to scoped MySQL queries without broadening scope or failing the create/update. Query length is capped at 200 characters; result limit is capped at 50 per group. The created-church card must be inserted into the page-1 cache or awaited before scrolling/highlighting, and its highlight must persist for the current list session or until navigation/filter change; timer-based clearing is prohibited. An ambiguous create response (network/timeout/abort) must reconcile against the scoped page-1 list/search before failure is shown or a retry is allowed; never blind-retry a POST that may already have persisted. Duplicate church identity is the existing parent-scoped `LOWER(TRIM(name))` rule enforced by `ChurchServiceImpl` and `uk_church_parent_normalized_name`; address, email, and phone are not part of identity. No secrets/PII in logs; Elasticsearch binds to loopback in local compose and private/TLS/authenticated networks in deployed environments. All Elasticsearch physical index and alias names MUST be derived from `search.index.prefix` (default `nkst`), never hardcoded, so environments can share a cluster safely. Contributions and projects have no owning backend in this repository, so their dashboard counters are driven by optional aggregate providers that default to `enabled=false` and report `UNAVAILABLE`/`NO_PROVIDER_CONFIGURED` when absent, never a false zero.

**Scale/Scope**: Low thousands of churches, tens of thousands of members, two search indices (`churches`, `members`), one global search endpoint, one full results page, five dashboard counters, and one administrative reindex command. Search corpus v1 is churches and members (people, with role facets); the result-type registry is extensible for announcements/contributions/projects when their owning services publish index events.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Gate | Status | Notes |
|------|--------|-------|
| I. Architecture Boundaries & Stack Integrity | PASS WITH PLAN | Elasticsearch is added as a derived search read model inside `api-service`, alongside the existing Spring Boot stack. MySQL remains the system of record; no existing service boundary is moved. The new platform dependency is documented in `research.md` Decision 1 and isolated behind a `SearchGateway` port. |
| II. Contract-First Evolution & Backward Compatibility | PASS WITH PLAN | All API changes are additive: optional `search` parameter on the existing churches endpoint, new `/api/v1/search`, new dashboard response fields, new super-admin reindex endpoint, and announcement count endpoint. Versioned index mappings/aliases and a versioned outbox event schema are documented. No destructive schema change; the outbox table is additive. |
| III. Zero-Trust Security, Credential Lifecycle & RBAC Enforcement | PASS | Search and reindex require authentication; search types are gated by existing read permissions and every query is filtered by the server-derived church scope. Reindex is super-admin-only. Elasticsearch credentials come from environment/secret injection and are never logged. Fail-closed behavior: if scope cannot be resolved, return no results/denial rather than broad results. |
| IV. Comprehensive Test Execution & 95% Coverage Mandate | PASS WITH PLAN | Layered test matrix covers unit, integration (Testcontainers MySQL + Elasticsearch), contract, frontend unit, and cross-stack Playwright E2E. The plan includes targeted-run expectations during implementation and release-gate evidence for >=95% in-scope coverage per layer. In-scope code is the set created or materially modified by this feature (search, dashboard, the touched church/member wiring, the announcement count path, and the corresponding web hooks/components/pages/E2E spec); pre-existing untouched code is reported through a checked-in `coverage-baseline.md`, never by lowering the 95% threshold for included code. |
| V. Observability, Operability, Data Platform & Attack Surface Discipline | PASS WITH PLAN | MySQL remains authoritative. Elasticsearch is rebuildable and bound privately. Integrations define timeouts, bounded retries with backoff/jitter, circuit breaking, health checks, and metrics. Searches are paginated/limited; no unbounded queues or N+1 result hydration (batch lookup). |
| VI. Supply Chain Security, Vulnerability Management & Enforced Linting | PASS WITH PLAN | The only new runtime dependency is the Boot-managed Elasticsearch Java client 9.2.8 (Apache-2.0, active maintenance) plus a Testcontainers Elasticsearch module for tests. Exact versions are pinned by the Spring Boot BOM; Wiz (T115), Semgrep, SCA for all three Java modules (`api-service`, `announcement`, `auth`) plus web/mobile, secret scanning, Checkstyle, SpotBugs with FindSecBugs, ESLint with `eslint-plugin-security` (enforced in CI by T113, not only locally in T104), the T120 mobile ESLint configuration, and TypeScript strict gates apply, and every report is retained as a CI artifact. |
| VII. Scoped Web UX/QA Automation & Negative Security Tests | PASS WITH PLAN | Playwright covers the critical create -> list -> top-of-page search -> full results -> dashboard counter journey, plus loading/empty/error/keyboard states and cross-church authorization denial. T116 verifies responsive layouts at 1920/768/375 with WCAG AA contrast and visible focus, T117 records the PR UX/QA coverage summary after T105/T116/T118 results exist, T118 measures SC-003 at the UI layer, and T119 supplies the scenario-to-test matrix after those specs run. T105 and T113 run all three Playwright specs across the release-gate browsers; four-browser coverage is required at release gate. |
| VIII. Cache-Safe Authorization, Multi-Tenant IDOR Defense & Query-Level Scoping | PASS | Scope is resolved server-side from the principal and applied as an Elasticsearch `terms` filter (or SQL predicate) before pagination. No cached search results. Negative tests use two principals and multi-page scoped result sets. |
| IX. Transactional Consistency & Domain Validation | PASS WITH PLAN | The outbox row is written in the same MySQL transaction as the mutation. Elasticsearch writes happen only after commit. Failures are not swallowed: they remain durable `PENDING` rows with bounded retries, explicit terminal `FAILED` handling/metrics, and MySQL search fallback. Tests assert exact outbox outcomes and counts. |
| X. Fail-Safe Configuration, Tooling & Test Integrity | PASS | Search initializes without failing startup when Elasticsearch is absent; compose binds Elasticsearch to `127.0.0.1`; no arbitrary paths or `git add .`; tests assert exact statuses/error codes and are not skipped. |

**Post-Design Re-check**: PASS. Phase 1 artifacts keep MySQL authoritative, define a versioned/rebuildable index model, server-side scope/type filtering, durable post-commit indexing, a scoped fallback, and a layered test strategy. No Complexity Tracking entry indicates an unjustified constitution violation.

## Project Structure

### Documentation (this feature)

```text
specs/010-church-search-live-sync/
├── plan.md
├── research.md
├── data-model.md
├── quickstart.md
└── contracts/
    ├── search-and-dashboard.openapi.yaml
    └── search-index-event.schema.json
```

### Source Code (repository root)

```text
src/
├── api/
│   ├── api-service/
│   │   ├── src/main/java/com/mikkytrionze/churchmanagement/
│   │   │   ├── search/
│   │   │   │   ├── api/                         # SearchController, AdminSearchReindexController, DTOs
│   │   │   │   ├── application/                 # SearchService, SearchQueryService, SearchIndexService,
│   │   │   │   │                                # SearchOutboxService, SearchOutboxDispatcher, SearchReindexService
│   │   │   │   ├── domain/                      # SearchDocument, SearchQuery, SearchResult, SearchGateway,
│   │   │   │   │                                # SearchIndexOutboxEvent, SearchEntityType
│   │   │   │   └── infrastructure/
│   │   │   │       ├── elasticsearch/           # ElasticsearchSearchGateway, index admin, query builders
│   │   │   │       ├── fallback/                # MySqlSearchGateway
│   │   │   │       └── persistence/             # outbox entity/repository/claim lease
│   │   │   ├── church/                          # enqueue church upsert/delete; optional search param wiring
│   │   │   ├── member/                          # enqueue member upsert/delete; scoped search repository
│   │   │   ├── dashboard/                       # live counter service + aggregate clients
│   │   │   └── shared/                          # config properties, circuit breaker, health indicator, metrics
│   │   ├── src/main/resources/
│   │   │   ├── db/changelog/v2/015-search-index-outbox.xml
│   │   │   └── elasticsearch/mappings/          # churches-v1.json, members-v1.json
│   │   └── src/test/java/.../search|dashboard|church|member/
│   └── announcement/
│       ├── src/main/java/.../api/AnnouncementController.java   # add GET /count
│       ├── .../application/service/AnnouncementServiceImpl.java
│       ├── .../domain/repository/AnnouncementRepository.java
│       └── src/test/java/...
├── web/
│   ├── src/
│   │   ├── components/Layout.tsx                # wire top search combobox
│   │   ├── components/GlobalSearch.tsx          # new accessible search control
│   │   ├── pages/SearchResults.tsx              # new /search page
│   │   ├── pages/Churches.tsx                   # post-create reset + prepend + persistent highlight
│   │   ├── pages/Dashboard.tsx                  # live/unavailable counter rendering
│   │   ├── hooks/useGlobalSearch.ts
│   │   ├── hooks/useChurches.ts
│   │   ├── hooks/useDashboard.ts
│   │   ├── hooks/usePeople.ts
│   │   ├── services/api.ts
│   │   ├── shared/i18n/*.json                   # search/error/empty labels
│   │   └── App.tsx                              # /search route
│   └── e2e/
│       └── church-search-live-sync.spec.ts
```

Repository root: `docker-compose.yaml` (Elasticsearch service, loopback binding, healthcheck).

**Structure Decision**: Keep the existing web + microservice layout. Search/indexing lives in `api-service` because it owns churches and members and already has scope/outbox primitives. The announcement service gains only a scoped count endpoint for dashboard aggregation. The web app extends existing pages/hooks rather than adding a separate admin console.

## Phase 0: Outline & Research

Resolved decisions are recorded in [research.md](./research.md). Key outcomes:

- Use the Spring Boot-managed Elasticsearch Java client with custom versioned mappings and aliases, not derived Spring Data repositories.
- Keep MySQL authoritative; index only IDs/searchable fields and hydrate display data from MySQL in one batch per group to avoid stale names and deleted records.
- Use a new `search_index_outbox` table written in the same transaction; dispatch after commit with bounded `refresh=wait_for` for interactive writes and scheduled retries with backoff/jitter.
- Apply scope and permission filters inside the Elasticsearch query and the SQL fallback before pagination; fail closed.
- Define search corpus v1 as churches and members (role facets included); result-type registry is extensible.
- Use a custom circuit breaker/health guard rather than adding a new resilience dependency.
- Dashboard counters read live repositories; announcements come from the announcement service count endpoint; contributions/projects use optional configured aggregate providers and report `unavailable` rather than false zeros.

## Phase 1: Design & Contracts

- [data-model.md](./data-model.md) defines the outbox entity/state machine, Elasticsearch documents/mappings, search/result DTOs, dashboard counter availability, and validation rules.
- [contracts/search-and-dashboard.openapi.yaml](./contracts/search-and-dashboard.openapi.yaml) defines the additive search, church-list, dashboard, reindex, and announcement-count contracts.
- [contracts/search-index-event.schema.json](./contracts/search-index-event.schema.json) defines the versioned outbox event envelope and idempotency fields.
- [quickstart.md](./quickstart.md) defines runnable validation scenarios for creation visibility, scoped search, fallback, retry/reindex, and dashboard sync.

### Implementation sequencing (for `/speckit.tasks`)

1. Add Elasticsearch to compose/test infrastructure, dependencies, configuration, mappings, and index initializer with fail-safe startup.
2. Add the search outbox migration/entity/repository/lease/dispatcher and wire church/member mutations to enqueue.
3. Implement Elasticsearch and MySQL search gateways, scoped query builders, permissions, search endpoint, church-list `search` parameter, and reindex endpoint.
4. Implement live dashboard counters and announcement count aggregation with unavailable-state handling.
5. Wire the web top search (debounce, keyboard, loading/empty/error, `/search` page), church create toast/reset, page-1 cache prepend or refetch-before-highlight, persistent list-session highlight, and cache invalidation/prepend across church/search/dashboard queries.
6. Add the layered tests, Playwright cross-stack journey, compose service, and coverage/observability evidence.

## Complexity Tracking

| Violation | Why Needed | Simpler Alternative Rejected Because |
|-----------|------------|-------------------------------------|
| New Elasticsearch read model and platform service | The spec requires fast prefix/fuzzy/exact global and church search with immediate post-create visibility; MySQL `LIKE` scans cannot meet relevance and latency goals as the corpus grows. | A MySQL-only `LIKE` search would be simpler but cannot provide robust prefix/fuzzy relevance, and full-table scans would degrade with church/member volume. |
| New search outbox table and dispatcher | Indexing must survive Elasticsearch failures without rolling back MySQL commits, and must retry idempotently after commit. | Synchronous dual-write in the request transaction can roll back a committed business action or silently lose index updates; a Kafka hop adds latency for the required immediate search visibility. |
| Separate announcement count call | Dashboard counters must be live and scoped; announcements are owned by a separate service. | Reading the announcement database directly from `api-service` violates service boundaries; returning a hardcoded zero is explicitly rejected by the spec. |
