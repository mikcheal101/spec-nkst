#!/usr/bin/env bash
# Validate Helm rendering for every environment values file and enforce the
# environment/security contract that cannot be expressed in templates alone.
set -euo pipefail
umask 077

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"
# Overridable so the negative proofs can run the same assertions against a
# deliberately broken copy of the chart.
CHART_DIR="${CHART_DIR:-${REPO_ROOT}/deploy/helm/church-platform}"
CONTRACT="${REPO_ROOT}/specs/012-k8s-deployment/contracts/deployment-verification-contract.md"

RELEASE="${RELEASE:-church-platform}"
ENVIRONMENTS="${ENVIRONMENTS:-dev staging production}"
KEEP_RENDER="${KEEP_RENDER:-false}"

EXPECTED_CHECKS=(
  public-tls
  http-redirect
  internal-mtls
  dependency-connectivity
  probe-behavior
  secret-sourcing
  secret-rotation
  backup-restore-readiness
  migration-gate
  authz-boundaries
  promotion-gate
  storage-encryption
  availability-sli
  observability-alerting
  internal-surface-exposure
  rollout-timing
)

log()  { printf '[validate-helm] %s\n' "$*"; }
fail() { printf '[validate-helm] ERROR: %s\n' "$*" >&2; exit 1; }

# Print the sorted `key: value` lines of one indented YAML mapping block,
# starting after the first line matching start_re and ending at the next line
# with the same or lower indentation.
labels_block() {
  local file="$1" start_re="$2"
  awk -v start_re="${start_re}" '
    inblock {
      if ($0 ~ /^[[:space:]]*$/ || $0 ~ /^[[:space:]]*#/) next
      match($0, /[^ ]/)
      if (RSTART - 1 <= indent) { inblock = 0; next }
      gsub(/^[[:space:]]+/, "")
      print
      next
    }
    $0 ~ start_re { inblock = 1; match($0, /[^ ]/); indent = RSTART - 1 }
  ' "${file}" | sort
}

# Extract one rendered document (matched by kind and metadata name regex) into
# a file. Returns non-zero when the document is absent.
extract_doc() {
  local rendered="$1" kind="$2" name_re="$3" out="$4"
  awk -v kind="${kind}" -v name_re="${name_re}" -v out="${out}" '
    function flush() {
      if (cur_kind == kind && cur_name ~ name_re) {
        printf "%s", buf > out
        found = 1
      }
      buf = ""; cur_kind = ""; cur_name = ""
    }
    /^---[[:space:]]*$/ { flush(); next }
    {
      buf = buf $0 "\n"
      if (cur_kind == "" && $0 ~ /^kind: /) cur_kind = substr($0, 7)
      if (cur_name == "" && $0 ~ /^  name: /) cur_name = substr($0, 9)
    }
    END { flush(); exit(found ? 0 : 1) }
  ' "${rendered}"
}

command -v helm >/dev/null 2>&1 || fail "helm is required"

[[ -d "${CHART_DIR}" ]] || fail "chart not found at ${CHART_DIR}"
[[ -f "${CONTRACT}" ]] || fail "verification contract not found at ${CONTRACT}"

# The chart must render with its default values: that is the pre-push command
# in AGENTS.md and the baseline every environment values file builds on.
helm lint "${CHART_DIR}" >/dev/null \
  || fail "chart does not lint with the default values"
helm template "${RELEASE}" "${CHART_DIR}" >/dev/null \
  || fail "chart does not render with the default values"

WORK_DIR="$(mktemp -d "${TMPDIR:-/tmp}/church-helm-render.XXXXXX")"
cleanup() {
  if [[ "${KEEP_RENDER}" == "true" ]]; then
    log "rendered output kept at ${WORK_DIR}"
  else
    rm -rf "${WORK_DIR}"
  fi
}
trap cleanup EXIT

namespace_for() {
  case "$1" in
    dev)        printf 'church-platform-dev' ;;
    staging)    printf 'church-platform-staging' ;;
    production) printf 'church-platform' ;;
    *)          printf 'church-platform-%s' "$1" ;;
  esac
}

# 1. Canonical 16-check set must agree across contract, values.yaml, and this script.
contract_checks="$(
  awk '/^## Required Checks/{f=1;next}/^## Promotion Rule/{f=0}f' "${CONTRACT}" \
    | grep -oE '^\| `[a-z0-9-]+`' \
    | sed -E 's/^\| `//; s/`$//' \
    | sort
)"
[[ -n "${contract_checks}" ]] || fail "could not extract required checks from contract"

expected_sorted="$(printf '%s\n' "${EXPECTED_CHECKS[@]}" | sort)"
if [[ "${contract_checks}" != "${expected_sorted}" ]]; then
  fail "contract required checks drifted from the canonical 16-check set"
fi

for check in "${EXPECTED_CHECKS[@]}"; do
  grep -q -- "- ${check}$" "${CHART_DIR}/values.yaml" \
    || fail "values.yaml verification.requiredChecks is missing '${check}'"
done

# 2. Lint and render each environment.
for env_name in ${ENVIRONMENTS}; do
  values_file="${CHART_DIR}/values-${env_name}.yaml"
  [[ -f "${values_file}" ]] || fail "missing values file ${values_file}"
  ns="$(namespace_for "${env_name}")"
  rendered="${WORK_DIR}/${env_name}.yaml"

  # Production refuses placeholder digests. Render with synthetic, correctly
  # formatted digests so the rest of the chart can be validated, then assert
  # below that the real placeholder values are rejected.
  render_args=()
  if [[ "${env_name}" == "production" ]]; then
    render_args=(
      --set "images.web.digest=sha256:$(printf 'a%.0s' {1..64})"
      --set "images.apiService.digest=sha256:$(printf 'b%.0s' {1..64})"
      --set "images.auth.digest=sha256:$(printf 'c%.0s' {1..64})"
      --set "images.auditLedger.digest=sha256:$(printf 'd%.0s' {1..64})"
    )
  fi

  log "helm lint (${env_name})"
  helm lint "${CHART_DIR}" --values "${values_file}" --strict ${render_args[@]+"${render_args[@]}"} >/dev/null

  log "helm template (${env_name})"
  helm template "${RELEASE}" "${CHART_DIR}" \
    --namespace "${ns}" \
    --values "${values_file}" ${render_args[@]+"${render_args[@]}"} >"${rendered}"

  [[ -s "${rendered}" ]] || fail "empty render for ${env_name}"

  for kind in Deployment StatefulSet Service ConfigMap NetworkPolicy PodDisruptionBudget ServiceMonitor PrometheusRule CronJob; do
    grep -q "kind: ${kind}" "${rendered}" \
      || fail "${env_name} render is missing ${kind}"
  done

  # Default-deny baseline must always be present when NetworkPolicy is enabled.
  grep -q "default-deny" "${rendered}" \
    || fail "${env_name} render is missing deny-by-default NetworkPolicy"

  # Secrets must never be rendered as literal values. A Kubernetes volume source
  # (`secret:` followed by `secretName:`) is not a literal; require an inline value.
  if grep -Eiq '^[[:space:]]*(password|secret|token|jwtSecret|internalAuthToken)[[:space:]]*:[[:space:]]*[^[:space:]]' "${rendered}"; then
    fail "${env_name} render contains a secret-shaped literal key"
  fi

  # The web gateway must not forward client-supplied identity headers from a
  # proxying location: nginx drops server-level proxy_set_header clears as soon
  # as a location declares its own.
  log "web nginx trust boundary (${env_name})"
  "${SCRIPT_DIR}/check-web-nginx-trust-boundary.sh" "${rendered}"

  # The web gateway no longer routes to the audit ledger; a stale upstream name
  # would make nginx fail to resolve it at startup.
  if grep -q "audit_ledger_service" "${rendered}"; then
    fail "${env_name} render still references the removed audit_ledger_service upstream"
  fi

  # Audit-ledger migration boundary: schema migration runs in a revision-scoped
  # Job with the migration identity; the runtime Deployment must neither
  # receive that identity nor run Liquibase.
  log "audit-ledger migration boundary (${env_name})"
  ledger_deployment="${WORK_DIR}/${env_name}-audit-ledger-deployment.yaml"
  ledger_config="${WORK_DIR}/${env_name}-audit-ledger-config.yaml"
  ledger_migration="${WORK_DIR}/${env_name}-audit-ledger-migration.yaml"
  ledger_migration_policy="${WORK_DIR}/${env_name}-audit-ledger-migration-policy.yaml"
  ledger_policy="${WORK_DIR}/${env_name}-audit-ledger-policy.yaml"
  ledger_role="${WORK_DIR}/${env_name}-audit-ledger-gate-role.yaml"
  ledger_role_binding="${WORK_DIR}/${env_name}-audit-ledger-gate-rolebinding.yaml"
  extract_doc "${rendered}" "Deployment" "-audit-ledger$" "${ledger_deployment}" \
    || fail "${env_name} render is missing the audit-ledger Deployment"
  extract_doc "${rendered}" "ConfigMap" "-audit-ledger-config$" "${ledger_config}" \
    || fail "${env_name} render is missing the audit-ledger ConfigMap"
  extract_doc "${rendered}" "Job" "-audit-ledger-migration-[0-9]+-[a-f0-9]+$" "${ledger_migration}" \
    || fail "${env_name} render is missing the audit-ledger migration Job"
  extract_doc "${rendered}" "NetworkPolicy" "-audit-ledger-migration$" "${ledger_migration_policy}" \
    || fail "${env_name} render is missing the audit-ledger migration NetworkPolicy"
  extract_doc "${rendered}" "NetworkPolicy" "-audit-ledger$" "${ledger_policy}" \
    || fail "${env_name} render is missing the audit-ledger NetworkPolicy"
  extract_doc "${rendered}" "Role" "-audit-ledger-gate$" "${ledger_role}" \
    || fail "${env_name} render is missing the audit-ledger gate Role"
  extract_doc "${rendered}" "RoleBinding" "-audit-ledger-gate$" "${ledger_role_binding}" \
    || fail "${env_name} render is missing the audit-ledger gate RoleBinding"

  for key in SPRING_LIQUIBASE_USER SPRING_LIQUIBASE_PASSWORD AUDIT_DB_MIGRATOR_PASSWORD; do
    if grep -q -- "${key}" "${ledger_deployment}"; then
      fail "${env_name} audit-ledger Deployment still carries ${key}"
    fi
  done
  if ! grep -A1 -- '- name: SPRING_LIQUIBASE_ENABLED' "${ledger_deployment}" | grep -q 'value: "false"'; then
    fail "${env_name} audit-ledger Deployment must set SPRING_LIQUIBASE_ENABLED to \"false\""
  fi

  # The Job is a regular release resource. A Helm hook cannot consume
  # release-scoped ConfigMaps/Secrets (External Secrets syncs after install) or
  # wait for an externally provisioned audit database.
  if grep -q 'helm.sh/hook' "${ledger_migration}"; then
    fail "${env_name} audit-ledger migration Job must not be a Helm hook"
  fi
  # The completed Job object is the rollout gate record: a TTL would delete it
  # and leave every later ledger pod restart unable to prove this revision ran.
  if grep -q 'ttlSecondsAfterFinished:' "${ledger_migration}"; then
    fail "${env_name} audit-ledger migration Job must not set ttlSecondsAfterFinished (the completed Job is the gate record)"
  fi
  grep -q 'name: wait-for-migration-dependencies' "${ledger_migration}" \
    || fail "${env_name} audit-ledger migration Job must wait for the audit DB and Secret"
  grep -A3 -- '- name: audit-db-credentials' "${ledger_migration}" | grep -q 'optional: true' \
    || fail "${env_name} audit-ledger migration Job must mount the audit Secret as optional"
  if grep -q 'configMapRef' "${ledger_migration}"; then
    fail "${env_name} audit-ledger migration Job must not read release ConfigMaps"
  fi
  for needle in 'name: SPRING_LIQUIBASE_USER' 'key: AUDIT_DB_MIGRATOR_PASSWORD' '--migration.only=true'; do
    grep -q -- "${needle}" "${ledger_migration}" \
      || fail "${env_name} audit-ledger migration Job is missing ${needle}"
  done

  # The Job must target the same endpoint as the runtime ConfigMap, from the
  # same values helper: an upgrade can never migrate the previous target.
  config_url="$(sed -n 's/^  SPRING_DATASOURCE_URL:[[:space:]]*//p' "${ledger_config}" | tr -d '"' | head -1)"
  job_url="$(awk '/- name: SPRING_DATASOURCE_URL$/{f=1;next} f && /value:/{sub(/^[[:space:]]*value:[[:space:]]*/,""); gsub(/"/,""); print; exit}' "${ledger_migration}")"
  [[ -n "${config_url}" ]] || fail "${env_name} audit-ledger ConfigMap has no datasource URL"
  [[ "${job_url}" == "${config_url}" ]] \
    || fail "${env_name} migration Job datasource URL drifts from the runtime ConfigMap (${job_url} != ${config_url})"
  audit_port="$(printf '%s\n' "${config_url}" | sed -E 's#^jdbc:mysql://[^/:]+:([0-9]+)/.*#\1#')"
  [[ "${audit_port}" =~ ^[0-9]+$ ]] || fail "${env_name} cannot derive the audit DB port from ${config_url}"

  # The ledger rollout gate is THIS release's migration Job status, read from
  # the Kubernetes API. A marker row in the external audit database is
  # rejected by design: a bare revision key can be inherited from a previous
  # lifecycle, another release sharing the database, or a backup restore, and
  # a retried pod could re-run Liquibase while a durable marker admits pods.
  log "audit-ledger rollout gate (${env_name})"
  migration_init="$(awk '
    /^      initContainers:$/ { in_init = 1; next }
    /^      containers:$/ { in_init = 0 }
    in_init { print }
  ' "${ledger_deployment}")"
  grep -q -- '- name: wait-for-migration$' <<<"${migration_init}" \
    || fail "${env_name} audit-ledger Deployment must gate the rollout (wait-for-migration init container)"
  if grep -q 'schema_migration_gate' <<<"${migration_init}"; then
    fail "${env_name} audit-ledger rollout gate must not accept a database marker (stale rows survive reinstalls and restores)"
  fi
  grep -q 'apis/batch/v1/namespaces/.*/jobs/' <<<"${migration_init}" \
    || fail "${env_name} audit-ledger rollout gate must read the migration Job from the Kubernetes API"
  grep -q '"type":"Complete"' <<<"${migration_init}" \
    || fail "${env_name} audit-ledger rollout gate must require the Job's Complete condition"
  grep -q '"status":"True"' <<<"${migration_init}" \
    || fail "${env_name} audit-ledger rollout gate must require Complete=True"
  grep -q '"type":"Failed"' <<<"${migration_init}" \
    || fail "${env_name} audit-ledger rollout gate must fail fast on a Failed Job"
  grep -q 'while :; do' <<<"${migration_init}" \
    || fail "${env_name} audit-ledger rollout gate must poll until the Job completes"
  if grep -q 'break' <<<"${migration_init}"; then
    fail "${env_name} audit-ledger rollout gate must not break out of the poll loop"
  fi
  grep -q 'sleep "${POLL_SECONDS}"' <<<"${migration_init}" \
    || fail "${env_name} audit-ledger rollout gate must poll with a bounded interval"
  grep -q 'deadline=$(( SECONDS + WAIT_TIMEOUT_SECONDS ))' <<<"${migration_init}" \
    || fail "${env_name} audit-ledger rollout gate must bound the wait"
  grep -q 'SECONDS >= deadline' <<<"${migration_init}" \
    || fail "${env_name} audit-ledger rollout gate must enforce the deadline"
  grep -q 'timed out after' <<<"${migration_init}" \
    || fail "${env_name} audit-ledger rollout gate must fail with a diagnostic instead of waiting silently"
  grep -q 'schema_migration_run' <<<"${migration_init}" \
    || fail "${env_name} audit-ledger rollout gate must verify the migration run record (a restored database must not admit pods)"
  grep -q 'recorded_at >=' <<<"${migration_init}" \
    || fail "${env_name} audit-ledger rollout gate must require a run record newer than the Job start"
  grep -qF 's/.*"startTime":"\([^"]*\)".*/\1/p' <<<"${migration_init}" \
    || fail "${env_name} audit-ledger rollout gate must compare the run record with the Job startTime"
  # The run-record query is the gate's only evidence that THIS Job migrated
  # THIS database. Every predicate is asserted: a query that dropped the
  # release key, the revision, the Job identity, the Job start time, or that
  # widened the clock-skew window would admit a record from another release,
  # another Job, or a restored database.
  grep -qF "release_key='\${AUDIT_DB_RELEASE_KEY}'" <<<"${migration_init}" \
    || fail "${env_name} audit-ledger rollout gate must scope the run record to this release"
  grep -qF 'revision=${MIGRATION_REVISION}' <<<"${migration_init}" \
    || fail "${env_name} audit-ledger rollout gate must scope the run record to this revision"
  grep -qF "job_name='\${MIGRATION_JOB_NAME}'" <<<"${migration_init}" \
    || fail "${env_name} audit-ledger rollout gate must scope the run record to this Job"
  grep -qF "recorded_at >= '\${start_sql}'" <<<"${migration_init}" \
    || fail "${env_name} audit-ledger rollout gate must compare the run record with the Job startTime"
  grep -qF 'INTERVAL 300 SECOND' <<<"${migration_init}" \
    || fail "${env_name} audit-ledger rollout gate must allow only the bounded clock-skew window"
  # The DB verification must not be able to hang past the gate deadline: a
  # metadata lock or a silent server is bounded by the client read timeout and
  # the session statement/lock-wait limits.
  grep -qF -- '--read-timeout="${db_timeout}"' <<<"${migration_init}" \
    || fail "${env_name} audit-ledger rollout gate DB verification must set a client read timeout"
  grep -qF 'max_execution_time=$(( db_timeout * 1000 ))' <<<"${migration_init}" \
    || fail "${env_name} audit-ledger rollout gate DB verification must bound the statement"
  grep -qF 'lock_wait_timeout=${db_timeout}' <<<"${migration_init}" \
    || fail "${env_name} audit-ledger rollout gate DB verification must bound metadata-lock waits"
  # The 30 s clamp is what keeps the DB verification inside the gate budget
  # even when WAIT_TIMEOUT_SECONDS is large; deleting it must not pass.
  grep -qF 'db_timeout="${WAIT_TIMEOUT_SECONDS}"' <<<"${migration_init}" \
    || fail "${env_name} audit-ledger rollout gate DB timeout must derive from WAIT_TIMEOUT_SECONDS"
  grep -qF 'if [ "${db_timeout}" -gt 30 ]; then db_timeout=30; fi' <<<"${migration_init}" \
    || fail "${env_name} audit-ledger rollout gate must clamp the DB timeout (30s) below WAIT_TIMEOUT_SECONDS"
  # KUBERNETES_SERVICE_HOST is a bare IPv6 literal on IPv6 clusters.
  grep -qF '*:*) api_host="[${api_host}]" ;;' <<<"${migration_init}" \
    || fail "${env_name} audit-ledger rollout gate must bracket an IPv6 API server host"

  # The API token is projected into the gate init container only: the pod must
  # not automount one and the runtime container must not see it.
  grep -q 'automountServiceAccountToken: false' "${ledger_deployment}" \
    || fail "${env_name} audit-ledger Deployment must not automount the API token"
  ledger_volumes="$(awk '/^      volumes:$/{f=1} f' "${ledger_deployment}")"
  grep -q -- '- name: kube-api-access' <<<"${ledger_volumes}" \
    || fail "${env_name} audit-ledger Deployment must project an API token for the gate"
  grep -q 'serviceAccountToken:' <<<"${ledger_volumes}" \
    || fail "${env_name} audit-ledger Deployment must project a short-lived serviceAccountToken"
  ledger_main="$(awk '/^      containers:$/{f=1;next} /^      volumes:$/{f=0} f' "${ledger_deployment}")"
  if grep -q 'kube-api-access' <<<"${ledger_main}"; then
    fail "${env_name} audit-ledger runtime container must not mount the API token"
  fi
  # istio-init redirects init-container egress to a proxy that is not running
  # yet; the API port must be excluded when a sidecar is injected.
  if grep -q 'sidecar.istio.io/inject: "true"' "${ledger_deployment}"; then
    grep -qF "traffic.sidecar.istio.io/excludeOutboundPorts: \"443,${audit_port}\"" "${ledger_deployment}" \
      || fail "${env_name} audit-ledger gate needs the API and audit DB ports excluded from Istio redirection"
  fi

  # Sequencing: Liquibase is an init container and the run recorder is the main
  # container, so the recorder (and therefore Job Complete) can only happen
  # after Liquibase succeeded. The wait requires both Complete and the run
  # fingerprint, so a durable record alone never admits pods.
  gate_init="$(awk '/^      initContainers:$/{f=1;next} /^      containers:$/{f=0} f' "${ledger_migration}")"
  gate_main="$(awk '/^      containers:$/{f=1;next} /^      volumes:$/{f=0} f' "${ledger_migration}")"
  grep -q -- '- name: migrate$' <<<"${gate_init}" \
    || fail "${env_name} audit-ledger migration must run Liquibase in an init container before the run recorder"
  if grep -q -- '- name: migrate$' <<<"${gate_main}"; then
    fail "${env_name} audit-ledger migration must not run Liquibase as the main container (the run recorder must start after it)"
  fi
  grep -q -- '- name: record-migration-run$' <<<"${gate_main}" \
    || fail "${env_name} audit-ledger migration must record the migration run after Liquibase"
  grep -q 'schema_migration_run' <<<"${gate_main}" \
    || fail "${env_name} audit-ledger migration must record the migration run fingerprint"
  if grep -q 'schema_migration_gate\|publish-migration-gate' "${ledger_migration}"; then
    fail "${env_name} audit-ledger migration must not publish a database marker"
  fi
  grep -q -- '- name: verify-migration-identity' <<<"${gate_init}" \
    || fail "${env_name} audit-ledger migration must verify the migration identity before Liquibase"
  grep -q 'SHOW GRANTS' <<<"${gate_init}" \
    || fail "${env_name} audit-ledger migration must check the migrator's grants"
  grep -qF 'WITH GRANT OPTION$' <<<"${gate_init}" \
    || fail "${env_name} audit-ledger migration must require GRANT OPTION on the migration identity"
  grep -qF '(ON \`${AUDIT_DB_DATABASE}\`\.\*|ON \*\.\*)' <<<"${gate_init}" \
    || fail "${env_name} audit-ledger migration must scope the delegation right to the ledger schema"
  grep -qF '^GRANT .*(CREATE ROLE|ALL PRIVILEGES).* ON \*\.\*' <<<"${gate_init}" \
    || fail "${env_name} audit-ledger migration must require the global role-creation privilege"

  # The wait, the Job, and the Role must name the same Job object.
  job_name="$(awk '/^  name: /{print $2; exit}' "${ledger_migration}")"
  wait_job="$(awk '/- name: MIGRATION_JOB_NAME$/{f=1;next} f && /^[[:space:]]+value:/{gsub(/"/,"",$2); print $2; exit}' "${ledger_deployment}")"
  role_job="$(awk '/^    resourceNames:/{f=1;next} f && /^      - /{gsub(/"/,"",$2); print $2; exit}' "${ledger_role}")"
  [[ -n "${job_name}" && "${job_name}" == "${wait_job}" && "${wait_job}" == "${role_job}" ]] \
    || fail "${env_name} audit-ledger gate targets a different Job (Job ${job_name:-none}, wait ${wait_job:-none}, Role ${role_job:-none})"

  # Release identity and revision must agree on both sides: one external
  # database can serve several releases, and a wait that queried another
  # release or revision would accept its run record.
  release_key_deployment="$(awk '/- name: AUDIT_DB_RELEASE_KEY$/{f=1;next} f && /^[[:space:]]+value:/{gsub(/"/,"",$2); print $2; exit}' "${ledger_deployment}")"
  release_key_job="$(awk '/- name: AUDIT_DB_RELEASE_KEY$/{f=1;next} f && /^[[:space:]]+value:/{gsub(/"/,"",$2); print $2; exit}' "${ledger_migration}")"
  [[ -n "${release_key_deployment}" && "${release_key_deployment}" == "${release_key_job}" ]] \
    || fail "${env_name} audit-ledger gate release key drifts (Deployment ${release_key_deployment:-none} != Job ${release_key_job:-none})"

  deployment_revision="$(awk '/- name: MIGRATION_REVISION$/{f=1;next} f && /^[[:space:]]+value:/{gsub(/[^0-9]/,"",$2); print $2; exit}' "${ledger_deployment}")"
  job_revision="$(awk '/- name: MIGRATION_REVISION$/{f=1;next} f && /^[[:space:]]+value:/{gsub(/[^0-9]/,"",$2); print $2; exit}' "${ledger_migration}")"
  [[ -n "${deployment_revision}" && "${deployment_revision}" == "${job_revision}" ]] \
    || fail "${env_name} audit-ledger gate revision drifts (Deployment ${deployment_revision:-none} != Job ${job_revision:-none})"

  # The gate must outlive the Job's own deadline, otherwise the Job is killed
  # and the wait is still running with no explanation.
  wait_timeout="$(awk '/- name: WAIT_TIMEOUT_SECONDS$/{f=1;next} f && /value:/{gsub(/[^0-9]/,""); print; exit}' "${ledger_deployment}")"
  job_deadline="$(awk '/^  activeDeadlineSeconds:/{print $2; exit}' "${ledger_migration}")"
  # The 30 s DB verification clamp must stay strictly inside the gate wait.
  [[ "${wait_timeout}" -gt 30 ]] \
    || fail "${env_name} audit-ledger WAIT_TIMEOUT_SECONDS (${wait_timeout}) must exceed the 30s DB verification timeout clamp"
  [[ -n "${wait_timeout}" && -n "${job_deadline}" && "${wait_timeout}" -gt "${job_deadline}" ]] \
    || fail "${env_name} audit-ledger gate waitTimeoutSeconds (${wait_timeout:-none}) must exceed the migration Job activeDeadlineSeconds (${job_deadline:-none})"

  # The content hash must actually depend on the Job inputs. A constant hash
  # still matches every name-shape assertion above, but would let `kubectl
  # apply` keep a previous revision's immutable Job after a spec change.
  hash_probe="${WORK_DIR}/${env_name}-hash-probe.yaml"
  helm template "${RELEASE}" "${CHART_DIR}" \
    --namespace "${ns}" \
    --values "${values_file}" ${render_args[@]+"${render_args[@]}"} \
    --set "auditDb.migration.activeDeadlineSeconds=$(( job_deadline + 1 ))" > "${hash_probe}"
  hash_probe_job="$(awk '/^kind: Job$/{job=1} job && /^  name: .*audit-ledger-migration-/{print $2; exit}' "${hash_probe}")"
  [[ -n "${hash_probe_job}" && "${hash_probe_job}" != "${job_name}" ]] \
    || fail "${env_name} audit-ledger migration Job content hash does not change when a Job input changes (name stays ${job_name:-none})"

  # Least privilege: get exactly this release's migration Job.
  grep -q 'apiGroups: \["batch"\]' "${ledger_role}" \
    || fail "${env_name} audit-ledger gate Role must target the batch API group"
  grep -q 'resources: \["jobs"\]' "${ledger_role}" \
    || fail "${env_name} audit-ledger gate Role must target jobs"
  grep -q 'verbs: \["get"\]' "${ledger_role}" \
    || fail "${env_name} audit-ledger gate Role must grant only get"
  if sed -n '/^rules:/,$p' "${ledger_role}" | grep -qE '(apiGroups|resources|verbs):.*\*'; then
    fail "${env_name} audit-ledger gate Role must not use wildcards"
  fi
  ledger_sa="$(awk '/^      serviceAccountName:/{print $2; exit}' "${ledger_deployment}")"
  binding_sa="$(awk '/^  - kind: ServiceAccount/{f=1;next} f && /^    name:/{print $2; exit}' "${ledger_role_binding}")"
  [[ -n "${ledger_sa}" && "${ledger_sa}" == "${binding_sa}" ]] \
    || fail "${env_name} audit-ledger gate RoleBinding must bind the ledger ServiceAccount (${binding_sa:-none} != ${ledger_sa:-none})"

  # The API token reaches the pod only through the projected volume, so the
  # runtime NetworkPolicy must allow the API server egress the gate needs.
  grep -q 'ipBlock:' "${ledger_policy}" \
    || fail "${env_name} audit-ledger NetworkPolicy must allow the API server egress the gate needs"
  grep -q 'port: 443' "${ledger_policy}" \
    || fail "${env_name} audit-ledger NetworkPolicy must allow the API server port"

  # The migration NetworkPolicy must select exactly the Job's pods (a selector
  # drift silently leaves the migration under default-deny) and allow only
  # DNS, the audit DB, and the Istio control plane when a sidecar is injected.
  job_labels="$(labels_block "${ledger_migration}" '^      labels:$')"
  policy_labels="$(labels_block "${ledger_migration_policy}" '^    matchLabels:$')"
  [[ -n "${job_labels}" ]] || fail "${env_name} audit-ledger migration Job has no pod labels"
  [[ "${job_labels}" == "${policy_labels}" ]] \
    || fail "${env_name} audit-ledger migration NetworkPolicy selector does not match the Job pod labels"

  policy_types="$(awk '/^  policyTypes:/{f=1;next} f && /^    - /{print $2;next} f{exit}' "${ledger_migration_policy}" | sort | tr '\n' ' ')"
  [[ "${policy_types}" == "Egress " ]] \
    || fail "${env_name} audit-ledger migration NetworkPolicy must be Egress-only (got: ${policy_types})"
  if grep -q 'ipBlock:' "${ledger_migration_policy}"; then
    fail "${env_name} audit-ledger migration NetworkPolicy must not allow ipBlock peers"
  fi

  dns_port_count=0
  audit_port_count=0
  mesh_port_count=0
  while IFS= read -r port; do
    [[ -n "${port}" ]] || continue
    case "${port}" in
      53) dns_port_count=$((dns_port_count + 1)) ;;
      15010|15012) mesh_port_count=$((mesh_port_count + 1)) ;;
      *)
        if [[ "${port}" == "${audit_port}" ]]; then
          audit_port_count=$((audit_port_count + 1))
        else
          fail "${env_name} audit-ledger migration NetworkPolicy allows unexpected egress port ${port}"
        fi
        ;;
    esac
  done <<< "$(awk '$1 == "port:" {print $2}' "${ledger_migration_policy}")"
  [[ "${dns_port_count}" -eq 2 ]] \
    || fail "${env_name} audit-ledger migration NetworkPolicy must allow DNS on UDP and TCP 53 exactly once each"
  [[ "${audit_port_count}" -eq 1 ]] \
    || fail "${env_name} audit-ledger migration NetworkPolicy must allow the audit DB port ${audit_port} exactly once"
  [[ "${mesh_port_count}" -eq 0 || "${mesh_port_count}" -eq 2 ]] \
    || fail "${env_name} audit-ledger migration NetworkPolicy must allow both Istio control-plane ports or neither"
  if grep -q 'sidecar.istio.io/inject: "true"' "${ledger_migration}"; then
    grep -qF "traffic.sidecar.istio.io/excludeOutboundPorts: \"${audit_port}\"" "${ledger_migration}" \
      || fail "${env_name} audit-ledger migration Job must exclude the audit DB port from Istio redirection"
    [[ "${mesh_port_count}" -eq 2 ]] \
      || fail "${env_name} audit-ledger migration NetworkPolicy must allow Istio control-plane egress when the sidecar is injected"
  else
    [[ "${mesh_port_count}" -eq 0 ]] \
      || fail "${env_name} audit-ledger migration NetworkPolicy allows Istio egress without sidecar injection"
  fi

  # 3. Production-specific hardening.
  if [[ "${env_name}" == "production" ]]; then
    for component in web api-service auth audit-ledger-service; do
      grep -q "image: .*${component}@sha256:" "${rendered}" \
        || fail "production render must pin ${component} by digest"
    done
    if grep -qE 'image: [^[:space:]]+:latest([[:space:]]|$)' "${rendered}"; then
      fail "production render contains a floating :latest tag"
    fi
    # The ledger gate only needs the `kubernetes` Service (or the real API
    # endpoint); a production render must never keep the wide-open default.
    api_cidr="$(awk '$1 == "cidr:" {print $2; exit}' "${ledger_policy}")"
    [[ -n "${api_cidr}" ]] \
      || fail "production must set networkPolicy.apiServer.cidr for the ledger gate"
    case "${api_cidr}" in
      0.0.0.0/0|::/0) fail "production must narrow networkPolicy.apiServer.cidr (got ${api_cidr})" ;;
    esac
    # A prefix-length check alone accepts nonsense such as 999.1.1.1/32.
    command -v python3 >/dev/null 2>&1 \
      || fail "python3 is required to validate networkPolicy.apiServer.cidr"
    if ! python3 - "${api_cidr}" <<'PY'
import ipaddress
import sys
try:
    ipaddress.ip_network(sys.argv[1], strict=False)
except ValueError:
    sys.exit(1)
PY
    then
      fail "production networkPolicy.apiServer.cidr is not a valid IPv4/IPv6 CIDR: ${api_cidr}"
    fi
    api_prefix="${api_cidr##*/}"
    [[ "${api_prefix}" =~ ^[0-9]+$ ]] \
      || fail "production networkPolicy.apiServer.cidr is not a CIDR: ${api_cidr}"
    if [[ "${api_cidr}" == *:* ]]; then
      [[ "${api_prefix}" -ge 64 ]] \
        || fail "production networkPolicy.apiServer.cidr must be host-scale (IPv6 prefix >= 64), got ${api_cidr}"
    else
      [[ "${api_prefix}" -ge 24 ]] \
        || fail "production networkPolicy.apiServer.cidr must be host-scale (IPv4 prefix >= 24), got ${api_cidr}"
    fi
    grep -q "sslMode=REQUIRED" "${rendered}" \
      || fail "production render must require encrypted DB transport"
    grep -q "ChurchPlatformCertificateExpiring" "${rendered}" \
      || fail "production render is missing certificate expiry alert"
    grep -q "certmanager_certificate_expiration_timestamp_seconds" "${rendered}" \
      || fail "production certificate alert must use cert-manager expiry metric"
    grep -q "1209600" "${rendered}" \
      || fail "production certificate alert must fire at >=14 days (336h)"
  fi

  # 4. Placeholder digests must be rejected by the production guard.
  if [[ "${env_name}" == "production" ]]; then
    if helm template "${RELEASE}" "${CHART_DIR}" --namespace "${ns}" \
      --values "${values_file}" >/dev/null 2>&1; then
      fail "production render accepted placeholder image digests"
    fi
  fi

  # 5. Optional schema validation when kubeconform is installed.
  if command -v kubeconform >/dev/null 2>&1; then
    log "kubeconform (${env_name})"
    kubeconform -strict -summary -ignore-missing-schemas "${rendered}" >/dev/null \
      || fail "kubeconform rejected ${env_name} render"
  else
    log "kubeconform not installed; skipping cluster schema validation"
  fi

  log "${env_name}: OK"
done

log "all environments rendered and validated"
