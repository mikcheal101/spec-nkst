# Quickstart: Church Creation Confirmation and Live Search/Counter Sync

**Feature**: `010-church-search-live-sync` | **Plan**: [plan.md](./plan.md)

This quickstart is the executable acceptance guide for the feature. It covers local infrastructure, index bootstrap, the create → search → dashboard journey, degraded-mode behavior, retry/reindex, and the automated test commands.

## 1. Prerequisites

- Docker Desktop (or compatible engine) with Compose.
- Java 21 and the repository Maven wrapper.
- Node.js 20+ and npm.
- A seeded MySQL database and a super-admin account (see `README.md` and `src/web/.env.e2e.example`).
- Ports: MySQL `3308`, Redis `6379`, Kafka `9092`, api-service `82`, announcement service `83`, web `3000`.

## 2. Environment

Export local-only values. Never commit real secrets.

```bash
export DB_PASSWORD='local-check'
export DB_ROOT_PASSWORD='local-check'
export JWT_SECRET='local-check-not-real'
export ELASTICSEARCH_URL='http://127.0.0.1:9200'
export ELASTICSEARCH_USERNAME=''          # empty for local single-node security-disabled
export SEARCH_ELASTICSEARCH_PASSWORD=''    # relaxed binding for search.elasticsearch.password
export SEARCH_INDEX_PREFIX='nkst'
export SEARCH_OUTBOX_LEASE_MS='60000'
export SEARCH_ELASTICSEARCH_TIMEOUT_MS='2000'
```

Application properties consumed by `api-service`:

```properties
search.elasticsearch.url=${ELASTICSEARCH_URL:http://127.0.0.1:9200}
search.elasticsearch.username=${ELASTICSEARCH_USERNAME:}
# search.elasticsearch.password is bound from SEARCH_ELASTICSEARCH_PASSWORD when security is enabled
search.elasticsearch.connect-timeout-ms=${SEARCH_ELASTICSEARCH_CONNECT_TIMEOUT_MS:1000}
search.elasticsearch.socket-timeout-ms=${SEARCH_ELASTICSEARCH_TIMEOUT_MS:2000}
search.elasticsearch.refresh-wait-timeout-ms=2000
search.index.prefix=${SEARCH_INDEX_PREFIX:nkst}
search.outbox.lease-ms=${SEARCH_OUTBOX_LEASE_MS:60000}
search.outbox.batch-size=100
search.outbox.max-attempts=8
search.fallback.circuit-open-ms=30000
search.index.bootstrap-mode=${SEARCH_INDEX_BOOTSTRAP_MODE:create}
announcement.service.url=${ANNOUNCEMENT_SERVICE_URL:http://localhost:83}
announcement.service.timeout-ms=${ANNOUNCEMENT_SERVICE_TIMEOUT_MS:250}
dashboard.providers.contributions.enabled=${DASHBOARD_CONTRIBUTIONS_ENABLED:false}
dashboard.providers.contributions.url=${DASHBOARD_CONTRIBUTIONS_URL:}
dashboard.providers.contributions.timeout-ms=${DASHBOARD_CONTRIBUTIONS_TIMEOUT_MS:250}
dashboard.providers.projects.enabled=${DASHBOARD_PROJECTS_ENABLED:false}
dashboard.providers.projects.url=${DASHBOARD_PROJECTS_URL:}
dashboard.providers.projects.timeout-ms=${DASHBOARD_PROJECTS_TIMEOUT_MS:250}
```

All index and alias names are derived from `search.index.prefix`. Contribution and project providers
default to disabled because those services are not implemented yet; the dashboard reports
`UNAVAILABLE` / `NO_PROVIDER_CONFIGURED` rather than `0`.

`SEARCH_INDEX_BOOTSTRAP_MODE` accepts `create` (default), `reindex-if-empty`, or `reindex`. Use `reindex-if-empty` for a fresh environment and `reindex` only for controlled maintenance.

## 3. Start infrastructure

`docker-compose.yaml` adds an Elasticsearch 9 service bound to loopback:

```yaml
  elasticsearch:
    image: docker.elastic.co/elasticsearch/elasticsearch:9.2.8
    container_name: identity-elasticsearch
    environment:
      discovery.type: single-node
      xpack.security.enabled: "false"
      ES_JAVA_OPTS: "-Xms512m -Xmx512m"
    ports:
      # Derived read model: expose on loopback only.
      - "127.0.0.1:9200:9200"
    volumes:
      - es-data:/usr/share/elasticsearch/data
    healthcheck:
      test: ["CMD-SHELL", "curl -fsS 'http://localhost:9200/_cluster/health?wait_for_status=yellow&timeout=5s' >/dev/null || exit 1"]
      interval: 10s
      timeout: 10s
      retries: 15
      start_period: 30s
```

`api-service` declares `depends_on: elasticsearch: service_healthy` and receives
`ELASTICSEARCH_URL=http://elasticsearch:9200` plus
`ANNOUNCEMENT_SERVICE_URL=http://announcement:83` over the compose network. `web` depends on
`auth`, `api-service`, and `announcement` being healthy because nginx resolves those upstream
names once at startup.

```bash
docker compose up -d mysql redis kafka elasticsearch
docker compose ps
curl -fsS http://127.0.0.1:9200/_cluster/health | jq
```

Expected: `"status": "green"` or `"yellow"` locally, with `number_of_nodes: 1`.

## 4. Start services

```bash
cd src/api/api-service && ./mvnw spring-boot:run
cd src/api/announcement && ./mvnw spring-boot:run
cd src/web && npm install && npm run dev
```

**Fail-safe startup check**: stop Elasticsearch and start `api-service`. The service must start, log a warning, and report `searchIndexHealth=DOWN` at `/actuator/health`. Search must still return scoped MySQL fallback results. Restart Elasticsearch; the breaker half-opens and returns to Elasticsearch after a successful probe.

## 5. Bootstrap the index

On first startup the initializer creates `<prefix>-churches-v1`, `<prefix>-members-v1`, and their
aliases if absent, where `<prefix>` is `search.index.prefix` (default `nkst`). Verify:

```bash
PREFIX="${SEARCH_INDEX_PREFIX:-nkst}"
curl -fsS 'http://127.0.0.1:9200/_cat/aliases?v'
curl -fsS "http://127.0.0.1:9200/${PREFIX}-churches-v1/_mapping?pretty"
curl -fsS "http://127.0.0.1:9200/${PREFIX}-members-v1/_mapping?pretty"
```

Expected aliases for the default prefix (a non-default `SEARCH_INDEX_PREFIX` replaces every `nkst`
below, including the physical index names):

```text
alias                  index             filter routing.index routing.search is_write_index
nkst-churches-search   nkst-churches-v1  -      -             -              -
nkst-churches-write    nkst-churches-v1  -      -             -              true
nkst-members-search    nkst-members-v1   -      -             -              -
nkst-members-write     nkst-members-v1   -      -             -              true
```

If data already exists but the index is empty, run the administrative reindex (super admin token required):

```bash
curl -fsS -X POST 'http://127.0.0.1:82/api/v1/admin/search/reindex' \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"types":["CHURCH","MEMBER"],"dryRun":false}' | jq
```

Expected: `202`, `accepted: true`, a `jobId`, and (after completion) document counts equal to the active MySQL row counts for each type.

## 6. Scenario A — register a church and see it immediately

1. Sign in as a super admin or an authorized church administrator.
2. Open `/churches`, set a search filter that does **not** match the new church, choose a non-default sort, and go to page 2 if available.
3. Click **Create Church**, submit a unique name and address.
4. Observe:
   - An auto-dismissing success toast names the created church and is announced via `aria-live`.
   - The form closes/resets.
   - Search, filter, and sort clear; the list returns to page 1.
   - The new church is visible on page 1, scrolled into view, and persistently highlighted until
     navigation or a search/filter/sort/page change, without a manual refresh.
5. Search the churches list by the new name and by its address. Both return the church.
6. Optionally verify the index directly:

```bash
curl -fsS "http://127.0.0.1:9200/${SEARCH_INDEX_PREFIX:-nkst}-churches-search/_search?pretty" \
  -H 'Content-Type: application/json' \
  -d '{"query":{"match":{"name":"<new church name>"}}}'
```

**Expected**: at least one hit within 2 seconds, and the list/search show the correct hierarchy context.

**Conflict check**: submit the same name under the same parent twice. Expected: `409` with a conflict message, one toast/error, no duplicate row, no duplicate search hit, and no counter change.

## 7. Scenario B — top-of-page search

1. From any authenticated page, type at least two characters into the top-of-page search (`GlobalSearch`).
2. Observe grouped live suggestions (Churches, People) with type/context and a loading state during the request.
3. Use Arrow Down/Up to move, Enter to open the highlighted result, Escape to close.
4. Press Enter with a full query to open `/search?q=...`.
5. Verify the results page shows group headers, counts, pagination/more indicators, loading skeleton, and an explicit "No results for …" state.
6. Type a whitespace-only query and clear the input. Expected: the control resets and stale results disappear.
7. Enter a query with leading/trailing spaces, mixed case, punctuation, and non-Latin characters. Expected: normalized matching or a clear no-results state, never an error or silent no-op.

API check:

```bash
curl -fsS 'http://127.0.0.1:82/api/v1/search?q=grace&types=CHURCH,MEMBER&limit=5' \
  -H "Authorization: Bearer $TOKEN" | jq
```

Expected: `200`, `backend: "ELASTICSEARCH"`, `degraded: false`, and only records inside the caller's scope.

**Scope denial check**: repeat with a second principal that administers a different church. Expected: the second principal receives no results from the first principal's church, and requesting a type they cannot read omits that group or returns `403` when the type is explicitly requested.

## 8. Scenario C — dashboard counters stay live

1. Open `/dashboard` and record the members, churches, and announcements values.
2. Create a church (or add/remove a member) in another tab.
3. Return to the dashboard or refocus the window. Expected: affected counters update without a manual reload; no polling is required.
4. Reload the page. Expected: values match the authoritative MySQL counts.
5. Verify unavailable domains render an unavailable state rather than a misleading zero:

```bash
curl -fsS 'http://127.0.0.1:82/api/v1/dashboard/counters' \
  -H "Authorization: Bearer $TOKEN" | jq '.availability'
```

Expected with no contribution/project provider:

```json
{
  "contributions": { "status": "UNAVAILABLE", "value": null, "reason": "NO_PROVIDER_CONFIGURED" },
  "projects": { "status": "UNAVAILABLE", "value": null, "reason": "NO_PROVIDER_CONFIGURED" }
}
```

6. Fail a mutation (for example, duplicate church name). Expected: no success toast and no counter change.

## 9. Scenario D — fallback and recovery

1. Stop Elasticsearch:
   ```bash
   docker compose stop elasticsearch
   ```
2. Run the top-of-page search (`GlobalSearch`) and the churches-list search. Expected: results still appear from MySQL with `backend: "MYSQL_FALLBACK"` and `degraded: true`; scope and permissions still apply; no silent no-op.
3. Create a church while Elasticsearch is down. Expected: creation succeeds, the list shows the church, the outbox row remains `PENDING`, and the search still finds it through the fallback.
4. Inspect the outbox:
   ```sql
   SELECT id, event_type, entity_type, entity_id, document_version, status, attempts, next_attempt_at, last_error
   FROM search_index_outbox
   ORDER BY id DESC
   LIMIT 10;
   ```
5. Restart Elasticsearch:
   ```bash
   docker compose start elasticsearch
   ```
6. Wait for the dispatcher (or trigger a retry). Expected: rows move to `SENT`, `last_error` clears (or is retained for audit), and direct index queries return the new church.

## 10. Scenario E — retry and terminal failure

1. Point `search.elasticsearch.url` at an unreachable host while keeping the service running.
2. Create/update a church. Expected: the mutation succeeds, the outbox row is `PENDING` with an incremented `attempts` and a trimmed `last_error`.
3. Observe backoff: `next_attempt_at` increases with jitter until `MAX_ATTEMPTS`.
4. After the configured attempts, expected: status `FAILED`, an `ERROR` log with the outbox id/entity, and `search.index.dispatch.terminal` incremented.
5. Restore Elasticsearch, then run the administrative reindex. Expected: the index is rebuilt and future mutations dispatch normally.

Interactive dispatch runs on a post-commit worker, not the request thread. That keeps the
bounded `refresh=wait_for` indexing time out of mutation latency; a worker failure or process
exit leaves the durable `PENDING` row for the scheduled retry loop, and the frontend still
shows the mutation result immediately.

## 11. Scenario F — version guard and idempotency

1. In a test or with the SQL console, insert a second outbox row for the same entity with a **lower** `document_version` and `PENDING`.
2. Let the dispatcher process it. Expected: Elasticsearch rejects the stale version; the dispatcher marks the row `SENT` as a no-op and logs at debug. The newer document is unchanged.
3. Re-run the same event id. Expected: unique `event_id` prevents a duplicate row; if a duplicate dispatch is forced, the `external_gte` guard prevents a regression.

## 12. Scenario G — reindex and alias swap

```bash
curl -fsS -X POST 'http://127.0.0.1:82/api/v1/admin/search/reindex' \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"types":["CHURCH","MEMBER"],"dryRun":true}' | jq
```

Expected: a new versioned index is built and verified, but aliases still point at the old index. Repeat with `dryRun:false`. Expected: aliases swap atomically, searches continue to work throughout, and the old index remains for rollback.

### Executed reindex drill — 2026-12-01

Performed against the local compose stack with the rebuilt `api-service` image:

1. `dryRun:true` built `nkst-churches-v2`/`nkst-members-v2`; aliases stayed on `v1`
   (`nkst-churches-search`/`nkst-churches-write` → `nkst-churches-v1`).
2. `dryRun:false` returned `202 Accepted`, rebuilt the `v2` indices, and atomically swapped
   both alias pairs. Verified with `GET /_cat/aliases?v`:

   ```text
   nkst-churches-search nkst-churches-v2  is_write_index=false
   nkst-churches-write  nkst-churches-v2  is_write_index=true
   nkst-members-search  nkst-members-v2   is_write_index=false
   nkst-members-write   nkst-members-v2   is_write_index=true
   ```

3. Document counts after the swap: `nkst-churches-v2` = 76, `nkst-members-v2` = 3. The old
   `v1` indices remain in place for rollback.
4. Post-swap smoke checks returned expected results (`church` → 2 church hits) and the
   negative query `zzz-no-such-record` → 0 hits, confirming the swapped read alias serves
   the rebuilt corpus.

Rollback: point the read/write aliases back at the retained `v1` index with the same atomic
`_aliases` request, then investigate the failed build. The alias swap is the only cutover
step, so no data migration is required.

Repeat-version verification on 2026-12-01: with aliases serving `nkst-churches-v2`, two
consecutive `dryRun:true` calls built `nkst-churches-v3` and `v4` while the read alias stayed on
`v2`; a subsequent `dryRun:false` built and swapped to `nkst-churches-v5`, leaving the prior
indices in place. This proves the reindex path no longer deletes the live alias target.

## 13. Automated verification

Backend (unit + integration + Checkstyle + SpotBugs/FindSecBugs + JaCoCo):

```bash
cd src/api/api-service && ./mvnw verify
cd src/api/announcement && ./mvnw verify
cd src/api/auth && ./mvnw verify
```

Frontend:

```bash
cd src/web && npm test
cd src/web && npx vitest run --coverage
cd src/web && npm run lint
cd src/web && npx tsc -b
cd src/web && npx playwright test \
  e2e/church-search-live-sync.spec.ts \
  e2e/church-search-live-sync.accessibility.spec.ts \
  e2e/search-latency.spec.ts --project=chromium
cd src/mobile && npm run lint
```

### Static-analysis and coverage evidence (T102/T103/T104/T106)

All three modules pass `./mvnw verify` with the `search`/`dashboard` (api-service) and
`AnnouncementController`/`AnnouncementServiceImpl`/`AnnouncementRepository` (announcement) JaCoCo
include sets at 95% instruction and 95% branch. Final counts: **723 + 27 + 209 tests**, 0
Checkstyle violations, 0 SpotBugs/FindSecBugs findings. Measured 2026-12-02:

| Layer | Result | Report |
| --- | --- | --- |
| `api-service` in-scope JaCoCo | 99.43% instruction / 97.07% branch (723 tests) | `src/api/api-service/target/site/jacoco/` |
| `announcement` in-scope JaCoCo | 100.00% instruction / 100.00% branch (27 tests) | `src/api/announcement/target/site/jacoco/` |
| `auth` | 209 tests pass; static analysis clean; no feature JaCoCo include set (see `coverage-baseline.md`) | `src/api/auth/target/site/jacoco/` |
| Checkstyle | 0 violations, all modules (723 + 27 + 209 tests) | `src/api/*/target/checkstyle-result.xml` |
| SpotBugs + FindSecBugs | 0 high-priority findings, all modules | `src/api/*/target/spotbugsXml.xml` |
| Web Vitest coverage | 1,266 tests; 99.39% statements / 97.60% branches / 99.76% functions / 99.75% lines | `src/web/coverage/` |
| Web TypeScript | 0 errors (`npx tsc -b`) | — |
| Web ESLint | 0 errors/warnings (`eslint src --max-warnings=0`) | — |
| Mobile ESLint | 0 errors/warnings (`eslint . --max-warnings=0`) | — |

Touched pre-existing service classes are listed with measured values and a time-bound
coverage exception in `coverage-baseline.md`; no in-scope `search/**` or `dashboard/**` class
is excluded, and no threshold was lowered. SpotBugs `onlyAnalyze` covers `search/**`,
`dashboard/**`, and the touched church/member/leadership wiring (T122).

`performance/SearchPerformanceTest` (T093) is a query-build/scope microbenchmark on a
synthetic corpus, not an Elasticsearch round-trip. SC-003 is evidenced by
`src/web/e2e/search-latency.spec.ts` (T118); the Elasticsearch adapter is covered by
`ElasticsearchSearchGatewayIntegrationTest`.

### Browser, accessibility, and SC-003 evidence (T105/T116/T118)

Executed 2026-12-02 against the compose stack (`http://127.0.0.1:3000`), and the same gate
passed in CI on head `a616574` (run
[46799236676](https://github.com/mikcheal101/spec-nkst/actions/runs/46799236676), 9/9 checks):

| Browser | Functional spec | Accessibility spec | Latency spec (p95 suggestions / results) |
| --- | --- | --- | --- |
| Chromium | 10 passed, 3 skipped | 3 passed | 420 ms / 167 ms |
| Firefox | 10 passed, 3 skipped | 3 passed | 546 ms / 243 ms |
| WebKit | 10 passed, 3 skipped | 3 passed | 519 ms / 235 ms |
| Edge | 10 passed, 3 skipped | 3 passed | 430 ms / 170 ms |

- Aggregate: **56 passed, 12 skipped**, exit 0 (re-run 2026-12-02, 5.6 min, after the
  self-seeding journey fix). The functional and accessibility journeys create their own
  searchable church and poll `GET /api/v1/search` for indexing before asserting a suggestion
  listbox, so they no longer depend on demo fixtures. The 12 skipped tests are the three
  cross-principal legs per browser, which need `SCOPED_ADMIN_USERNAME`/`SCOPED_ADMIN_PASSWORD`;
  `CrossPrincipalScopeTest` covers the same rule at the service layer, and the skip carries a
  time-bound exception in `security/evidence/security-gates.md` (QA Maintainer, 2027-01-31).
- Accessibility: axe WCAG 2.1 AA, visible focus, and no horizontal overflow at 1920×1080,
  768×1024, and 375×812; zero blocking violations in every browser.
- SC-003: 35 measured queries per browser (37-query corpus, 2 documented warm-ups excluded),
  **140/140 within 2 s** for both suggestions and results/no-results, zero silent no-ops.
  Pooled p50/p95: **418/506 ms** for suggestions and **158/218 ms** for results. Evidence:
  `src/web/e2e/evidence/search-latency-<browser>.json`.
- User-visible church creation timing is validated in the Chromium functional spec: create,
  confirmation/highlight, and a name/address search complete within the 2 s acceptance window.

#### Deterministic browser pre-flight (Constitution X)

`src/web/scripts/playwright-browsers.mjs` makes the browser prerequisite explicit and
deterministic, so a missing binary or OS library fails the gate before the stack or the specs run
instead of midway through a browser leg:

- `ensure` resolves the expected install locations with `playwright install --dry-run`, installs
  only the browsers that are absent (`chromium`, `firefox`, `webkit`, plus the system `msedge`
  channel), and then launches each one once. On Linux it always reconciles OS packages with
  `playwright install-deps`, including on a cache hit, because a restored browser cache does not
  restore runner libraries.
- `verify` performs the launch check alone and never installs anything. The CI job runs both
  steps before `Start the stack` and before the T105/T116/T118 spec step.
- `PLAYWRIGHT_BROWSERS_PATH` is honored end to end: the script delegates location resolution to
  Playwright, and the CI cache uses that path. `PLAYWRIGHT_BROWSERS_PATH=0` disables the browser
  cache because browsers would live inside `node_modules`.
- The CI cache key is `{runner.os}-playwright-{playwright version}-{package-lock hash}` and caches
  `~/.cache/ms-playwright` on Linux runners. Edge is a system channel, so it is checked separately
  and installed when absent.

The browser is deterministic; the page under test is deterministic too:

- Every project runs with `contextOptions.reducedMotion = "reduce"`. Playwright Test has no
  top-level `reducedMotion` shortcut (setting it is silently ignored), so it is forwarded as a
  browser-context option. In reduced-motion mode the dialog drops its full-screen
  `backdrop-filter` blur, which otherwise drops headless WebKit to ~1 fps in CI and makes
  Playwright's two-frame stability check consume the whole UX timing budget.
- The create-visibility assertion starts its clock when the `POST /api/v1/churches` response is
  accepted, not before the save click, so Playwright actionability time is not charged as app
  latency. The 2 s budget still covers confirmation, highlight, list render, and the name/address
  searches.
- `src/web/Dockerfile` installs with `npm ci` from the committed lockfile, so the compose stack
  cannot resolve an unpublished transitive version. The previous `npm install` pulled
  `rollup@4.70.0` and failed the stack build with a registry 404.

This is a prerequisite-hardening change, not a gate relaxation: the release gate still runs
Chromium, Firefox, WebKit, and Edge, and the pre-flight fails if any of the four cannot launch.
It implements Constitution X ("Dev/test tooling MUST degrade gracefully when optional local
binaries … are absent") together with the Constitution VII four-browser E2E requirement.

Local equivalent:

```bash
cd src/web
npm run e2e:preflight          # ensure + launch-verify every release-gate browser
npm run e2e:browsers:verify    # pre-flight only; fails fast with an actionable message
npm run test:e2e:release-gate  # pre-flight + the three 010 release-gate specs on four browsers
```

Coverage expectations:

- Unit: query normalization, type/permission mapping, outbox transitions, version guard, breaker states, dashboard availability.
- Integration: Testcontainers MySQL 8 + Elasticsearch 9 for mappings, upsert/delete idempotency, stale-version rejection, scope filtering, fallback, retry, reindex.
- Contract: OpenAPI shapes and `search-index-event.schema.json` validation.
- E2E: create → confirmation/highlight → list search → top-of-page search (`GlobalSearch`) → full results → dashboard counter, plus authorization denial and degraded-mode smoke.

**Release evidence**: `security/evidence/security-gates.md` holds one row per gate (Semgrep, Wiz, SCA for `api-service`/`announcement`/`auth`, secret scan, web ESLint with `eslint-plugin-security`, T120 mobile ESLint, Checkstyle/SpotBugs with FindSecBugs, backend/frontend coverage, E2E, responsive/a11y, traceability). `ux-qa-coverage.md` lists each verified critical journey, key UI state, browser result, and negative-security test link, after T105/T116/T118 execute. `traceability.md` maps every acceptance scenario and edge case to automated tests and records the SC-008 percentage, after those specs exist. `usability/results.md` records the SC-007 study. The CI workflow (T113) is the merge-blocking source of truth for both ESLint gates, Wiz, FindSecBugs, the three Playwright specs, and every uploaded report.

**Coverage scope**: "in-scope" means the production files created or materially modified by this feature: `search/**`, `dashboard/**`, the touched `church`/`member`/role wiring, the announcement count path, and the corresponding web hooks/components/pages plus `e2e/church-search-live-sync.spec.ts`, `e2e/church-search-live-sync.accessibility.spec.ts`, and `e2e/search-latency.spec.ts`. JaCoCo and Vitest enforce the 95% instruction/statement and 95% branch thresholds on that explicit set (per-class includes on the backend, per-glob thresholds on the frontend). Pre-existing untouched code is measured and recorded in `coverage-baseline.md` for visibility but is not silently excluded: any exclusion must be narrow, justified, and listed with its baseline percentage. Never lower the 95% threshold for an included file to make a gate pass.

## 14. Troubleshooting

| Symptom | Check |
| --- | --- |
| Search always degrades | `curl http://127.0.0.1:9200/_cluster/health`; verify `ELASTICSEARCH_URL` and that the breaker is not stuck open |
| New church not in search | Outbox row status, `next_attempt_at`, dispatcher logs, and whether `refresh=wait_for` timed out |
| Search returns records outside scope | Verify `SecurityUtils.getScopedChurchIds()` and that the `terms` filter is present before pagination; this is a security defect, not a tuning issue |
| Dashboard contributions/projects show unavailable | Expected without a configured aggregate provider; configure the provider or accept the explicit unavailable state |
| Mapping conflict on startup | Do not mutate existing mappings; bump the physical index version and run the reindex |
| Outbox grows without draining | Dispatcher enabled, scheduled worker running, `claimed_at` leases expiring, Elasticsearch reachable |
| Playwright gate fails before the specs start | `cd src/web && npm run e2e:browsers` (installs missing `chromium`/`firefox`/`webkit`/`msedge`, honoring `PLAYWRIGHT_BROWSERS_PATH`) then `npm run e2e:browsers:verify` |
| Browser cache restored but launching fails | Runner OS libraries are missing; `npx playwright install-deps chromium firefox webkit` (the pre-flight does this automatically on Linux cache hits) |
