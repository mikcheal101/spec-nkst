# Tasks: Production Kubernetes Deployment

**Input**: Design documents from `/specs/012-k8s-deployment/`
**Prerequisites**: plan.md (required), spec.md (required for user stories), research.md, data-model.md, contracts/, quickstart.md

**Tests**: Tests are not requested as TDD-only tasks in the feature specification. This plan includes required verification and validation tasks because the constitution, spec, and deployment contracts mandate deployment evidence, security checks, and release gates.

**Total tasks**: 61 (T001-T061)

**Organization**: Tasks are grouped by user story to enable independent implementation and testing of each story.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies)
- **[Story]**: Which user story this task belongs to (e.g., US1, US2, US3)
- Include exact file paths in descriptions

## Path Conventions

- **Deployment package**: `deploy/helm/church-platform/`
- **Deployment verification scripts**: `deploy/scripts/`
- **Feature documentation/evidence templates**: `specs/012-k8s-deployment/`
- Paths below follow the structure defined in `specs/012-k8s-deployment/plan.md`

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Create the Helm chart skeleton and repository-level deployment scaffolding

- [X] T001 Create Helm chart directory structure per implementation plan in `deploy/helm/church-platform/Chart.yaml`
- [X] T002 Initialize chart metadata, app/version annotations, and maintainers in `deploy/helm/church-platform/Chart.yaml`
- [X] T003 [P] Create baseline values file with global defaults in `deploy/helm/church-platform/values.yaml`
- [X] T004 [P] Create environment values files for dev, staging, and production in `deploy/helm/church-platform/values-dev.yaml`, `deploy/helm/church-platform/values-staging.yaml`, and `deploy/helm/church-platform/values-production.yaml`
- [X] T005 [P] Create template helper and naming conventions in `deploy/helm/church-platform/templates/_helpers.tpl`
- [X] T006 [P] Create deployment documentation scaffold and evidence directory in `docs/deployment/kubernetes.md` and `specs/012-k8s-deployment/evidence/.gitkeep`

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Core chart infrastructure that MUST be complete before ANY user story can be implemented

**⚠️ CRITICAL**: No user story work can begin until this phase is complete

- [X] T007 Define values schema for required environment contract fields (environment, images, ingress, secrets, workloads, mysql, redis, observability, verification) in `deploy/helm/church-platform/values.schema.json`
- [X] T008 [P] Implement namespace, common labels, and service account templates in `deploy/helm/church-platform/templates/namespace.yaml` and `deploy/helm/church-platform/templates/serviceaccount.yaml`
- [X] T009 [P] Implement shared ConfigMap template for non-secret runtime configuration in `deploy/helm/church-platform/templates/configmap-app.yaml`
- [X] T010 [P] Implement ExternalSecret/SecretStore reference templates for operator-synced Kubernetes Secrets in `deploy/helm/church-platform/templates/externalsecret-db.yaml`, `deploy/helm/church-platform/templates/externalsecret-auth.yaml`, and `deploy/helm/church-platform/templates/externalsecret-backup.yaml`
- [X] T011 [P] Implement deny-by-default NetworkPolicy baseline and workload selector labels in `deploy/helm/church-platform/templates/networkpolicy-default-deny.yaml`
- [X] T012 [P] Create deployment verification script scaffold aligned with `specs/012-k8s-deployment/contracts/deployment-verification-contract.md` in `deploy/scripts/verify-deployment.sh`
- [X] T013 [P] Create Helm render/lint validation script for all environment values files in `deploy/scripts/validate-helm-render.sh`
- [X] T014 Document chart install/upgrade/rollback command contract and immutable image digest rules in `docs/deployment/kubernetes.md`
- [X] T056 [P] Create Principle XI threat-model evidence artifact covering IDOR/cross-tenant, privilege escalation, mTLS/token bypass, secret leakage, exposed ports, cert expiry, and migration/rollout race vectors with negative-test mappings; each negative test MUST record exact denial/failure status or error code and assert zero unauthorized side effects in `specs/012-k8s-deployment/evidence/threat-model.md`

**Checkpoint**: Foundation ready - user story implementation can now begin in parallel

---

## Phase 3: User Story 1 - Deploy the Platform as a Single Unit (Priority: P1) 🎯 MVP

**Goal**: Deliver a single Helm entry point that deploys web, api-service, auth, MySQL, and Redis with environment-specific values only.

**Independent Test**: Run `helm lint` and `helm template` with dev/staging/production values, then perform `helm upgrade --install` into a clean namespace and confirm all workloads become Ready and public web/API endpoints are healthy with no manual per-service manifest edits.

### Implementation for User Story 1

- [X] T015 [P] [US1] Create web Deployment and Service templates with immutable image reference support in `deploy/helm/church-platform/templates/web-deployment.yaml` and `deploy/helm/church-platform/templates/web-service.yaml`
- [X] T016 [P] [US1] Create api-service Deployment and Service templates with immutable image reference support in `deploy/helm/church-platform/templates/api-service-deployment.yaml` and `deploy/helm/church-platform/templates/api-service-service.yaml`
- [X] T017 [P] [US1] Create auth Deployment and Service templates with immutable image reference support in `deploy/helm/church-platform/templates/auth-deployment.yaml` and `deploy/helm/church-platform/templates/auth-service.yaml`
- [X] T018 [P] [US1] Create MySQL StatefulSet, headless Service, and PVC template for authoritative in-cluster data in `deploy/helm/church-platform/templates/mysql-statefulset.yaml` and `deploy/helm/church-platform/templates/mysql-service.yaml`
- [X] T019 [P] [US1] Create Redis StatefulSet/Deployment and Service template with persistent volume configuration in `deploy/helm/church-platform/templates/redis-statefulset.yaml` and `deploy/helm/church-platform/templates/redis-service.yaml`
- [X] T020 [US1] Wire workload environment/config references, ports, and service discovery values in `deploy/helm/church-platform/templates/configmap-app.yaml` and `deploy/helm/church-platform/values.yaml`
- [X] T021 [US1] Add environment-specific replica, resource, storage, host overrides, and configurable scheduling constraints (node affinity/anti-affinity, tolerations, topology spread constraints) in `deploy/helm/church-platform/values-dev.yaml`, `deploy/helm/church-platform/values-staging.yaml`, `deploy/helm/church-platform/values-production.yaml` (FR-004)
- [X] T057 [US1] Create controlled pre-rollout DB migration Job/hook template with additive/idempotent execution, ordering before dependent app rollout, and explicit failure-block promotion behavior in `deploy/helm/church-platform/templates/mysql-migration-job.yaml` and `deploy/helm/church-platform/values.yaml` (FR-031)
- [X] T022 [US1] Create rollout/install smoke verification script for clean-environment deployment and Ready checks in `deploy/scripts/smoke-deploy.sh`
- [X] T023 [US1] Document single-entry-point deployment workflow, no-manual-edit rule, and FR-031 migration gate behavior in `docs/deployment/kubernetes.md`

**Checkpoint**: User Story 1 should deploy the full platform through one Helm release and be independently verifiable in a clean environment

---

## Phase 4: User Story 2 - Protect Data in Transit at Every Required Boundary (Priority: P1)

**Goal**: Enforce trusted public TLS at ingress/gateway, HTTP-to-HTTPS redirect/HSTS, internal mTLS for API→Auth, and encrypted DB/cache transport boundaries.

**Independent Test**: Verify HTTPS succeeds for web/API hosts with trusted certs, HTTP redirects to HTTPS, HSTS is present, API→Auth credential-bearing calls succeed only with valid service identity/mTLS, and direct external access to MySQL/Redis/internal auth surfaces is refused.

### Implementation for User Story 2

- [X] T024 [P] [US2] Create ingress/gateway and cert-manager Certificate/IssuerRef templates for public TLS termination and automated issuance/renewal scheduling in `deploy/helm/church-platform/templates/ingress-web.yaml`, `deploy/helm/church-platform/templates/ingress-api.yaml`, and `deploy/helm/church-platform/templates/certificate-public.yaml` (FR-009, FR-011)
- [X] T025 [P] [US2] Add HTTP-to-HTTPS redirect, HSTS, and explicit modern TLS baseline configuration (TLS 1.2+ allowed, TLS 1.3 preferred; TLS 1.0/1.1/SSL disabled; weak cipher suites rejected including NULL/EXPORT/RC4/3DES) for web and API hosts in `deploy/helm/church-platform/values.yaml`, `deploy/helm/church-platform/templates/ingress-web.yaml`, and `deploy/helm/church-platform/templates/ingress-api.yaml` (FR-010, A1)
- [X] T026 [P] [US2] Create service-mesh/mTLS policy templates for API→Auth STRICT identity enforcement in `deploy/helm/church-platform/templates/peerauthentication-api-auth.yaml` and `deploy/helm/church-platform/templates/authorizationpolicy-api-auth.yaml` (FR-012)
- [X] T027 [P] [US2] Create NetworkPolicy rules for allowed public/internal/data flows, explicit MySQL/Redis/Auth isolation, and denial of internal-only api-service surfaces (admin/debug/internal management/non-public operational endpoints) from ingress/public paths in `deploy/helm/church-platform/templates/networkpolicy-web.yaml`, `deploy/helm/church-platform/templates/networkpolicy-api-service.yaml`, `deploy/helm/church-platform/templates/networkpolicy-auth.yaml`, `deploy/helm/church-platform/templates/networkpolicy-mysql.yaml`, and `deploy/helm/church-platform/templates/networkpolicy-redis.yaml` (FR-008, FR-013, I1)
- [X] T028 [US2] Add workload identity/service account bindings and INTERNAL_AUTH_TOKEN defense-in-depth configuration for API→Auth in `deploy/helm/church-platform/templates/serviceaccount.yaml`, `deploy/helm/church-platform/templates/api-service-deployment.yaml`, and `deploy/helm/church-platform/templates/auth-deployment.yaml` (FR-012, FR-019)
- [X] T029 [US2] Configure production database/cache transport encryption requirements and plaintext rejection guardrails in `deploy/helm/church-platform/templates/configmap-app.yaml`, `deploy/helm/church-platform/templates/mysql-statefulset.yaml`, and `deploy/helm/church-platform/values-production.yaml` (FR-014)
- [X] T030 [US2] Create TLS/mTLS/network/DB negative verification script covering redirect, trusted cert, modern TLS baseline/obsolete-protocol-weak-cipher rejection, cert-renewal/alert-failure evidence (FR-011), identity rejection, blocked direct access, internal-only api-service surface exposure denial, and plaintext DB connection rejection with exact failure result and zero unauthorized data access in `deploy/scripts/verify-network-tls.sh`; negative tests MUST assert exact denial/failure status and zero unauthorized side effects (FR-008, FR-010, FR-011, FR-014, I1, XI, G2, G4)
- [X] T058 [US2] Add negative authz/church-scoping/privilege-widening verification for deployment changes, asserting exact denial status/error codes and zero unauthorized side effects (FR-036, XI) in `deploy/scripts/verify-authz-boundaries.sh` and `specs/012-k8s-deployment/evidence/threat-model.md`
- [X] T031 [US2] Reference the canonical `TBD-K8S-DEPLOY` / FR-055/T134/T136 closure evidence mapping in `specs/012-k8s-deployment/contracts/deployment-verification-contract.md` from `docs/deployment/kubernetes.md` (FR-035, D1)

**Checkpoint**: User Story 2 should make all required transit boundaries protected and independently verifiable with positive and negative checks

---

## Phase 5: User Story 3 - Manage Secrets and Configuration Safely (Priority: P1)

**Goal**: Source all runtime credentials/keys from an external secret manager synced by operator into Kubernetes Secrets, with fail-closed behavior and rotation support.

**Independent Test**: Inspect rendered manifests/images for secret values (none found), confirm ExternalSecrets sync from secret store references, remove a required secret and verify affected workload fails startup/remains unready, and rotate a secret to confirm recovery without image rebuild.

### Implementation for User Story 3

- [X] T032 [P] [US3] Define ExternalSecret mappings for DB, JWT, INTERNAL_AUTH_TOKEN, legacy root password, and backup object-store credentials in `deploy/helm/church-platform/templates/externalsecret-db.yaml`, `deploy/helm/church-platform/templates/externalsecret-auth.yaml`, and `deploy/helm/church-platform/templates/externalsecret-backup.yaml` (FR-015, FR-016)
- [X] T033 [P] [US3] Add secret reference schema validation requiring external refs and forbidding inline secret literals in `deploy/helm/church-platform/values.schema.json` and `deploy/helm/church-platform/values.yaml` (FR-015)
- [X] T034 [US3] Wire secret volume/env references into api-service, auth, MySQL, and backup workloads with fail-closed startup expectations in `deploy/helm/church-platform/templates/api-service-deployment.yaml`, `deploy/helm/church-platform/templates/auth-deployment.yaml`, `deploy/helm/church-platform/templates/mysql-statefulset.yaml`, and `deploy/helm/church-platform/templates/mysql-backup-cronjob.yaml` (FR-018)
- [X] T035 [US3] Add non-secret ConfigMap separation and production-safe defaults for deployment-time configuration in `deploy/helm/church-platform/templates/configmap-app.yaml` and `deploy/helm/church-platform/values-production.yaml`; explicitly enumerate ConfigMap-allowed keys (non-secret hostnames/ports/feature flags/resource tuning) vs ExternalSecret-only keys (passwords, tokens, signing keys, object-store credentials, TLS private material), and fail closed when required secret refs are missing (FR-015, FR-018)
- [X] T036 [US3] Create secret-sourcing verification script for ExternalSecret sync, missing-secret fail-closed, rotation-without-rebuild checks, and FR-037 revoked signing key/compromised credential rotation with proof rotated values are in use before promotion in `deploy/scripts/verify-secrets.sh`; include secret-scan evidence across manifests/images/logs/error responses/telemetry/deployment output/client-visible state before, during, and after rotation, and capture SC-007 elapsed recovery time. Negative tests MUST assert exact denial/failure status, no secret values in scanned surfaces/output, and zero unauthorized side effects (FR-017, FR-020, FR-037, SC-003, SC-007, XI, G3)
- [X] T037 [US3] Document secret rotation, no-git-secrets policy, incident response for missing/invalid secrets, and revoked signing key/compromised credential rotation procedure in `docs/deployment/kubernetes.md` (FR-033, FR-037)

**Checkpoint**: User Story 3 should ensure no secret material is in git/manifests/images and all runtime secrets are externally sourced and verifiable

---

## Phase 6: User Story 4 - Detect, Recover from, and Roll Back Bad Deployments (Priority: P2)

**Goal**: Provide startup/readiness/liveness probes, safe rollout/rollback behavior, observability signals, and a mandatory Deployment Verification Record before promotion.

**Independent Test**: Simulate dependency failure and confirm readiness blocks traffic, simulate wedged process and confirm liveness restart, deploy a bad release and confirm the health-gated rollout preserves the previous version without an automatic rollback (the failed release stays visible for fix-forward), verify a normal rolling update at expected production load (200 concurrent users, 100 req/s) causes 0 failed requests, and complete a Deployment Verification Record with all required checks.

### Implementation for User Story 4

- [X] T038 [P] [US4] Configure startup, readiness, and liveness probes for web, api-service, and auth workloads in `deploy/helm/church-platform/templates/web-deployment.yaml`, `deploy/helm/church-platform/templates/api-service-deployment.yaml`, and `deploy/helm/church-platform/templates/auth-deployment.yaml` (FR-021, FR-022)
- [X] T039 [P] [US4] Configure MySQL and Redis health probes, safe PodDisruptionBudgets/update strategy settings, and configurable scheduling constraints (affinity/anti-affinity, tolerations, topology spread) in `deploy/helm/church-platform/templates/mysql-statefulset.yaml`, `deploy/helm/church-platform/templates/redis-statefulset.yaml`, `deploy/helm/church-platform/templates/pdb-workloads.yaml`, and `deploy/helm/church-platform/values.yaml` (FR-004, FR-023)
- [X] T040 [P] [US4] Add observability configuration for structured logs, metrics endpoints/scrape annotations, tracing/correlation-ID propagation hooks, and trace/log backend export settings with correlation-ID query verification across ingress/web/api-service/auth in `deploy/helm/church-platform/templates/configmap-app.yaml`, `deploy/helm/church-platform/values.yaml`, and `deploy/helm/church-platform/templates/servicemonitor.yaml` (FR-024, I3)
- [X] T061 [P] [US4] Define alert rule inventory and Alertmanager/routing configuration covering availability, error rate, latency, probe failures, certificate expiry >=14 days (336h) from `notAfter`, secret-store failures, backup failures, and data-service availability; each rule MUST include owner, severity, routing destination, runbook link, measurable threshold/window, and test-fire/dry-run evidence (FR-011, FR-025, SC-012, A2, U2) in `deploy/helm/church-platform/templates/prometheusrule-alerts.yaml`, `deploy/helm/church-platform/values.yaml`, and `docs/deployment/kubernetes-runbook.md`
- [X] T059 [P] [US4] Define and implement public web/API availability SLI measurement at public entry (99.9% monthly target, rolling 30-day window, external synthetic probe/edge metrics as source of record), recording/alert rule, owner/routing/runbook, and evidence capture (FR-025, SC-010, U2) in `deploy/helm/church-platform/templates/servicemonitor.yaml`, `deploy/scripts/verify-availability-sli.sh`, and `docs/deployment/kubernetes-runbook.md`
- [X] T041 [US4] Implement rollout safety and rollback verification script covering bad release, failed-release inspection and fix-forward recovery (no destructive rollback), FR-031 migration-gate failure blocking promotion without corrupting existing data, and zero-failed-request rolling update at expected production load (200 concurrent users, 100 req/s) in `deploy/scripts/verify-rollout.sh`; capture elapsed time evidence for SC-004/SC-005 (rollback timing is a documented exception: the manual migration-aware procedure covers SC-004) and assert exact failure/denial outcomes and zero unauthorized side effects for negative checks (FR-005, FR-006, FR-007, FR-031, SC-004, SC-005, SC-006, XI)
- [X] T042 [US4] Create Deployment Verification Record template and evidence capture checklist in `specs/012-k8s-deployment/evidence/deployment-verification-record.template.md`, covering the full 16 required checks in `contracts/deployment-verification-contract.md` (FR-026, FR-027, SC-011, I1)
- [X] T043 [US4] Implement verification record completion/check aggregation script aligned to the full 16 required checks in `contracts/deployment-verification-contract.md` (canonical owner) in `deploy/scripts/verify-deployment.sh` (FR-026, FR-027, D1, I1)
- [X] T044 [US4] Document operator runbook for probe failures, rollback decisions, alert ownership/routing/runbooks/thresholds including cert expiry >=14 days (336h) from `notAfter` (SC-012), availability SLI/alert (SC-010), correlation-ID/diagnosability checks (FR-024), and promotion gate enforcement in `docs/deployment/kubernetes-runbook.md` (FR-025, FR-033)

**Checkpoint**: User Story 4 should prevent bad rollouts from becoming healthy releases and provide auditable promotion/rollback evidence

---

## Phase 7: User Story 5 - Preserve Authoritative Data and Recover from Infrastructure Loss (Priority: P2)

**Goal**: Provide encrypted off-cluster MySQL backups, restore verification, and Redis loss recovery without authoritative data loss.

**Independent Test**: Confirm scheduled MySQL backup artifacts land in external object storage within RPO, restore into a clean environment within RTO, and flush Redis/delete cache pods to verify application recovery from MySQL without authoritative data loss.

### Implementation for User Story 5

- [X] T045 [P] [US5] Create MySQL backup CronJob, backup PVC/scratch config, and object storage secret refs in `deploy/helm/church-platform/templates/mysql-backup-cronjob.yaml` and `deploy/helm/church-platform/values.yaml` (FR-030)
- [X] T046 [P] [US5] Create restore Job/template and restore configuration for clean-environment recovery drills in `deploy/helm/church-platform/templates/mysql-restore-job.yaml` and `deploy/helm/church-platform/values-staging.yaml` (FR-030)
- [X] T047 [US5] Configure backup retention, RPO schedule, external bucket settings, backup/restore artifact encryption, key-management metadata, production encrypted-at-rest storage class/PVC/snapshot requirements for MySQL/Redis authoritative data, and restore access least-privilege/audit settings (FR-029, FR-030, U1) in `deploy/helm/church-platform/values-production.yaml` and `deploy/helm/church-platform/values.schema.json`
- [X] T048 [US5] Implement backup/restore verification script with RPO/RTO elapsed-time evidence, encryption/key-management checks, authenticated/least-privilege/auditable restore access checks, quarterly/first-production-promotion drill scheduling evidence, and >=12-month evidence retention metadata (FR-029, FR-030, SC-008, U1) in `deploy/scripts/verify-backup-restore.sh`
- [X] T049 [US5] Implement Redis cache-loss recovery verification script with app health/data integrity checks and elapsed-time recovery evidence (FR-028, FR-032, SC-009) in `deploy/scripts/verify-redis-recovery.sh`
- [X] T050 [US5] Document backup/restore drill procedure, encryption/key management, restore access control/audit, quarterly/first-promotion drill cadence, >=12-month evidence retention, RPO/RTO expectations, and Redis non-authoritative cache recovery in `docs/deployment/kubernetes-runbook.md` (FR-029, FR-030, FR-032, FR-033, U1)

**Checkpoint**: User Story 5 should prove authoritative data can be restored and Redis loss is recoverable within defined objectives

---

## Phase 8: Polish & Cross-Cutting Concerns

**Purpose**: Final cross-story hardening, documentation, and release-gate validation

- [X] T051 [P] Reconcile `specs/012-k8s-deployment/quickstart.md` commands with implemented chart paths, scripts, and evidence locations; ensure it includes quantified SC-005 load (200 concurrent users, 100 req/s), FR-031 migration pre-rollout/gate/verification, FR-037 revoked signing key/compromised credential rotation with in-use-before-promotion evidence, SC-012 cert-expiry >=14-day/336h `notAfter` alert verification, FR-010 TLS baseline checks, FR-014 plaintext DB rejection, FR-017/FR-020 no-plaintext-exposure scan evidence, FR-024 correlation-ID telemetry query/export evidence, FR-025 alert owner/severity/routing/runbook/threshold evidence, FR-029/FR-030 platform-approved AES-256/provider-managed-equivalent encryption with key-management evidence and at-rest/in-transit object-storage coverage, restore-audit/retention checks, SC-010 30-day availability SLI evidence, and SC-004/SC-005/SC-007/SC-008/SC-009 elapsed-time/load evidence (G1-G4, A1, A2, I1-I3, U1-U2)
- [X] T052 [P] Add deployment security scan/checklist coverage for rendered manifests and images in `deploy/scripts/validate-security.sh` and `docs/deployment/kubernetes.md` (FR-015, FR-020, FR-034)
- [X] T053 Run full Helm lint/template/render validation across dev/staging/production values in `deploy/scripts/validate-helm-render.sh` (FR-002, FR-003, FR-007)
- [X] T060 [US4] Define and enforce a non-bypassable production promotion gate for required quality/security checks (CI required checks/protected environment/manual-approval policy as applicable), ensuring failed-gate artifacts cannot be deployed (FR-034) in `docs/deployment/kubernetes.md`, `docs/deployment/kubernetes-runbook.md`, and `deploy/scripts/verify-deployment.sh`
- [X] T054 Run deployment verification checklist dry-run and update evidence template in `deploy/scripts/verify-deployment.sh` and `specs/012-k8s-deployment/evidence/deployment-verification-record.template.md`; confirm it mirrors the full 16 required checks in `contracts/deployment-verification-contract.md` (canonical owner for `TBD-K8S-DEPLOY` / FR-055/T134/T136 closure) and includes FR-010, FR-011, FR-014, FR-017, FR-020, FR-024, FR-025, FR-029, FR-030, FR-031, FR-034, FR-036, FR-037, SC-010, SC-012 evidence with no parallel ownership (D1, G1-G4, I1, I2)
- [X] T055 [P] Review and align constitution Principle III/V/VI/X/XI evidence references and remediation traceability in `specs/012-k8s-deployment/plan.md`, `specs/012-k8s-deployment/spec.md`, and `docs/deployment/kubernetes.md`. Principles IV and VII are N/A for this feature because there is no application code or UI behavior change; existing release coverage gates and Playwright critical journeys remain applicable (G1, U1)

---

## Spec-to-Task Traceability (G1, D1)

Spec user stories are prioritized by operator risk; task phases are grouped by delivery increment. This matrix provides explicit coverage for every FR/SC and avoids parallel ownership.

### User Story Mapping

| Spec User Story | Spec Priority | Task Phase / Primary Tasks | Notes |
|---|---|---|---|
| US1 - Serve users over an encrypted public edge | P1 | Phase 4 (US2): T024-T031, T058 | Public TLS, redirect/HSTS, cert automation, boundary protection, evidence. |
| US2 - Release and roll back predictably | P2 | Phase 3 (US1): T015-T023, T057; Phase 6 (US4): T038-T044, T059, T061 | Single deploy unit + migration gate + rollout/rollback/verification evidence. |
| US3 - Keep environment secrets out of artifacts and rotate them safely | P3 | Phase 5 (US3): T032-T037; Phase 2: T010, T012 | External secrets, fail-closed, rotation including revoked signing key/compromised credentials. |
| US4 - Trust health signals and verify deployment readiness | P4 | Phase 6 (US4): T038-T044, T059, T061; Phase 8: T060; Phase 2: T012-T013, T056 | Probes, rollout/load verification, SLI/alerts, non-bypassable promotion gate, mandatory verification record. |
| US5 - Protect authoritative data and survive cache loss | P5 | Phase 7 (US5): T045-T050; Phase 3: T018-T019, T057 | Stateful storage, encrypted-at-rest production storage, backup/restore, migration safety, Redis recovery. |

### FR/SC Coverage Matrix

| Requirement | Primary Tasks | Verification / Evidence |
|---|---|---|
| FR-001 | T001-T006, T015-T020, T022-T023 | `deploy/scripts/smoke-deploy.sh`, `docs/deployment/kubernetes.md` |
| FR-002 | T003-T004, T007, T021, T053 | `deploy/scripts/validate-helm-render.sh`, values files |
| FR-003 | T002, T015-T017, T053 | `values.schema.json`, render validation, image digest rules |
| FR-004 | T021, T039, T053 | values/env overrides, PDB/scheduling config |
| FR-005 | T038-T039, T041, T042-T044 | `deploy/scripts/verify-rollout.sh`, verification record |
| FR-006 | T014, T041, T044 | rollback runbook/script, helm history evidence |
| FR-007 | T012-T013, T041, T053, T054 | preflight/render validation, verification record |
| FR-008 | T011, T027, T030, T054 | NetworkPolicy manifests, `verify-network-tls.sh`, exposure check |
| FR-009 | T024-T025, T030, T054 | ingress/cert templates, TLS/redirect verification |
| FR-010 | T025, T030, T051, T054 | TLS baseline config, negative protocol/cipher tests (A1) |
| FR-011 | T024, T030, T040, T061, T044, T054 | cert issuance/renewal config, alert rule with >=14d/336h `notAfter`, renewal/alert-failure evidence (G2, A2) |
| FR-012 | T026, T028, T030, T054 | mTLS/authorization policies, identity negative test |
| FR-013 | T011, T027, T030 | deny-by-default NetworkPolicies, negative tests |
| FR-014 | T029, T030, T054 | DB TLS/plaintext rejection config and negative evidence (G4) |
| FR-015 | T010, T032-T035, T052, T036 | ExternalSecret refs, schema/literal guard, scans (G3) |
| FR-016 | T004, T032, T035 | env-specific values/secret refs |
| FR-017 | T032, T034, T036, T051, T054 | rotation procedure, no-plaintext-exposure scan evidence before/during/after rotation (G3) |
| FR-018 | T007, T034-T036, T054 | fail-closed schema/startup/verification evidence |
| FR-019 | T008, T028, T056 | service accounts/workload identity bindings, threat model |
| FR-020 | T036, T051, T052, T054 | secret scans across manifests/images/logs/telemetry/output/client-visible state (G3) |
| FR-021 | T038-T039, T041, T054 | probe config and readiness gating evidence |
| FR-022 | T038-T039, T041 | startup/liveness/restart behavior verification |
| FR-023 | T018-T019, T039, T054 | MySQL/Redis probes and dependency gating |
| FR-024 | T040, T044, T051, T054 | correlation-ID propagation, backend query/export evidence (I3) |
| FR-025 | T040, T061, T059, T044, T054 | alert inventory with owner/severity/routing/runbook/threshold/test evidence (U2) |
| FR-026 | T012, T042, T043, T054 | full 16-check verification record aligned to canonical contract (I1) |
| FR-027 | T041, T043, T054, T060 | promotion blocking, failed-check record, non-bypassable gate |
| FR-028 | T018-T019, T049, T050 | MySQL authoritative / Redis rebuildable verification |
| FR-029 | T047, T048, T051, T054 | encrypted-at-rest PVC/snapshot/backup config and evidence (G4) |
| FR-030 | T045-T048, T050, T051, T054 | backup encryption/key mgmt, restore auth/audit, quarterly/first-promotion drill, >=12-month retention (U1) |
| FR-031 | T057, T041, T051, T054 | pre-rollout migration job, gate failure behavior, evidence |
| FR-032 | T049, T050 | Redis loss/rebuild verification |
| FR-033 | T014, T023, T037, T044, T050, T051 | operator docs/runbooks |
| FR-034 | T060, T043, T054, T052 | non-bypassable promotion gate evidence (A2/gate enforcement) |
| FR-035 | T031, T054, T055 | closure evidence pointer to canonical deployment verification contract (D1) |
| FR-036 | T058, T054, T056 | authz boundary negative tests, exact denial and zero side effects |
| FR-037 | T036, T037, T051, T054 | revoked/compromised credential rotation and in-use evidence |
| SC-001 | T024-T025, T030, T054 | HTTPS-only public access evidence |
| SC-002 | T026, T028, T030, T054 | mTLS/identity negative tests |
| SC-003 | T032-T036, T052, T054 | secret scan zero-finding evidence |
| SC-004 | T041, T051, T054 | release/rollback elapsed-time evidence |
| SC-005 | T041, T051, T054 | 200 users/100 req/s zero-failed-request load evidence |
| SC-006 | T041, T043, T054, T060 | failed rollout/promotion prevention evidence |
| SC-007 | T036, T051, T054 | rotation elapsed-time/no-rebuild/no-plaintext evidence |
| SC-008 | T048, T051, T054 | RPO/RTO elapsed-time restore evidence |
| SC-009 | T049, T051, T054 | Redis recovery elapsed-time/data integrity evidence |
| SC-010 | T059, T044, T051, T054 | 30-day rolling availability SLI source/alert/evidence (U2) |
| SC-011 | T042, T043, T054 | verification record completeness before promotion |
| SC-012 | T061, T030, T044, T051, T054 | cert-expiry alert >=14 days/336h from `notAfter`, test/fire evidence (A2, G2) |

---

## Dependencies & Execution Order

> **Note (I2)**: Task ID order is not execution order. Non-monotonic IDs (e.g., T056-T061 interleaved with earlier phases) are intentionally retained for traceability and remediation history; follow phase/story dependencies below.

### Phase Dependencies

- **Setup (Phase 1)**: No dependencies - can start immediately
- **Foundational (Phase 2)**: Depends on Setup completion - BLOCKS all user stories
- **User Story 1 (Phase 3)**: Depends on Foundational completion - establishes MVP deployment package
- **User Story 2 (Phase 4)**: Depends on Foundational completion and integrates with US1 workloads/services
- **User Story 3 (Phase 5)**: Depends on Foundational completion and integrates with US1/US2 workload templates
- **User Story 4 (Phase 6)**: Depends on US1 deployment surfaces; benefits from US2/US3 controls for full promotion evidence
- **User Story 5 (Phase 7)**: Depends on US1 MySQL/Redis workloads and US3 secret refs; can proceed in parallel with late US4 hardening
- **Polish (Phase 8)**: Depends on all desired user stories being complete

### User Story Dependencies

- **User Story 1 (P1)**: Can start after Foundational (Phase 2) - no dependencies on other user stories; MVP
- **User Story 2 (P1)**: Can start after Foundational (Phase 2) - requires US1 workload/service templates for complete independent verification
- **User Story 3 (P1)**: Can start after Foundational (Phase 2) - requires US1 workload templates for secret wiring verification
- **User Story 4 (P2)**: Can start after US1 - verification/rollback evidence depends on deployable workloads; final promotion evidence includes US2/US3 checks
- **User Story 5 (P2)**: Can start after US1 - backup/restore depends on MySQL/Redis workloads; object-store credentials depend on US3 secret patterns

### Within Each User Story

- Contract/schema/config groundwork before dependent template wiring
- Workload templates before verification scripts that execute against them
- Verification scripts before runbook/evidence finalization
- Story checkpoint must pass before treating story complete

### Parallel Opportunities

- All Setup tasks marked [P] can run in parallel
- Foundational tasks T008-T013 and T056 can run in parallel after T007 establishes schema direction
- After Foundational, US1 template tasks T015-T019 can run in parallel; T057 follows schema/config wiring and precedes migration-gate verification
- US2 tasks T024-T027 can run in parallel across ingress, mesh, and network policy files; T058 adds FR-036 boundary negative verification
- US3 tasks T032 and T033 can run in parallel; US4 tasks T038-T040, T059, and T061 can run in parallel; US5 tasks T045 and T046 can run in parallel
- Polish tasks T051, T052, and T055 can run in parallel

---

## Parallel Example: User Story 1

```bash
# Launch parallel workload templates for User Story 1:
Task: "T015 [US1] Create web Deployment and Service templates in deploy/helm/church-platform/templates/web-deployment.yaml and deploy/helm/church-platform/templates/web-service.yaml"
Task: "T016 [US1] Create api-service Deployment and Service templates in deploy/helm/church-platform/templates/api-service-deployment.yaml and deploy/helm/church-platform/templates/api-service-service.yaml"
Task: "T017 [US1] Create auth Deployment and Service templates in deploy/helm/church-platform/templates/auth-deployment.yaml and deploy/helm/church-platform/templates/auth-service.yaml"
Task: "T018 [US1] Create MySQL StatefulSet and Service templates in deploy/helm/church-platform/templates/mysql-statefulset.yaml and deploy/helm/church-platform/templates/mysql-service.yaml"
Task: "T019 [US1] Create Redis StatefulSet and Service templates in deploy/helm/church-platform/templates/redis-statefulset.yaml and deploy/helm/church-platform/templates/redis-service.yaml"
```

## Parallel Example: User Story 2

```bash
# Launch parallel transit-protection templates for User Story 2:
Task: "T024 [US2] Create ingress/certificate templates in deploy/helm/church-platform/templates/ingress-web.yaml, deploy/helm/church-platform/templates/ingress-api.yaml, and deploy/helm/church-platform/templates/certificate-public.yaml"
Task: "T026 [US2] Create mTLS policy templates in deploy/helm/church-platform/templates/peerauthentication-api-auth.yaml and deploy/helm/church-platform/templates/authorizationpolicy-api-auth.yaml"
Task: "T027 [US2] Create NetworkPolicy templates in deploy/helm/church-platform/templates/networkpolicy-web.yaml, deploy/helm/church-platform/templates/networkpolicy-api-service.yaml, deploy/helm/church-platform/templates/networkpolicy-auth.yaml, deploy/helm/church-platform/templates/networkpolicy-mysql.yaml, and deploy/helm/church-platform/templates/networkpolicy-redis.yaml"
```

## Parallel Example: User Story 3

```bash
# Launch parallel secret-contract tasks for User Story 3:
Task: "T032 [US3] Define ExternalSecret mappings in deploy/helm/church-platform/templates/externalsecret-db.yaml, deploy/helm/church-platform/templates/externalsecret-auth.yaml, and deploy/helm/church-platform/templates/externalsecret-backup.yaml"
Task: "T033 [US3] Add secret reference schema validation in deploy/helm/church-platform/values.schema.json and deploy/helm/church-platform/values.yaml"
```

---

## Implementation Strategy

### MVP First (User Story 1 Only)

1. Complete Phase 1: Setup
2. Complete Phase 2: Foundational (CRITICAL - blocks all stories)
3. Complete Phase 3: User Story 1
4. **STOP and VALIDATE**: Run helm lint/template and clean-environment smoke deployment independently
5. Demo/review the deployable package before adding security hardening

### Incremental Delivery

1. Complete Setup + Foundational → chart foundation ready
2. Add User Story 1 → validate single-entry-point deployment → MVP deployable package
3. Add User Story 2 → validate TLS/mTLS/network boundaries → security boundary increment
4. Add User Story 3 → validate external secret sourcing/fail-closed behavior → secret safety increment
5. Add User Story 4 → validate probes/rollback/promotion evidence → operational readiness increment
6. Add User Story 5 → validate backup/restore/Redis recovery → data resilience increment
7. Each story adds value without breaking previous stories

### Parallel Team Strategy

With multiple developers:

1. Team completes Setup + Foundational together
2. Once Foundational is done:
   - Developer A: User Story 1 deployment package
   - Developer B: User Story 2 transit protection after US1 workload surfaces exist
   - Developer C: User Story 3 secret management after US1 workload surfaces exist
3. After MVP stabilizes:
   - Developer D: User Story 4 rollout/observability/verification
   - Developer E: User Story 5 backup/restore/recovery

---

## Notes

- [P] tasks = different files, no dependencies
- [Story] label maps task to specific user story for traceability
- Each user story should be independently completable and testable
- Verification tasks are required release gates even though TDD tests were not explicitly requested
- Do not commit or push changes without explicit user approval
- Stop at any checkpoint to validate story independently
- Avoid: vague tasks, same file conflicts, cross-story dependencies that break independence
- `specs/012-k8s-deployment/contracts/deployment-verification-contract.md` (with the evidence record template) is the canonical owner for `TBD-K8S-DEPLOY` / deferred FR-055/T134/T136 closure; other tasks/docs reference it rather than duplicating closure detail (D1)

## Phase 9: Convergence

- [X] T062 CRITICAL: Enable Redis TLS and authentication sourced from External Secrets (add a Redis credential key to `secrets.refs`/`values-*.yaml` and an ExternalSecret, run redis-server with `--tls-port`/`--tls-cert-file`/`--tls-key-file`/`--tls-ca-cert-file` and ACL/`requirepass`, and wire the api-service/auth Redis client and probes to the authenticated TLS endpoint) so deployed Redis is private, encrypted, and authenticated per Constitution III (contradicts)
- [X] T063 CRITICAL: Require the exact MySQL secure-transport rejection (`ERROR 3159`) and zero rows read in the plaintext-database negative test instead of accepting `Access denied` or generic SSL text, recording expected vs observed exact error per FR-014 and Constitution XI (partial) in `deploy/scripts/verify-network-tls.sh`
- [X] T064 Add egress NetworkPolicies for `mysql-migration`, `mysql-backup`, and `mysql-restore` pods allowing DNS (53), MySQL (3306), and HTTPS object storage, because the default-deny policy currently blocks those jobs from DNS/MySQL/S3 per FR-013, FR-030, and FR-031 (missing) in `deploy/helm/church-platform/templates/networkpolicy-jobs.yaml`
- [X] T065 Remove plaintext database passwords from process arguments by using `MYSQL_PWD` or a mode-600 defaults-extra-file for `mysqladmin`/`mysql` in the MySQL probes, migration Job, restore Job, and `mysql_row_hash`, per FR-017 and FR-020 (contradicts) in `deploy/helm/church-platform/templates/mysql-statefulset.yaml`, `mysql-migration-job.yaml`, `mysql-restore-job.yaml`, and `deploy/scripts/verify-rollout.sh`
- [X] T066 Make ServiceMonitor scrape targets actually work by removing/correcting the `web` `/actuator/prometheus` target that nginx returns 404 for and supplying an authenticated scrape path/token for the authenticated api-service/auth actuator endpoints, with scrape-success evidence per FR-024 (partial) in `deploy/helm/church-platform/templates/servicemonitor.yaml` and `configmap-web-nginx.yaml`
- [X] T067 Provide a real metric source for data-service availability (mysqld/redis exporter ServiceMonitors or a probe-based alert) so `ChurchPlatformDataServiceDown` can evaluate and be test-fired, per FR-023 and FR-025 (partial) in `deploy/helm/church-platform/templates/servicemonitor.yaml` and `prometheusrule-alerts.yaml`
- [X] T068 Replace MySQL `root` restore access with a dedicated least-privilege restore account and implement auditable restore access (secret-backed credentials plus audit-log evidence) instead of metadata annotations only, per FR-030 (contradicts) in `deploy/helm/church-platform/templates/mysql-restore-job.yaml`
- [X] T069 Create dedicated least-privilege ServiceAccounts for MySQL, Redis, migration, backup, and restore instead of reusing the `web` ServiceAccount, with matching RBAC/identity annotations per FR-019 (partial) in `deploy/helm/church-platform/templates/serviceaccount.yaml` and the workload templates
- [X] T070 Make the secret-surface scan fail or explicitly skip (never pass) when no canary secret values are available, so secret-scan evidence cannot be vacuous, per FR-020 (partial) in `deploy/scripts/verify-secrets.sh`
- [X] T071 Add explicit NULL and EXPORT cipher-suite rejection cases to the public TLS negative tests in addition to 3DES and RC4, per FR-010 (partial) in `deploy/scripts/verify-network-tls.sh`
- [X] T072 Add a positive internal mTLS check proving a valid api-service identity call to auth succeeds, alongside the existing non-mesh rejection test, per FR-012 and US1/AC4 (partial) in `deploy/scripts/verify-network-tls.sh`
- [X] T073 Run the schema migration as a `pre-install,pre-upgrade` hook (or equivalent explicit gate) so it precedes dependent application rollout on initial install rather than running `post-install`, per FR-031 (partial) in `deploy/helm/church-platform/templates/mysql-migration-job.yaml`
