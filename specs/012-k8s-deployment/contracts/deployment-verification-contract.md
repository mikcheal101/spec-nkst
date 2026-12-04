# Deployment Verification Contract

**Purpose**: Defines the required evidence for promoting a release and closing `TBD-K8S-DEPLOY` (FR-035, FR-026, FR-027).

## Verification Record

| Field | Required | Description |
|---|---:|---|
| `recordId` | yes | Unique identifier. |
| `releaseId` | yes | Chart/app/image release being verified. |
| `environment` | yes | dev/staging/production. |
| `executedAt` | yes | ISO-8601 timestamp. |
| `approver` | yes | Operator identity. |
| `overallResult` | yes | `pass` or `fail`. |
| `rollbackDecision` | yes | `not-needed`, `rolled-back`, or `deferred` with rationale. |
| `checks[]` | yes | All required checks below. |

## Required Checks

| Check | Pass criteria | Evidence |
|---|---|---|
| `public-tls` | HTTPS succeeds with trusted cert on web/API hosts; no plaintext content served. Modern TLS baseline enforced: TLS 1.2+ (TLS 1.3 preferred), TLS 1.0/1.1/SSL disabled, weak cipher suites rejected (no NULL/EXPORT/RC4/3DES). Obsolete-protocol/weak-cipher negative tests record exact rejection/failure result and zero plaintext app content. Cert expiry alert rule is sourced from certificate `notAfter`/cert-manager metrics, fires >=14 days (336 hours) before expiry, and renewal/alert-failure handling is evidenced (FR-010, FR-011, SC-012). | curl/browser output, cert details, TLS policy config/scan, negative protocol/cipher test output, alert rule config, fired/test-validated alert evidence. |
| `http-redirect` | HTTP requests redirect to HTTPS. | curl -I output. |
| `internal-mtls` | API->Auth credential-bearing call succeeds only with mTLS + expected identity; negative test rejected with exact denial/failure evidence and zero unauthorized side effects. | mesh policy test/logs. |
| `dependency-connectivity` | Web/API/Auth reach MySQL/Redis as configured; DB connections encrypted; plaintext DB connections rejected in production with exact failure result and zero unauthorized data access (FR-014). | app health, connection config, plaintext rejection test output. |
| `probe-behavior` | Startup/readiness/liveness gate/restart as specified; unready pods receive no traffic. | kubectl events, probe failures, rollout logs. |
| `secret-sourcing` | Required secrets resolved from external secret manager sync; missing secret fails closed. No secret material in manifests, images, logs, error responses, telemetry, deployment output, or client-visible state. Negative tests record exact denial/failure status and zero unauthorized side effects (FR-017, FR-020). | ExternalSecret status, secret-scan results across surfaces, startup failure evidence. |
| `secret-rotation` | Revoked signing key and any other compromised credential can be rotated via supported path; rotated values are verified in use before promotion (FR-037). Rotation causes 0 image rebuilds and 0 plaintext exposure; recovery elapsed time captured (SC-007). | rotation log, ExternalSecret sync, workload reload/restart evidence, post-rotation auth check, secret-scan evidence, elapsed time. |
| `backup-restore-readiness` | Backup exists in external object storage outside cluster failure domain within RPO; backup/restore artifacts encrypted in transit and at rest using approved object-storage/platform encryption (AES-256 or provider-managed equivalent) approved by the platform security/infrastructure owner per environment values, with key-management configuration/evidence recorded. Restore access is authenticated, least-privilege, and auditable. Restore drill meets RTO in clean environment, run at least quarterly and before first production promotion; elapsed times and retained evidence (>=12 months) captured (FR-030, SC-008). | backup listing, encryption/key-management config, restore access/audit evidence, restore log, verification query, elapsed time, evidence retention record. |
| `migration-gate` | DB schema migration runs as controlled pre-rollout/additive/idempotent step; failed migration blocks promotion without corrupting existing data (FR-031). | migration job log, rollout gate status, data integrity check. |
| `authz-boundaries` | Deployment preserves existing auth, authorization, church scoping, and data-ownership boundaries; negative tests show exact denial status/error code and zero unauthorized side effects (FR-036). | negative test report, audit log excerpts. |
| `promotion-gate` | Required quality/security gates are enforced and non-bypassable; artifact that failed required gate cannot be promoted/deployed (FR-034). | CI/policy config, gate result, approval record. |
| `storage-encryption` | Production MySQL/Redis persistent volumes, snapshots/backups, and restore artifacts are encrypted at rest using platform-approved encryption (AES-256 or provider-managed equivalent) approved by the platform security/infrastructure owner per environment values; unencrypted production storage is not accepted. Key-management configuration/evidence and storage-class/PVC/provider configuration recorded (FR-029). | storage class/PVC config, provider/encryption config, key-management evidence, verification output. |
| `availability-sli` | Public web/API availability SLI measured at public entry over rolling 30-day window using external synthetic probe/edge metrics as source of record; 99.9% monthly target alerting configured with owner/severity/routing/runbook (FR-025, SC-010). | SLI dashboard/query, alert rule, measurement window/evidence. |
| `observability-alerting` | Structured logs/metrics/traces include correlation IDs across ingress/web/api-service/auth and are queryable in configured backend; rollout/readiness diagnosis evidence captured (FR-024). Required alerts have owner, severity, routing, runbook, threshold/window, and configuration/test evidence for availability, error rate, latency, probes, cert expiry, secret-store, backup, and data-service failures (FR-025). | telemetry query/export, correlation-ID trace sample, alert rule inventory/config, test-fire/dry-run evidence. |
| `internal-surface-exposure` | Internal-only api-service surfaces are not externally reachable; ingress exposes only approved public routes (FR-008, I1). Negative checks record exact denial/failure status and zero unauthorized side effects. | ingress route review, negative curl/probe evidence. |
| `rollout-timing` | Rolling update at expected production load (200 concurrent users, 100 req/s) has 0 failed requests and meets release/rollback timing objectives with elapsed-time evidence (SC-004, SC-005). | load report, rollout logs, elapsed-time record. |

## Promotion Rule

- Promotion is forbidden unless every required check is `pass`.
- Any `fail` records failing item, evidence, and rollback decision.
- A passing production verification record is required to close `TBD-K8S-DEPLOY`.
- This contract and `specs/012-k8s-deployment/evidence/deployment-verification-record.template.md` are the canonical evidence owners for `TBD-K8S-DEPLOY` and deferred FR-055/T134/T136 closure (D1). Other docs/scripts must reference this record rather than creating parallel evidence sources.
