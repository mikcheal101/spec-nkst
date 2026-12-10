# SAST + SCA Gate Evidence — 021 Audit Log Ledger (T049)

Date: 2026-12-10. Scope: constitution check VI (supply chain and linting)
and XII (file hygiene). Gate blocks merge on any blocking finding.

Verdict: PASS. Zero blocking findings across all four gates.

## 1. Checkstyle gate — PASS, 0 violations

Command: `mvn org.apache.maven.plugins:maven-checkstyle-plugin:3.6.0:check`
Result: `You have 0 Checkstyle violations. BUILD SUCCESS.`

Wiring (closed a T003 gap; the plugin and this file were missing from the
build): `src/api/audit-ledger-service/pom.xml` binds
`maven-checkstyle-plugin:3.6.0` with Checkstyle 10.23.0 to the `verify`
phase (`checkstyle-gate` execution, `failOnViolation=true`). Plugin-level
configuration applies to direct goal calls and the lifecycle alike.
`spotbugs-exclude.xml` sits next to `checkstyle.xml` and is wired as the
SpotBugs exclude filter in the same file.

Recorded config from `src/api/audit-ledger-service/checkstyle.xml`:
FileLength max is 200 lines per class. MethodLength max is 35 code lines
per method (`countEmpty=false`). Severity is error. Scope is main sources
only; test sources hold a 300-line ceiling audited by line count below.
Rules: AvoidStarImport, UnusedImports, OuterTypeFilename, OneTopLevelClass,
NewlineAtEndOfFile.

## 2. SpotBugs gate — PASS, 0 BugInstances

Command: `mvn com.github.spotbugs:spotbugs-maven-plugin:4.10.5.0:check`
Result: `BugInstance size is 0. BUILD SUCCESS.`

Wiring: `pom.xml` binds `spotbugs-maven-plugin:4.10.5.0` to `verify`
(`spotbugs-gate` execution) at Max effort with a Medium threshold and
`failOnError=true`. Version note: 4.8.6.0 cannot parse Java 25 bytecode
(`Unsupported class file major version 69`); 4.10.5.0 parses it.

First run reported 29 Medium findings in three pattern families. Genuine
code fixes removed 20 of them; 9 framework-owned cases carry dated
justifications in `spotbugs-exclude.xml` (re-review every 90 days):

- CT_CONSTRUCTOR_THROW fixed by making classes final: LedgerClock,
  RedactionService, AuditEventConsumer, AuditReadPresenter, AuditReadService,
  IdempotencyService, RedactionEgressHook, RedactionIngressHook.
- EI_EXPOSE_REP/REP2 fixed with immutable copies: `AuditListQuery.Page`
  and `SuperAdminGrantStore.SuperAdminGrant` records copy their collections
  in compact constructors; `MtlsAuthFilter` copies both service sets.
- Excluded with justification: `FallbackRecord` CT (JPA entity must stay
  non-final for Hibernate proxies); `AuditAppendService` and
  `IngestRetryService` CT (both own `@Transactional` methods, so Spring
  needs non-final classes for subclass proxies); EI_EXPOSE_REP2 on
  constructor-injected Spring singletons whose lifecycle the container owns
  and which never escape (`IngestController.appendService`,
  `OutboxRelay.signals`, `AuditListQuery.scoped`, `ScopedAuditQuery.entities`,
  `AuditReadService.scoped`, `AuditReadService.egress`).

## 3. Semgrep SAST gate — PASS, 0 blocking findings

Tool: `semgrep/semgrep:1.187.0` image via Docker (the native binary has no
Intel macOS build). Main sources: `--config p/java`, 60 rules, 31 files,
0 findings. Test sources: `--config p/java --config p/secrets`, 96 rules,
14 files, 0 findings after the two adjudications below. Semgrep skips test
directories by default, so tests ran as an explicit second scan.
`--config auto` was unavailable (it needs metrics opt-in); the two curated
rulesets above are the recorded substitute.

Adjudicated false positives (both test-only helpers, values always bound
via `?`, suppression with full rule id in code):
- `AuditQueryTest.countWhere`: WHERE text comes only from `whereOf`, which
  appends compile-time column literals.
- `AuditQueryTest.singleTrait`: the single caller passes the literal
  `"correlation_id"`.
- `AuditQueryTest.queryPage` builds SQL the same way from `whereOf` output
  plus static ORDER BY/LIMIT; the scanner did not flag it. Same rationale.

Manual SAST sweep as backup (exec leading slash, string concat into SQL
outside PreparedStatement, weak hashes, trust-all TLS, `printStackTrace`,
hardcoded credential assignment in main sources): zero matches.

## 4. SCA gate — PASS, 0 known vulnerabilities

Tool: OSV-Scanner v2 over a CycloneDX SBOM generated from
`mvn dependency:list` (174 resolved components, zero SNAPSHOT versions, all
versions Spring Boot 4.0.10 managed except the two pins below).
First scan found 6 vulnerabilities in 2 Kafka transitive compression
codecs: `lz4-java:1.11.2` (3: Low, Medium, High 7.3) and
`snappy-java:1.1.10.7` (3: Medium, High 7.5, High 7.5). Fixed by pinning
`dependencyManagement` in `pom.xml` to `lz4-java:1.11.4` and
`snappy-java:1.1.10.9`. Re-scan: `No issues found` across 174 packages.
CI Wiz/dependency scanning stays authoritative for newly disclosed CVEs.

## 5. File-size audit — PASS

Method: `find ... -name '*.java' -exec wc -l` plus the Checkstyle
FileLength/MethodLength gate above (0 violations enforce both ceilings on
main sources). Limits: main 200 lines, tests 300 lines.

- All 31 main files are at or under 200 lines. Largest: ExceptionScrubber
  200, IngestRetryService 197, AuditReadController 196.
- All 14 test files are under 300 lines. Largest: AuditQueryTest 298,
  IngestResilienceTest 272, IngestContractTest 249.
- T049 split the 299-line `AuditReadService` (the one ceiling breach) into
  `AuditReadService` 166, `AuditReadGuard` 83, `AuditReadPresenter` 65, and
  `SuperAdminGrantStore` 65. Public behavior is unchanged; the only test
  that touches the type (`ReadContractTest`) mocks it and passes.
- T049 trimmed `ExceptionScrubber` 201 to 200 (collapsed one wrapped call).
- T049 trimmed `AuditQueryTest` 311 to 298 (merged the seed setup into one
  connection block after the suppression comments).

## 6. Secret-scan reference — PASS, 0 findings

Primary evidence is `specs/021-audit-log-ledger/scans/secret-scan.txt`
(T048): gitleaks reports `no leaks found`; all matches are env
placeholders with blank fail-closed defaults. Re-sweep of every file
touched by T049 (private-key, AKIA, ghp, xox, hardcoded password/secret/
token/API-key assignment shapes): zero matches.

## 7. Regression checks run for T049 edits

`mvn -o compile` and `test-compile`: clean. Fast suite green (44/44):
ReadContractTest 11, IngestContractTest 10, RedactionServiceTest 14,
IntegrityVerifierTest 9. The `final` hardening keeps Mockito mocking
green (Mockito inline mockmaker). A stale `AppendOnlyContractTest` report
in `target/surefire-reports` (context fails with
`NoSuchBeanDefinitionException: entityManagerFactory` from
`FlywayMigrationConfig`) predates T049, involves no T049 file, and stays
out of scope for this gate; full Testcontainers suites run in CI.

## Files changed by T049

Modified: `AuditReadService.java` (split), `ExceptionScrubber.java`,
`MtlsAuthFilter.java`, `AuditListQuery.java`, `AuditQueryTest.java`,
`pom.xml`, plus `final` on LedgerClock, RedactionService,
AuditEventConsumer, AuditReadPresenter, AuditReadService,
IdempotencyService, RedactionEgressHook, RedactionIngressHook.
Created: `AuditReadGuard.java`, `AuditReadPresenter.java`,
`SuperAdminGrantStore.java`, `spotbugs-exclude.xml`, this file.
No commit was made (awaits owner approval).
