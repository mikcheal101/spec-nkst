# Feature Specification: Production Kubernetes Deployment

**Feature Branch**: `012-k8s-deployment`

**Created**: 2026-12-03

**Status**: Draft

**Input**: User description: "Define the production Kubernetes deployment specification for the web, API, MySQL, and Redis services, including Kubernetes/Helm deployment manifests, external TLS termination at the ingress/gateway layer (closing deferred FR-055/T134/T136; see `contracts/deployment-verification-contract.md` for canonical closure evidence), environment secret management, health probes, and deployment readiness verification."

## Clarifications

### Session 2026-12-03

- Q: Where should MySQL and Redis run in the production environment? → A: In-cluster stateful workloads: the package deploys MySQL and Redis with persistent volumes and backup jobs.
- Q: Which secret store should supply runtime credentials and keys to the production workloads? → A: External secret manager synced into Kubernetes Secrets by an operator.
- Q: When should the "no-downtime rolling update" guarantee apply for a normal release? → A: At expected production load, with zero failed user requests during the rollout.
- Q: Where must MySQL backups be stored so a restore can succeed after a cluster loss? → A: External object storage outside the cluster, with credentials supplied by the secret store.
- Q: What request volume should count as “expected production load” for the zero-failed-request rolling update guarantee? → A: Moderate load: 200 concurrent users, 100 req/s.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Serve users over an encrypted public edge (Priority: P1)

An operator deploys the web application and its API to the production environment. Visitors reach the application through a single public entry point that presents a valid certificate, redirects insecure requests to the encrypted endpoint, and never exposes the data services directly. The API's internal credential-bearing call to the identity service is encrypted and authenticated end to end.

**Why this priority**: This is the release-blocking security outcome. Until public traffic and the internal credential hop are protected in the deployed environment, the product cannot be operated with real credentials, and the deferred TLS obligation from the onboarding hardening work remains open.

**Independent Test**: Deploy the web and API to a production-like environment, then attempt plaintext and encrypted access from an external client, and attempt the internal credential call with and without transport protection and service identity. The story passes only when encrypted access succeeds and every unprotected path is refused.

**Acceptance Scenarios**:

1. **Given** a production environment with valid certificates, **When** a visitor opens the public host name over HTTPS, **Then** the web application loads and the browser reports a valid, trusted connection.
2. **Given** a visitor requests the public host name over plain HTTP, **When** the request reaches the public entry point, **Then** the visitor is redirected to HTTPS and no application content is served in plaintext.
3. **Given** an external client targets the data services or the internal API surface directly, **When** the request originates outside the private service network, **Then** the connection is refused.
4. **Given** the API calls the identity service to issue or verify a credential, **When** the call leaves the API workload, **Then** the connection uses TLS with a dedicated service identity, and a call without TLS or without the expected identity is rejected.
5. **Given** a certificate is close to expiry or fails renewal, **When** the monitoring window elapses, **Then** an alert fires before the certificate expires.

---

### User Story 2 - Release and roll back predictably (Priority: P2)

A release engineer promotes a versioned build to production using one declarative deployment package. The rollout replaces instances gradually, keeps serving traffic throughout, and can be reversed to the previous known-good version without rebuilding artifacts. Each environment (development, staging, production) uses the same package with environment-specific values.

**Why this priority**: Safe, repeatable releases are what make the encrypted production environment operable. Without versioned artifacts, health-gated rollouts, and a tested rollback, every deployment becomes a manual, high-risk event.

**Independent Test**: Deploy a new version, observe that traffic continues and unhealthy instances never receive traffic, then roll back to the prior version. The story passes when both operations complete within the stated targets and the previous version serves correctly.

**Acceptance Scenarios**:

1. **Given** an approved, versioned build, **When** the operator deploys it, **Then** the environment reaches a healthy serving state without manual per-service edits.
2. **Given** a rollout in progress, **When** an instance is not ready, **Then** no user traffic is routed to it and the rollout waits or fails safely.
3. **Given** a rollout that fails health checks, **When** the failure is detected, **Then** the rollout stops, the previous version continues serving, and the operator is notified.
4. **Given** a healthy current release, **When** the operator requests rollback, **Then** the previous known-good version is restored within the rollback target without re-running schema changes.
5. **Given** a staging deployment, **When** the same package is applied to production with production values, **Then** no package change is required beyond environment-specific configuration.

---

### User Story 3 - Keep environment secrets out of artifacts and rotate them safely (Priority: P3)

A security engineer confirms that database credentials, signing keys, and the internal service credential are supplied at runtime from the environment's secret store. No secret appears in source control, deployment manifests, images, logs, or error responses. Secrets can be rotated without rebuilding application images, and a missing required secret stops the affected service instead of falling back to a default.

**Why this priority**: Credential exposure is the highest-impact failure mode for this product, and the onboarding hardening work explicitly forbids committing or logging secrets. Runtime secret injection and rotation are prerequisites for operating production credentials.

**Independent Test**: Scan the repository, manifests, and built images for secret material; inspect running workloads for runtime injection; rotate one secret and confirm the service recovers without a rebuild; remove a required secret and confirm the service fails closed.

**Acceptance Scenarios**:

1. **Given** the full deployment package and image set, **When** secret scanning runs, **Then** no real credential, signing key, or service token is found.
2. **Given** a running production workload, **When** an operator inspects its configuration, **Then** secret values are supplied by the environment's secret store and are not present in the deployment package or image.
3. **Given** a scheduled or emergency rotation, **When** the new secret value is published, **Then** the affected services adopt it without rebuilding images and without a plaintext exposure window.
4. **Given** a required secret is absent or blank, **When** a service starts, **Then** startup fails closed and the failure is visible to operators without revealing the missing value.
5. **Given** production logs, error responses, and telemetry, **When** they are searched for secret material, **Then** none is present.

---

### User Story 4 - Trust health signals and verify deployment readiness (Priority: P4)

An on-call engineer relies on per-service liveness, readiness, and startup signals to know whether an instance can serve traffic and whether a deployment is actually complete. The data services expose their own health signals. A deployment is only declared successful after an explicit readiness verification covering public access, encrypted internal calls, dependency connectivity, and data durability.

**Why this priority**: Probes are the mechanism that turns a rollout into a safe operation and prevents a technically "running" but unusable deployment from being promoted. Verification evidence is also what closes the deferred TLS requirement.

**Independent Test**: Deliberately break each dependency and confirm the affected service becomes unready rather than serving errors; complete a deployment and confirm the verification checklist produces explicit pass/fail evidence.

**Acceptance Scenarios**:

1. **Given** a starting instance, **When** it is still initializing, **Then** startup and readiness signals keep it out of the traffic pool until it can serve.
2. **Given** a running instance whose database or cache dependency becomes unavailable, **When** readiness is evaluated, **Then** the instance reports not ready and is removed from traffic.
3. **Given** a wedged instance that cannot recover, **When** liveness is evaluated, **Then** the instance is restarted automatically.
4. **Given** a completed rollout, **When** the readiness verification runs, **Then** every required check returns an explicit result and the deployment is promoted only if all checks pass.
5. **Given** a failed verification check, **When** the operator reviews the result, **Then** the failing check, its evidence, and the rollback decision are recorded.

---

### User Story 5 - Protect authoritative data and survive cache loss (Priority: P5)

A data owner confirms that MySQL remains the authoritative system of record, that Redis is treated as a rebuildable cache, and that backups and restores are proven. Losing Redis must not lose authoritative data or take the application down permanently; losing a database instance must be recoverable within the agreed targets.

**Why this priority**: The deployment must preserve the platform's data invariants. A production deployment that cannot restore its system of record, or that treats a cache as authoritative, is not safe to operate.

**Independent Test**: Restore a database backup into a clean environment and verify application data; clear Redis and verify the application continues to serve and rebuilds cached data from the system of record.

**Acceptance Scenarios**:

1. **Given** a scheduled backup window, **When** the backup completes, **Then** a restorable copy of the authoritative data exists and its age is within the recovery point target.
2. **Given** a clean environment and a backup, **When** the restore procedure runs, **Then** the application becomes healthy within the recovery time target and the restored data is verified.
3. **Given** a running application, **When** all cache contents are lost, **Then** no authoritative data is lost and the application continues to serve after rebuilding cached state.
4. **Given** database connections leaving the application, **When** traffic is inspected, **Then** connections are encrypted and plaintext database traffic is rejected.

---

### Edge Cases

- A certificate fails to renew or the secret holding it is unavailable during rotation: the environment must alert before expiry and must not silently serve an expired certificate.
- The secret store is unreachable during a pod restart: required services fail closed, remain unready, and recover automatically when the secret store returns.
- A database migration fails midway through a rollout: the rollout halts, the previous application version continues serving, and the migration is safe to re-run or restore from backup.
- A node is drained while serving traffic: workloads reschedule, readiness gates traffic, and no in-flight request is routed to a terminated instance.
- MySQL primary is unavailable or fails over: the application reports not ready, retries safely, and does not corrupt or lose committed data.
- Redis is evicted, restarted, or unreachable: the application degrades gracefully and never treats cache contents as authoritative.
- An image cannot be pulled or a version is missing: the rollout fails without taking down the previous healthy version.
- Cluster resource quotas or persistent volume claims block scheduling: the deployment fails visibly with an actionable message rather than a partial silent rollout.
- Two releases overlap or a rollback races an in-progress rollout: only one release is active and the environment converges to a single known state.
- Clock skew or expired service identity affects the internal encrypted hop: the call is rejected and the failure is observable without exposing credentials.

## Requirements *(mandatory)*

### Functional Requirements

**Deployment packaging and lifecycle**

- **FR-001**: The feature MUST provide one declarative deployment package that deploys the web application, the API tier, MySQL, and Redis as in-cluster workloads for an environment from a single entry point.
- **FR-002**: The package MUST be parameterized so development, staging, and production differ only by environment-specific values, without editing shared package content.
- **FR-003**: Every deployed workload MUST run an immutable, versioned application image; floating tags MUST NOT be used in production.
- **FR-004**: The package MUST declare resource requests and limits, replica counts, and scheduling constraints for each workload, and these MUST be configurable per environment.
- **FR-005**: Rollouts MUST be health-gated so that an instance receives no traffic until it is ready, and a failed rollout MUST leave the previous healthy version serving.
- **FR-006**: The operator MUST be able to roll back to the previous known-good release without rebuilding images and without re-running already-applied database changes.
- **FR-007**: The deployment MUST verify that required images, configuration, secrets, and storage are available before replacing healthy instances, and MUST fail with an actionable message when they are not.

**Network exposure and transport security**

- **FR-008**: Only the public web and API entry points MUST be reachable from outside the private service network; MySQL, Redis, and internal-only API surfaces MUST NOT be externally reachable.
- **FR-009**: All public traffic MUST be served over TLS at the ingress/gateway layer using a valid, trusted certificate; plaintext HTTP requests MUST be redirected to HTTPS and MUST NOT receive application content.
- **FR-010**: The public entry point MUST use a modern TLS configuration: TLS 1.2 or higher (TLS 1.3 preferred), TLS 1.0/1.1/SSL disabled, and weak cipher suites rejected per the approved ingress/gateway baseline (no NULL, EXPORT, RC4, or 3DES). It MUST present HSTS on encrypted responses and provide verification evidence that obsolete protocol versions and weak cipher suites are rejected.
- **FR-011**: Certificate issuance and renewal MUST be automated or operationally scheduled with a documented renewal window and failure escalation. Certificate expiry MUST be monitored by an alert sourced from certificate validity/expiry metrics or scheduled checks that fires at least 14 days (336 hours) before expiry, and renewal/alert-failure evidence MUST be retained in the deployment verification record.
- **FR-012**: The internal credential-bearing call from the API to the identity service MUST use TLS with mutual authentication and a dedicated service identity; a call without encryption or without the expected identity MUST be rejected.
- **FR-013**: Internal service-to-service traffic MUST be deny-by-default, with explicit allowances only for the flows each workload requires.
- **FR-014**: Database connections from application workloads MUST be encrypted in transit. In production, data services MUST reject plaintext client connections; verification MUST include negative evidence showing a plaintext connection attempt is rejected with an exact failure result and zero unauthorized data access.

**Secret and identity management**

- **FR-015**: All credentials, signing keys, and service tokens MUST be supplied at runtime from an external secret manager synced into the environment's runtime secrets, and MUST NOT be committed to source control, embedded in deployment manifests, or baked into images.
- **FR-016**: Each environment MUST use distinct secret values; production secrets MUST NOT be reusable in development or staging.
- **FR-017**: Secret values MUST be rotatable in the external secret manager without rebuilding application images. The rotation procedure MUST avoid plaintext exposure in manifests, images, process arguments, logs, deployment output, or telemetry; verification MUST include secret-scan evidence across those surfaces before, during, and after rotation, with exact pass/fail results and no secret material recorded.
- **FR-018**: A missing, blank, or unreadable required secret MUST cause the affected service to fail closed at startup rather than fall back to a default value.
- **FR-019**: Workloads MUST run with least-privilege service identities, and no application workload may require cluster-wide administrative permissions.
- **FR-020**: Secret material MUST NOT appear in logs, error responses, telemetry, deployment output, rendered manifests, image layers, or client-visible state. Verification MUST include automated scans/reviews of those surfaces with explicit pass/fail evidence and zero sensitive-value matches.

**Health, observability, and verification**

- **FR-021**: Each application workload MUST expose startup, readiness, and liveness signals; readiness MUST reflect the workload's ability to serve its dependencies and MUST remove unable instances from traffic.
- **FR-022**: Liveness MUST restart an instance that cannot recover, while startup and readiness MUST prevent a still-initializing instance from receiving traffic.
- **FR-023**: MySQL and Redis MUST expose health signals that the deployment uses to gate dependent workloads and to report availability.
- **FR-024**: The deployment MUST emit structured logs, metrics, and traces with correlation identifiers propagated across ingress, web, api-service, and auth for request and rollout flows. Telemetry MUST be queryable through the configured observability backend (for example, log aggregation plus metrics/tracing backend), MUST retain correlation IDs and rollout/health failure status, and MUST be sufficient to diagnose a failed rollout and a failed readiness check without accessing secret values. Verification MUST capture representative query/export evidence.
- **FR-025**: Monitoring MUST define alert rules with owner, severity, routing destination, and runbook link for public endpoint availability, error rate, latency, probe failures, certificate expiry, secret-store failures, backup failures, and data-service availability. Each alert MUST have a measurable threshold/window and verification evidence showing the rule is configured and test-fired or dry-run validated where supported.
- **FR-026**: A deployment readiness verification MUST produce explicit pass/fail evidence for the full required check set defined in `contracts/deployment-verification-contract.md` (canonical owner), covering public TLS, HTTP redirect, internal mTLS identity, dependency connectivity, probe behavior, secret sourcing, secret rotation, backup/restore readiness, migration gate, authorization boundaries, promotion gate, storage encryption, availability SLI, observability/alerting, internal-surface exposure, and rollout timing.
- **FR-027**: A deployment MUST NOT be declared successful or promoted until every readiness verification check passes; a failed check MUST record the failing item, evidence, and the rollback decision.

**Data durability and recovery**

- **FR-028**: MySQL MUST remain the authoritative system of record, and Redis MUST be treated as a rebuildable cache whose loss does not lose authoritative data.
- **FR-029**: MySQL and Redis MUST run as in-cluster stateful workloads using persistent storage that survives workload restarts and rescheduling. Production authoritative persistent volumes, snapshots/backups, and restore artifacts MUST be encrypted at rest using platform-approved encryption (AES-256 or provider-managed equivalent) approved by the platform security/infrastructure owner per environment values; verification MUST record key-management configuration/evidence, storage-class/PVC/provider configuration, and evidence that unencrypted production storage is not accepted.
- **FR-030**: MySQL MUST have scheduled backups run by the deployment package, stored in external object storage outside the cluster failure domain with credentials supplied by the secret store. Backups and restore artifacts MUST be encrypted in transit and at rest using approved object-storage/platform encryption (AES-256 or provider-managed equivalent) approved by the platform security/infrastructure owner per environment values, with key-management configuration/evidence recorded. Restore access MUST be authenticated, least-privilege, and auditable. A restore drill MUST be run at least quarterly (and before first production promotion), with RPO/RTO elapsed-time evidence and retained verification artifacts for at least 12 months.
- **FR-031**: Database schema changes MUST run as a controlled step before dependent application rollout, MUST be additive and idempotent, and a failed migration MUST block promotion without corrupting existing data.
- **FR-032**: Losing all cache contents MUST leave the application able to serve after rebuilding cached state from the system of record.

**Operability and governance**

- **FR-033**: The deployment MUST document prerequisites, environment values, rollout order, rollback procedure, secret rotation, backup/restore, and incident response for operators.
- **FR-034**: Production promotion MUST be gated by the project's required quality and security checks, and no manual bypass may deploy an artifact that failed those gates.
- **FR-035**: This specification MUST close the deferred TLS obligation recorded against FR-055, T134, and T136 in the member onboarding hardening work; verification evidence and closure ownership are defined in `contracts/deployment-verification-contract.md` (canonical owner).
- **FR-036**: The deployment MUST preserve existing authentication, authorization, church scoping, and data-ownership boundaries; it MUST NOT introduce a new privilege or widen an existing one.
- **FR-037**: The deployment MUST provide a supported path to rotate the previously revoked signing key and any other credential identified as compromised, and MUST verify the rotated values are in use before promotion.

### Key Entities *(include if feature involves data)*

- **Environment**: A deployment target (development, staging, production) with its own values, secrets, host names, certificates, and data services.
- **Release**: A versioned, immutable set of application images and configuration promoted together, with a known-good predecessor available for rollback.
- **Workload**: A deployable service instance group (web, API, identity dependency, MySQL, Redis) with replicas, resources, health signals, and network exposure rules.
- **Secret Reference**: A named pointer to a runtime-supplied credential, signing key, or service token, synced from the environment's external secret manager into runtime secrets and never stored in the package.
- **Certificate**: The public TLS identity for an environment, including its host names, issuer, validity window, and renewal status.
- **Health Signal**: A startup, readiness, or liveness result that determines traffic routing and restart behavior.
- **Backup**: A restorable copy of authoritative data stored outside the cluster failure domain, with a timestamp, retention rule, and verification result.
- **Deployment Verification Record**: The explicit pass/fail evidence produced by a readiness verification, including the release, environment, checks, evidence, and rollback decision.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: 100% of external user sessions reach the application over a trusted encrypted connection, and 0 plaintext requests receive application content.
- **SC-002**: 100% of credential-bearing internal calls are encrypted and authenticated, and 0 unauthenticated or unencrypted calls are accepted (verified by negative tests).
- **SC-003**: 100% of production secrets are sourced from the environment's secret store, and secret scanning finds 0 real secrets in the repository, deployment package, or images.
- **SC-004**: A standard production release completes from approved artifact to healthy serving state in 15 minutes or less, and a rollback completes in 5 minutes or less.
- **SC-005**: A normal production rolling update at expected production load (defined as 200 concurrent users, 100 req/s) causes 0 failed user requests, and 0 requests are routed to an instance that is not ready.
- **SC-006**: A failed rollout or failed readiness check prevents promotion in 100% of cases and leaves the previous version serving.
- **SC-007**: A required secret can be rotated with 0 image rebuilds and 0 plaintext exposures, and the affected services recover within 10 minutes.
- **SC-008**: A database restore completes within a 2-hour recovery time target, with data loss no greater than 1 hour of committed changes.
- **SC-009**: Loss of all cache contents causes 0 loss of authoritative data, and the application returns to normal serving within 10 minutes.
- **SC-010**: The public web and API entry points achieve 99.9% monthly availability, measured at the public entry point over a rolling 30-day window using the configured external synthetic probe/edge metrics as the source of record. Availability SLI/SLO queries, alert thresholds, and measurement evidence MUST be captured in the deployment verification record.
- **SC-011**: 100% of production deployments have a completed readiness verification record with explicit pass/fail evidence before promotion.
- **SC-012**: Certificate expiry alerts fire at least 14 days (336 hours) before expiry in 100% of renewal cycles, measured from the certificate `notAfter` timestamp reported by the cert-manager/certificate metrics source of record. Alert rule configuration and fired/test-validated evidence MUST be retained in the deployment verification record.

## Evidence artifacts

| Outcome | Primary evidence producer |
|---|---|
| SC-001, SC-002, SC-012 | `deploy/scripts/verify-network-tls.sh`; public TLS/redirect/HSTS and obsolete-protocol/cipher negatives; cert expiry ≥14 days. |
| SC-003, SC-007 | `deploy/scripts/verify-secrets.sh`; external sync, fail-closed, rotation, scan surfaces, revoked signing key. |
| SC-004, SC-005, SC-006 | `deploy/scripts/verify-rollout.sh`; bad-release rejection (release stays failed, fix forward), migration gate, 200 users/100 req/s load. Rollback timing is a documented exception: it is covered by the manual, migration-aware procedure in `quickstart.md`, not by a destructive automated drill. |
| SC-008 | `deploy/scripts/verify-backup-restore.sh`; RPO/RTO, encryption/key management, restore access/audit, drill retention. |
| SC-009 | `deploy/scripts/verify-redis-recovery.sh`; cache-loss recovery and authoritative-data integrity. |
| SC-010 | `deploy/scripts/verify-availability-sli.sh`; 30-day synthetic-probe SLI and alert rule. |
| SC-011 | `deploy/scripts/verify-deployment.sh` + `evidence/deployment-verification-record.template.md`; full 16-check record and non-bypassable gate. |
| FR-036 / Principle XI | `deploy/scripts/verify-authz-boundaries.sh`; `evidence/threat-model.md`. |

The canonical promotion and `TBD-K8S-DEPLOY` / FR-055/T134/T136 closure owner is
`contracts/deployment-verification-contract.md`; these scripts produce evidence for it and do
not replace it.

## Assumptions

- The production target is a Kubernetes cluster with Helm-based packaging and an ingress or gateway that terminates public TLS; the specification is written at capability level but assumes that platform.
- Production runtime credentials and keys are stored in an external secret manager and synced into the cluster by an operator; the deployment package references only secret names.
- MySQL backups are stored in external object storage outside the cluster failure domain and are accessible for clean-environment restores.
- "API" in the feature description covers the public API service and the identity service it calls for credential-bearing operations; both are in scope because the deferred TLS obligation applies to that internal hop.
- MySQL and Redis are private data services deployed as in-cluster stateful workloads by the package, with persistent storage and backup jobs; managed data services are not part of the first release.
- Announcement, Kafka, and Elasticsearch are adjacent dependencies outside this feature's deployment scope; this feature must not break their integration but does not define their production deployment.
- The mobile application and CI/CD pipeline tooling are out of scope; this feature defines the deployment package, runtime configuration, and promotion gates that the pipeline consumes.
- A single production cluster and region are in scope for the first release; multi-region disaster recovery is deferred.
- Public host names and the certificate issuer are environment-specific and will be supplied as values; every production host name must use a publicly trusted certificate.
- The existing Docker Compose stack remains a development/test environment with synthetic credentials and is not a production deployment path.
- `TBD-K8S-DEPLOY` closure for deferred FR-055/T134/T136 is tracked by this specification; evidence and closure ownership are defined in `contracts/deployment-verification-contract.md` (canonical owner).
- Recovery targets are 1 hour recovery point and 2 hours recovery time unless the business owner sets stricter targets before production sign-off.
