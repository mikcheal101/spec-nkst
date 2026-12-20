{{/*
Chart name and fully qualified release name helpers.
*/}}
{{- define "church-platform.name" -}}
{{- default .Chart.Name .Values.nameOverride | trunc 63 | trimSuffix "-" }}
{{- end }}

{{- define "church-platform.fullname" -}}
{{- if .Values.fullnameOverride }}
{{- .Values.fullnameOverride | trunc 63 | trimSuffix "-" }}
{{- else }}
{{- $name := default .Chart.Name .Values.nameOverride }}
{{- if contains $name .Release.Name }}
{{- .Release.Name | trunc 63 | trimSuffix "-" }}
{{- else }}
{{- printf "%s-%s" .Release.Name $name | trunc 63 | trimSuffix "-" }}
{{- end }}
{{- end }}
{{- end }}

{{- define "church-platform.chart" -}}
{{- printf "%s-%s" .Chart.Name .Chart.Version | replace "+" "_" | trunc 63 | trimSuffix "-" }}
{{- end }}

{{- define "church-platform.namespace" -}}
{{- default .Release.Namespace .Values.environment.namespace }}
{{- end }}

{{/*
Common labels and selectors.
*/}}
{{- define "church-platform.labels" -}}
helm.sh/chart: {{ include "church-platform.chart" . }}
{{ include "church-platform.selectorLabels" . }}
app.kubernetes.io/version: {{ .Chart.AppVersion | quote }}
app.kubernetes.io/managed-by: {{ .Release.Service }}
app.kubernetes.io/part-of: church-platform
church-platform/environment: {{ .Values.environment.name | quote }}
{{- end }}

{{- define "church-platform.selectorLabels" -}}
app.kubernetes.io/name: {{ include "church-platform.name" . }}
app.kubernetes.io/instance: {{ .Release.Name }}
{{- end }}

{{/*
Service account name used by every application workload.
*/}}
{{- define "church-platform.serviceAccountName" -}}
{{- if .Values.serviceAccount.create }}
{{- default (include "church-platform.fullname" .) .Values.serviceAccount.name }}
{{- else }}
{{- default "default" .Values.serviceAccount.name }}
{{- end }}
{{- end }}

{{/*
Dedicated workload identity per component (web, api-service, auth).
Usage: include "church-platform.workloadServiceAccountName" (dict "root" $ "component" "api-service")
*/}}
{{- define "church-platform.workloadServiceAccountName" -}}
{{- $root := .root -}}
{{- if $root.Values.serviceAccount.create }}
{{- printf "%s-%s" (include "church-platform.fullname" $root) .component | trunc 63 | trimSuffix "-" }}
{{- else }}
{{- default "default" $root.Values.serviceAccount.name }}
{{- end }}
{{- end }}

{{/*
Render an immutable image reference. A non-empty digest always wins over tag.
Usage: include "church-platform.image" (dict "root" $ "image" .Values.images.web)
*/}}
{{- define "church-platform.image" -}}
{{- $root := .root -}}
{{- $image := .image -}}
{{- $registry := $root.Values.images.registry -}}
{{- if hasKey $image "registry" -}}
{{- $registry = $image.registry -}}
{{- end -}}
{{- $ref := $image.repository -}}
{{- if $registry -}}
{{- $ref = printf "%s/%s" $registry $image.repository -}}
{{- end -}}
{{- if $image.digest -}}
{{- printf "%s@%s" $ref $image.digest -}}
{{- else -}}
{{- printf "%s:%s" $ref (toString $image.tag) -}}
{{- end -}}
{{- end }}

{{/*
Fully qualified in-cluster service names.
*/}}
{{- define "church-platform.webServiceName" -}}
{{- printf "%s-web" (include "church-platform.fullname" .) }}
{{- end }}

{{- define "church-platform.apiServiceName" -}}
{{- printf "%s-api-service" (include "church-platform.fullname" .) }}
{{- end }}

{{- define "church-platform.authServiceName" -}}
{{- printf "%s-auth" (include "church-platform.fullname" .) }}
{{- end }}

{{- define "church-platform.mysqlServiceName" -}}
{{- printf "%s-mysql" (include "church-platform.fullname" .) }}
{{- end }}

{{- define "church-platform.redisServiceName" -}}
{{- printf "%s-redis" (include "church-platform.fullname" .) }}
{{- end }}

{{/*
Audit database address. Empty auditDb.host renders the in-namespace service
name. Shared by the runtime ConfigMap and the migration Job so the two can
never target different endpoints.
*/}}
{{- define "church-platform.auditDbHost" -}}
{{- $ns := include "church-platform.namespace" . -}}
{{- default (printf "audit-db.%s.svc.cluster.local" $ns) .Values.auditDb.host -}}
{{- end }}

{{/*
JDBC TLS parameters for the MySQL-compatible databases. Encrypted transport is
mandatory when required: reject plaintext at the connector as well as at the
server. Public-key retrieval is only needed for the unencrypted local path.
*/}}
{{- define "church-platform.mysqlSslParams" -}}
{{- $sslMode := .Values.mysql.tls.sslMode | default "DISABLED" -}}
{{- ternary (printf "sslMode=%s&requireSSL=true&allowPublicKeyRetrieval=false&enabledTLSProtocols=TLSv1.2,TLSv1.3" $sslMode) "useSSL=false&allowPublicKeyRetrieval=true" .Values.mysql.tls.required -}}
{{- end }}

{{/*
Audit ledger JDBC URL. One definition for the runtime ConfigMap and the
migration Job: endpoint, port, database, and TLS parameters cannot drift.
*/}}
{{- define "church-platform.auditDbUrl" -}}
{{- printf "jdbc:mysql://%s:%v/%s?%s&serverTimezone=UTC&useLegacyDatetimeCode=false" (include "church-platform.auditDbHost" .) .Values.auditDb.port .Values.auditDb.database (include "church-platform.mysqlSslParams" .) -}}
{{- end }}

{{/*
Revision- and content-scoped audit-ledger migration Job name. The ledger
rollout gate reads this exact Job's status through the Kubernetes API, and the
Role that authorizes the read is scoped to the same name, so the three
references are rendered from this one helper and can never drift.

The content hash makes a changed Job a new object: `helm template | kubectl
apply` cannot keep a previous revision's immutable Job under the same name, and
two long release names no longer collide after the base name is truncated. A
template-only change that does not alter the material below still reuses the
name; a Helm upgrade bumps the revision anyway, and a plain `kubectl apply`
then fails visibly on the immutable Job fields instead of silently admitting
pods on the old Job.
*/}}
{{- define "church-platform.auditMigrationJobName" -}}
{{- $base := include "church-platform.fullname" . | trunc 18 | trimSuffix "-" -}}
{{- $hash := include "church-platform.auditMigrationSpecHash" . -}}
{{- printf "%s-audit-ledger-migration-%d-%s" $base (int .Release.Revision) $hash -}}
{{- end }}

{{/*
Content fingerprint of everything the audit-ledger migration Job consumes.
Every value that can change the Job spec MUST be listed here; omitting one
would let a spec change reuse the previous Job name. Maps serialize with sorted
keys (encoding/json), so the digest is stable across renders.
*/}}
{{- define "church-platform.auditMigrationSpecHash" -}}
{{- $material := dict
      "revision" (int .Release.Revision)
      "releaseKey" (include "church-platform.auditGateReleaseKey" .)
      "auditDbUrl" (include "church-platform.auditDbUrl" .)
      "auditDb" .Values.auditDb
      "migration" .Values.auditDb.migration
      "ledgerImage" (include "church-platform.image" (dict "root" . "image" .Values.images.auditLedger))
      "mysqlImage" (include "church-platform.image" (dict "root" . "image" .Values.mysql.migration.image))
      "imagePullPolicy" .Values.images.pullPolicy
      "imagePullSecrets" .Values.imagePullSecrets
      "podSecurityContext" .Values.podSecurityContext
      "containerSecurityContext" .Values.containerSecurityContext
      "ledgerResources" .Values.workloads.auditLedger.resources
      "mesh" (dict "enabled" .Values.mesh.enabled "injectSidecar" .Values.mesh.injectSidecar)
      "springProfiles" .Values.config.springProfiles
      "kafkaBootstrapServers" .Values.config.kafkaBootstrapServers
-}}
{{- $material | toJson | sha256sum | trunc 10 -}}
{{- end }}

{{/*
Identity of the audit-ledger gate in the external audit database. The run
record is keyed by this value, so two releases sharing one database can never
satisfy each other's rollout gate.
*/}}
{{- define "church-platform.auditGateReleaseKey" -}}
{{- printf "%s/%s" (include "church-platform.namespace" .) .Release.Name -}}
{{- end }}

{{/*
Secret name helpers.
*/}}
{{- define "church-platform.dbSecretName" -}}
{{- required "secrets.names.db is required" .Values.secrets.names.db }}
{{- end }}

{{- define "church-platform.authSecretName" -}}
{{- required "secrets.names.auth is required" .Values.secrets.names.auth }}
{{- end }}

{{- define "church-platform.backupSecretName" -}}
{{- required "secrets.names.backup is required" .Values.secrets.names.backup }}
{{- end }}

{{- define "church-platform.redisSecretName" -}}
{{- required "secrets.names.redis is required" .Values.secrets.names.redis }}
{{- end }}

{{- define "church-platform.metricsSecretName" -}}
{{- required "secrets.names.metrics is required" .Values.secrets.names.metrics }}
{{- end }}

{{/*
Fail closed when a secret-shaped key is placed in the non-secret config map, or
when an inline-secret escape hatch is introduced under `secrets`.
*/}}
{{- define "church-platform.validateNoInlineSecrets" -}}
{{- $root := . -}}
{{- range $key, $_ := $root.Values.config }}
{{- if regexMatch "(?i)(password|passwd|secret|token|private.?key|credential|access.?key)" $key }}
{{- fail (printf "config.%s looks like secret material; use secrets.refs and an ExternalSecret" $key) }}
{{- end }}
{{- end }}
{{- range $forbidden := list "values" "literals" "inline" "plaintext" }}
{{- if hasKey $root.Values.secrets $forbidden }}
{{- fail (printf "secrets.%s is not allowed; secrets must come from an external secret manager" $forbidden) }}
{{- end }}
{{- end }}
{{- end }}

{{/*
Certificate expiry alert threshold in hours (>= 14 days / 336h).
*/}}
{{/*
Refuse to restore into a live application database.
*/}}
{{/*
Ingress values that would render an invalid or downgraded edge.
*/}}
{{/*
failClosed without an external secret store would deploy workloads that
reference Secrets nobody creates; fail the render instead.
*/}}
{{- define "church-platform.validateSecretsMode" -}}
{{- if and .Values.secrets.external.failClosed (not .Values.secrets.external.enabled) }}
{{- fail "secrets.external.failClosed=true requires secrets.external.enabled=true" }}
{{- end }}
{{- end }}

{{- define "church-platform.validateIngress" -}}
{{- if and .Values.ingress.enabled (not .Values.ingress.publicApiPaths) }}
{{- fail "ingress.publicApiPaths must contain at least one path" }}
{{- end }}
{{- if and .Values.ingress.enabled .Values.ingress.tls.enabled (not .Values.ingress.tls.cipherSuites) }}
{{- fail "ingress.tls.cipherSuites must not be empty" }}
{{- end }}
{{- if lt (float64 .Values.ingress.tls.preferredVersion) (float64 .Values.ingress.tls.minVersion) }}
{{- fail "ingress.tls.preferredVersion must be >= minVersion" }}
{{- end }}
{{- end }}

{{- define "church-platform.validateRestoreTarget" -}}
{{- if and .Values.restore.enabled .Values.restore.targetDatabase (not .Values.restore.allowOverwriteLive) }}
{{- $live := list .Values.mysql.auth.database }}
{{- range .Values.mysql.auth.additionalDatabases }}
{{- $live = append $live . }}
{{- end }}
{{- if has .Values.restore.targetDatabase $live }}
{{- fail (printf "restore.targetDatabase %q is a live application database; set restore.allowOverwriteLive=true only for a deliberate overwrite" .Values.restore.targetDatabase) }}
{{- end }}
{{- end }}
{{- end }}

{{- define "church-platform.certExpiryHours" -}}
{{- mul (int .Values.observability.alerts.certificateExpiryDays) 24 }}
{{- end }}

{{/*
Fail closed when production is rendered without required security settings.
This guard runs from NOTES.txt so `helm template` surfaces it too.
*/}}
{{- define "church-platform.validateProduction" -}}
{{- if eq .Values.environment.name "production" }}
{{- if not .Values.ingress.tls.enabled }}
{{- fail "production requires ingress.tls.enabled=true" }}
{{- end }}
{{- if not .Values.mysql.tls.required }}
{{- fail "production requires mysql.tls.required=true" }}
{{- end }}
{{- if ne .Values.mysql.tls.sslMode "REQUIRED" }}
{{- fail "production supports mysql.tls.sslMode=REQUIRED only; VERIFY_CA/VERIFY_IDENTITY need a client truststore this chart does not provision" }}
{{- end }}
{{- if not (has .Values.ingress.tls.minVersion (list "1.2" "1.3")) }}
{{- fail "production requires ingress.tls.minVersion of 1.2 or 1.3" }}
{{- end }}
{{- if not .Values.mysql.storage.encryptedAtRest }}
{{- fail "production requires mysql.storage.encryptedAtRest=true" }}
{{- end }}
{{- if not .Values.redis.persistence.encryptedAtRest }}
{{- fail "production requires redis.persistence.encryptedAtRest=true" }}
{{- end }}
{{- if not .Values.redis.tls.enabled }}
{{- fail "production requires redis.tls.enabled=true" }}
{{- end }}
{{- if not .Values.redis.auth.enabled }}
{{- fail "production requires redis.auth.enabled=true" }}
{{- end }}
{{- if not .Values.networkPolicy.enabled }}
{{- fail "production requires networkPolicy.enabled=true" }}
{{- end }}
{{- if not .Values.serviceAccount.create }}
{{- fail "production requires a dedicated ServiceAccount (serviceAccount.create=true)" }}
{{- end }}
{{- if .Values.serviceAccount.automountServiceAccountToken }}
{{- fail "production requires serviceAccount.automountServiceAccountToken=false" }}
{{- end }}
{{- if not .Values.podSecurityContext.runAsNonRoot }}
{{- fail "production requires podSecurityContext.runAsNonRoot=true" }}
{{- end }}
{{- if ne (default "" .Values.podSecurityContext.seccompProfile.type) "RuntimeDefault" }}
{{- fail "production requires podSecurityContext.seccompProfile.type=RuntimeDefault" }}
{{- end }}
{{- if .Values.containerSecurityContext.allowPrivilegeEscalation }}
{{- fail "production forbids containerSecurityContext.allowPrivilegeEscalation=true" }}
{{- end }}
{{- if .Values.containerSecurityContext.privileged }}
{{- fail "production forbids privileged containers" }}
{{- end }}
{{- if not (has "ALL" .Values.containerSecurityContext.capabilities.drop) }}
{{- fail "production requires containerSecurityContext.capabilities.drop to include ALL" }}
{{- end }}
{{- if and .Values.mesh.enabled (ne .Values.mesh.apiAuthMtlsMode "STRICT") }}
{{- fail "production requires mesh.apiAuthMtlsMode=STRICT when the mesh is enabled" }}
{{- end }}
{{- $expectedNamespace := dict "dev" "church-platform-dev" "staging" "church-platform-staging" "production" "church-platform" }}
{{- if ne .Values.environment.namespace (get $expectedNamespace .Values.environment.name) }}
{{- fail (printf "production environment.namespace must be %s" (get $expectedNamespace .Values.environment.name)) }}
{{- end }}
{{- if not .Values.secrets.external.enabled }}
{{- fail "production requires secrets.external.enabled=true" }}
{{- end }}
{{- if not .Values.secrets.external.failClosed }}
{{- fail "production requires secrets.external.failClosed=true" }}
{{- end }}
{{- if lt (int .Values.observability.alerts.certificateExpiryDays) 14 }}
{{- fail "production requires observability.alerts.certificateExpiryDays >= 14" }}
{{- end }}
{{- $missing := list }}
{{- range $name := list "web" "apiService" "auth" "auditLedger" }}
{{- $img := index $.Values.images $name }}
{{- if or (not $img.digest) (not (regexMatch "^sha256:[a-f0-9]{64}$" $img.digest)) }}
{{- $missing = append $missing $name }}
{{- end }}
{{- if eq $img.digest "sha256:0000000000000000000000000000000000000000000000000000000000000000" }}
{{- fail (printf "production image digest for %s is a placeholder" $name) }}
{{- end }}
{{- end }}
{{- if $missing }}
{{- fail (printf "production requires sha256 image digests for: %s" (join ", " $missing)) }}
{{- end }}
{{- end }}
{{- end }}
