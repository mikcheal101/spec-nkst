# Implementation Plan: Production Kubernetes Deployment

**Branch**: `012-k8s-deployment` | **Date**: 2026-12-03 | **Spec**: [spec.md](./spec.md)
**Input**: Feature specification from `/specs/012-k8s-deployment/spec.md`

## Summary

Deliver a single Helm-based Kubernetes deployment package for the web, API tier (api-service + auth), MySQL, and Redis. The design terminates public TLS at ingress/gateway, enforces mTLS + dedicated identity for the API→Auth credential-bearing hop, sources all runtime secrets from an external secret manager synced by an operator, and gates promotion on explicit deployment verification evidence. Closure of deferred FR-055/T134/T136 is tracked in `contracts/deployment-verification-contract.md` (canonical owner).

## Technical Context

**Language/Version**: YAML (Kubernetes manifests, Helm chart/templates, values schema), Bash (verification/runbook scripts); existing app images remain Java 21/Spring Boot 4 services and React/Vite web app built by current Dockerfiles.
**Primary Dependencies**: Kubernetes 1.29+ (target cluster), Helm 3, ingress/gateway controller, cert-manager, service mesh or equivalent mTLS identity policy (default design: mesh with STRICT mTLS), External Secrets Operator (or equivalent sync operator), Prometheus/Grafana/alerting stack, object storage for backups.
**Storage**: MySQL 8.0 StatefulSet with PVC as authoritative system of record; Redis 7 StatefulSet with PVC as rebuildable cache; MySQL backups in external object storage outside cluster failure domain.
**Testing**: `helm lint`, `helm template`, kubeconform/schema validation, manifest unit tests (helm-unittest or equivalent), secret/image scanning in CI, integration smoke tests against staging cluster, rollout/rollback drills, backup/restore drill, TLS/mTLS negative tests, and Deployment Verification Record evidence. Full cross-stack E2E and coverage-matrix gates run at release gate per constitution.
**Target Platform**: Kubernetes cluster (single cluster/region first release), Linux containers, public HTTPS ingress/gateway.
**Project Type**: Infrastructure/deployment (Helm chart + Kubernetes manifests + runbooks/contracts) within existing monorepo.
**Performance Goals**: Standard production release to healthy serving state <= 15 minutes; rollback <= 5 minutes; rolling update at expected production load (defined as 200 concurrent users, 100 req/s) with 0 failed user requests; app recovery after cache loss <= 10 minutes.
**Constraints**: 99.9% monthly availability at public entry; RPO <= 1h, RTO <= 2h; cert expiry alerts >= 14 days before expiry; no real secrets in git/manifests/images/logs; no direct public exposure of MySQL/Redis/internal auth surfaces; production images immutable (no floating tags).
**Scale/Scope**: First release covers web, api-service, auth, MySQL, Redis in one cluster/region. Out of scope: announcement, Kafka, Elasticsearch, mobile app, CI/CD implementation, multi-region DR.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Principle | Status | Gate / Notes |
|---|---|---|
| I. Architecture Boundaries & Stack Integrity | PASS | Deployment artifacts live in infra/deploy paths; no change to React/Spring Boot stack boundaries. Chart packages services but does not move domain logic across boundaries. |
| II. Contract-First Evolution & Backward Compatibility | PASS | No breaking API/event/schema change. DB migrations remain additive/idempotent and run as controlled pre-rollout step (FR-031). Any config/secret contract changes documented in contracts/. |
| III. Zero-Trust Security, Credential Lifecycle & RBAC | PASS | TLS at public edge (FR-009-011) with modern TLS baseline (TLS 1.2+, TLS 1.3 preferred; TLS 1.0/1.1/SSL disabled; weak ciphers rejected) and obsolete/weak rejection evidence (FR-010), cert renewal/alert-failure handling with >=14-day/336h notAfter alert evidence (FR-011, SC-012), mTLS + dedicated identity for API→Auth (FR-012), deny-by-default internal traffic (FR-013), encrypted DB connections with plaintext rejection negative evidence (FR-014). Secrets from external secret manager, fail-closed on missing secrets (FR-015-018), rotation with no-plaintext-exposure scan evidence (FR-017, FR-020). Least-privilege workload identities (FR-019). Production persistent data/snapshots/backups encrypted at rest (FR-029). Non-bypassable promotion gates for required quality/security checks (FR-034). Deployed TLS verification and closure evidence for deferred FR-055/T134/T136 are owned by `contracts/deployment-verification-contract.md` (FR-035). |
| IV. Comprehensive Test Execution & 95% Coverage | N/A (no app code/UI change) | This feature introduces no application code or UI behavior change; existing release coverage gates and Playwright critical journeys remain applicable and are not redefined here. |
| V. Observability, Operability, Data Platform & Attack Surface | PASS | Structured logs/metrics/traces with correlation IDs across ingress/web/api-service/auth, queryable in configured observability backend with rollout/readiness diagnosis evidence (FR-024). MySQL authoritative, Redis non-authoritative (FR-028). Private bind/ClusterIP for data/admin surfaces (FR-008). Least-privilege, no ad-hoc prod data access. Alerts for availability/error/latency/probes/cert/secret/backup/data services with owner/severity/routing/runbook/threshold and test/dry-run evidence (FR-025); availability SLI 30-day window at public entry (SC-010). |
| VI. Supply Chain Security, Enforceable Vulnerability Gates & Linting | PASS | Immutable versioned images; image/SCA/SAST/Wiz gates required before promotion (FR-034). Secret scanning covers YAML/manifests/scripts. No floating tags in production. Dependency pinning in chart/images. |
| VII. Scoped Web UX/QA Automation & Negative Security Tests | N/A (no UI behavior change) | This feature introduces no UI behavior change; existing Playwright critical journeys and scoped web UX/QA gates remain applicable. Deployment verification includes public HTTPS access and negative security paths where relevant. |
| VIII. Cache-Safe Authorization, Multi-Tenant IDOR Defense & Query-Level Scoping | PASS | No authz logic change. Deployment must preserve existing auth/RBAC/church scoping boundaries (FR-036). Verification includes negative tests for unauthorized/internal surface access. |
| IX. Transactional Consistency & Domain Validation | PASS | DB migrations controlled, additive/idempotent, pre-rollout; failed migration blocks promotion (FR-031). No event publishing behavior change. |
| X. Fail-Safe Configuration, Tooling & Test Integrity | PASS | Missing/blank secrets fail closed (FR-018). Render/lint checks fail on bad config. No `git add .` automation; scripts use safe temp files. No host-wide public binding for private services; ingress/gateway is the only public entry. |
| XI. Adversarial Threat Modeling & Zero-Vulnerability Engineering | PASS | Threat model required in tasks/PR: IDOR/cross-tenant preserved, privilege escalation unchanged, mTLS/token bypass, secret leakage, exposed ports, cert expiry, migration/rollout race. Negative tests must assert exact denial/failure status or error code and zero unauthorized side effects; evidence recorded in verification artifacts. |

**Pre-Phase 0 Gate Result**: PASS — no unjustified violations. Complexity Tracking remains empty.

## Project Structure

### Documentation (this feature)

```text
specs/012-k8s-deployment/
├── plan.md
├── research.md
├── data-model.md
├── quickstart.md
├── contracts/
│   ├── helm-values-contract.yaml
│   ├── deployment-verification-contract.md
│   └── network-policy-contract.md
├── checklists/
│   └── requirements.md
└── tasks.md             # created by /speckit.tasks
```

### Source Code (repository root)

```text
deploy/
├── helm/
│   └── church-platform/
│       ├── Chart.yaml
│       ├── values.yaml
│       ├── values.schema.json
│       ├── values-dev.yaml
│       ├── values-staging.yaml
│       ├── values-production.yaml
│       └── templates/
│           ├── _helpers.tpl
│           ├── namespace.yaml
│           ├── serviceaccounts/
│           ├── web/
│           ├── api-service/
│           ├── auth/
│           ├── mysql/
│           ├── redis/
│           ├── ingress/
│           ├── certificates/
│           ├── externalsecrets/
│           ├── networkpolicies/
│           ├── mesh/
│           ├── backup/
│           ├── monitoring/
│           └── verification/
└── scripts/
    ├── render.sh
    ├── verify-deployment.sh
    ├── backup-restore-drill.sh
    └── rollback.sh

src/web/                 # existing; image built from existing Dockerfile/nginx.conf
src/api/api-service/     # existing; image built from existing Dockerfile
src/api/auth/            # existing; image built from existing Dockerfile

.github/workflows/       # existing CI; deployment gate integration is follow-up task scope
docker-compose.yaml      # retained for dev/test synthetic-credential environment
```

**Structure Decision**: Add a top-level `deploy/` tree for Helm/Kubernetes artifacts and verification scripts, keeping existing `src/web` and `src/api/*` application code in place. This isolates infrastructure delivery while preserving current service boundaries and dev Compose workflow.

## Phase 0: Research Output

- [research.md](./research.md) resolves packaging, TLS/mTLS, secret sync, stateful data services, backup/restore, probes/rollout, observability/verification, and scope boundaries.
- No `NEEDS CLARIFICATION` items remain.

## Phase 1: Design Output

- [data-model.md](./data-model.md) defines Environment, Release, Workload, SecretReference, Certificate, HealthSignal, Backup, and DeploymentVerificationRecord.
- [contracts/helm-values-contract.yaml](./contracts/helm-values-contract.yaml) defines required Helm values and environment knobs.
- [contracts/network-policy-contract.md](./contracts/network-policy-contract.md) defines exposure, deny-by-default flows, and mTLS/token identity rules.
- [contracts/deployment-verification-contract.md](./contracts/deployment-verification-contract.md) defines promotion evidence and closure checks for deferred FR-055/T134/T136 (canonical owner).
- [quickstart.md](./quickstart.md) provides runnable validation scenarios for deploy, TLS, mTLS, secret fail-closed, rollout safety, backup/restore, and rollback.

## Post-Design Constitution Check

| Principle | Status | Post-design notes |
|---|---|---|
| III. Zero-Trust / TLS / Secrets | PASS | Contracts require external TLS, HTTP redirect/HSTS, TLS 1.2+/no TLS 1.0/1.1/SSL/no weak ciphers baseline, cert-expiry alert >=14 days (336h) from notAfter source, mTLS+identity for API→Auth, plaintext DB rejection evidence, external secret sync, fail-closed missing secrets, rotation no-plaintext-exposure scans, and encrypted-at-rest production storage/snapshots/backups. Closure evidence for deferred FR-055/T134/T136 is defined in `contracts/deployment-verification-contract.md` (canonical owner). |
| V. Operability / Data Platform | PASS | MySQL authoritative StatefulSet + off-cluster encrypted backups with authenticated/auditable restore access, quarterly/first-promotion restore drills, >=12-month evidence retention; Redis rebuildable; private ClusterIP for data services; correlation-ID telemetry query/export, alert owner/severity/routing/runbook/thresholds, and 30-day availability SLI evidence defined. |
| VI. Supply Chain / Linting | PASS | Design includes immutable image refs, manifest lint/template/schema checks, secret scanning, and non-bypassable promotion gates; CI wiring delegated to tasks. |
| X. Fail-Safe Config / Test Integrity | PASS | values schema/verification scripts planned; missing secrets fail closed; no public bind for private services; rollback and backup restore drills defined with elapsed-time/load evidence. |
| XI. Adversarial Threat Modeling | PASS | Verification contract includes negative tests (plaintext/internal access, missing/invalid identity, missing secret, failed rollout, authz boundary/surface exposure). Tasks must include threat-model artifact and exact denial/failure status or error code plus zero unauthorized side effects for every negative test. |

**Post-Design Gate Result**: PASS.

## Implemented Evidence Alignment (III, V, VI, X, XI)

| Principle | Implemented evidence |
|---|---|
| III. Zero-Trust Security, Credential Lifecycle & RBAC | `templates/ingress-*.yaml`, `templates/certificate-public.yaml`, `templates/peerauthentication-api-auth.yaml`, `templates/authorizationpolicy-api-auth.yaml`, `templates/networkpolicy-*.yaml`; `deploy/scripts/verify-network-tls.sh`; `deploy/scripts/verify-secrets.sh`; `values-production.yaml` (DB TLS, encrypted storage). |
| V. Observability, Operability, Data Platform & Attack Surface | `templates/servicemonitor.yaml`, `templates/prometheusrule-alerts.yaml`, `templates/mysql-backup-cronjob.yaml`, `templates/mysql-restore-job.yaml`; `deploy/scripts/verify-availability-sli.sh`; `deploy/scripts/verify-backup-restore.sh`; `deploy/scripts/verify-redis-recovery.sh`; `docs/deployment/kubernetes-runbook.md`. |
| VI. Supply Chain Security, Enforceable Vulnerability Gates & Linting | `deploy/scripts/validate-helm-render.sh`; `deploy/scripts/validate-security.sh`; digest/immutable-image rules; `deploy/scripts/verify-deployment.sh` production gate. |
| X. Fail-Safe Configuration, Tooling & Test Integrity | `templates/_helpers.tpl` (`validateProduction`, `validateNoInlineSecrets`), `values.schema.json`, fail-closed secret refs, `deploy/scripts/verify-rollout.sh`, fail-safe rollout checks (no automatic rollback) and migration gate. |
| XI. Adversarial Threat Modeling & Zero-Vulnerability Engineering | `specs/012-k8s-deployment/evidence/threat-model.md`; `deploy/scripts/verify-authz-boundaries.sh`; negative exact-status/zero-side-effect assertions in the network, secret, rollout, backup, and Redis scripts. |

The canonical closure owner for `TBD-K8S-DEPLOY` / FR-055/T134/T136 remains
`contracts/deployment-verification-contract.md`; the paths above are evidence producers, not
parallel closure records.

## Complexity Tracking

No constitution violations requiring justification.
