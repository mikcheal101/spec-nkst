# Kubernetes Operations Runbook

**Feature**: `012-k8s-deployment`
**Canonical verification contract**: [`specs/012-k8s-deployment/contracts/deployment-verification-contract.md`](../../specs/012-k8s-deployment/contracts/deployment-verification-contract.md)
**Verification record template**: [`specs/012-k8s-deployment/evidence/deployment-verification-record.template.md`](../../specs/012-k8s-deployment/evidence/deployment-verification-record.template.md)

## Ownership and routing

| Role | Owner | Routing |
|---|---|---|
| Release manager | Platform Engineering | `routing=pagerduty-platform` |
| Application on-call | Platform Engineering | `routing=pagerduty-platform` |
| Data on-call | Data Platform | `routing=pagerduty-data` |
| Security on-call | Security | `routing=pagerduty-security` |

The chart emits `owner`, `severity`, `routing`, and `runbook_url` labels on every alert.
Platform Alertmanager routes on `routing`; do not create parallel routing rules for the same
alert names. Default runbook URL: `https://runbooks.example.org/church-platform`.

## Alert inventory

| Alert | Condition | Threshold / window | Owner / routing | First action |
|---|---|---|---|---|
| `ChurchPlatformAvailabilityBelowSLO` | `church_platform:availability:ratio30d < 0.999` | < 99.9% over rolling 30d | SRE / platform | Check synthetic probe, ingress, DNS, TLS; follow availability triage below. |
| `ChurchPlatformHighErrorRate` | 5xx ratio | > 1% over 5m (for 10m) | App / platform | Inspect ingress and app logs by correlation ID; check recent release; roll back only if the new revision ran no migration (otherwise fix forward). |
| `ChurchPlatformHighLatency` | p95 request latency | > 1s over 5m (for 10m) | App / platform | Check DB/Redis saturation, pod CPU throttling, downstream timeouts. |
| `ChurchPlatformPodRestarting` | container restarts | > 3 in 15m | App / platform | `kubectl describe pod`; check liveness/readiness and OOMKilled. |
| `ChurchPlatformRolloutStuck` | Deployment `Progressing=false` | 15m | Release / platform | `kubectl rollout status`; inspect ReplicaSet events; roll back only if the new revision ran no migration (otherwise fix forward). |
| `ChurchPlatformProbeFailure` | scrape target `up == 0` | 5m | Platform | Check ServiceMonitor target, NetworkPolicy, pod readiness. |
| `ChurchPlatformCertificateExpiring` | cert `notAfter - now` | < 14 days (336h) | Platform | Confirm cert-manager renewal; force reissue if stuck; escalate before 7 days. |
| `ChurchPlatformSecretStoreFailure` | ExternalSecret `Ready=False` | 15m | Security / platform | Check store connectivity/path; do not create a manual Secret workaround. |
| `ChurchPlatformBackupFailed` | failed backup Job | > 0 for 30m | Data / data | Check CronJob logs, object-store credentials, bucket capacity; RPO at risk. |
| `ChurchPlatformDataServiceDown` | `kube_pod_status_ready == 0` for a mysql/redis pod | 5m | Data / data | Check StatefulSet, PVC, probes; page data on-call. |

## Probe failure triage (FR-021, FR-022)

1. `kubectl get pods -n <ns> -o wide` and `kubectl describe pod <pod>`.
2. Startup probe failure: process not listening yet or dependency unavailable. Check
   `kubectl logs <pod> --previous`, datasource/Redis connectivity, and secret presence.
3. Readiness failure: pod is removed from Service endpoints; verify `Endpoints` does not
   include it. Do not route around readiness.
4. Liveness failure: process wedged or dependency hard-fail. Confirm restart count and
   `kubectl get events`; capture logs before the restart is lost.
5. A pod that cannot resolve a required secret stays in `CreateContainerConfigError` or fails
   startup; fix the ExternalSecret, never add `optional: true`.

## Rollback decisions (FR-006)

| Symptom | Decision |
|---|---|
| New revision serves 5xx or fails readiness, and no migration ran | Roll back to the previous revision. |
| Migration failed, or the failed revision already applied DDL | Do **not** roll back; fix forward (see [Migration gate failure](#migration-gate-failure-fr-031)). |
| Latency/error regression without failed probes | Roll back if the regression started with the release; otherwise mitigate and observe. |
| Certificate/secret/backup failure unrelated to app revision | Fix the platform control; do not roll back the app blindly. |
| Data migration already applied | Roll back application images only if the migration is backward compatible; otherwise fix forward or follow the data rollback plan. |

```bash
helm history church-platform -n church-platform
# Only when the failed revision did not run a migration (or it is documented
# as backward compatible):
helm rollback church-platform <previous-revision> -n church-platform --wait --timeout 5m
kubectl rollout status deployment/church-platform-web -n church-platform
deploy/scripts/verify-rollout.sh --environment production --allow-cluster-mutation --promotion
```

Rollback target: previous version serving within 5 minutes; no image rebuild. A rollback is
not migration-safe: `helm rollback` (and therefore `--atomic`) recreates the previous
revision's migration Job under a new revision and can re-run old Liquibase against a schema
the failed revision already changed. If any migration ran, fix forward instead.

## Migration gate failure (FR-031)

1. Inspect `kubectl logs job/church-platform-mysql-migration -n church-platform`.
2. Confirm the statement is additive/idempotent. Destructive DDL is not permitted.
3. Do not roll the release back across the failed migration: `helm rollback` (or an
   `--atomic` upgrade) re-applies the previous revision's Job and can re-run old Liquibase
   against a partially migrated schema. Inspect instead: `helm status church-platform
   -n church-platform`, `helm history ...`, and
   `kubectl logs job/<migration-job> -n church-platform -c migrate`. Verify row
   counts/checksums are unchanged.
4. Fix the migration in the external change and re-run the upgrade (fix forward). Do not
   delete the Job and apply SQL manually in production. Restore from backup only when the
   schema cannot be fixed forward.

## Certificate expiry (FR-011, SC-012)

- cert-manager renews at `certificates.public.renewBefore` (production: 720h). The alert fires
  when `notAfter - now < 14 days (336h)` from `certmanager_certificate_expiration_timestamp_seconds`.
- Check `kubectl get certificate church-platform-public-tls -n church-platform -o yaml` and
  `kubectl describe challenge,order -n church-platform`.
- If renewal is stuck: verify DNS-01/HTTP-01 reachability, issuer account, and rate limits.
  Force reissue only after the underlying failure is fixed.
- Record renewal evidence and the alert test-fire result in the verification record.

## Availability SLI (FR-025, SC-010, U2)

- Source of record: external synthetic probe `job="church-platform-public"`, measuring the
  public entry over a rolling 30-day window.
- Target: 99.9% monthly; recording rule `church_platform:availability:ratio30d`; alert
  `ChurchPlatformAvailabilityBelowSLO`.
- Verify with:

```bash
PROMETHEUS_URL=https://prometheus.example.org \
  deploy/scripts/verify-availability-sli.sh --environment production --promotion
```

- Do not substitute application-internal metrics for the public-entry SLI.

## Correlation-ID diagnosis (FR-024, I3)

1. Take the `X-Correlation-ID` from the client response or ingress log.
2. Query the log backend for that ID across ingress, web, api-service, and auth.
3. Query traces for the same ID; confirm the span chain reaches the failing dependency.
4. If the ID is missing, check the ingress annotation/header forwarding and the web nginx
   `proxy_set_header` config. Record the query/export in `observability-alerting` evidence.

## Promotion gate (FR-026, FR-027, SC-011)

1. Collect all 16 check results with the owner scripts (`verify-network-tls.sh`,
   `verify-secrets.sh`, `verify-rollout.sh`, `verify-availability-sli.sh`, etc.).
2. Aggregate:

```bash
deploy/scripts/verify-deployment.sh --environment production \
  --results-dir specs/012-k8s-deployment/evidence/checks \
  --record specs/012-k8s-deployment/evidence/records/production-deployment-verification-record.md \
  --approver "<operator>" --approval-ref "<change/approval reference>"
```

3. Promotion is forbidden unless `overallResult=pass`. A missing, skipped, stale (>24h), or
   failed result is a failure in a real run. Production also requires an explicit approver and
   approval reference, and rejects placeholder image digests.
4. The gate is non-bypassable: CI protected-environment approval and the aggregator exit code
   both block promotion. There is no flag that converts a failed gate to a pass.
5. Attach raw evidence and approval to the record, then retain it for >=12 months. The
   canonical contract is the only closure source for `TBD-K8S-DEPLOY` / FR-055/T134/T136.

## Alert test/dry-run evidence (FR-025)

```bash
# Rule syntax and expression check (Prometheus tooling).
promtool check rules <(helm template church-platform deploy/helm/church-platform \
  --namespace church-platform-staging --values deploy/helm/church-platform/values-staging.yaml \
  --show-only templates/prometheusrule-alerts.yaml | awk '/^  groups:/{g=1} g{print}' | sed 's/^  //')

# Data-service alert unit test: test-fires from kube-state-metrics series and
# stays quiet when the services are ready or the series is absent.
deploy/scripts/verify-observability.sh --environment staging --live \
  --prometheus-url "$PROMETHEUS_URL"

# Confirm the loaded rule set.
curl -fsS "$PROMETHEUS_URL/api/v1/rules?type=alert" | jq '.data.groups[].rules[].name'

# Optional Alertmanager test notification (routing only; no secret values).
amtool alert add ChurchPlatformAvailabilityBelowSLO severity=critical routing=pagerduty-platform
```

`verify-observability.sh` also proves the authenticated scrape path: with `--live` it
port-forwards api-service/auth, scrapes `/actuator/prometheus` with the
`METRICS_SCRAPE_TOKEN` from the synced metrics Secret, and asserts an anonymous request
returns 401. The web tier is intentionally not a scrape target.

Record the command output (or a redacted screenshot) in `observability-alerting` and, for the
certificate rule, in `public-tls`.

## Backup and restore (FR-029, FR-030, SC-008)

- **RPO**: hourly backup (`0 * * * *`), maximum backup age 3600s. A missed run consumes RPO
  margin; `ChurchPlatformBackupFailed` pages Data Platform.
- **RTO**: clean-environment restore within 7200s (2h).
- **Encryption**: object uploads use HTTPS; server-side encryption is AES-256 (SSE-S3) or
  SSE-KMS with the environment's customer-managed key. MySQL/Redis PVCs, snapshots, and
  restore artifacts use the approved encrypted storage class. Never use an unencrypted
  production volume or bucket.
- **Access and audit**: restore uses a least-privilege identity, authenticated to the object
  store and database. Restore Jobs carry `church-platform/audit-log-enabled=true` and
  `church-platform/least-privilege=true`; retain provider access logs with the drill record.
- **Drill cadence**: at least quarterly and once before the first production promotion.
  Append each drill to `specs/012-k8s-deployment/evidence/restore-drills.log` as
  `<ISO-8601-timestamp> <environment> <result> <elapsed-seconds> <evidence-path>`.
- **Evidence retention**: >=12 months for drill records, provider encryption/key-management
  configuration, backup listings, and restore verification queries.

### Restore drill procedure

1. Pick a backup object inside RPO from the external bucket.
2. Render the restore Job only for the drill (never on a normal release):

```bash
# --install: the drill namespace is destroyed after every drill, so the
# release does not exist when the next drill starts.
# --wait, deliberately no --atomic: a failed restore stays failed for
# inspection instead of being rolled back (the drill namespace is scratch).
helm upgrade --install church-platform deploy/helm/church-platform \
  --namespace church-platform-drill --create-namespace \
  --values deploy/helm/church-platform/values-production.yaml \
  --set restore.enabled=true \
  --set restore.sourceObject=s3://church-backups-prod/mysql/<path>/dump.sql.gz \
  --set restore.targetDatabase=church_api_restore \
  --wait --timeout 2h
```

3. Confirm the Job verifies at least one restored table and the row counts match the
   verification query. Record elapsed time and the evidence path. If the restore fails, read
   the Job logs; do not roll the release back. Destroy the drill namespace and rerun.
4. Destroy the drill namespace after retaining evidence.
5. Verify with:

```bash
BACKUP_BUCKET=church-backups-prod BACKUP_PREFIX=mysql \
RESTORE_RUN_CMD='<drill command>' RESTORE_AUDIT_CMD='<audit query>' \
  deploy/scripts/verify-backup-restore.sh --environment production --promotion
```

## Redis cache-loss recovery (FR-028, FR-032, SC-009)

Redis is a rebuildable cache; MySQL remains authoritative. To verify recovery:

1. Capture the authoritative member count from MySQL.
2. Flush Redis and restart the Redis pod (staging only unless explicitly approved in
   production):

```bash
kubectl exec -n church-platform statefulset/church-platform-redis -- \
  redis-cli -h 127.0.0.1 -p 6379 FLUSHALL
kubectl delete pod -n church-platform -l app.kubernetes.io/component=redis
```

3. Wait for Redis and application readiness within the recovery budget (default 600s).
4. Re-run a cache-dependent read and confirm the MySQL member count is unchanged.
5. Record elapsed time, before/after counts, and evidence:

```bash
deploy/scripts/verify-redis-recovery.sh --environment production \
  --allow-cluster-mutation --cache-probe-cmd '<cache-dependent read>' --promotion
```

A cold cache must not cause authoritative data loss or a failed release. Lazy repopulation is
acceptable; correctness comes from MySQL.

## Secret and backup incidents

- Missing/invalid secret: follow [Secret management and rotation](kubernetes.md#secret-management-and-rotation-fr-015-fr-017-fr-018-fr-037).
- Backup failure: check the CronJob logs, object-store credentials, bucket policy, and
  retention; a missed hourly backup consumes RPO margin. Escalate to Data Platform.
- Restore drill: follow the backup and restore procedure documented in kubernetes.md;
  run at least quarterly and before the first production promotion.
