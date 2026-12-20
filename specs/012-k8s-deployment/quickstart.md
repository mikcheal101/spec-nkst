# Quickstart: Production Kubernetes Deployment Validation

**Feature**: `012-k8s-deployment` | **Date**: 2026-12-03

This guide validates the implemented Helm release and verification gates. All commands use the
real chart paths, workload names, scripts, and evidence locations.

- Chart: `deploy/helm/church-platform/`
- Values: `values-dev.yaml`, `values-staging.yaml`, `values-production.yaml`
- Verification contract: `specs/012-k8s-deployment/contracts/deployment-verification-contract.md`
- Evidence: `specs/012-k8s-deployment/evidence/`
- Release record: `specs/012-k8s-deployment/evidence/records/<env>-deployment-verification-record.md`

Release names below assume `church-platform`. Namespace defaults are
`church-platform-dev`, `church-platform-staging`, and `church-platform` (production).

## Prerequisites

- Kubernetes 1.29+ with `kubectl` and Helm 3/4.
- Ingress/gateway controller, cert-manager, External Secrets Operator, and Prometheus Operator.
- Istio (or equivalent) for STRICT mTLS identity policy.
- External object-storage bucket outside the cluster failure domain.
- Immutable images for `web`, `api-service`, and `auth`; production digests pinned.
- External secret-manager entries for every key under `secrets.refs`.
- No secrets in values files or git.

## 1. Preflight (FR-002, FR-003, FR-007, FR-015, FR-034)

```bash
deploy/scripts/validate-helm-render.sh
deploy/scripts/validate-security.sh --environment staging
```

`validate-helm-render.sh` runs `helm lint --strict` and `helm template` for dev/staging/
production, checks the canonical 16-check set, production digests/DB TLS/cert-expiry config,
and the required workload/network/policy/observability kinds. `validate-security.sh` scans
rendered manifests and images for secret material, privileged containers, and weak defaults.

**Expected**: Both gates exit 0. Any failure blocks promotion.

## 2. Deploy or upgrade (FR-001-FR-006)

```bash
helm upgrade --install church-platform deploy/helm/church-platform \
  --namespace church-platform --create-namespace \
  --values deploy/helm/church-platform/values-production.yaml \
  --timeout 15m

kubectl rollout status deployment/church-platform-web -n church-platform
kubectl rollout status deployment/church-platform-api-service -n church-platform
kubectl rollout status deployment/church-platform-auth -n church-platform
kubectl rollout status statefulset/church-platform-mysql -n church-platform
kubectl rollout status statefulset/church-platform-redis -n church-platform
deploy/scripts/smoke-deploy.sh --environment production
```

**Expected**: All workloads Ready; no manual per-service manifests; release healthy within
15 minutes; `smoke-deploy.sh` records elapsed time and ClusterIP-only data services.

## 3. Public TLS, redirect, HSTS, and baseline (FR-008-FR-011, SC-001, SC-012)

```bash
deploy/scripts/verify-network-tls.sh --environment production --promotion
```

The script checks the trusted certificate, HTTP→HTTPS redirect, HSTS, exact TLS 1.0/1.1/SSL
and NULL/EXPORT/RC4/3DES rejection, certificate `renewBefore`/validity ≥14 days, and the
certificate-expiry alert. For a manual spot check:

```bash
curl -sSI http://$WEB_HOST
openssl s_client -connect $WEB_HOST:443 -servername $WEB_HOST -tls1_1 </dev/null
```

**Expected**: HTTP returns `301`/`308` to HTTPS; HTTPS presents a trusted cert with HSTS;
obsolete protocol/weak-cipher handshakes fail with the exact client error and no plaintext
content; `ChurchPlatformCertificateExpiring` uses
`certmanager_certificate_expiration_timestamp_seconds` and fires at ≥336h/14 days.

## 4. Internal mTLS, network isolation, and authz boundaries (FR-012-FR-014, FR-036, SC-002)

```bash
# Allow temporary in-cluster negative probe pods.
deploy/scripts/verify-network-tls.sh --environment production --allow-cluster-probes --promotion

# Cross-church IDOR / privilege escalation / internal-surface negative checks.
CHURCH_A_TOKEN=... CROSS_CHURCH_PATH=/api/v1/members/<church-b-id> \
NON_ADMIN_TOKEN=... CROSS_CHURCH_STATE_CMD='<row hash>' \
RBAC_STATE_CMD='<role hash>' \
  deploy/scripts/verify-authz-boundaries.sh --environment production --allow-cluster-probes --promotion
```

**Expected**: API→auth succeeds only with STRICT mTLS plus the expected identity and
`INTERNAL_AUTH_TOKEN`; a non-mesh caller is rejected with exact status and no token issued.
MySQL/Redis/auth are ClusterIP-only; plaintext MySQL is rejected with `ERROR 3159` (or the
exact TLS-required error) and zero rows read. Cross-church access returns `403`/`404` with the
target row unchanged; internal paths return `404` with no scope/credential data.

## 5. Secret sourcing, rotation, and scan evidence (FR-015-FR-020, FR-037, SC-003, SC-007)

```bash
deploy/scripts/verify-secrets.sh --environment production --promotion

# Revoked signing key / compromised credential rotation.
OLD_TOKEN=... NEW_TOKEN=... AUTH_PROBE_URL=https://$API_HOST/api/v1/me \
ROTATE_JWT_CMD='<store rotation command>' \
  deploy/scripts/verify-secrets.sh --environment production --promotion
```

**Expected**: ExternalSecrets `Ready=True`; missing required keys fail closed; no secret values
in rendered manifests, `helm get` output, images, logs, events, telemetry, client responses,
or deployment output; rotation takes 0 image rebuilds and recovery is within 600s; a revoked
key is rejected with `401`, new values work, and elapsed time is recorded.

## 6. Probes, migration gate, rollout, and load (FR-021-FR-023, FR-031, SC-004-SC-006)

```bash
deploy/scripts/verify-rollout.sh --environment production --promotion

# Full negative/load run in staging or an approved production window.
LOAD_COMMAND='<k6/hey 200 users, 100 req/s>' \
  deploy/scripts/verify-rollout.sh --environment production \
  --allow-cluster-mutation --promotion
```

**Expected**: Startup/readiness/liveness configured for every app workload; unready pods
receive no traffic; the revision-scoped migration Job (`church-platform-mysql-migration`)
commits the `schema_migration_gate` marker that the api-service/auth `wait-for-migration`
init containers require; a failed migration leaves the new pods in `Init` and blocks
promotion; a bad release is rejected without `--atomic` rollback - the release stays failed
while the previous revision keeps serving, and it is fixed forward; a
rolling update at 200 concurrent users / 100 req/s has 0 failed requests; release ≤15m,
rollback ≤5m, with elapsed evidence.

## 7. Backup, restore, and storage encryption (FR-028-FR-030, SC-008, SC-009)

```bash
BACKUP_BUCKET=church-backups-prod BACKUP_PREFIX=mysql \
RESTORE_RUN_CMD='<clean-namespace restore drill>' \
RESTORE_ACCESS_CMD='<least-privilege check>' RESTORE_AUDIT_CMD='<audit query>' \
  deploy/scripts/verify-backup-restore.sh --environment production --promotion

deploy/scripts/verify-redis-recovery.sh --environment production \
  --allow-cluster-mutation --cache-probe-cmd '<cache-dependent read>' --promotion
```

**Expected**: Hourly encrypted backup exists within RPO ≤1h; restore drill meets RTO ≤2h in a
clean environment; backup/restore artifacts and MySQL/Redis PVCs/snapshots use AES-256 or
provider-managed-equivalent encryption with key management recorded; restore access is
authenticated, least-privilege, and auditable; drills run quarterly and before first
production promotion with ≥12-month evidence retention. Redis loss causes no authoritative
data loss and recovers within 10 minutes with elapsed evidence.

## 8. Observability, SLI, alerts, and verification record (FR-024-FR-027, FR-034, FR-035, SC-010-SC-012)

```bash
PROMETHEUS_URL=https://prometheus.example.org \
  deploy/scripts/verify-availability-sli.sh --environment production --promotion

PROMETHEUS_URL=https://prometheus.example.org \
  deploy/scripts/verify-observability.sh --environment production --live --promotion

# Run every owner verifier in promotion mode and build signed evidence.
PROMOTION_MANIFEST_KEY='<key>' \
  deploy/scripts/collect-promotion-evidence.sh --environment production \
  --namespace church-platform --release church-platform --allow-cluster-mutation

PROMOTION_MANIFEST_KEY='<key>' \
  deploy/scripts/verify-deployment.sh --environment production \
  --namespace church-platform \
  --results-dir specs/012-k8s-deployment/evidence/checks \
  --record specs/012-k8s-deployment/evidence/records/production-deployment-verification-record.md \
  --approver "<operator>" --approval-ref "<change-ref>"
```

Check correlation IDs across ingress → web → api-service → auth in logs/traces. Confirm every
alert in `deploy/helm/church-platform/templates/prometheusrule-alerts.yaml` has owner,
severity, routing, runbook URL, threshold/window, and test/dry-run evidence (see
`docs/deployment/kubernetes-runbook.md`).

**Expected**: 30-day public availability ≥99.9% from the external synthetic probe; the SLI
alert is loaded; correlation-ID queries join all tiers; all 16 contract checks are `pass`;
`overallResult=pass` is required before promotion. Closure of `TBD-K8S-DEPLOY` /
FR-055/T134/T136 follows the canonical contract only.

## Rollback

Roll back only when the failed revision ran no migration, or the migration is documented as
backward compatible. The chart renders the migration Job on every revision, so `helm rollback`
recreates the previous revision's Job and can re-run old Liquibase against a schema the failed
revision already changed. If any migration ran, fix forward instead.

```bash
helm history church-platform --namespace church-platform
# Only when the failed revision ran no migration, or the migration is documented backward compatible:
helm rollback church-platform <previous-revision> --namespace church-platform --wait --timeout 5m
kubectl rollout status deployment/church-platform-web --namespace church-platform
# Collects post-restore promotion evidence; it no longer performs a rollback drill.
deploy/scripts/verify-rollout.sh --environment production --allow-cluster-mutation --promotion
```

**Expected**: Previous known-good version serving within 5 minutes; no image rebuild. Rollback
is NOT migration-safe: it recreates the previous revision's migration Job and can re-run old
Liquibase against a schema the failed revision already changed; if any migration ran, fix
forward instead.
