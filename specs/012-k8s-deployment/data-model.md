# Data Model: Production Kubernetes Deployment

**Feature**: `012-k8s-deployment` | **Date**: 2026-12-03

> This feature is infrastructure-oriented. "Data model" describes deployment entities, configuration records, and verification artifacts, not application database tables.

## Entities

### Environment

| Field | Type | Required | Description |
|---|---|---:|---|
| `name` | enum(`dev`,`staging`,`production`) | yes | Deployment target. |
| `clusterId` | string | yes | Target cluster identifier. |
| `namespace` | string | yes | Namespace for the release. |
| `valuesFile` | path | yes | Environment-specific Helm values file. |
| `publicHosts` | object | yes | `webHost`, `apiHost`; production hosts use trusted certs. |
| `secretStoreRef` | string | yes | External secret store/cluster secret store reference. |
| `backupBucket` | string | yes (prod) | External object storage location outside cluster failure domain. |
| `imageRegistry` | string | yes | Registry hosting immutable versioned images. |
| `promotionGates` | string[] | yes | Required quality/security checks before promotion. |

**Validation rules**
- Production MUST NOT reuse dev/staging secret values or hosts.
- `backupBucket` MUST be outside cluster failure domain for production.

### Release

| Field | Type | Required | Description |
|---|---|---:|---|
| `releaseId` | string | yes | Unique release identifier (chart/app version + revision). |
| `chartVersion` | semver | yes | Helm chart version. |
| `appVersion` | semver/string | yes | Application version label. |
| `images` | map<workload,imageRef> | yes | Immutable image refs by digest/tag policy. |
| `previousReleaseId` | string | no | Known-good rollback target. |
| `status` | enum(`pending`,`deploying`,`verifying`,`healthy`,`failed`,`rolled_back`) | yes | Lifecycle state. |
| `createdAt` | datetime | yes | Release creation time. |
| `promotedAt` | datetime | no | Set only after verification passes. |

**Validation rules**
- Production images MUST be immutable and MUST NOT use floating tags.
- Promotion allowed only when status is `healthy` and verification record passes.

**State transitions**
- `pending -> deploying -> verifying -> healthy`
- `deploying|verifying -> failed`
- `failed|healthy -> rolled_back` (rollback to `previousReleaseId`)

### Workload

| Field | Type | Required | Description |
|---|---|---:|---|
| `name` | enum(`web`,`api-service`,`auth`,`mysql`,`redis`) | yes | Workload identity. |
| `kind` | enum(`Deployment`,`StatefulSet`) | yes | K8s controller kind. |
| `replicas` | int | yes | Desired replica count. |
| `resources` | object | yes | CPU/memory requests and limits. |
| `image` | string | cond | Required for app workloads. |
| `ports` | port[] | yes | Exposed container/service ports. |
| `exposure` | enum(`public`,`private`) | yes | Network exposure classification. |
| `probes` | object | yes | startup/readiness/liveness definitions. |
| `serviceIdentity` | string | cond | Required for API/Auth mTLS identity. |
| `storage` | pvcSpec[] | cond | Required for MySQL/Redis. |

**Validation rules**
- `mysql` and `redis` MUST be `private`, `StatefulSet`, with PVCs.
- `web` and `api-service` public entry only through ingress/gateway; no direct node/public exposure.
- `auth` is private; reachable only by allowed internal callers.

### SecretReference

| Field | Type | Required | Description |
|---|---|---:|---|
| `name` | string | yes | Logical secret name. |
| `externalPath` | string | yes | Path/key in external secret manager. |
| `targetSecret` | string | yes | Kubernetes Secret name created by sync operator. |
| `keys` | string[] | yes | Keys projected to workloads. |
| `consumers` | workload[] | yes | Workloads allowed to read it. |
| `rotationPolicy` | string | yes | Rotation cadence/trigger. |
| `required` | bool | yes | Missing/blank causes fail-closed startup. |

**Known required secrets**
- `DB_PASSWORD`, `DB_ROOT_PASSWORD`, `JWT_SECRET`, `INTERNAL_AUTH_TOKEN`, `AUTH_BACKFILL_LEGACY_ROOT_PASSWORD`.
- Backup object-storage credentials (name/value supplied per environment).

### Certificate

| Field | Type | Required | Description |
|---|---|---:|---|
| `name` | string | yes | Certificate resource name. |
| `hosts` | string[] | yes | DNS names covered. |
| `issuerRef` | string | yes | cert-manager issuer/cluster issuer. |
| `secretName` | string | yes | TLS secret name. |
| `validityWindow` | duration | yes | Expected cert lifetime. |
| `renewBefore` | duration | yes | Renewal lead time. |
| `expiryAlertDays` | int | yes | Alert threshold; >=14 days. |
| `status` | enum(`ready`,`pending`,`failed`,`expiring`) | yes | Operational state. |

**Validation rules**
- Public production hosts MUST use trusted certificates.
- Expiry alert MUST fire at least 14 days before expiry.

### HealthSignal

| Field | Type | Required | Description |
|---|---|---:|---|
| `workload` | workload | yes | Owning workload. |
| `type` | enum(`startup`,`readiness`,`liveness`) | yes | Probe type. |
| `endpointOrCommand` | string | yes | HTTP path or exec/tcp command. |
| `initialDelaySeconds` | int | yes | Probe delay. |
| `periodSeconds` | int | yes | Probe interval. |
| `failureThreshold` | int | yes | Fail threshold. |
| `gatesTraffic` | bool | yes | Readiness/startup true; liveness false. |
| `dependencyAware` | bool | yes | Readiness reflects dependency availability. |

### Backup

| Field | Type | Required | Description |
|---|---|---:|---|
| `backupId` | string | yes | Unique backup identifier. |
| `source` | enum(`mysql`) | yes | Authoritative source. |
| `schedule` | cron | yes | Scheduled run. |
| `storageUri` | uri | yes | External object storage URI outside cluster. |
| `createdAt` | datetime | yes | Backup timestamp. |
| `rpoHours` | number | yes | Target <= 1. |
| `rtoHours` | number | yes | Target <= 2. |
| `retention` | duration | yes | Retention period. |
| `encrypted` | bool | yes | Must be true. |
| `verificationStatus` | enum(`unverified`,`verified`,`failed`) | yes | Restore verification result. |
| `lastRestoreTestAt` | datetime | no | Last restore drill time. |

**Validation rules**
- `encrypted` MUST be true; storage MUST be outside cluster failure domain.
- Restore verification required before production sign-off and on defined cadence.

### DeploymentVerificationRecord

| Field | Type | Required | Description |
|---|---|---:|---|
| `recordId` | string | yes | Unique evidence record. |
| `releaseId` | string | yes | Release under verification. |
| `environment` | string | yes | Target environment. |
| `executedAt` | datetime | yes | Verification time. |
| `checks` | CheckResult[] | yes | Pass/fail items. |
| `overallResult` | enum(`pass`,`fail`) | yes | Promotion gate result. |
| `rollbackDecision` | enum(`not-needed`,`rolled-back`,`deferred`) | yes | Action taken. |
| `evidenceLinks` | uri[] | yes | Logs/metrics/screenshots/test output. |
| `approver` | string | yes | Human/operator identity. |

**CheckResult**

| Field | Type | Required | Description |
|---|---|---:|---|
| `name` | string | yes | e.g., `public-tls`, `http-redirect`, `internal-mtls`, `secret-sourcing`. |
| `result` | enum(`pass`,`fail`) | yes | Outcome. |
| `evidence` | string | yes | Concrete evidence reference. |
| `notes` | string | no | Failure detail or rollback rationale. |

## Relationships

- Environment has many Releases; Release belongs to one Environment.
- Release deploys many Workloads; Workload instances belong to one Release.
- SecretReference is consumed by one or more Workloads and scoped to an Environment.
- Certificate terminates public hosts for an Environment and gates public Workloads.
- HealthSignal belongs to a Workload and influences Release status.
- Backup belongs to Environment/MySQL source and is cited by DeploymentVerificationRecord.
- DeploymentVerificationRecord belongs to Release and Environment; it determines promotion.
