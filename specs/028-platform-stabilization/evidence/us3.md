# US3 Evidence - Audit Ledger Verification

Date: 2026-12-16
Scope: T081-T084, T101, T103 (verification and evidence only). No production/test source files changed. No `tasks.md`, `spec.md`, or `plan.md` changed.

## T081-T084 Verification (Current Tree)

### T081 - Remove update and delete endpoints
Status: PASS (already satisfied in tree).

Evidence:
- `src/api/audit-ledger-service/src/main/java/ledger/controller/AuditReadController.java` exposes only `@GetMapping({"/audit", "/audit-events"})` and `@GetMapping({"/audit/{id}", "/audit-events/{id}"})`. No `@PutMapping`, `@PatchMapping`, or `@DeleteMapping`.
- `src/api/audit-ledger-service/src/main/java/ledger/controller/AuditAppendController.java` exposes only `@GetMapping` for internal read.
- `src/api/audit-ledger-service/src/main/java/ledger/controller/IngestController.java` exposes only `@PostMapping("/internal/audit-events")` (append path).
- Repo scan: `rg -n "@PutMapping|@PatchMapping|@DeleteMapping|@RequestMapping" src/api/audit-ledger-service/src/main/java/ledger/controller` returned only `AuditLog`-style request mappings? No; it returned no PUT/PATCH/DELETE annotations (exit code 1, no matches). `AuditReadController` and `AuditAppendController` use class-level no `@RequestMapping` for mutation; only method-level GET/POST exist.

### T082 - Remove update and delete repository methods
Status: PASS (already satisfied in tree).

Evidence:
- `src/api/audit-ledger-service/src/main/java/ledger/repository/AuditEventRepository.java` extends `Repository<AuditEvent, Long>` (not CrudRepository/JpaRepository).
- Declared methods only: `save`, `findById`, `findByEventId`, `findByIdempotencyKey`, `findTopByOrderByLedgerSequenceDesc`.
- No `delete*`, no `deleteById`, no `deleteAll`, no `saveAll` update-style bulk method beyond insert-only save contract.

### T083 - Add 405 method mappings
Status: PASS (satisfied by framework + generic error handler; contract test proves behavior).

Evidence:
- `src/api/audit-ledger-service/src/main/java/ledger/config/ErrorHandler.java` handles unknown/framework `org.springframework.web.ErrorResponse` exceptions in `handleUnknown(...)`. It maps the framework status to `status.name()` and returns a fixed `ErrorResponse(code, messageFor(code), correlationId)`.
- `messageFor("METHOD_NOT_ALLOWED")` returns `"Method not allowed."`.
- No explicit `@ExceptionHandler` for `HttpRequestMethodNotSupportedException` is present, but Spring surfaces method-not-allowed as an `ErrorResponse`; the generic handler covers it. The contract test confirms the runtime result.

### T084 - Set datasource port to 3311 and server port default to 86
Status: PASS (already satisfied in tree).

Evidence (`src/api/audit-ledger-service/src/main/resources/application.yaml`):
- Datasource URL default: `jdbc:mysql://localhost:3311/church_audit_ledger_db?...`
- Server port: `${SERVER_PORT:86}`
- Kafka/SSL/JWT secrets remain env-driven placeholders; no committed secrets observed.

## Commands and Results (T081-T084)

Command:
```bash
cd /Users/apple/code/nkst-sys/src/api/audit-ledger-service && ../../src/api/api-service/mvnw -f pom.xml -Dtest=MethodNotAllowedContractTest test
```
Result: BUILD SUCCESS. `Tests run: 6, Failures: 0, Errors: 0, Skipped: 0` (`ledger.contract.MethodNotAllowedContractTest`).
Observed assertions from test names/logs: PUT/PATCH/DELETE not allowed on collection and item; fixed body `code=METHOD_NOT_ALLOWED`, message `Method not allowed.`, correlation echoed; GET collection/item remain allowed.

Command:
```bash
cd /Users/apple/code/nkst-sys/src/api/audit-ledger-service && ../../src/api/api-service/mvnw -f pom.xml -Dtest=RepositorySurfaceTest test
```
Result: BUILD SUCCESS. `Tests run: 5, Failures: 0, Errors: 0, Skipped: 0` (`ledger.unit.RepositorySurfaceTest`).

Note: The audit-ledger-service module has no local `mvnw`; the api-service wrapper was used with `-f`.

## T101 - Compatibility and Impact Analysis (Ledger Endpoint Removal)

### Removed / blocked endpoints
- HTTP mutation methods on ledger read resources are not supported: `PUT /audit`, `PATCH /audit`, `DELETE /audit`, `PUT /audit/{id}`, `PATCH /audit/{id}`, `DELETE /audit/{id}` return `405 METHOD_NOT_ALLOWED` with fixed error body.
- No update/delete controller methods exist for audit events.
- No repository update/delete surface exists for `AuditEvent` records.

### Retained endpoints (canonical and compatibility)
- Canonical portal read path: `GET /audit` and `GET /audit/{id}` (ledger service).
- Read alias retained: `GET /audit-events` and `GET /audit-events/{id}` (ledger service, read-only alias).
- Internal read: `GET /internal/audit-events` and `GET /internal/audit-events/{eventId}` (ledger service, scoped/mTLS-authenticated path per controller guard).
- Internal append: `POST /internal/audit-events` (ledger service ingest; not a portal mutation path).
- Auth-local audit log endpoint retained: `GET /api/v1/audit-logs` in auth service (`AuditLogController`, `SETTINGS:READ`/`ROLES:READ` authority path). This remains for auth-local operations.

### Gateway / web routing impact
- `src/web/nginx.conf` routes `GET/POST`-level path prefix `/api/v1/audit` to `audit_ledger_service` as canonical portal read (`proxy_pass http://audit_ledger_service/audit`).
- `src/web/nginx.conf` keeps `/api/v1/audit-logs` routed to auth service (longer prefix match). Auth keeps ownership of auth-local audit-log reads.
- `src/web/src/services/api.ts` uses `/api/v1/audit-logs` for `listAuditLogs` (auth-local) and `/api/v1/audit` for `listAuditEvents` (canonical ledger read, `AUDIT_API_BASE`).

### Callers affected
- Portal callers that read canonical ledger events should use `/api/v1/audit` (gateway) -> ledger `/audit`. Existing internal callers that still read `/audit-events` remain compatible (alias).
- Portal callers that need auth-local audit logs continue to use `/api/v1/audit-logs` (auth-owned). No migration to ledger required for auth-local operations.
- Any client attempting to mutate ledger entries via HTTP receives `405` and must not retry as a write; ledger is append-only.

### Migration notes
- Do not add PUT/PATCH/DELETE routes to ledger controllers.
- Do not add repository delete/update methods; keep `Repository` surface insert/read only.
- Keep DB-level immutability controls (V2/V5/V6/V7 migrations present) as defense in depth.
- For producers, forward audit events after commit/outbox path; do not couple producer transaction success to ledger read availability.
- If a caller needs audit-log auth operations, keep using auth `/api/v1/audit-logs`; if a caller needs canonical immutable ledger view, use `/api/v1/audit`.

## T103 - Clean-Volume Stack Start Attempt

Status: BLOCKED (ledger service failed to start due Flyway migration identity wiring).

### Commands run (exact)
```bash
docker --version
docker compose version
docker volume ls | grep audit
docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml up -d audit-db
sleep 5 && docker ps --filter name=identity-audit-db --format '{{.Names}}\t{{.Status}}'
docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml up -d --build audit-ledger-service
sleep 20 && docker ps --filter name=identity-audit-ledger-service --format '{{.Names}}\t{{.Status}}'
sleep 35 && docker ps --filter name=identity-audit-ledger-service --format '{{.Names}}\t{{.Status}}'
docker logs --tail 60 identity-audit-ledger-service
docker logs --tail 20 identity-audit-db
docker inspect identity-audit-ledger-service --format '{{range .Config.Env}}{{println .}}{{end}}' | grep -i flyway
# Cleanup (no running stack left by this run):
docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml stop audit-ledger-service audit-db
docker rm -f identity-audit-db identity-audit-ledger-service
docker volume rm church-management_church_audit_ledger_db
```

### Outputs (key facts)
- Docker available: `Docker version 29.9.3, build 5457199`; `Docker Compose version v5.7.1`.
- No existing audit volume before start (`docker volume ls | grep audit` returned none).
- `audit-db` started healthy on clean volume: `identity-audit-db	Up ... (healthy)`.
- Compose port binding for audit-db is configured as `127.0.0.1:3311:3306` in `docker-compose.yaml` and present in e2e override.
- `audit-ledger-service` image built and container started, but service never became healthy (`health: starting`).

### Failure evidence (exact error)
`docker logs --tail 60 identity-audit-ledger-service` showed:
- `SQL State  : 42000`
- `Error Code : 1142`
- `Message    : CREATE command denied to user 'audit_app'@'172.18.0.15' for table 'flyway_schema_history'`
- Stack: `FlywayMigrationConfig.flyway(...)` -> `Flyway.migrate()` during bean init.

### Cause (observed)
- Compose provides `SPRING_FLYWAY_USER=audit_migrator` and `SPRING_FLYWAY_PASSWORD=...` (confirmed via `docker inspect`, value redacted).
- `application.yaml` sets only `spring.flyway.enabled/locations/validate-on-migrate`; it does not map Flyway datasource user/password properties.
- `FlywayMigrationConfig` builds Flyway with `.dataSource(dataSource)` only and does not read Flyway user/password properties. The injected `DataSource` uses runtime `SPRING_DATASOURCE_USERNAME=audit_app`.
- Result: Flyway attempts schema history creation as `audit_app`, which lacks CREATE on `flyway_schema_history` by design.

### What was not proven because of blocker
- Ledger health endpoint on 8086 was not verified as healthy.
- Clean Flyway V1-V5 run was not completed.
- Integrity/read path runtime checks were not run.

### Cleanup state
- `identity-audit-db` and `identity-audit-ledger-service` containers removed.
- `church-management_church_audit_ledger_db` volume removed.
- No audit-ledger stack containers left running by this verification run.

## Threat Notes

- Append-only invariant is enforced at multiple layers in code/design: no mutation controller routes, repository has no delete/update methods, and DB migrations V6/V7 exist for triggers and least privilege. Runtime DB trigger/privilege denial was not re-proven in this run because T103 startup was blocked before Flyway completed.
- The 405 mapping is currently provided through Spring `ErrorResponse` handling in the generic handler. This works (test-proven) but is less explicit than a dedicated `HttpRequestMethodNotSupportedException` handler; keep contract test as guard.
- The T103 blocker is security-relevant configuration drift: runtime app identity (`audit_app`) must not receive DDL rights. The fix should make Flyway use the dedicated migration datasource/user, not broaden `audit_app` privileges.
- No secrets were added to repo files. Docker inspect revealed an env password value; it was not recorded in this evidence file.
- Audit read paths remain scoped in code (`AuditReadGuard`, `ScopeResolver`/caller context). This evidence run did not execute integration scope-denial tests.

## Blockers

- BLOCKED: T103 clean-volume runtime proof cannot complete until Flyway uses migration credentials (`audit_migrator`) instead of runtime `audit_app` datasource. This requires code/config change in `FlywayMigrationConfig` and/or application Flyway datasource wiring (out of scope for this no-source-edit task).

## Flyway migration-identity fix - verification (2026-12-16)

Scope: `src/api/audit-ledger-service/src/main/java/ledger/config/FlywayMigrationConfig.java`, `src/api/audit-ledger-service/src/test/java/ledger/unit/FlywayIdentityTest.java` (new), `src/api/audit-ledger-service/src/test/java/ledger/unit/EgressHookFlywayBranchesTest.java` (existing unit test, flyway-bean section only), `src/api/audit-ledger-service/src/main/resources/application.yaml` (flyway user/password/url mapping only).

### Fix summary
- `FlywayMigrationConfig.flyway` no longer migrates through the injected runtime `DataSource` (`audit_app`). It builds Flyway with explicit coordinates: `spring.flyway.url/user/password` first, falling back to the `JdbcConnectionDetails` bean (Testcontainers `ConnectionDetails` in contract tests, datasource-derived details in deployment). Unset password fails closed (`IllegalStateException`, no default credential, nothing logged).
- `application.yaml` maps `spring.flyway.url/user/password` to `SPRING_FLYWAY_URL/USER/PASSWORD` with blank fail-closed defaults. No secret is committed.
- No DDL was granted to the runtime user. `audit_app` keeps its least-privilege shape.

### Test results
- `mvn -f src/api/audit-ledger-service/pom.xml -DskipTests checkstyle:check`: 0 violations.
- New `ledger.unit.FlywayIdentityTest` (5 tests): proves Flyway uses `audit_migrator` while runtime details carry `audit_app`; URL derivation and explicit-URL override; fallback to runtime identity when flyway props are unset; fail-closed on missing password. All pass (TDD red-first: the first `@Value`-based version failed, then the design was reworked).
- Full unit package `ledger.unit.*Test`: 514 tests, 0 failures, 0 errors.
- Regression check `ledger.contract.AppendOnlyContractTest` (Testcontainers MySQL, out-of-scope file, not edited): 7/7 pass. An intermediate revision broke it (nested `@Value` placeholder plus fail-closed on props that `@ServiceConnection` does not publish as `spring.datasource.*`); the final `Environment` + `JdbcConnectionDetails` design keeps it green.
- Note: Boot 4 moved the type to `org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails` (the old `boot.autoconfigure.jdbc` package does not exist in 4.0.10). An initial wrong-package revision compiled to broken classes; it was caught via `javap` inspection and fixed with a clean recompile before any gate was claimed.

### Clean-boot attempt (Docker available)
- `docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml down -v` then `up -d --build audit-db audit-ledger-service`, fresh volumes.
- `audit-db` healthy on 127.0.0.1:3311: confirmed.
- Assigned blocker FIXED and proven: service log shows `o.f.c.FlywayExecutor - Database: jdbc:mysql://audit-db:3306/church_audit_ledger_db` followed by `Successfully validated 7 migrations`, `Migrating schema ... to version "1 - audit event"`, and V1 applied with no `CREATE command denied to user 'audit_app'`. Flyway now runs as `audit_migrator`.
- New out-of-scope blocker surfaced at V2: `Migration of schema ... to version "2 - append only guards" failed ... GRANT command denied to user 'audit_migrator'@'...' for table 'audit_event'`, statement `GRANT SELECT, INSERT ON audit_event TO 'audit_app'` in `V2__append_only_guards.sql`. Read-only inspection (`SHOW GRANTS FOR 'audit_migrator'@'%'`) shows the init script granted `ALL PRIVILEGES ON church_audit_ledger_db.* WITH GRANT OPTION` plus `CREATE ROLE`, alongside a grant-option-less row for the image-provisioned identity. Root-causing/fixing V2 or compose init is out of scope for this task (migration SQL and compose files were not touched) and is handed off: ledger never reached healthy on 8086, and the V1-V7 run stops at V2.
- No secret was recorded. No commit or push was made.

### Cleanup state
- Containers started by this run (`identity-audit-ledger-service`, `identity-audit-db`, `identity-kafka`, the last auto-started as a ledger dependency) were stopped and removed. `docker ps` shows none of them remaining.
- Volumes left behind: `church-management_church_audit_ledger_db` (partial state: V1 applied, V2 failed) and `church-management_kafka-data` (fresh from this boot). Note the instructed opening `down -v` also removed pre-existing volumes (`kafka-data`, `es-data`, `redis-data`, other service DB volumes); they will be recreated on next stack start.

### Threat notes (defensive reviewer)
- Direction of failure is safe: if `SPRING_FLYWAY_USER/PASSWORD` are ever unset in deployment, the fallback resolves to the runtime identity (`audit_app`), which has no DDL, so boot crashes loudly at the database instead of migrating silently under the wrong user. Privilege flows only downward, never upward.
- Password is read from `spring.flyway.password` env mapping only, never hard-coded, never logged; blank fails closed.
- The V2 failure mode confirms least privilege is actually enforced at the DB layer for both identities.

### Blockers
- BLOCKED (out of scope): full clean-boot gate (ledger healthy on 8086, clean V1-V7) is held by the V2 `GRANT ... TO 'audit_app'` denial against `audit_migrator`. Owning fix belongs to whoever owns `V2__append_only_guards.sql` / the audit-db init provisioning, not this task's file scope.

## V2 clean-boot blocker fix - verification (2026-12-16)

Scope: `src/api/audit-ledger-service/src/main/resources/db/migration/V2__append_only_guards.sql`, `V5__revoke_ddl_from_app_roles.sql`, `V7__runtime_least_privilege.sql` (grantee qualification only), `docker-compose.yaml` audit-db init (one upgrade line), new `src/api/audit-ledger-service/src/test/java/ledger/integration/MigrationDelegationTest.java`. No `tasks.md`/`spec.md`/`plan.md`, `FlywayMigrationConfig`, or `application.yaml` changes. No commit/push, no secrets, no emoji.

### Root cause (probe-proven on MySQL 8.0, not just the bare-name theory)
- The bare `'audit_app'` grantee was a real defect (it can resolve to a role and shadow the user), but it was NOT the 1142 cause on its own: replaying V2's statements as the production-shape migrator, even the user-qualified `GRANT ... TO 'audit_app'@'%'` failed with `ERROR 1142 (42000) ... for table 'audit_event'`.
- Bisecting the migrator's grants showed: a clean identity with exactly one row (`ALL ON db.* WITH GRANT OPTION`) CAN grant table-scope privileges, while the production identity CANNOT. The difference is the image entrypoint's pre-grant to `MYSQL_USER`: an `ALL` row on the LIKE-escaped database name (`church\_audit\_ledger\_db`) with Grant_priv=N. That row breaks the table-scope delegation check; db-scope GRANT/REVOKE by the same identity still worked.
- Verified matrix as the production-shape migrator (before upgrade: table GRANT rc=1; after upgrading the escaped row to `WITH GRANT OPTION`: table GRANT/REVOKE to users and roles rc=0, REVOKE-of-never-held rc=0, CREATE ROLE rc=0, trigger DROP/CREATE rc=0).

### Fix summary
- `docker-compose.yaml` audit-db init: computes the LIKE-escaped db spelling (`escaped_db`, escaping `\`, `_`, `%`) and adds `GRANT ALL PRIVILEGES ON \`<escaped>\`.* TO 'audit_migrator'@'%' WITH GRANT OPTION;`, upgrading the entrypoint's grant-option-less row in place. Additive only; entrypoint behavior untouched; same `$$` convention as surrounding lines.
- V2/V5/V7: `audit_app` grantees qualified to `'audit_app'@'%'` (the runtime connects as USER `audit_app@%`, so the append-only grant lands on the user). `audit_writer`/`audit_reader` stay bare deliberately: they are pure roles (no login users exist, the migration identity holds no CREATE USER right), and roles cannot carry a host part — bare is the only way to name them. Short comments in each file record this rule.
- `docker-compose.e2e.yaml`: unchanged (no audit-db init lines there).
- Rollback file `db/rollback/R6-R7-rollback.sql` still contains bare grantees; out of scope, flagged below.

### Test results (TDD)
- New `ledger.integration.MigrationDelegationTest` (3 tests): replays production provisioning (entrypoint shadow row without grant option + init rows including the upgrade + CREATE ROLE), migrates as the least-privilege migration identity, and asserts V1-V7 apply, `SHOW GRANTS FOR 'audit_app'@'%'` carries table INSERT on `audit_event` with no UPDATE/DELETE/DROP, and the runtime user can INSERT but gets SQLException on UPDATE. Red-first note: first revision failed in harness setup (container ran as the migrator so `root()` lacked CREATE USER); fixed by running the container as root and replaying the entrypoint row explicitly. All 3 pass.
- Existing `ledger.integration.RuntimePrivilegeDenialTest`: 5/5 pass (root-path, unchanged behavior).
- Full unit package `ledger.unit.*Test`: 514 tests, 0 failures, 0 errors.
- Checkstyle: `checkstyle:check` 0 violations over main + test sources.

### Clean-boot gate (Docker available)
- `docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml down -v` (0 volumes left), then `up -d --build audit-db audit-ledger-service`, fresh volumes.
- `identity-audit-db` healthy (127.0.0.1:3311); `identity-kafka` healthy (auto-started dependency); `identity-audit-ledger-service` healthy (127.0.0.1:8086).
- Service log: `Migrating schema ... to version "1/2/3/4/5/6/7 ..."` then `Successfully applied 7 migrations ... now at version v7`. No 1142.
- Post-boot checks via the db container client: `flyway_schema_history` shows V1-V7 all `success=1`; `SHOW GRANTS FOR 'audit_app'@'%'` = USAGE + `GRANT SELECT ON church_audit_ledger_db.*` + `GRANT SELECT, INSERT ON church_audit_ledger_db.audit_event` (no UPDATE/DELETE/DROP); `SHOW GRANTS FOR 'audit_migrator'@'%'` = CREATE ROLE + both ALL rows now `WITH GRANT OPTION`. No secret was recorded (password values redacted from this file).
- Note: init log line count and the sed-computed spelling were pre-validated (`church\_audit\_ledger\_db`); the post-boot migrator grants above confirm the runtime spelling matched.

### Cleanup state
- Containers started by this run (`identity-audit-ledger-service`, `identity-audit-db`, `identity-kafka`) were stopped and removed. `docker ps` shows none remaining.
- Volumes left behind: `church-management_church_audit_ledger_db` (holds the verified V1-V7 state) and `church-management_kafka-data` (fresh from this boot). The opening `down -v` also removed pre-existing volumes (`kafka-data`, prior partial audit volume); they are recreated on next stack start. Scratch probe container `audit-grant-probe` removed earlier.

### Threat notes (defensive reviewer)
- Least privilege preserved: the runtime user gains nothing beyond schema SELECT + table SELECT/INSERT on `audit_event`; V5/V7 net-zero DDL/mutation posture unchanged; writer/reader remain non-login roles with append-only-or-read grants, never granted to the runtime user.
- The init upgrade only ADDS GRANT OPTION to a row the entrypoint already gave the migration identity; it grants no new privilege and touches no other account. If the image ever stops creating the shadow row, the upgrade line is a harmless idempotent extra grant.
- `fallback_buffer` INSERT for the runtime user remains ungranted (pre-existing posture, unchanged by this fix; writes there would fail closed at the DB rather than silently widen).
- Residual risk (out of scope): `db/rollback/R6-R7-rollback.sql` still uses bare `'audit_app'` grantees; anyone executing it as the migration identity will hit the same role/1142 class of failure. Recommend a follow-up ticket to qualify it identically.
- Red-team note: the sed escaping in init handles `_`, `%`, `\` in database names; exotic names with backticks would still break the quoted identifier — acceptable since the name is fixed by compose (`church_audit_ledger_db`).

### Blockers
- None. Clean-boot gate is GREEN (ledger healthy on 8086, Flyway V1-V7 clean).

## T134 - R6-R7 rollback grantee qualification and rehearsal (2026-12-16)

Scope: `src/api/audit-ledger-service/src/main/resources/db/rollback/R6-R7-rollback.sql` (grantee qualification and rule comment only), new `src/api/audit-ledger-service/src/test/java/ledger/integration/RollbackRehearsalTest.java`. No migration V1-V7, `application.yaml`, compose, `tasks.md`, `spec.md`, or `plan.md` changes. No commit/push, no secrets, no emoji.

### Grantee rule (mirrors V2/V5/V7)
- The runtime identity is the MySQL USER `'audit_app'@'%'`, so every rollback statement that targets it names the host part explicitly (Section 2 grants, Section 3 example, and the SHOW GRANTS rehearsal note).
- `'audit_writer'` and `'audit_reader'` stay bare: they are pure roles, roles cannot carry a host part, and the migration identity cannot create login users.

### Rehearsal (deterministic, Testcontainers)
- `RollbackRehearsalTest` replays the production provisioning shape from `MigrationDelegationTest` (root container, entrypoint shadow row on the LIKE-escaped db name without GRANT OPTION, audit-db init rows WITH GRANT OPTION, CREATE ROLE), migrates V1-V7 as `audit_migrator`, captures the post-V7 grants, executes the three uncommented Section 2 `GRANT` statements parsed from the rollback file as that migration identity, then asserts:
  - before rollback, `'audit_app'@'%'` holds no UPDATE/DELETE/DROP grant (red state);
  - after rollback, `SHOW GRANTS FOR 'audit_app'@'%'` includes UPDATE, DELETE, DROP on `audit_event`;
  - `audit_writer`/`audit_reader` regain the same mutation grants and keep their base INSERT/SELECT grants.
- The verified compose volume is untouched: the rehearsal runs in a throwaway Testcontainers schema (no rollback against the running compose DB).

Command:
```bash
cd /Users/apple/code/nkst-sys/src/api/audit-ledger-service
../api-service/mvnw -f pom.xml -Dtest='RollbackRehearsalTest,MigrationDelegationTest,RuntimePrivilegeDenialTest' -Dcheckstyle.skip=true -Dspotbugs.skip=true test
```
Result: BUILD SUCCESS. `Tests run: 12, Failures: 0, Errors: 0, Skipped: 0` (RollbackRehearsalTest 4, MigrationDelegationTest 3, RuntimePrivilegeDenialTest 5).

Command:
```bash
../api-service/mvnw -f pom.xml checkstyle:check
```
Result: BUILD SUCCESS, `You have 0 Checkstyle violations.`

### Threat notes (DBA principal + defensive reviewer)
- The rollback restores broad power by design (UPDATE, DELETE, DROP on `audit_event` for the runtime user and both roles); it is a defense-weakening action, not a fix.
- It must never run in production without a recorded reason and the written approval already required at the top of the file; after any run, V6/V7 must be re-applied and the Flyway history rows handled as the rehearsal note describes.
- Grantee qualification changes only which account receives the grant; it does not widen the rollback's effect. A bare `'audit_app'` could resolve to the role and leave the runtime user unprivileged (or fail with 1142), making a rollback silently ineffective.
- No secrets are printed: the rehearsal uses random per-run passwords generated in memory, never logged or written to this file.
