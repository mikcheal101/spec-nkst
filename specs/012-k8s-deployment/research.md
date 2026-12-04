# Research: Production Kubernetes Deployment

**Feature**: `012-k8s-deployment` | **Date**: 2026-12-03

## Decision 1: Deployment packaging

- **Decision**: Use one Helm chart as the single declarative deployment package, with one values file per environment and no environment-specific chart edits.
- **Rationale**: FR-001/FR-002 require a single entry point and environment-only differences. Helm provides parameterized rendering, release history, and rollback semantics that map directly to FR-006. A single chart keeps web, API tier, MySQL, and Redis versioned together for the first release.
- **Alternatives considered**:
  - Raw Kustomize overlays: good for patching, weaker as a release package with rollback history and value schema.
  - Separate charts per service: cleaner ownership long-term, but increases first-release coordination and violates the "single entry point" intent.
  - Raw manifests: simplest, but duplicates environment config and makes rollback/promotion error-prone.

## Decision 2: Public edge and TLS

- **Decision**: Terminate public TLS at the cluster ingress/gateway. The chart provisions Ingress/Gateway routing, HTTP-to-HTTPS redirect, HSTS, modern TLS policy, and cert-manager Certificate/Issuer integration. Public hosts are web and API only.
- **Rationale**: FR-008–FR-011 and FR-035 require external TLS termination, redirect, and auditable certificate renewal/expiry monitoring. cert-manager is the standard Kubernetes automation path and produces evidence for `TBD-K8S-DEPLOY`.
- **Alternatives considered**:
  - TLS in each pod: encrypts east-west partially but does not satisfy centralized public-edge termination and certificate management.
  - External load balancer only: possible, but moves critical config outside the declarative package and weakens reproducibility.
  - Manual certificates: conflicts with renewal/alerting requirements.

## Decision 3: Internal credential-bearing hop (API -> Auth)

- **Decision**: Protect the API-to-Auth credential-bearing hop with service-mesh mTLS (STRICT) and a dedicated workload identity for each service. The chart declares mesh enrollment, PeerAuthentication/identity policy, and a deny-by-default service-to-service allowlist. Application `INTERNAL_AUTH_TOKEN` remains required as defense-in-depth; mesh identity is not a substitute for the token.
- **Rationale**: FR-012 requires TLS with mutual authentication and a dedicated service identity. A mesh provides workload identity, cert rotation, and policy enforcement without embedding service certs in app images. Keeping the shared token preserves existing application-level fail-closed behavior.
- **Alternatives considered**:
  - App-managed mTLS certificates: satisfies crypto but burdens apps with cert rotation, trust stores, and identity verification code.
  - NetworkPolicy only: limits connectivity but does not provide mutual authentication or service identity.
  - Rely only on `INTERNAL_AUTH_TOKEN`: authenticates the request but does not encrypt/authenticate transport identity as FR-012 requires.

## Decision 4: Secret management

- **Decision**: Store authoritative secret values in an external secret manager. An in-cluster sync operator (External Secrets Operator pattern) creates Kubernetes Secrets consumed by workloads; the chart contains only `ExternalSecret`/store references and secret names.
- **Rationale**: Clarification selected external manager synced by operator. This centralizes rotation/audit (FR-017/FR-037), keeps images immutable, and gives workloads a uniform Kubernetes Secret consumption path. CI/CD never writes plaintext secret values into manifests.
- **Alternatives considered**:
  - Kubernetes Secrets only, populated by CI/CD: simple but weaker audit/rotation story and higher accidental-exposure risk.
  - Direct pod injection with no Kubernetes Secret: strongest isolation in some platforms, but increases runtime coupling and complicates workload portability.
  - Supporting both native and external: flexible but adds branching complexity and ambiguous acceptance tests for first release.

## Decision 5: Data services topology

- **Decision**: Deploy MySQL and Redis as in-cluster StatefulSets with PVCs, private ClusterIP Services, PodDisruptionBudgets, and backup/restore jobs. MySQL is authoritative; Redis is non-authoritative cache with AOF/persistence configured for restart survival but treated as rebuildable.
- **Rationale**: Clarification selected in-cluster stateful workloads. StatefulSets provide stable identity/storage; PVCs satisfy FR-029. Keeping them ClusterIP-only satisfies FR-008. Redis persistence reduces cold-start cost but SC-009/FR-032 require correctness after total cache loss.
- **Alternatives considered**:
  - Managed MySQL/Redis: operationally attractive, but out of scope for first release per clarification.
  - Deployments with PVCs: risky for databases due to identity/storage semantics.
  - Redis as ephemeral only: acceptable for correctness, but unnecessary performance penalty after routine restarts.

## Decision 6: Backups and restore

- **Decision**: Run scheduled MySQL backups as CronJobs in the deployment package, encrypt backup artifacts, and upload to external object storage outside the cluster failure domain. Restore is a documented, tested Job/procedure run against a clean environment.
- **Rationale**: FR-030/SC-008 and clarification require off-cluster backup storage and clean-environment restore within RPO 1h/RTO 2h. CronJobs keep backup scheduling declarative; object storage credentials come from the external secret manager.
- **Alternatives considered**:
  - PVC snapshots only: fast, but often cluster/domain-coupled and insufficient alone for cluster-loss recovery.
  - In-cluster backup volume: fails the cluster-loss scenario.
  - Operator-managed ad hoc backups: workable, but not declarative or consistently verifiable.

## Decision 7: Health probes and rollout gates

- **Decision**: Use startup/readiness/liveness probes for all app workloads; MySQL/Redis expose exec/tcp/command health checks. App readiness reflects dependency ability to serve; liveness is process-level. Rollouts use RollingUpdate with `maxUnavailable: 0` for web/API and health-gated promotion.
- **Rationale**: FR-021–FR-023 and FR-005 require probe-gated traffic and safe rollouts. Spring Boot Actuator health groups map to readiness/liveness; web uses HTTP `/` or a lightweight health endpoint. Dependency-aware readiness prevents serving broken instances.
- **Alternatives considered**:
  - Liveness only: causes restart loops or traffic to unready pods.
  - Readiness only: wedged processes never recover.
  - Aggressive liveness on dependency failure: can cascade restarts during DB/cache incidents; readiness should remove traffic instead.

## Decision 8: Observability and verification

- **Decision**: Emit structured logs, Prometheus metrics, and OpenTelemetry traces with correlation IDs. Add ServiceMonitor/alert rules for availability, 5xx/latency, probe failures, certificate expiry, secret sync failures, backup failures, and data-service availability. Promotion requires a Deployment Verification Record artifact.
- **Rationale**: FR-024–FR-027 require diagnosable signals and explicit pass/fail evidence. The verification record closes `TBD-K8S-DEPLOY` and provides auditable promotion/rollback decisions.
- **Alternatives considered**:
  - Logs only: insufficient for SLO/alerting and rollout diagnosis.
  - Manual verification checklist without artifact: not auditable and easy to bypass.
  - Cluster-default monitoring only: may miss app-specific cert/secret/backup signals.

## Decision 9: Deployment scope boundaries

- **Decision**: Include web, api-service, auth, MySQL, and Redis. Exclude announcement, Kafka, Elasticsearch, mobile, and CI/CD pipeline implementation. Preserve existing Compose for dev/test.
- **Rationale**: Spec scope and assumptions explicitly bound the first release. Including auth is required because FR-012/FR-035 cover the credential-bearing internal hop; excluding adjacent systems avoids hidden dependencies while requiring integration non-breakage.
- **Alternatives considered**:
  - Deploy every compose service: expands risk and contradicts scope.
  - Exclude auth: would leave FR-012/TBD-K8S-DEPLOY uncloseable.
  - Replace Compose: unnecessary migration; constitution allows dev/test Compose with synthetic credentials.

## All NEEDS CLARIFICATION resolved

No unresolved technical clarifications remain for Phase 1 design. Implementation-time selections (specific mesh/secret operator/vendor) are captured as defaults/patterns and can be finalized in tasks without changing spec intent.
