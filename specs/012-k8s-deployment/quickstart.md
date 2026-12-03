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
helm template church-platform deploy/helm/church-platform -f deploy/helm/values-staging.yaml >/tmp/rendered.yaml
# Secret scan rendered manifests/images per CI policy (0 real secrets)
# Confirm required quality/security gates passed for the image digests
```

**Expected**: Lint/template succeeds; scans find 0 real secrets; required gates are green.

## 2. Deploy / Upgrade (FR-001-FR-006)

```bash
helm upgrade --install church-platform deploy/helm/church-platform   -n church-platform --create-namespace   -f deploy/helm/values-staging.yaml   --atomic --timeout 15m
kubectl get pods -n church-platform
kubectl rollout status deploy/web -n church-platform
kubectl rollout status deploy/api-service -n church-platform
kubectl rollout status deploy/auth -n church-platform
kubectl rollout status statefulset/mysql -n church-platform
kubectl rollout status statefulset/redis -n church-platform
```

**Expected**: All workloads become Ready; rollout completes within 15 minutes; no manual per-service edits.

## 3. Public TLS and redirect (FR-008-FR-011, SC-001)

```bash
curl -I http://$WEB_HOST
curl -I http://$API_HOST
curl -vk https://$WEB_HOST
curl -vk https://$API_HOST
```

**Expected**: HTTP returns redirect to HTTPS; HTTPS presents trusted cert; HSTS present; no plaintext app content.

## 4. Internal mTLS and network isolation (FR-012-FR-014, SC-002)

```bash
# Positive: API->Auth credential-bearing path works through normal app flow.
# Negative: run an unauthenticated/non-mesh identity call from a test pod; it MUST be rejected.
# Confirm mysql/redis are ClusterIP only and not reachable from outside cluster.
kubectl get svc -n church-platform
```

**Expected**: Internal credential hop succeeds only with TLS + expected service identity; direct external access to MySQL/Redis/internal auth surfaces is refused.

## 5. Secret sourcing and fail-closed behavior (FR-015-FR-020, SC-003, SC-007)

```bash
kubectl get externalsecret -n church-platform
kubectl describe externalsecret <name> -n church-platform
# Rotate one secret in external manager, wait for sync, confirm workload recovers without image rebuild.
# Remove/blank a required secret in a test environment: affected workload must fail startup and remain unready.
```

**Expected**: ExternalSecrets synced; no secret values in manifests/images/logs; rotation recovers without rebuild; missing required secret fails closed.

## 6. Probes and rollout safety (FR-021-FR-023, FR-005, SC-005, SC-006)

```bash
# Break DB/cache dependency in a controlled staging test; readiness must fail and traffic must stop.
# Deploy a bad image/tag in staging; --atomic/health gate must fail and preserve previous version.
helm history church-platform -n church-platform
```

**Expected**: Not-ready pods receive 0 traffic; wedged pod restarted by liveness; failed rollout leaves previous version serving.

## 7. Backup and restore (FR-028-FR-032, SC-008, SC-009)

```bash
# Verify scheduled backup artifact exists in external object storage and is within RPO (<=1h).
# Run restore drill into clean environment/namespace; verify app health and data integrity.
# Flush Redis / delete cache pods; verify app serves and rebuilds cache from MySQL.
```

**Expected**: Backup encrypted and off-cluster; restore meets RTO <=2h and RPO <=1h; Redis loss causes no authoritative data loss and recovery <=10m.

## 8. Deployment Verification Record (FR-026, FR-027, FR-035)

Complete the record defined in `contracts/deployment-verification-contract.md`. Include evidence links for all required checks.

**Expected**: All checks pass before promotion. A passing production record closes `TBD-K8S-DEPLOY` and provides evidence for FR-055/T134/T136 closure.

## Rollback

```bash
helm rollback church-platform <previous-revision> -n church-platform
kubectl rollout status deploy/web -n church-platform
kubectl rollout status deploy/api-service -n church-platform
kubectl rollout status deploy/auth -n church-platform
```

**Expected**: Previous known-good version restored within 5 minutes; no image rebuild; no already-applied DB migration rerun.
