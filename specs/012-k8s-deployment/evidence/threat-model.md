# Principle XI Threat Model — Production Kubernetes Deployment

**Feature**: `012-k8s-deployment`
**Owner**: Platform Engineering
**Canonical evidence owner**: [`contracts/deployment-verification-contract.md`](../contracts/deployment-verification-contract.md)

This threat model covers deployment-induced attack surface. It does not redefine
application authorization logic; it verifies that deployment changes preserve the
existing auth, church-scoping, and data-ownership boundaries (FR-036, Principle XI).

Every negative test below must record the **exact** denial/failure status or error code
and assert **zero unauthorized side effects** (no data read/write, no state change, no
credential disclosure). A test that only observes "it failed" without a status or side-effect
check is not acceptable evidence.

## 1. IDOR / cross-tenant (church-scoping) bypass

| Item | Detail |
|---|---|
| Vector | Deployment config exposes an internal surface, disables an authorization filter, or routes a request to the wrong service so an object can be fetched without church scoping. |
| Control | Ingress routes only approved public prefixes to api-service/auth; private endpoints stay on internal services; existing authz filters unchanged. |
| Negative test | As an authenticated user from church A, request a church B resource by ID through the public edge. Assert HTTP `403` (or `404` for non-disclosing lookups) and verify the target row/version is unchanged. |
| Evidence | `deploy/scripts/verify-authz-boundaries.sh` output; audit-log excerpt showing denial. |

## 2. Privilege escalation

| Item | Detail |
|---|---|
| Vector | Workload identity, RBAC, or service account change grants a pod or user more privilege than before; or a public path reaches an admin/management endpoint. |
| Control | Dedicated least-privilege service accounts (`web`, `api-service`, `auth`); no cluster-admin bindings; `automountServiceAccountToken=false`; admin/debug/management surfaces not routed publicly. |
| Negative test | Attempt a privileged/admin operation with a non-privileged token and from the public edge. Assert HTTP `403` (or `404` for hidden routes) and confirm no role/permission record changed. |
| Evidence | `verify-authz-boundaries.sh`; `kubectl auth can-i --list` output for each service account. |

## 3. mTLS / INTERNAL_AUTH_TOKEN bypass on API→Auth

| Item | Detail |
|---|---|
| Vector | Plaintext or non-mesh pod calls auth's credential endpoints; or a caller omits/forges `INTERNAL_AUTH_TOKEN`. |
| Control | STRICT mTLS PeerAuthentication for the api-service→auth path; AuthorizationPolicy restricts callers to the api-service identity; token required and fail-closed. |
| Negative test | From a non-mesh/unexpected-identity pod, call `auth:81` internal credential endpoint. Assert connection rejected (`503`/reset/TLS handshake failure) or HTTP `401`/`403`; assert no token/session issued. Also call with a missing/blank token and assert HTTP `401`/`403`. |
| Evidence | `deploy/scripts/verify-network-tls.sh`; mesh policy status; auth access logs. |

## 4. Secret leakage

| Item | Detail |
|---|---|
| Vector | Secret rendered into a manifest, image layer, log line, error response, telemetry attribute, deployment output, or client-visible state. |
| Control | ExternalSecret only; no secret literals in values/manifests; secretKeyRef env/volume; structured logging redaction; secret scan gate before promotion. |
| Negative test | Scan rendered manifests, images, logs, error responses, telemetry, `helm get manifest/all`, and client-visible responses before, during, and after rotation. Assert 0 matches for known canary secret values. |
| Evidence | `deploy/scripts/verify-secrets.sh` scan output; rotation log with elapsed time (SC-007). |

## 5. Exposed ports / internal surface exposure

| Item | Detail |
|---|---|
| Vector | MySQL, Redis, auth, gRPC (7075), actuator/management, debug, or admin endpoints become reachable from the public internet or from unrelated pods. |
| Control | ClusterIP-only data services; deny-by-default NetworkPolicy; ingress exposes only web root and approved `/api` prefixes; no hostNetwork/hostPort. |
| Negative test | From outside the cluster, connect to MySQL `3306`, Redis `6379`, auth `81`, gRPC `7075`. Assert connection refused/timeout. From ingress, request internal-only API surfaces. Assert HTTP `404` and no response body data leak. |
| Evidence | `verify-network-tls.sh`; `kubectl get svc` showing ClusterIP; ingress route review. |

## 6. Certificate expiry / TLS downgrade

| Item | Detail |
|---|---|
| Vector | Certificate expires unnoticed, or an obsolete protocol/weak cipher is accepted. |
| Control | cert-manager renewal (`renewBefore`), alert at >=14 days (336h) from `notAfter`/cert-manager metrics, TLS 1.2+ (1.3 preferred), TLS 1.0/1.1/SSL and NULL/EXPORT/RC4/3DES rejected. |
| Negative test | Force TLS 1.0/1.1 and weak cipher handshakes. Assert handshake failure with exact client error and no plaintext app content. Test-fire the expiry alert with a synthetic certificate and assert it fires at the configured threshold. |
| Evidence | `verify-network-tls.sh`; `PrometheusRule` config; alert test-fire output (SC-012). |

## 7. Plaintext database/cache transport

| Item | Detail |
|---|---|
| Vector | Production app connects to MySQL/Redis without TLS, allowing credential/data interception. |
| Control | `mysql.tls.required=true`, JDBC `sslMode=REQUIRED` (upgrade to `VERIFY_CA`/`VERIFY_IDENTITY` once a CA Secret is provisioned), `requireSSL=true`, `allowPublicKeyRetrieval=false`, MySQL `--require-secure-transport=ON`; plaintext connection attempts rejected. |
| Negative test | Attempt a plaintext MySQL connection to the production endpoint. Assert server/client rejection (for example MySQL `ERROR 3159 (HY000): Connections using insecure transport are prohibited` or TLS-required handshake failure) and verify no rows were read. |
| Evidence | `verify-network-tls.sh`; JDBC URL/config in rendered ConfigMap. |

## 8. Migration / rollout race

| Item | Detail |
|---|---|
| Vector | App pods start before an additive migration completes, or a failed migration is bypassed, corrupting data or serving an inconsistent schema. |
| Control | Pre-rollout migration Job/hook with additive/idempotent statements; no `--atomic` (a failed release stays failed and is fixed forward, never rolled back across a migration); failed migration blocks promotion; no destructive DDL. |
| Negative test | Inject a failing migration in staging. Assert the Job fails, the Helm release is left failed without rollback, application pods do not roll forward, and existing rows/checksums are unchanged. Run migration twice and assert idempotent success. |
| Evidence | `verify-rollout.sh`; migration Job logs; data-integrity query; `helm history`. |

## 9. Revoked signing key / compromised credential

| Item | Detail |
|---|---|
| Vector | A revoked JWT signing key or compromised credential remains usable after rotation, or rotation requires an image rebuild/plaintext exposure. |
| Control | External secret rotation; workloads reload the secret; rotated values verified in use before promotion; no rebuild; 0 plaintext exposure. |
| Negative test | Rotate the JWT signing key; assert tokens signed with the old key are rejected (`401`) after propagation, new tokens work, no rebuild occurred, and scans find 0 plaintext values. Capture elapsed recovery time. |
| Evidence | `verify-secrets.sh` rotation log (FR-037, SC-007). |

## 10. FR-036 negative verification matrix

`deploy/scripts/verify-authz-boundaries.sh` produces the `authz-boundaries` evidence for
deployment changes. Every row must record the exact status and a zero-side-effect assertion.

| Test | Input | Expected result | Side-effect assertion |
|---|---|---|---|
| Cross-church IDOR | Church A token + church B resource path | HTTP `403`, or `404` for non-disclosing lookups | `CROSS_CHURCH_STATE_CMD` hash identical before/after; response contains no `churchId` payload |
| Privilege escalation | Non-admin token + privileged method/path | HTTP `401`, `403`, or `404` | `RBAC_STATE_CMD` hash identical before/after |
| Internal surface | Public API/web edge + `/api/v1/internal/scopes`, `/internal/v1/credentials`, `/actuator/health` | HTTP `404`, no scope/credential/actuator body | No token, scope, or health data returned |
| Out-of-scope service | Web edge + `/api/v1/announcements` | HTTP `503`, no SPA index fallback | Response is the JSON unavailable envelope, not application HTML |
| Workload identity | `kubectl auth can-i --list` for each workload service account | No wildcard verbs/resources and no `cluster-admin` | `create clusterrolebindings` returns `no` |
| Cluster bindings | ClusterRoleBindings referencing `web`/`api-service`/`auth` SAs | None | No cluster-scoped grant exists |
| Audit trail | Configured audit-log query | Denial event present | Event identifies the denied principal and resource |

A skipped row is not promotable: run the script with `--promotion` so any skipped check fails
the gate. Tokens and fixture IDs are supplied at run time and MUST NOT be committed.

## Residual risks and assumptions

- The service mesh, External Secrets Operator, cert-manager, ingress controller, and
  Prometheus stack are platform-provided and assumed correctly configured; this chart
  configures policy but cannot replace a missing control plane component.
- Kafka, Elasticsearch, and the announcement service are out of scope for this release;
  the chart accepts external endpoints through non-secret config but does not deploy them.
- Multi-region disaster recovery is out of scope; backups are stored outside the cluster
  failure domain and restore drills are required before first production promotion.
