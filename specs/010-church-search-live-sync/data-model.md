# Data Model: Church Creation Confirmation and Live Search/Counter Sync

**Feature**: `010-church-search-live-sync` | **Date**: 2026-11-30 | **Plan**: [plan.md](./plan.md) | **Research**: [research.md](./research.md)

MySQL remains the system of record. Everything in the Elasticsearch section is derived and rebuildable.

## 1. Search Index Outbox (MySQL)

### 1.1 Table: `search_index_outbox`

Created by Liquibase changeset `015-create-search-index-outbox` (included once in `db.changelog-master.xml`).

| Column | Type | Null | Default | Notes |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` auto-increment | no | — | Primary key, also the event id used in logs |
| `event_id` | `VARCHAR(36)` | no | — | UUID exposed in the event envelope and logs |
| `schema_version` | `INT` | no | `1` | Envelope schema version |
| `event_type` | `VARCHAR(16)` | no | — | `UPSERT` or `DELETE` |
| `entity_type` | `VARCHAR(32)` | no | — | `CHURCH` or `MEMBER` |
| `entity_id` | `BIGINT` | no | — | Authoritative row id |
| `document_version` | `BIGINT` | no | — | Monotonic version (see §1.3) |
| `status` | `VARCHAR(16)` | no | `PENDING` | `PENDING`, `IN_PROGRESS`, `SENT`, `FAILED` |
| `attempts` | `INT` | no | `0` | Incremented on each failed dispatch |
| `next_attempt_at` | `TIMESTAMP(3)` | yes | `NULL` | Earliest retry time; `NULL` means eligible immediately |
| `claimed_at` | `TIMESTAMP(3)` | yes | `NULL` | Lease start |
| `claimed_by` | `VARCHAR(64)` | yes | `NULL` | Worker/instance id |
| `last_error` | `VARCHAR(512)` | yes | `NULL` | Trimmed failure reason |
| `trace_id` | `VARCHAR(64)` | yes | `NULL` | Correlation id from the mutation |
| `created_at` | `TIMESTAMP(3)` | no | — | Enqueue time |
| `sent_at` | `TIMESTAMP(3)` | yes | `NULL` | Successful dispatch time |

Indexes and constraints:

- `PRIMARY KEY (id)`
- `UNIQUE KEY uk_search_outbox_event_id (event_id)`
- `UNIQUE KEY uk_search_outbox_dedupe (entity_type, entity_id, document_version, event_type)`
- `KEY idx_search_outbox_dispatch (status, next_attempt_at, id)`
- `KEY idx_search_outbox_claim (status, claimed_at)`

The dedupe key makes repeated enqueues for the same entity version/operation no-ops at the database boundary. A mutation that changes the entity bumps `document_version`, so a new row is allowed.

### 1.2 Entity: `SearchIndexOutboxEvent`

Package: `com.mikkytrionze.churchmanagement.search.infrastructure.persistence`.

```java
@Entity
@Table(name = "search_index_outbox")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class SearchIndexOutboxEvent {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_id", nullable = false, unique = true, length = 36)
    private String eventId;

    @Column(name = "schema_version", nullable = false)
    private Integer schemaVersion;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 16)
    private SearchIndexEventType eventType;

    @Enumerated(EnumType.STRING)
    @Column(name = "entity_type", nullable = false, length = 32)
    private SearchEntityType entityType;

    @Column(name = "entity_id", nullable = false)
    private Long entityId;

    @Column(name = "document_version", nullable = false)
    private Long documentVersion;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private SearchOutboxStatus status;

    @Column(nullable = false)
    private Integer attempts;

    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    @Column(name = "claimed_at")
    private Instant claimedAt;

    @Column(name = "claimed_by", length = 64)
    private String claimedBy;

    @Column(name = "last_error", length = 512)
    private String lastError;

    @Column(name = "trace_id", length = 64)
    private String traceId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "sent_at")
    private Instant sentAt;
}
```

### 1.3 Version derivation

`document_version` should change whenever the searchable projection changes and must not move backwards:

- Church upsert: `max(updated_at, created_at)` as epoch millis. If a mutation within the same millisecond would produce an equal version, use `max(epochMillis, previousVersion + 1)` from the row being written.
- Church delete: deletion timestamp epoch millis, or database clock if the entity has no delete timestamp field. Soft delete sets `deleted=true`; the version must exceed the last upsert.
- Member upsert/delete: same rule using member audit timestamps.
- Role-facet changes (pastor/elder/deacon assignment): compute a facet revision from the owning association `updated_at` values and take the maximum against the member version. If no reliable timestamp exists, use the outbox row creation time.

The dispatcher sends this value as Elasticsearch `version` with `version_type=external_gte`. `external_gte` accepts an equal or greater version and rejects a lower one; the dispatcher treats a lower-version rejection (`version_conflict_engine_exception`) as a successful no-op (`SENT`) and records it at debug level.

### 1.4 State machine

```text
enqueue (same MySQL transaction)
        │
        ▼
     PENDING ──claim──► IN_PROGRESS ──success──► SENT
        ^                    │
        │                    ├─ failure, attempts < MAX ──► PENDING (backoff)
        │                    └─ failure, attempts >= MAX ─► FAILED
        └──────── stale lease reclaimed (IN_PROGRESS with claimed_at < now - lease)
```

Rules:

- `MAX_ATTEMPTS = 8`.
- Backoff: `min(300s, 2^attempts seconds)` with ±20% jitter. `next_attempt_at` gates the scheduled dispatcher.
- Lease: 60 s default (`search.outbox.lease-ms`), configurable.
- Claim and finalize are conditional updates in short `REQUIRES_NEW` transactions; Elasticsearch I/O happens outside the claim transaction.
- `FAILED` rows are never auto-retried. The administrative reindex or a manual operator action is required; terminal failures increment a metric and log at `ERROR` with the outbox id, entity type/id, attempts, and trimmed error.
- Enqueue failure (database error) propagates and fails the business mutation, because the index update would otherwise be permanently lost.
- Dispatch failure never fails the business mutation because dispatch occurs after commit.

## 2. Elasticsearch Index Model

### 2.1 Indices, aliases, settings

| Physical index | Read alias | Write alias | Mapping version |
| --- | --- | --- | --- |
| `<prefix>-churches-v1` | `<prefix>-churches-search` | `<prefix>-churches-write` | 1 |
| `<prefix>-members-v1` | `<prefix>-members-search` | `<prefix>-members-write` | 1 |

`<prefix>` is `search.index.prefix` (default `nkst`, overridable via `SEARCH_INDEX_PREFIX`). Every
physical index and alias name MUST be derived from this property; no `nkst-*` name is hardcoded. With
the default the names resolve to `nkst-churches-v1`, `nkst-churches-search`, `nkst-churches-write`,
`nkst-members-v1`, `nkst-members-search`, and `nkst-members-write`. A non-default prefix such as
`staging` yields `staging-churches-v1`, `staging-churches-search`, `staging-churches-write`, and the
equivalent member names; integration tests assert this isolation.

Shared settings (abridged):

```json
{
  "settings": {
    "number_of_shards": 1,
    "number_of_replicas": 0,
    "refresh_interval": "1s",
    "analysis": {
      "normalizer": {
        "lowercase_normalizer": {
          "type": "custom",
          "filter": ["lowercase", "asciifolding"]
        }
      },
      "analyzer": {
        "autocomplete_index": {
          "type": "custom",
          "tokenizer": "standard",
          "filter": ["lowercase", "asciifolding", "autocomplete_edge"]
        },
        "autocomplete_search": {
          "type": "custom",
          "tokenizer": "standard",
          "filter": ["lowercase", "asciifolding"]
        }
      },
      "filter": {
        "autocomplete_edge": {
          "type": "edge_ngram",
          "min_gram": 2,
          "max_gram": 20
        }
      }
    }
  }
}
```

`number_of_replicas` is overridden per environment (0 locally, ≥1 in production). The initializer creates the physical index and aliases only when absent; it never mutates an existing mapping.

### 2.2 `<prefix>-churches-v1` mapping

```json
{
  "mappings": {
    "dynamic": "strict",
    "properties": {
      "id": { "type": "long" },
      "name": {
        "type": "text",
        "analyzer": "autocomplete_index",
        "search_analyzer": "autocomplete_search",
        "fields": {
          "keyword": { "type": "keyword", "normalizer": "lowercase_normalizer" }
        }
      },
      "address": {
        "type": "text",
        "analyzer": "autocomplete_index",
        "search_analyzer": "autocomplete_search",
        "fields": {
          "keyword": { "type": "keyword", "normalizer": "lowercase_normalizer" }
        }
      },
      "status": { "type": "keyword" },
      "churchType": { "type": "keyword" },
      "parentChurchId": { "type": "long" },
      "parentChurchName": { "type": "keyword", "normalizer": "lowercase_normalizer" },
      "pathIds": { "type": "long" },
      "updatedAt": { "type": "date", "format": "epoch_millis" },
      "documentVersion": { "type": "long" }
    }
  }
}
```

`pathIds` stores the ancestor church ids for result-context rendering and future hierarchy queries. Authorization is not precomputed into the document: every query applies a `terms` filter on `id` using `SecurityUtils.getScopedChurchIds()` for churches, and on `churchId` for members. This keeps scope authoritative at query time and prevents a stale per-user projection.

### 2.3 `<prefix>-members-v1` mapping

```json
{
  "mappings": {
    "dynamic": "strict",
    "properties": {
      "id": { "type": "long" },
      "fullName": {
        "type": "text",
        "analyzer": "autocomplete_index",
        "search_analyzer": "autocomplete_search",
        "fields": {
          "keyword": { "type": "keyword", "normalizer": "lowercase_normalizer" }
        }
      },
      "firstName": { "type": "text", "analyzer": "autocomplete_index", "search_analyzer": "autocomplete_search" },
      "lastName": { "type": "text", "analyzer": "autocomplete_index", "search_analyzer": "autocomplete_search" },
      "middleName": { "type": "text", "analyzer": "autocomplete_index", "search_analyzer": "autocomplete_search" },
      "tel": { "type": "keyword", "normalizer": "lowercase_normalizer" },
      "emailAddress": { "type": "keyword", "normalizer": "lowercase_normalizer" },
      "churchId": { "type": "long" },
      "churchName": { "type": "keyword" },
      "roles": { "type": "keyword" },
      "isBaptised": { "type": "boolean" },
      "updatedAt": { "type": "date", "format": "epoch_millis" },
      "documentVersion": { "type": "long" }
    }
  }
}
```

`roles` values are uppercase: `MEMBER`, `PASTOR`, `ELDER`, `DEACON`, `ADMIN`.

### 2.4 Document projection rules

- A soft-deleted row is deleted from the index; it is never indexed with `deleted=true`.
- A church whose ancestor/scope is not active is still indexed; authorization is applied at query time. Inactive/archived churches may be excluded by a `status` filter when the UI is browsing active records.
- Member documents include only members attached to a church (`church_id` is non-null in the entity).
- Name fields are trimmed; keyword fields are lowercased by the normalizer, not by application code.
- No PII beyond name, phone, email, church, and role facets is indexed.

### 2.5 Reindex and alias swap

```text
1. Create nkst-<type>-v<N+1> with the new mapping.
2. Bulk-reindex from MySQL in keyset-paginated batches (1,000 rows).
3. Verify counts: MySQL active rows == new index doc count (allow documented soft-delete skew).
4. Atomically updateAliases:
   remove read/write aliases from vN, add them to v<N+1>.
5. Keep vN for rollback window; delete after operator confirmation.
```

The administrative command is `POST /api/v1/admin/search/reindex` (super admin only), with optional `types` and `dryRun`. Startup behavior is controlled by `search.index.bootstrap-mode`:

| Mode | Behavior |
| --- | --- |
| `create` (default) | Create missing physical indices/aliases. Never reindex. |
| `reindex-if-empty` | Create missing indices, then run a full reindex only when the read alias resolves to zero documents and MySQL has active rows. |
| `reindex` | Always build a new versioned index from MySQL and swap aliases during startup. Intended for controlled bootstrap/maintenance, never as a default. |

Startup reindex runs asynchronously after the application is ready, is idempotent, and is guarded by a database advisory lock so multiple instances cannot build the same version concurrently. If Elasticsearch is unreachable, startup does not fail; the mode is recorded and the service serves the fallback.

## 3. Search API Model

### 3.1 Request

`GET /api/v1/search?q=<query>&types=CHURCH,MEMBER&limit=5&page=0`

| Parameter | Rules |
| --- | --- |
| `q` | Required. Leading/trailing whitespace trimmed. Empty or whitespace-only → `400 INVALID_QUERY`. Maximum 200 Unicode code points after trimming; longer → `400 QUERY_TOO_LONG`. |
| `types` | Optional comma-separated subset of `CHURCH`, `MEMBER`. Unknown values → `400 INVALID_RESULT_TYPE`. Omitted means all types the principal may read. |
| `limit` | Optional 1–50, default 5 for suggestions / 20 for results page. Values outside range → `400 INVALID_LIMIT`. |
| `page` | Optional ≥0, default 0. Applies per type group. |

Normalization: trim, collapse internal whitespace, Unicode NFKC, lowercase for matching. Punctuation is passed through to the analyzer, not stripped, except that a query of only punctuation/symbols is treated as a literal token search and may return no results.

### 3.2 Response

```json
{
  "query": "grace",
  "normalizedQuery": "grace",
  "backend": "ELASTICSEARCH",
  "degraded": false,
  "tookMs": 27,
  "groups": [
    {
      "type": "CHURCH",
      "label": "Churches",
      "total": 3,
      "hasMore": true,
      "results": [
        {
          "type": "CHURCH",
          "id": 42,
          "title": "GRACE CHAPEL",
          "subtitle": "12 Mission Road, Makurdi",
          "context": "Sub-church of CENTRAL CHURCH",
          "targetPath": "/churches/42",
          "facets": ["SUB_CHURCH"]
        }
      ]
    },
    {
      "type": "MEMBER",
      "label": "People",
      "total": 1,
      "hasMore": false,
      "results": [
        {
          "type": "MEMBER",
          "id": 108,
          "title": "Grace Ada Terwase",
          "subtitle": "0803 000 0000",
          "context": "CENTRAL CHURCH · Elder",
          "targetPath": "/elders/108",
          "facets": ["ELDER"]
        }
      ]
    }
  ]
}
```

Field rules:

- `groups` is ordered by the registry order (`CHURCH`, `MEMBER`) and omits types with zero results only when `includeEmpty=false`; the results page requests `includeEmpty=true` to render explicit per-type empty states.
- `total` is the scoped total for that type, computed before `limit` truncation.
- `hasMore` is `total > (page + 1) * limit`.
- `targetPath` is server-computed from type and role facet; the client does not construct routes from ids alone.
- `backend` is `ELASTICSEARCH` or `MYSQL_FALLBACK`.
- `degraded` is `true` when the fallback served the request or when a partial type query failed but others succeeded.
- If all type queries fail and fallback also fails, return `503 SEARCH_UNAVAILABLE` with a correlation id; never return an empty `200` as if there were no matches.

### 3.3 Error codes

| HTTP | Code | Condition |
| --- | --- | --- |
| 400 | `INVALID_QUERY` | Missing/blank `q` |
| 400 | `QUERY_TOO_LONG` | More than 200 code points |
| 400 | `INVALID_RESULT_TYPE` | Unknown `types` value |
| 400 | `INVALID_LIMIT` | `limit` outside 1–50 |
| 401 | `UNAUTHENTICATED` | No valid principal |
| 403 | `AUTHZ_FORBIDDEN` | Scope resolution fails closed for a non-super-admin request that requires a scope |
| 503 | `SEARCH_UNAVAILABLE` | Elasticsearch and fallback both unavailable |
| 429 | `RATE_LIMITED` | Existing rate limiter applied |

## 4. Church List Search

`GET /api/v1/churches` gains an optional `search` parameter:

| Parameter | Rules |
| --- | --- |
| `search` | Optional. Trimmed. Blank behaves as absent. Max 200 code points. Case-insensitive partial match on `name`, `address`, `parentChurch.name`, and `emailAddress`. Applied **before** pagination and within scope. |

Behavior:

- Super admin: all churches matching the query.
- Scoped user: only churches in `SecurityUtils.getScopedChurchIds()`.
- Ordering: existing `Pageable` sort is honored; when no sort is supplied, order by `name` ascending then `id` ascending for stable pagination.
- The endpoint returns the existing `Page<ChurchResponse>` shape; no response fields change.

### 4.1 Created-church visibility and highlight lifecycle

After `POST /api/v1/churches` succeeds:

- The client captures the returned `ChurchResponse`.
- It clears `query` and `sort`, sets `page` to `0`, and closes/resets the form.
- It updates the cached page-1 query (`['churches', 0, size, undefined, undefined]`) by de-duplicating on `id`: if the church is absent, insert it at the head and increment `totalElements`; if it is already present, update it in place without changing totals. It recomputes `totalPages` and preserves the `PageResponse` shape (`number`, `size`, `totalElements`, `totalPages`, `first`, `last`, `empty`). If the cache entry is absent or cannot be updated safely, it awaits the page-1 refetch before continuing.
- Only after the card is present in the rendered list does it set `highlightedChurchId`, scroll the card into view, and apply the highlight class. Cached `placeholderData` MUST NOT be allowed to hide the card or block the scroll/highlight.
- The highlight persists for the current churches-list session or until the user navigates away or changes the search, filter, sort, or page. A timer MUST NOT clear it.
- Scrolling and the highlight animation respect `prefers-reduced-motion`.

### 4.2 Ambiguous create response reconciliation

A network interruption, timeout, or aborted response leaves the client unsure whether MySQL persisted the church. The client MUST NOT immediately show a failure and MUST NOT automatically re-POST.

1. Treat validation and authorization responses as definitive failures. A conflict (`409`) is definitive only when no persisted church matches the submitted normalized name under the submitted parent. Network/timeout/aborted responses are ambiguous.
2. Re-read the scoped page-1 list and the churches search for the submitted normalized `LOWER(TRIM(name))` under the submitted parent (root when none was chosen), and compare the returned address to confirm the candidate row.
3. If exactly one matching church is found, treat the create as successful: show one confirmation naming it, prepend/highlight it, and do not POST again.
4. If no matching church is found, show the actionable failure, preserve the entered values, and let the user retry manually.
5. A blind retry that reaches an already-persisted church returns the existing `409`; when the scoped re-read finds the same parent and normalized name (with a matching address when present), the client MUST reconcile that conflict to the matching persisted row as success instead of reporting a failed creation.
6. The client MUST never show both a success and an error confirmation for the same attempt.

The server-side parent-scoped `uk_church_parent_normalized_name` constraint (same parent or root, `LOWER(TRIM(name))`) remains the row-level duplicate guard; the client reconciliation protects the user-visible outcome when the response is lost.

## 5. Dashboard Counter Model

### 5.1 Response shape (additive)

The existing numeric fields remain for backward compatibility. A new `availability` map distinguishes real values, unavailable providers, and errors.

```json
{
  "dailyMessage": "…",
  "members": 1284,
  "contributions": 0,
  "churches": 37,
  "projects": 0,
  "announcements": 12,
  "availability": {
    "members": { "status": "AVAILABLE", "value": 1284, "reason": null },
    "churches": { "status": "AVAILABLE", "value": 37, "reason": null },
    "announcements": { "status": "AVAILABLE", "value": 12, "reason": null },
    "contributions": { "status": "UNAVAILABLE", "value": null, "reason": "NO_PROVIDER_CONFIGURED" },
    "projects": { "status": "UNAVAILABLE", "value": null, "reason": "NO_PROVIDER_CONFIGURED" }
  }
}
```

`status` values: `AVAILABLE`, `UNAVAILABLE`, `ERROR`. For `UNAVAILABLE`/`ERROR`, the legacy numeric field is `0` only because it is non-nullable in the existing contract; the UI must render the availability state, not the zero. `reason` values include `NO_PROVIDER_CONFIGURED`, `PROVIDER_TIMEOUT`, `PROVIDER_ERROR`, `FORBIDDEN`.

### 5.2 Counter sources

| Counter | Source | Scope | Timeout |
| --- | --- | --- | --- |
| `members` | `MemberRepository.countByChurchIdIn(scopedIds)` (super admin: `count()`) | Server-derived | Local DB |
| `churches` | `ChurchRepository.countByIdIn(scopedIds)` (super admin: `count()`) | Server-derived | Local DB |
| `announcements` | `GET /api/v1/announcements/count` on announcement service with forwarded bearer token | Announcement service's own scope check | 250 ms |
| `contributions` | `ContributionAggregateProvider` bean if enabled | Provider-defined, called with forwarded principal | 250 ms |
| `projects` | `ProjectAggregateProvider` bean if enabled | Provider-defined | 250 ms |

`dailyMessage` is unchanged and remains optional.

All external counters (announcement plus any enabled provider) are called in parallel, each bounded
by its own 250 ms budget (`announcement.service.timeout-ms`, `dashboard.providers.<name>.timeout-ms`),
under a shared 1 s total deadline. Contribution and project providers default to
`dashboard.providers.<name>.enabled=false` because those services do not exist yet; a disabled or
missing provider yields `UNAVAILABLE` / `NO_PROVIDER_CONFIGURED`, never `0`.

### 5.3 Concurrency and consistency

- Counters are read with `@Transactional(readOnly = true)`.
- Multiple rapid mutations settle because each response reflects a fresh count at request time; TanStack Query cancels superseded requests and applies the latest successful response.
- External counters are invoked concurrently with a 250 ms per-provider timeout and a 1 s total
  deadline; a slow or unavailable provider degrades only its own counter.
- Failed mutation does not invalidate caches, so counters do not change.
- On dashboard mount and window focus, the query refetches; `staleTime` is 0 and `refetchOnMount` is `always`.

## 6. Search Result Type Registry

| Type | Entity | Index | Permission | Role facets | Target |
| --- | --- | --- | --- | --- | --- |
| `CHURCH` | Church | `<prefix>-churches-search` | `CHURCH:VIEW` | `PARENT`, `SUB_CHURCH` | `/churches/{id}` |
| `MEMBER` | Member | `<prefix>-members-search` | `MEMBERS:VIEW` | `MEMBER`, `PASTOR`, `ELDER`, `DEACON`, `ADMIN` | `/members/{id}` or role-specific path |

Registry contract: `SearchEntityType` is an enum with `aliasSuffix`, `requiredPermission`, `labelKey`, and `hydrator`, plus an `indexAlias(prefix)` resolver; the read alias is `<prefix>-<aliasSuffix>`. Adding a type requires a new enum constant, hydrator, and index event publisher in the owning service; no changes to the controller or response shape.

## 7. Validation and Invariants

| Invariant | Enforcement |
| --- | --- |
| MySQL is authoritative; index can be rebuilt | Full reindex + delete/recreate indices in tests |
| No cross-scope discovery | Scope terms filter in every query before pagination; negative tests with two principals |
| No type the user cannot read | Type selection from permission evaluator |
| No stale overwrite | `documentVersion` + `external_gte`; stale-version rejection treated as no-op |
| No lost mutation | Outbox row in the same transaction; enqueue failure fails the mutation |
| No rolled-back commit due to indexing | Dispatch only after commit; failures remain `PENDING`/`FAILED` |
| No duplicate outbox work | Unique dedupe key |
| No infinite retry | `MAX_ATTEMPTS` then `FAILED` + metric/alert |
| No silent empty search | `200` with groups, explicit no-results UI; `503` when both backends fail |
| No stale dashboard zeros | Availability model + UI unavailable state; live counts for owned data |
| No duplicate submission | Frontend disables submit; backend duplicate-name conflict; ambiguous create responses reconcile via scoped re-read before failure/retry (§4.2) |
| New church visible | Create response returned; frontend prepends into the page-1 cache or awaits refetch before scrolling/highlighting; highlight persists for the list session or until navigation/filter change; post-commit `wait_for` index; fallback `search` covers index lag. See §4.1. |

## 8. Migration and Rollback

- `015-create-search-index-outbox`: additive table/index creation with `preConditions onFail="MARK_RAN"`. Rollback drops the table.
- No existing table or column is modified.
- The index initializer is fail-safe: if Elasticsearch is unreachable at startup, the application starts, logs a warning, exposes `searchIndexHealth=DOWN`, and serves searches through the MySQL fallback.
- Deleting the outbox table does not delete Elasticsearch data, but stops synchronization; the administrative reindex is the recovery path.
