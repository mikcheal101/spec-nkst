# Deployment Verification Record

**Canonical contract**: [`../contracts/deployment-verification-contract.md`](../contracts/deployment-verification-contract.md) (D1)
**Purpose**: Promote a release and close `TBD-K8S-DEPLOY` / deferred FR-055/T134/T136.

A release is promotable only when every required check is `pass`. `pending`, `skipped`, or
missing checks block promotion. Do not edit a historical record; create a new one per release.

## Record header

| Field | Value |
|---|---|
| `recordId` | `<environment>-<UTC timestamp>` |
| `releaseId` | `<chart version / app version / image digests>` |
| `environment` | `dev` / `staging` / `production` |
| `executedAt` | `<ISO-8601 UTC>` |
| `approver` | `<operator identity>` |
| `overallResult` | `pass` / `fail` |
| `rollbackDecision` | `not-needed` / `rolled-back` / `deferred: <rationale>` |
| `evidenceManifest` | `<path to checks/manifest.json>` |
| `evidenceSigned` | `true` / `false` (production requires `true`) |
| `helmRevision` | `<deployed Helm revision>` |
| `kubeContext` | `<kube context of the verified cluster>` |
| `clusterUid` | `<cluster identifier>` |
| `evidenceLocation` | `<retained evidence path/URL>` |

Evidence is produced only by `deploy/scripts/collect-promotion-evidence.sh`, which writes one
`<check>.result` per contract check plus a hash-bound (and, with `PROMOTION_MANIFEST_KEY`,
HMAC-signed) `manifest.json`. Hand-written or copied results are rejected by
`deploy/scripts/verify-deployment.sh`.

## Required checks

| # | Check | Result | Evidence (command/output/artifact) | Owner | Executed at |
|---:|---|---|---|---|---|
| 1 | `public-tls` | `pending` | Trusted cert, TLS 1.2+, HSTS, TLS 1.0/1.1/SSL and NULL/EXPORT/RC4/3DES rejected; cert expiry alert test. `deploy/scripts/verify-network-tls.sh` output. | Platform Engineering | |
| 2 | `http-redirect` | `pending` | `curl -I http://<host>` shows 301/308 to HTTPS, no plaintext content. | Platform Engineering | |
| 3 | `internal-mtls` | `pending` | API→auth call succeeds only with mTLS + expected identity; non-mesh caller rejected with exact status and no token issued. | Platform Engineering | |
| 4 | `dependency-connectivity` | `pending` | Web/API/auth reach MySQL/Redis; DB encrypted; plaintext DB connection rejected with exact error and zero rows read. | Platform Engineering | |
| 5 | `probe-behavior` | `pending` | Startup/readiness/liveness gate and restart behavior; unready pods receive no traffic. | Platform Engineering | |
| 6 | `secret-sourcing` | `pending` | ExternalSecret sync `Ready=True`; missing secret fails closed; scans show 0 secret values on manifests/images/logs/telemetry/responses/output. | Security + Platform | |
| 7 | `secret-rotation` | `pending` | Revoked signing key/compromised credential rotated; old key rejected, new values in use; 0 image rebuilds; elapsed recovery captured. | Security + Platform | |
| 8 | `backup-restore-readiness` | `pending` | Off-cluster encrypted backup within RPO; authenticated/auditable restore; clean-environment drill within RTO; >=12-month retention. | Data Platform | |
| 9 | `migration-gate` | `pending` | Pre-rollout additive/idempotent migration; failed migration blocks promotion and leaves data unchanged. | Data Platform | |
| 10 | `authz-boundaries` | `pending` | Cross-church IDOR, privilege escalation, internal surface, and out-of-scope service denial with exact status and zero side effects. `deploy/scripts/verify-authz-boundaries.sh`. | Security | |
| 11 | `promotion-gate` | `pending` | CI/policy gates non-bypassable; failed artifact cannot be promoted; approval record attached. | Release Manager | |
| 12 | `storage-encryption` | `pending` | MySQL/Redis PVCs, snapshots/backups, and restore artifacts encrypted at rest with approved key management. | Data Platform | |
| 13 | `availability-sli` | `pending` | External synthetic probe 30-day availability >= 99.9%; alert loaded with owner/severity/routing/runbook. `deploy/scripts/verify-availability-sli.sh`. | SRE | |
| 14 | `observability-alerting` | `pending` | Correlation IDs join ingress→web→api-service→auth in logs/traces; alert inventory covers availability/error/latency/probes/cert/secret/backup/data services with test/dry-run evidence. | SRE | |
| 15 | `internal-surface-exposure` | `pending` | Only approved public routes exposed; actuator/internal/admin paths return 404 with no body data. | Security | |
| 16 | `rollout-timing` | `pending` | Rolling update at 200 concurrent users/100 req/s has 0 failed requests; release/rollback timing meets objectives. `deploy/scripts/verify-rollout.sh`. | SRE | |

## Promotion rule

- All 16 results must be `pass`. Any `fail` records the failing item, evidence, and rollback
  decision; promotion is blocked.
- A `pass` requires attached raw evidence (command output, exported query, screenshot, or
  artifact URL), not just a checkbox.
- Retain the completed record and raw evidence for the production retention period
  (>=12 months). The canonical contract and this template are the only closure sources for
  `TBD-K8S-DEPLOY` / FR-055/T134/T136.
