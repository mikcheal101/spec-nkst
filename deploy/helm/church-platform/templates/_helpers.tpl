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
{{- if not (has .Values.mysql.tls.sslMode (list "REQUIRED" "VERIFY_CA" "VERIFY_IDENTITY")) }}
{{- fail "production requires mysql.tls.sslMode of REQUIRED, VERIFY_CA, or VERIFY_IDENTITY" }}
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
{{- range $name := list "web" "apiService" "auth" }}
{{- $img := index $.Values.images $name }}
{{- if not $img.digest }}
{{- $missing = append $missing $name }}
{{- end }}
{{- end }}
{{- if $missing }}
{{- fail (printf "production requires image digests for: %s" (join ", " $missing)) }}
{{- end }}
{{- end }}
{{- end }}
