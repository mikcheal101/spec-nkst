# Implementation Plan: Production Kubernetes Deployment

**Branch**: `012-k8s-deployment` | **Date**: 2026-12-03 | **Spec**: [spec.md](./spec.md)
**Input**: Feature specification from `/specs/012-k8s-deployment/spec.md`

## Summary

Deliver a single Helm-based Kubernetes deployment package for the web, API tier (api-service + auth), MySQL, and Redis. The design terminates public TLS at ingress/gateway, enforces mTLS + dedicated identity for the API→Auth credential-bearing hop, sources all runtime secrets from an external secret manager synced by an operator, and gates promotion on explicit deployment verification evidence. The plan closes the deferred TLS obligation recorded as FR-055/T134/T136 and tracks closure under `TBD-K8S-DEPLOY`.

## Technical Context

**Language/Version**: YAML (Kubernetes manifests, Helm chart/templates, values schema), Bash (verification/runbook scripts); existing app images remain Java 21/Spring Boot 4 services and React/Vite web app built by current Dockerfiles.  
**Primary Dependencies**: Kubernetes 1.29+ (target cluster), Helm 3, ingress/gateway controller, cert-manager, service mesh or equivalent mTLS identity policy (default design: mesh with STRICT mTLS), External Secrets Operator (or equivalent sync operator), Prometheus/Grafana/alerting stack, object storage for backups.  
**Storage**: MySQL 8.0 StatefulSet with PVC as authoritative system of record; Redis 7 StatefulSet with PVC as rebuildable cache; MySQL backups in external object storage outside cluster failure domain.  
**Testing**: `helm lint`, `helm template`, kubeconform/schema validation, manifest unit tests (helm-unittest or equivalent), secret/image scanning in CI, integration smoke tests against staging cluster, rollout/rollback drills, backup/restore drill, TLS/mTLS negative tests, and Deployment Verification Record evidence. Full cross-stack E2E and coverage-matrix gates run at release gate per constitution.  
**Target Platform**: Kubernetes cluster (single cluster/region first release), Linux containers, public HTTPS ingress/gateway.  
**Project Type**: Infrastructure/deployment (Helm chart + Kubernetes manifests + runbooks/contracts) within existing monorepo.  
**Performance Goals**: Standard production release to healthy serving state <= 15 minutes; rollback <= 5 minutes; rolling update at expected production load with 0 failed user requests; app recovery after cache loss <= 10 minutes.  
**Constraints**: 99.9% monthly availability at public entry; RPO <= 1h, RTO <= 2h; cert expiry alerts >= 14 days before expiry; no real secrets in git/manifests/images/logs; no direct public exposure of MySQL/Redis/internal auth surfaces; production images immutable (no floating tags).  
**Scale/Scope**: First release covers web, api-service, auth, MySQL, Redis in one cluster/region. Out of scope: announcement, Kafka, Elasticsearch, mobile app, CI/CD implementation, multi-region DR.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Principle | Status | Gate / Notes |
|---|---|---|
| I. Architecture Boundaries & Stack Integrity | PASS | Deployment artifacts live in infra/deploy paths; no change to React/Spring Boot stack boundaries. Chart packages services but does not move domain logic across boundaries. |
| II. Contract-First Evolution & Backward Compatibility | PASS | No breaking API/event/schema change. DB migrations remain additive/idempotent and run as controlled pre-rollout step (FR-031). Any config/secret contract changes documented in contracts/. |
| III. Zero-Trust Security, Credential Lifecycle & RBAC | PASS | TLS at public edge (FR-009-011), mTLS + dedicated identity for API→Auth (FR-012), deny-by-default internal traffic (FR-013), encrypted DB connections (FR-014). Secrets from external secret manager, fail-closed on missing secrets (FR-015-018). Least-privilege workload identities (FR-019). Deployed TLS verification owned by this spec; `TBD-K8S-DEPLOY` tracked for FR-055/T134/T136 closure (FR-035). |
| IV. Comprehensive Test Execution & 95% Coverage | PASS (with plan) | Infra artifacts: helm lint/template/unit tests and policy scans during implementation; release gate includes staging smoke/integration, rollout/rollback drill, backup/restore drill, TLS/mTLS negative tests, and full cross-stack E2E for affected client/API flows. Existing app code coverage gates remain unchanged; no app production code change expected. Any exception requires owner/rationale/expiry. |
| V. Observability, Operability, Data Platform & Attack Surface | PASS | Structured logs/metrics/traces with correlation IDs (FR-024). MySQL authoritative, Redis non-authoritative (FR-028). Private bind/ClusterIP for data/admin surfaces (FR-008). Least-privilege, no ad-hoc prod data access. Alerts for availability/probes/cert/secret/backup/data services (FR-025). |
| VI. Supply Chain Security, Enforceable Vulnerability Gates & Linting | PASS | Immutable versioned images; image/SCA/SAST/Wiz gates required before promotion (FR-034). Secret scanning covers YAML/manifests/scripts. No floating tags in production. Dependency pinning in chart/images. |
| VII. Scoped Web UX/QA Automation & Negative Security Tests | PASS (N/A for UI change) | No web UI behavior change. Existing Playwright critical journeys remain release-gate checks; deployment verification includes public HTTPS access and negative security paths where applicable. |
| VIII. Cache-Safe Authorization, Multi-Tenant IDOR Defense & Query-Level Scoping | PASS | No authz logic change. Deployment must preserve existing auth/RBAC/church scoping boundaries (FR-036). Verification includes negative tests for unauthorized/internal surface access. |
| IX. Transactional Consistency & Domain Validation | PASS | DB migrations controlled, additive/idempotent, pre-rollout; failed migration blocks promotion (FR-031). No event publishing behavior change. |
| X. Fail-Safe Configuration, Tooling & Test Integrity | PASS | Missing/blank secrets fail closed (FR-018). Render/lint checks fail on bad config. No `git add .` automation; scripts use safe temp files. No host-wide public binding for private services; ingress/gateway is the only public entry. |
| XI. Adversarial Threat Modeling & Zero-Vulnerability Engineering | PASS | Threat model required in tasks/PR: IDOR/cross-tenant preserved, privilege escalation unchanged, mTLS/token bypass, secret leakage, exposed ports, cert expiry, migration/rollout race. Negative tests must assert exact denial/failure and zero unauthorized side effects. |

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
- [contracts/deployment-verification-contract.md](./contracts/deployment-verification-contract.md) defines promotion evidence and `TBD-K8S-DEPLOY` closure checks.
- [quickstart.md](./quickstart.md) provides runnable validation scenarios for deploy, TLS, mTLS, secret fail-closed, rollout safety, backup/restore, and rollback.

## Post-Design Constitution Check

| Principle | Status | Post-design notes |
|---|---|---|
| III. Zero-Trust / TLS / Secrets | PASS | Contracts require external TLS, HTTP redirect/HSTS, mTLS+identity for API→Auth, external secret sync, fail-closed missing secrets, no plaintext secrets. `TBD-K8S-DEPLOY` evidence path explicit. |
| V. Operability / Data Platform | PASS | MySQL authoritative StatefulSet + off-cluster backups; Redis rebuildable; private ClusterIP for data services; observability/alerts and verification record defined. |
| VI. Supply Chain / Linting | PASS | Design includes immutable image refs, manifest lint/template/schema checks, secret scanning, and promotion gates; CI wiring delegated to tasks. |
| X. Fail-Safe Config / Test Integrity | PASS | values schema/verification scripts planned; missing secrets fail closed; no public bind for private services; rollback and backup restore drills defined. |
| XI. Adversarial Threat Modeling | PASS | Verification contract includes negative tests (plaintext/internal access, missing/invalid identity, missing secret, failed rollout). Tasks must include threat-model artifact and exact denial assertions. |

**Post-Design Gate Result**: PASS.

## Complexity Tracking

No constitution violations requiring justification.
