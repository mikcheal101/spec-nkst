# Kubernetes Deployment

**Feature**: `012-k8s-deployment`
**Chart**: `deploy/helm/church-platform/`
**Verification contract**: [`specs/012-k8s-deployment/contracts/deployment-verification-contract.md`](../../specs/012-k8s-deployment/contracts/deployment-verification-contract.md) (canonical owner for the 16 required promotion checks and `TBD-K8S-DEPLOY` closure)

## Overview

The church platform ships as a single Helm release containing:

| Component | Workload | Port |
|---|---|---:|
| Web (React/Vite + nginx) | Deployment | 8080 |
| api-service (Spring Boot) | Deployment | 82 (HTTP), 7075 (internal gRPC) |
| auth (Spring Boot) | Deployment | 81 |
| MySQL 8.0 | StatefulSet | 3306 |
| Redis 7 | StatefulSet | 6379 (TLS only) |

Public TLS terminates at the ingress/gateway. The API→auth credential-bearing hop requires
STRICT mTLS plus `INTERNAL_AUTH_TOKEN`. Redis accepts TLS only and requires a password from the
external secret store; plaintext Redis ports are never opened. All runtime credentials are
synced from an external secret manager by External Secrets Operator; no secret values are
stored in this repository.

## Prerequisites

- Kubernetes 1.29+ cluster with `kubectl` and Helm 3/4 access.
- Ingress/gateway controller, cert-manager, External Secrets Operator, and a Prometheus stack
  (including kube-state-metrics for data-service readiness alerts).
- A service mesh (Istio by default) or equivalent mTLS identity policy capability.
- An external object-storage bucket outside the cluster failure domain for MySQL backups.
- Versioned, immutable images for `web`, `api-service`, and `auth`, plus image digests for production.
- External secret-manager entries for every key listed under `secrets.refs`.

## Chart layout

```text
deploy/helm/church-platform/
├── Chart.yaml
├── values.yaml
├── values.schema.json
├── values-dev.yaml
├── values-staging.yaml
├── values-production.yaml
└── templates/
    ├── _helpers.tpl
    ├── namespace.yaml
    ├── serviceaccount.yaml
    ├── configmap-app.yaml
    ├── externalsecret-*.yaml
    ├── networkpolicy-*.yaml
    ├── web-*.yaml
    ├── api-service-*.yaml
    ├── auth-*.yaml
    ├── mysql-*.yaml
    ├── redis-*.yaml
    ├── ingress-*.yaml
    ├── certificate-*.yaml
    ├── peerauthentication-*.yaml
    ├── authorizationpolicy-*.yaml
    ├── pdb-workloads.yaml
    ├── servicemonitor.yaml
    └── prometheusrule-alerts.yaml
```

## Environment values

| Environment | Values file | Notes |
|---|---|---|
| dev | `values-dev.yaml` | Reduced replicas, staging issuer, short backup retention. |
| staging | `values-staging.yaml` | Production topology at reduced scale; restore drills enabled. |
| production | `values-production.yaml` | Digest-pinned images, TLS-required DB, encrypted storage, non-bypassable promotion gate. |

Only these values files differ between environments. Chart templates are never forked per
environment.

## Install and upgrade

```bash
helm upgrade --install church-platform deploy/helm/church-platform \
  --namespace church-platform --create-namespace \
  --values deploy/helm/church-platform/values-production.yaml \
  --timeout 15m
```

- Do **not** add `--atomic` when the release can run a schema migration. `--atomic` rolls a
  failed release back automatically, which re-applies the previous revision's migration Job:
  after a partially applied, non-transactional migration the old Job can re-run old Liquibase
  against the new schema, record its run row, and then let the old Deployment's gate admit old
  code. Recover a failed release by fixing forward or restoring from backup (see
  [GitOps and rollback caveat](#gitops-and-rollback-caveat)).
- The pre-rollout migration Job runs before application rollouts; a migration failure blocks
  promotion and leaves existing data untouched.
- Never hand-edit resources created by this release. Change values and re-run the release.

### Upgrade and rollback contract

```bash
# Inspect release history before an upgrade.
helm history church-platform --namespace church-platform

# Upgrade to a new immutable release. Deliberately no --atomic: see the
# migration caveat below.
helm upgrade church-platform deploy/helm/church-platform \
  --namespace church-platform \
  --values deploy/helm/church-platform/values-production.yaml \
  --timeout 15m

# Inspect a failed release before deciding anything.
helm status church-platform --namespace church-platform
helm history church-platform --namespace church-platform
kubectl get jobs --namespace church-platform -l app.kubernetes.io/component=audit-ledger-migration
kubectl logs --namespace church-platform job/<audit-migration-job> -c migrate --tail=200
kubectl logs --namespace church-platform job/<audit-migration-job> -c record-migration-run --tail=100

# Roll back only when the failed revision did not run a migration, or when the
# migration is documented as backward compatible. Never roll back across a
# failed migration (see the caveat below); fix forward or restore instead.
helm rollback church-platform <previous-revision> --namespace church-platform --wait --timeout 5m
kubectl rollout status deployment/church-platform-web --namespace church-platform
kubectl rollout status deployment/church-platform-api-service --namespace church-platform
kubectl rollout status deployment/church-platform-auth --namespace church-platform
```

Release expectations: a standard production release reaches healthy serving state in
15 minutes or less. A release whose migration failed is not rolled back automatically: fix
forward in a new revision or restore from backup. When rollback is safe, it restores the
previous version in 5 minutes or less without rebuilding images; it does not make an
already-applied non-transactional migration reversible.

### Immutable image rules

| Rule | Enforcement |
|---|---|
| Production images are pinned by digest (`@sha256:...`) | `values.schema.json` + `deploy/scripts/validate-helm-render.sh` |
| Floating tags (`latest`, empty tag) are rejected in production | render validation |
| A non-empty `images.<component>.digest` overrides `tag` | `_helpers.tpl` image helper |
| Registry credentials come from `imagePullSecrets`, never inline | values/templates |
| Image/SCA/SAST gates must pass before the digest is promotable | `deploy/scripts/validate-security.sh` + promotion gate |

Replace the placeholder production digests in `values-production.yaml` at release time.
Do not add secrets to values files; only external secret-manager references belong there.

## Secret management and rotation (FR-015, FR-017, FR-018, FR-037)

### No secrets in git, manifests, images, or output

- `values.yaml` and every `values-<env>.yaml` contain only external
  secret-manager paths under `secrets.refs`. `values.schema.json` rejects unknown
  keys under `secrets`, and the chart fails the render if a secret-shaped key
  appears under `config` or if an inline `values`/`literals` block is added.
- Workloads consume secrets only through `secretKeyRef`/`secretRef`; references
  are non-optional so a missing secret keeps the pod unready instead of starting
  with a blank credential.
- External Secrets Operator syncs each `ExternalSecret` into a Kubernetes Secret.
  `deploy/scripts/verify-secrets.sh` scans rendered manifests, `helm get`
  output, pod logs, events, client responses, telemetry (when configured), and
  the repository. It never prints a secret value; evidence records only the
  surface and match count.

### Missing or invalid Secret (fail-closed)

1. Check sync status:
   `kubectl get externalsecret -n church-platform` and
   `kubectl describe externalsecret church-auth-secrets -n church-platform`.
2. Confirm the secret store is reachable and the remote path exists; a
   `SecretSyncedError` keeps the target Secret absent or stale.
3. Do not create a manual Kubernetes Secret as a workaround. Fix the store entry
   and force a sync (`kubectl annotate externalsecret ... force-sync=$(date +%s) --overwrite`).
4. Pods that cannot resolve a required key stay in `CreateContainerConfigError`
   or fail startup; they do not serve traffic.

### Routine rotation without image rebuild

1. Update the value in the external secret manager.
2. Force sync the affected `ExternalSecret` and wait for `Ready=True`.
3. Restart the consumers that read the value as an environment variable:
   `kubectl rollout restart deployment/church-platform-api-service -n church-platform`
   and the matching `auth`/`web` Deployment.
4. Verify the new value is in use, confirm image IDs did not change (0 rebuilds),
   and record elapsed recovery time (SC-007 target: within
   `ROTATION_BUDGET_SECONDS`, default 600s).
5. Re-run `deploy/scripts/verify-secrets.sh --promotion` and retain the evidence.

### Revoked signing key or compromised credential (FR-037)

1. Treat the credential as compromised: rotate it in the external store first.
2. For the revoked JWT signing key, run the approved store rotation command
   (`ROTATE_JWT_CMD`), force-sync `church-auth-secrets`, and restart `auth`.
3. Prove the old key is rejected (`401`) and a newly issued token is accepted
   (`2xx`) before promotion. The script records both statuses and elapsed time.
4. Check audit logs for use of the old key after the revocation timestamp and
   escalate per the security incident process if any accepted request appears.
5. Scan all surfaces for plaintext exposure before, during, and after rotation;
   any match blocks promotion.

## Validation entry points

| Script | Purpose |
|---|---|
| `deploy/scripts/validate-helm-render.sh` | `helm lint`/`helm template` for every environment plus schema and digest checks. |
| `deploy/scripts/smoke-deploy.sh` | Clean-namespace install and Ready checks. |
| `deploy/scripts/verify-network-tls.sh` | Public TLS, redirect, mTLS, DB transport, and exposure negative tests. |
| `deploy/scripts/verify-secrets.sh` | ExternalSecret sync, fail-closed, rotation, and secret-scan evidence. |
| `deploy/scripts/verify-rollout.sh` | Migration gate and production-load rollout evidence (rollback timing is a documented exception; see the runbook). |
| `deploy/scripts/verify-backup-restore.sh` | RPO/RTO, encryption, and restore-access evidence. |
| `deploy/scripts/verify-redis-recovery.sh` | Cache-loss recovery evidence. |
| `deploy/scripts/verify-authz-boundaries.sh` | Authz/church-scoping negative checks. |
| `deploy/scripts/verify-availability-sli.sh` | 30-day public availability SLI evidence. |
| `deploy/scripts/verify-observability.sh` | ServiceMonitor target/auth wiring, data-service alert source, and Prometheus scrape/alert evidence. |
| `deploy/scripts/validate-security.sh` | Manifest/image/secret scanning gate. |
| `deploy/scripts/collect-promotion-evidence.sh` | Runs every owner verifier in promotion mode, writes one `<check>.result` per contract check, and builds the hash-bound (optionally HMAC-signed) `manifest.json`. |
| `deploy/scripts/verify-deployment.sh` | Verifies the evidence manifest against the release and aggregates all 16 canonical checks into a verification record. Hand-written or unbound results are rejected. |

A release is promotable only when every required check in the canonical verification contract
is `pass`. See `kubernetes-runbook.md` for operator procedures.

## Non-bypassable promotion gate (FR-034, FR-026, FR-027)

Production promotion is blocked unless all of the following are true:

1. CI protected-environment approval is recorded; the artifact being promoted is the exact
   digest that passed `validate-helm-render.sh` and `validate-security.sh`.
2. Every one of the 16 canonical check results is `pass`. Missing, skipped, stale
   (>24h), or failed results block promotion.
3. `verify-deployment.sh` is run with an explicit `--approver` and `--approval-ref`; a default
   username is not accepted in production.
4. Production image digests are real, not the all-zero placeholders. The aggregator rejects
   placeholder digests.
5. The signed verification record is retained with raw evidence for >=12 months.

The gate is enforced by CI policy/protected environment controls and by
`deploy/scripts/verify-deployment.sh`, which exits non-zero and writes
`overallResult=fail` for any missing/failed/stale check. There is no chart value or
script flag that turns a failed production gate into a pass.

## Security scan checklist (FR-015, FR-020, FR-034)

`deploy/scripts/validate-security.sh --environment production` renders the chart and checks:

| Check | Pass condition |
|---|---|
| Secret objects/material | No `kind: Secret`, private key, AWS access key, or credential literal in rendered manifests. |
| Pod hardening | No privileged container, privilege escalation, host network/PID/IPC, UID 0, or hostPath. |
| Service exposure | No NodePort/LoadBalancer Service; data services stay ClusterIP/headless. |
| Network policy | Deny-by-default NetworkPolicy present with per-workload allowances. |
| Image tags | No floating `:latest`; production digests are immutable. |
| Image scan | `trivy` (or `IMAGE_SCAN_CMD`) reports no HIGH/CRITICAL findings. |
| Repository scan | `gitleaks` working-tree scan (CI additionally enforces the history policy) reports no secret material. |

A finding fails the gate. Image scanning is recorded as not-run when no scanner is installed,
which blocks promotion until the CI scanner is available.

## Constitution evidence map

| Principle | Evidence |
|---|---|
| III (zero-trust/TLS/secrets) | `verify-network-tls.sh`, `verify-secrets.sh`, ingress/certificate/mesh/NetworkPolicy templates, production DB TLS and encrypted storage values. |
| V (operability/data platform) | `servicemonitor.yaml`, `prometheusrule-alerts.yaml`, backup/restore Job templates, `verify-availability-sli.sh`, `verify-backup-restore.sh`, `verify-redis-recovery.sh`, `kubernetes-runbook.md`. |
| VI (supply chain/gates) | `validate-helm-render.sh`, `validate-security.sh`, immutable digest rules, `verify-deployment.sh` production gate. |
| X (fail-safe config) | `validateProduction`/`validateNoInlineSecrets` helpers, `values.schema.json`, non-optional secret refs, migration gate and fix-forward recovery (no automatic rollback across a failed migration). |
| XI (threat model/negative tests) | `evidence/threat-model.md`, `verify-authz-boundaries.sh`, exact-status/zero-side-effect assertions across network, secret, rollout, backup, and Redis checks. |

Principles IV and VII remain N/A for this feature: there is no application code or UI behavior
change, so existing coverage gates and Playwright critical journeys continue to apply.

## Single entry point and no manual edits

The chart is the only supported deployment entry point. Web, api-service, auth, MySQL, and
Redis are versioned and released together; there are no per-service manifests to apply by
hand. Environment differences are expressed only through `values-<env>.yaml`.

Rules:

1. Do not `kubectl apply`/`kubectl edit` resources owned by the Helm release. The next
   upgrade will overwrite or orphan the change.
2. Do not fork the chart per environment. Add a value and make the template honor it.
3. Every change is validated with `deploy/scripts/validate-helm-render.sh` before release.
4. Production releases do not use `--atomic` when a migration can run; a failed release is
   recovered by fixing forward or restoring, never by rolling back across a failed migration.

## Migration gate behavior (FR-031)

### MySQL migration gate

`templates/mysql-migration-job.yaml` is a revision-scoped Kubernetes `Job` (not a Helm hook).
It waits for MySQL, creates any missing application databases idempotently, grants the
application user access, and runs the configured additive/idempotent statements. It records
a marker row for `{{ .Release.Revision }}` in `schema_migration_gate`.

- The `api-service` and `auth` Deployments gate their rollout on that marker: a
  `wait-for-migration` init container blocks until the current revision's row exists.
- Migration statements MUST be additive and idempotent. Destructive DDL is not permitted.
- A failed migration leaves the new pods in `Init` while the previous version keeps serving.
  Helm does not wait for a plain Job, so a release can be marked deployed while the Job is
  failed; the `migration-gate` verification check is what blocks promotion. Automatic
  rollback is worse than useless here: it can re-run the previous revision's Job against a
  partially migrated schema (see the rollback caveat below).
- The `migration-gate` verification check records the Job log, gate status, and a
  data-integrity query. Promotion is blocked if this check does not pass.

### Audit-ledger migration gate

`templates/audit-ledger-migration-job.yaml` is a regular release resource (not a Helm hook),
named `<fullname>-audit-ledger-migration-<revision>-<content-hash>`. The hash covers every
value the Job consumes, so a changed Job is a new object and cannot be mistaken for the
previous revision's immutable Job.

- Liquibase runs in the `migrate` init container with the migrator identity; the
  `record-migration-run` main container writes a `(release_key, revision, job_name,
  recorded_at)` row into `schema_migration_run` only after Liquibase exited 0.
- The ledger's `wait-for-migration` init container reads this Job through the Kubernetes API
  and admits the pod only when the Job is `Complete=True` **and** the run record for this
  release, revision and Job is at least as new as the Job's `startTime` (300s clock-skew
  allowance). The query is bounded by client read timeouts and session statement/lock-wait
  limits so a metadata lock cannot hold the init container past the gate deadline.
- No `schema_migration_gate` marker is used for the audit ledger: a bare revision key in a
  persistent external database can be inherited from another release, a previous lifecycle,
  or a backup restore. The completed Job object is the gate record, so
  `ttlSecondsAfterFinished` is deliberately not set.
- The gate waits `auditDb.migration.waitTimeoutSeconds`, which the render validator requires
  to exceed the Job's `activeDeadlineSeconds`.

### GitOps and rollback caveat

The content hash protects `helm template | kubectl apply` against silently reusing a previous
Job name, but it cannot make a migration transactional:

- A plain `kubectl apply` leaves the previous revision's completed Job in place. The gate
  targets the new name and waits for the new Job. If only template code changed and the hash
  material did not, apply fails on the immutable Job fields while the old Job stays Complete:
  investigate the failed apply, never ignore it.
- `helm rollback` (and therefore `--atomic`) restores the previous revision's Job name and
  its run record; if Helm deleted the old Job, rollback recreates it and it re-runs old
  Liquibase. If the failed revision already applied non-transactional DDL, the old
  revision's gate can also admit pods on that historical record. Do not roll back across a
  failed migration: restore from backup or fix forward, and treat the ledger schema as owned
  by the newest applied changelog.
- If the release is stuck in `failed`, inspect it before the next attempt: `helm status`,
  `helm history`, the migration Job conditions (`kubectl describe job`), and the Liquibase
  and run-recorder logs. A subsequent `helm upgrade` is the fix-forward path; use
  `--force` only after confirming the replacement resource is the intended one.

### Kubernetes API egress for the ledger gate

`networkPolicy.apiServer.cidr` is required (empty fails the render) and must name the
cluster's `kubernetes` Service ClusterIP, normally `/32`, with `port: 443`.

- Egress NetworkPolicy is evaluated as the packet leaves the pod, before Service DNAT on
  iptables-based CNIs, so the ClusterIP is the correct match. CNIs that enforce policy after
  DNAT (for example Cilium in some datapath modes) need the real API endpoint CIDR instead;
  verify with `kubectl get svc kubernetes -n default -o wide` and your CNI documentation.
- A NetworkPolicy is pod-scoped: the runtime ledger container shares this API egress with the
  gate init container. It has no API token (`automountServiceAccountToken: false`; the token
  is projected into the init container only), so it cannot authenticate. Production
  validation rejects `0.0.0.0/0`, `::/0`, and prefixes wider than /24 (IPv4) or /64 (IPv6).

### Istio init-container redirection

When a sidecar is injected, `istio-init` redirects outbound traffic before the sidecar is
running. The ledger Deployment excludes 443 (the `kubernetes` Service) and the audit DB port;
the migration Job excludes the audit DB port. Any other init-container destination (DNS when
DNS capture is enabled, other services) must be excluded the same way or it is blackholed --
review the exclusions whenever the mesh or the init containers change.

## Public edge TLS baseline (FR-009, FR-010)

`templates/ingress-web.yaml`, `templates/ingress-api.yaml`, and
`templates/certificate-public.yaml` render the public edge:

- cert-manager issues one trusted certificate for the web and API hosts, renews it at
  `certificates.public.renewBefore` (production: 720h), and rotates the private key.
- Port 80 is redirected to HTTPS (`301`/`308`) and application content is never served over
  plaintext.
- HSTS is emitted on encrypted responses with the configured `max-age`,
  `includeSubDomains`, and `preload` settings.
- The nginx server snippet pins `ssl_protocols TLSv1.2 TLSv1.3` and the approved cipher
  list; TLS 1.0/1.1/SSL and NULL/EXPORT/RC4/3DES suites are rejected. The snippet also
  returns `404` for actuator, internal management, and `/api/v1/internal/*` paths so only
  approved public routes exist on the API host.
- The ingress controller must allow server-snippet annotations. If the platform disables
  them, mirror the same `ssl_protocols`/`ssl-ciphers` values in the controller ConfigMap and
  keep `ingress.tls.denyInternalPaths` enforced by an equivalent platform rule; the
  verification script must still record the negative protocol/cipher results.

Set `ingress.gateway.enabled=true` and `ingress.gateway.className` to render Gateway API
resources (`Gateway` + `HTTPRoute`) instead of classic Ingress objects. The same hosts,
redirect, certificate reference, and approved public API prefixes apply.

## Deferred TLS obligation closure (FR-035, D1)

The canonical evidence owner and mapping for `TBD-K8S-DEPLOY`, FR-055, T134, and T136 is
[`contracts/deployment-verification-contract.md`](../../specs/012-k8s-deployment/contracts/deployment-verification-contract.md).
That contract defines the record fields and the 16 required checks; the `public-tls`,
`http-redirect`, `internal-mtls`, `dependency-connectivity`, and
`internal-surface-exposure` checks close the deferred TLS obligation through
`deploy/scripts/verify-network-tls.sh`, and `authz-boundaries` closes FR-036 through
`deploy/scripts/verify-authz-boundaries.sh`.

Do not create parallel closure records. Promotion and closure require a passing
`deployment-verification-record` produced from that contract and retained with the
release evidence (production retention: 12 months).
