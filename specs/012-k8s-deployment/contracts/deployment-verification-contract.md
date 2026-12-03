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
| `public-tls` | HTTPS succeeds with trusted cert on web/API hosts; no plaintext content served. | curl/browser output, cert details. |
| `http-redirect` | HTTP requests redirect to HTTPS. | curl -I output. |
| `internal-mtls` | API->Auth credential-bearing call succeeds only with mTLS + expected identity; negative test rejected. | mesh policy test/logs. |
| `dependency-connectivity` | Web/API/Auth reach MySQL/Redis as configured; DB connections encrypted; plaintext DB rejected in prod. | app health, connection config, rejection test. |
| `probe-behavior` | Startup/readiness/liveness gate/restart as specified; unready pods receive no traffic. | kubectl events, probe failures, rollout logs. |
| `secret-sourcing` | Required secrets resolved from external secret manager sync; missing secret fails closed; no secrets in manifests/images/logs. | ExternalSecret status, scan results, startup failure evidence. |
| `backup-restore-readiness` | Backup exists in external object storage within RPO; restore drill meets RTO in clean environment. | backup listing, restore log, verification query. |

## Promotion Rule

- Promotion is forbidden unless every required check is `pass`.
- Any `fail` records failing item, evidence, and rollback decision.
- A passing production verification record is required to close `TBD-K8S-DEPLOY`.
