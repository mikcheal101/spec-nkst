# Quickstart: Production Kubernetes Deployment Validation

**Feature**: `012-k8s-deployment` | **Date**: 2026-12-03

This guide validates the planned deployment design. It is not a full implementation. Commands are illustrative; exact chart paths/values are finalized in `/speckit.tasks`.

## Prerequisites

- Kubernetes cluster (staging or production-like) with kubectl/helm access.
- Ingress/gateway controller and cert-manager installed.
- Service mesh or equivalent mTLS identity capability installed.
- External Secrets Operator (or equivalent) connected to an external secret manager.
- External object storage bucket outside the cluster failure domain for MySQL backups.
- Versioned, immutable images for `web`, `api-service`, and `auth` pushed to registry.
- Environment values file prepared (no secrets in git).

## 1. Preflight (FR-007, FR-015, FR-034)

```bash
# Example checks - adapt to chart location/names during implementation
helm lint deploy/helm/church-platform
helm template church-platform deploy/helm/church-platform -f deploy/helm/church-platform/values-staging.yaml >/tmp/rendered.yaml
# Secret scan rendered manifests/images per CI policy (0 real secrets)
# Confirm required quality/security gates passed for the image digests
```

**Expected**: Lint/template succeeds; scans find 0 real secrets; required gates are green.

## 2. Deploy / Upgrade (FR-001-FR-006)

```bash
helm upgrade --install church-platform deploy/helm/church-platform \
  -n church-platform --create-namespace \
  -f deploy/helm/church-platform/values-staging.yaml \
  --atomic --timeout 15m
kubectl get pods -n church-platform
kubectl rollout status deploy/web -n church-platform
kubectl rollout status deploy/api-service -n church-platform
kubectl rollout status deploy/auth -n church-platform
kubectl rollout status statefulset/mysql -n church-platform
kubectl rollout status statefulset/redis -n church-platform
```

**Expected**: All workloads become Ready; rollout completes within 15 minutes; no manual per-service edits.

## 3. Public TLS and redirect (FR-008-FR-011, FR-010, SC-001, SC-012)

```bash
curl -I http://$WEB_HOST
curl -I http://$API_HOST
curl -vk https://$WEB_HOST
curl -vk https://$API_HOST
# Verify TLS policy: TLS 1.2+ allowed, TLS 1.0/1.1/SSL and weak ciphers rejected.
# Verify cert-expiry alert rule fires >=14 days (336h) before notAfter (SC-012).
```

**Expected**: HTTP redirects to HTTPS; HTTPS presents trusted cert; HSTS present; TLS 1.2+ only (TLS 1.3 preferred), obsolete protocols/weak ciphers rejected with exact failure evidence and zero plaintext app content; cert-expiry alert sourced from cert `notAfter`/cert-manager metrics fires >=14 days (336h) before expiry with retained evidence.

## 4. Internal mTLS and network isolation (FR-012-FR-014, SC-002)

```bash
# Positive: API->Auth credential-bearing path works through normal app flow.
# Negative: run an unauthenticated/non-mesh identity call from a test pod; it MUST be rejected.
# Negative: attempt plaintext DB connection in production-like env; it MUST be rejected.
# Confirm mysql/redis are ClusterIP only and not reachable from outside cluster.
# Confirm internal-only api-service surfaces are not exposed via ingress/public routes.
kubectl get svc -n church-platform
```

**Expected**: Internal credential hop succeeds only with TLS + expected service identity; plaintext DB attempts are rejected with exact failure evidence and zero unauthorized data access; direct external access to MySQL/Redis/internal auth surfaces and internal-only api-service surfaces is refused with exact denial/failure evidence and zero unauthorized side effects.

## 5. Secret sourcing and fail-closed behavior (FR-015-FR-020, FR-037, SC-003, SC-007)

```bash
kubectl get externalsecret -n church-platform
kubectl describe externalsecret <name> -n church-platform
# Rotate one secret in external manager, wait for sync, confirm workload recovers without image rebuild.
# Remove/blank a required secret in a test environment: affected workload must fail startup and remain unready.
# Rotate the previously revoked signing key and any compromised credential; verify rotated values are in use before promotion.
# Scan manifests/images/logs/telemetry/deployment output for secret material before, during, and after rotation.
```

**Expected**: ExternalSecrets synced; no secret values in manifests, images, logs, error responses, telemetry, deployment output, or client-visible state (scan evidence retained); rotation recovers without rebuild and with 0 plaintext exposure; missing required secret fails closed with exact failure evidence and zero unauthorized side effects; revoked/compromised credentials are rotated and verified in use before promotion with elapsed-time evidence.

## 6. Probes and rollout safety (FR-021-FR-023, FR-005, FR-031, SC-005, SC-006)

```bash
# Break DB/cache dependency in a controlled staging test; readiness must fail and traffic must stop.
# Deploy a bad image/tag in staging; --atomic/health gate must fail and preserve previous version.
# Run a normal rolling update at expected production load (200 concurrent users, 100 req/s); observe 0 failed requests.
# Verify DB migration job/order: additive/idempotent migration runs before dependent rollout; failed migration blocks promotion without corrupting existing data.
# Capture elapsed time for release and rollback (SC-004) and load-test evidence (SC-005).
helm history church-platform -n church-platform
```

**Expected**: Not-ready pods receive 0 traffic; wedged pod restarted by liveness; failed rollout leaves previous version serving; normal rolling update at 200 concurrent users / 100 req/s causes 0 failed requests; migration gate prevents bad schema promotion; release <=15m and rollback <=5m with elapsed-time evidence.

## 7. Backup, restore, and storage encryption (FR-028-FR-032, FR-029, FR-030, SC-008, SC-009)

```bash
# Verify scheduled backup artifact exists in external object storage and is within RPO (<=1h).
# Run restore drill into clean environment/namespace; verify app health and data integrity; capture elapsed time.
# Verify backup/restore artifacts are encrypted, key management is recorded, and restore access is authenticated/least-privilege/auditable.
# Verify production MySQL/Redis persistent volumes/storage class/snapshots are encrypted at rest.
# Flush Redis / delete cache pods; verify app serves and rebuilds cache from MySQL; capture elapsed time.
```

**Expected**: Backup encrypted and off-cluster; restore access authenticated/least-privilege/auditable; restore drill run quarterly and before first production promotion with RTO <=2h, RPO <=1h, elapsed-time evidence, and retained artifacts >=12 months. Production persistent storage/snapshots/backups and restore artifacts are encrypted at rest (and in transit for object storage) using platform-approved AES-256 or provider-managed equivalent encryption approved by the platform security/infrastructure owner per environment values, with key-management configuration/evidence recorded. Redis loss causes no authoritative data loss and recovery <=10m with elapsed-time evidence.

## 8. Deployment Verification Record (FR-024, FR-025, FR-026, FR-027, FR-034, FR-035, SC-010, SC-012)

Complete the record defined in `contracts/deployment-verification-contract.md` (canonical owner for the full 16-check verification set and for `TBD-K8S-DEPLOY` / deferred FR-055/T134/T136 closure evidence). Capture evidence links for every required contract check.

**Expected**: All required checks pass before promotion; failed-gate artifacts cannot be manually promoted. Closure follows the canonical contract.

## Rollback

```bash
helm rollback church-platform <previous-revision> -n church-platform
kubectl rollout status deploy/web -n church-platform
kubectl rollout status deploy/api-service -n church-platform
kubectl rollout status deploy/auth -n church-platform
```

**Expected**: Previous known-good version restored within 5 minutes; no image rebuild; no already-applied DB migration rerun.
