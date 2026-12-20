#!/usr/bin/env bash
# Negative proofs for the audit-ledger migration assertions in
# deploy/scripts/validate-helm-render.sh. Each case breaks exactly one guarded
# property in a throwaway chart copy and requires the validator to reject it
# with the expected message.
#
# Offline by construction: helm lint/template only, no cluster, no registry and
# no network. Requires helm on PATH (same requirement as the validator).
#
# Usage: bash deploy/scripts/tests/test-helm-render-negative.sh
set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DEPLOY_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
REPO_ROOT="$(cd "${DEPLOY_DIR}/../.." && pwd)"
CHART_SRC="${REPO_ROOT}/deploy/helm/church-platform"
VALIDATE="${DEPLOY_DIR}/validate-helm-render.sh"

command -v helm >/dev/null 2>&1 || { echo "helm is required" >&2; exit 1; }
[[ -x "${VALIDATE}" ]] || { echo "validator not executable: ${VALIDATE}" >&2; exit 1; }

TMP="$(mktemp -d "${TMPDIR:-/tmp}/migration-negtest.XXXXXX")"
trap 'rm -rf "${TMP}"' EXIT

pass=0
failed=0

mutate() { # file old new
  python3 - "$1" "$2" "$3" <<'PY'
import sys
path, old, new = sys.argv[1:4]
text = open(path).read()
if old not in text:
    sys.exit("mutation pattern not found: " + old)
open(path, "w").write(text.replace(old, new, 1))
PY
}

run_case() { # name expected_fragment mutation_command [environments]
  local name="$1" expected="$2" mutation="$3" environments="${4:-dev}"
  local dir="${TMP}/${name}"
  mkdir -p "${dir}"
  cp -R "${CHART_SRC}" "${dir}/chart"
  if ! ( cd "${dir}/chart" && eval "${mutation}" ); then
    echo "SETUP-FAIL  ${name}"
    failed=$((failed + 1))
    return
  fi
  local out status
  out="$(KEEP_RENDER=false ENVIRONMENTS="${environments}" CHART_DIR="${dir}/chart" "${VALIDATE}" 2>&1)"
  status=$?
  if [[ ${status} -ne 0 ]] && grep -qF -- "${expected}" <<<"${out}"; then
    echo "REJECTED    ${name} -> ${expected}"
    pass=$((pass + 1))
  else
    echo "NOT-REJECTED ${name} (status=${status})"
    tail -4 <<<"${out}"
    failed=$((failed + 1))
  fi
}

JOB=templates/audit-ledger-migration-job.yaml
DEPLOYMENT=templates/audit-ledger-deployment.yaml
POLICY=templates/networkpolicy-audit-ledger-migration.yaml
LEDGER_POLICY=templates/networkpolicy-audit-ledger.yaml
RBAC=templates/audit-ledger-gate-rbac.yaml
HELPERS=templates/_helpers.tpl
VALUES=values.yaml

# --- migration Job / NetworkPolicy boundary --------------------------------
run_case policy-deleted \
  "missing the audit-ledger migration NetworkPolicy" \
  "rm ${POLICY}"

run_case selector-drift \
  "selector does not match the Job pod labels" \
  "mutate ${POLICY} '      app.kubernetes.io/component: audit-ledger-migration' '      app.kubernetes.io/component: audit-ledger'"

run_case wrong-audit-port \
  "unexpected egress port 3306" \
  "mutate ${POLICY} 'port: {{ .Values.auditDb.port }}' 'port: 3306'"

run_case extra-egress-port \
  "unexpected egress port 9092" \
  "mutate ${POLICY} 'port: {{ .Values.auditDb.port }}' 'port: {{ .Values.auditDb.port }}
        - protocol: TCP
          port: 9092'"

run_case ingress-policy-type \
  "must be Egress-only" \
  "mutate ${POLICY} '  policyTypes:
    - Egress' '  policyTypes:
    - Egress
    - Ingress'"

run_case ipblock-peer \
  "must not allow ipBlock peers" \
  "mutate ${POLICY} '  policyTypes:' '  ingress:
    - from:
        - ipBlock:
            cidr: 0.0.0.0/0
  policyTypes:'"

run_case istio-egress-missing \
  "must allow Istio control-plane egress" \
  "mutate ${POLICY} '        - protocol: TCP
          port: 15010
        - protocol: TCP
          port: 15012
' ''"

run_case dns-port-duplicated \
  "DNS on UDP and TCP 53" \
  "mutate ${POLICY} '        - protocol: UDP
          port: 53' '        - protocol: UDP
          port: 53
        - protocol: UDP
          port: 53'"

# --- migration Job shape ---------------------------------------------------
run_case job-is-hook \
  "must not be a Helm hook" \
  "mutate ${JOB} '    app.kubernetes.io/component: audit-ledger-migration' '    app.kubernetes.io/component: audit-ledger-migration
    helm.sh/hook: pre-install'"

run_case job-ttl-reintroduced \
  "must not set ttlSecondsAfterFinished" \
  "mutate ${JOB} '  activeDeadlineSeconds: {{ .Values.auditDb.migration.activeDeadlineSeconds }}' '  activeDeadlineSeconds: {{ .Values.auditDb.migration.activeDeadlineSeconds }}
  ttlSecondsAfterFinished: 86400'"

run_case job-no-dependency-wait \
  "must wait for the audit DB and Secret" \
  "mutate ${JOB} 'name: wait-for-migration-dependencies' 'name: dependency-wait'"

run_case job-secret-not-optional \
  "must mount the audit Secret as optional" \
  "mutate ${JOB} '            optional: true' '            optional: false'"

run_case job-reads-configmap \
  "must not read release ConfigMaps" \
  "mutate ${JOB} '          env:
            # Self-contained' '          envFrom:
            - configMapRef:
                name: shared-config
          env:
            # Self-contained'"

run_case job-url-drift \
  "datasource URL drifts from the runtime ConfigMap" \
  "mutate ${JOB} '              value: {{ include \"church-platform.auditDbUrl\" . | quote }}' '              value: {{ printf \"jdbc:mysql://audit-db.example:3306/church_audit_ledger_db?useSSL=false&serverTimezone=UTC\" | quote }}'"

run_case job-migrate-not-init \
  "must run Liquibase in an init container" \
  "mutate ${JOB} '        - name: migrate' '        - name: migrate-db'"

run_case job-migrate-as-main \
  "must not run Liquibase as the main container" \
  "mutate ${JOB} '        - name: record-migration-run' '        - name: migrate'"

run_case job-recorder-removed \
  "must record the migration run after Liquibase" \
  "mutate ${JOB} '        - name: record-migration-run' '        - name: record-run'"

run_case job-marker-reintroduced \
  "must not publish a database marker" \
  "mutate ${JOB} 'echo \"migration identity verified' 'echo \"schema_migration_gate'"

# A constant hash still matches every name-shape assertion: the Job name must
# change when a Job input changes, or `kubectl apply` can keep a previous
# revision's immutable Job after a spec change.
run_case job-name-constant-content-hash \
  "content hash does not change when a Job input changes" \
  "mutate ${HELPERS} '{{- \$material | toJson | sha256sum | trunc 10 -}}' '{{- \"deadbeef00\" -}}'"

run_case job-istio-db-port-not-excluded \
  "must exclude the audit DB port from Istio redirection" \
  "mutate ${JOB} 'excludeOutboundPorts: \"{{ .Values.auditDb.port }}\"' 'excludeOutboundPorts: \"443\"'"

run_case job-grant-option-check-removed \
  "must require GRANT OPTION" \
  "mutate ${JOB} 'WITH GRANT OPTION\$' 'GRANT OPTION'"

run_case job-grant-option-unscoped \
  "must scope the delegation right to the ledger schema" \
  "mutate ${JOB} '|ON \\*\\.\\*)' '|ON 10\\.0\\.0\\.0/8)'"

run_case job-create-role-check-removed \
  "must require the global role-creation privilege" \
  "mutate ${JOB} '^GRANT .*(CREATE ROLE|ALL PRIVILEGES).* ON \\*\\.\\*' 'CREATE ROLE'"

# --- rollout gate: Deployment reads the migration Job status ---------------
run_case deployment-gate-removed \
  "must gate the rollout" \
  "mutate ${DEPLOYMENT} '- name: wait-for-migration' '- name: wait-for-marker'"

run_case deployment-gate-stale-marker \
  "must not accept a database marker" \
  "mutate ${DEPLOYMENT} '              set -eu' '              set -eu
              mysql -e \"SELECT 1 FROM schema_migration_gate WHERE revision <= 1\"'"

run_case deployment-gate-one-shot \
  "must poll until the Job completes" \
  "mutate ${DEPLOYMENT} '              while :; do' '              while false; do'"

run_case deployment-gate-break \
  "must not break out of the poll loop" \
  "mutate ${DEPLOYMENT} '                sleep \"\${POLL_SECONDS}\"' '                break'"

run_case deployment-gate-unbounded \
  "must bound the wait" \
  "mutate ${DEPLOYMENT} '              deadline=\$(( SECONDS + WAIT_TIMEOUT_SECONDS ))' '              deadline=999999999'"

run_case deployment-gate-no-deadline-check \
  "must enforce the deadline" \
  "mutate ${DEPLOYMENT} '                if (( SECONDS >= deadline )); then' '                if false; then'"

run_case deployment-gate-silent-timeout \
  "must fail with a diagnostic" \
  "mutate ${DEPLOYMENT} '                  echo \"timed out after \${WAIT_TIMEOUT_SECONDS}s waiting for migration Job \${MIGRATION_JOB_NAME}: \${last}\" >&2' '                  :'"

run_case deployment-gate-failed-branch-removed \
  "must fail fast on a Failed Job" \
  "mutate ${DEPLOYMENT} '\"type\":\"Failed\"' '\"type\":\"Failure\"'"

run_case deployment-gate-job-drift \
  "targets a different Job" \
  "mutate ${DEPLOYMENT} 'value: {{ include \"church-platform.auditMigrationJobName\" . | quote }}' 'value: \"church-platform-audit-ledger-migration-0\"'"

run_case deployment-gate-release-key-drift \
  "release key drifts" \
  "mutate ${DEPLOYMENT} 'value: {{ include \"church-platform.auditGateReleaseKey\" . | quote }}' 'value: \"shared-db\"'"

run_case deployment-gate-revision-drift \
  "gate revision drifts" \
  "mutate ${DEPLOYMENT} 'value: {{ .Release.Revision | quote }}' 'value: \"0\"'"

run_case deployment-gate-token-automounted \
  "must not automount the API token" \
  "mutate ${VALUES} '  automountServiceAccountToken: false' '  automountServiceAccountToken: true'"

run_case deployment-gate-token-not-projected \
  "must project an API token" \
  "mutate ${DEPLOYMENT} '        - name: kube-api-access
          projected:' '        - name: kube-api
          projected:'"

run_case deployment-gate-istio-port-not-excluded \
  "API and audit DB ports excluded from Istio redirection" \
  "mutate ${DEPLOYMENT} 'excludeOutboundPorts: \"443,{{ .Values.auditDb.port }}\"' 'excludeOutboundPorts: \"443\"'"

run_case deployment-gate-run-record-removed \
  "must verify the migration run record" \
  "mutate ${DEPLOYMENT} 'schema_migration_run' 'schema_migration_log'"

run_case deployment-gate-run-record-not-ordered \
  "must require a run record newer than the Job start" \
  "mutate ${DEPLOYMENT} 'recorded_at >= ' 'recorded_at <= '"

run_case deployment-gate-run-record-no-start-time \
  "must compare the run record with the Job startTime" \
  "mutate ${DEPLOYMENT} 's/.*\"startTime\":\"\\([^\"]*\\)\".*/\\1/p' 's/.*\"startTime\":\"\\([^\"]*\\)\".*/unknown/p'"

run_case deployment-gate-run-record-no-release-key \
  "must scope the run record to this release" \
  "mutate ${DEPLOYMENT} \"release_key='\\\${AUDIT_DB_RELEASE_KEY}' AND \" \"\""

run_case deployment-gate-run-record-no-revision \
  "must scope the run record to this revision" \
  "mutate ${DEPLOYMENT} 'revision=\${MIGRATION_REVISION}' 'revision=0'"

run_case deployment-gate-run-record-no-job \
  "must scope the run record to this Job" \
  "mutate ${DEPLOYMENT} \"job_name='\\\${MIGRATION_JOB_NAME}' AND \" \"\""

run_case deployment-gate-run-record-wide-skew \
  "must allow only the bounded clock-skew window" \
  "mutate ${DEPLOYMENT} 'INTERVAL 300 SECOND' 'INTERVAL 300000 SECOND'"

run_case deployment-gate-run-record-epoch \
  "must compare the run record with the Job startTime" \
  "mutate ${DEPLOYMENT} \"'\\\${start_sql}'\" \"'1970-01-01'\""

run_case deployment-gate-db-read-unbounded \
  "must set a client read timeout" \
  "mutate ${DEPLOYMENT} '--read-timeout=\"\${db_timeout}\"' '--connect-timeout=\"\${db_timeout}\"'"

run_case deployment-gate-db-lock-unbounded \
  "must bound metadata-lock waits" \
  "mutate ${DEPLOYMENT} 'lock_wait_timeout=\${db_timeout}' 'lock_wait_timeout=999999999'"

run_case deployment-gate-db-timeout-unclamped \
  "must clamp the DB timeout" \
  "mutate ${DEPLOYMENT} 'if [ \"\${db_timeout}\" -gt 30 ]; then db_timeout=30; fi' ':'"

run_case gate-timeout-below-db-clamp \
  "must exceed the 30s DB verification timeout clamp" \
  "mutate ${VALUES} '    waitTimeoutSeconds: 900' '    waitTimeoutSeconds: 20'"

run_case deployment-gate-ipv6-unbracketed \
  "must bracket an IPv6 API server host" \
  "mutate ${DEPLOYMENT} '*:*) api_host=\"[\${api_host}]\" ;;' '*:*) ;;'"

run_case gate-timeout-below-job-deadline \
  "must exceed the migration Job activeDeadlineSeconds" \
  "mutate ${VALUES} '    waitTimeoutSeconds: 900' '    waitTimeoutSeconds: 100'"

# --- gate RBAC -------------------------------------------------------------
run_case rbac-role-missing \
  "missing the audit-ledger gate Role" \
  "rm ${RBAC}"

run_case rbac-wildcard-verb \
  "must grant only get" \
  "mutate ${RBAC} '    verbs: [\"get\"]' '    verbs: [\"get\", \"*\"]'"

run_case rbac-resource-drift \
  "targets a different Job" \
  "mutate ${RBAC} '      - {{ \$jobName | quote }}' '      - \"church-platform-audit-ledger-migration-0\"'"

run_case rbac-binding-wrong-sa \
  "must bind the ledger ServiceAccount" \
  "mutate ${RBAC} '    name: {{ \$saName }}' '    name: default'"

# --- migration identity assumptions ---------------------------------------
run_case audit-username-drift \
  "auditDb.username must be audit_app" \
  "mutate ${VALUES} '  username: audit_app' '  username: audit_runtime'"

run_case audit-userhost-drift \
  "auditDb.userHost must be" \
  "mutate ${VALUES} '  userHost: \"%\"' '  userHost: \"10.0.0.%\"'"

# --- API egress ------------------------------------------------------------
run_case networkpolicy-api-egress-missing \
  "must allow the API server egress" \
  "mutate ${LEDGER_POLICY} '        - ipBlock:' '        - ipBlockX:'"

run_case production-api-server-wide-open \
  "must be host-scale" \
  "mutate values-production.yaml '    cidr: 10.96.0.1/32' '    cidr: 0.0.0.0/0'" \
  production

# The chart validates the address syntax on every render, so an invalid
# address is rejected even when enforceNarrow is off (the flag only gates the
# width policy).
run_case production-api-server-invalid-address \
  "is not a valid IPv4 CIDR" \
  "mutate values-production.yaml '    cidr: 10.96.0.1/32' '    cidr: 999.999.999.999/32' && mutate values-production.yaml '    enforceNarrow: true' '    enforceNarrow: false'" \
  production

run_case production-api-server-unset \
  "networkPolicy.apiServer.cidr is required" \
  "mutate values-production.yaml '    cidr: 10.96.0.1/32' '    cidr: \"\"'" \
  production

# A --set override must not widen or corrupt the production API server egress:
# the chart itself refuses it while values-production.yaml keeps
# networkPolicy.apiServer.enforceNarrow=true, before the render validator runs
# (the validator only sees the rendered values file, never the override).
prod_digest_args=(
  --set "images.web.digest=sha256:$(printf 'a%.0s' {1..64})"
  --set "images.apiService.digest=sha256:$(printf 'b%.0s' {1..64})"
  --set "images.auth.digest=sha256:$(printf 'c%.0s' {1..64})"
  --set "images.auditLedger.digest=sha256:$(printf 'd%.0s' {1..64})"
)

run_set_case() { # name expected_fragment set_assignment...
  local name="$1" expected="$2"
  shift 2
  local assignment set_args=()
  for assignment in "$@"; do set_args+=(--set "${assignment}"); done
  if helm template church-platform "${CHART_SRC}" --namespace church-platform \
    --values "${CHART_SRC}/values-production.yaml" \
    "${prod_digest_args[@]}" \
    "${set_args[@]}" >/dev/null 2>"${TMP}/${name}.err"; then
    echo "NOT-REJECTED ${name}"
    failed=$((failed + 1))
  elif grep -qF -- "${expected}" "${TMP}/${name}.err"; then
    echo "REJECTED    ${name} -> ${expected}"
    pass=$((pass + 1))
  else
    echo "NOT-REJECTED ${name} (unexpected error)"
    tail -4 "${TMP}/${name}.err"
    failed=$((failed + 1))
  fi
}

run_set_case production-api-server-wide-open-set-override \
  "must be host-scale" \
  "networkPolicy.apiServer.cidr=0.0.0.0/0"

# The prefix width alone accepts nonsense such as 999.999.999.999/32: the
# template guard must validate the address syntax too.
run_set_case production-api-server-invalid-ipv4-set-override \
  "is not a valid IPv4 CIDR" \
  "networkPolicy.apiServer.cidr=999.999.999.999/32"

run_set_case production-api-server-invalid-ipv6-set-override \
  "is not a valid IPv6 CIDR" \
  "networkPolicy.apiServer.cidr=fd00:::1/64"

run_set_case production-api-server-no-slash-set-override \
  "must be a CIDR" \
  "networkPolicy.apiServer.cidr=10.96.0.1"

# Dedicated proofs for the IPv6 width branch and the prefix upper bounds.
run_set_case production-api-server-ipv6-wide-set-override \
  "IPv6 prefix >= 64" \
  "networkPolicy.apiServer.cidr=::/63"

run_set_case production-api-server-ipv4-prefix-above-max-set-override \
  "IPv4 prefix above 32" \
  "networkPolicy.apiServer.cidr=10.0.0.1/33"

run_set_case production-api-server-ipv6-prefix-above-max-set-override \
  "IPv6 prefix above 128" \
  "networkPolicy.apiServer.cidr=::1/129"

# The prefix must be numeric and the CIDR must have exactly one slash:
# splitting on "/" and taking first/last alone would accept these.
run_set_case production-api-server-multi-slash-set-override \
  "must be a CIDR" \
  "networkPolicy.apiServer.cidr=10.0.0.1/24/32"

run_set_case production-api-server-sign-prefix-set-override \
  "non-numeric prefix" \
  "networkPolicy.apiServer.cidr=10.0.0.1/+32"

# Address syntax is validated even with enforceNarrow off: the flag only
# relaxes the width policy, it must not admit a malformed address.
run_set_case production-api-server-invalid-address-unenforced-set-override \
  "is not a valid IPv4 CIDR" \
  "networkPolicy.apiServer.enforceNarrow=false" \
  "networkPolicy.apiServer.cidr=999.999.999.999/32"

# With enforceNarrow=false the chart admits a wide range again (dev), so the
# render validator's own wide-range branch is reached with production values.
run_case production-api-server-wide-range-unenforced \
  "must narrow networkPolicy.apiServer.cidr" \
  "mutate values-production.yaml '    cidr: 10.96.0.1/32' '    cidr: 0.0.0.0/0' && mutate values-production.yaml '    enforceNarrow: true' '    enforceNarrow: false'" \
  production

# The guard must keep accepting valid host-scale CIDRs: an over-tight address
# pattern would otherwise only fail at deploy time on an IPv6 cluster.
accepted=0
accepted_failed=0
expect_render() { # name set_assignment...
  local name="$1" assignment
  shift
  local set_args=()
  for assignment in "$@"; do set_args+=(--set "${assignment}"); done
  if helm template church-platform "${CHART_SRC}" --namespace church-platform \
    --values "${CHART_SRC}/values-production.yaml" \
    "${prod_digest_args[@]}" ${set_args[@]+"${set_args[@]}"} >/dev/null 2>"${TMP}/${name}.err"; then
    echo "ACCEPTED    ${name}"
    accepted=$((accepted + 1))
  else
    echo "NOT-ACCEPTED ${name}"
    tail -4 "${TMP}/${name}.err"
    accepted_failed=$((accepted_failed + 1))
  fi
}

expect_render valid-ipv4-host "networkPolicy.apiServer.cidr=10.96.0.1/32"
expect_render valid-ipv4-subnet "networkPolicy.apiServer.cidr=10.0.0.0/24"
expect_render valid-ipv6-host "networkPolicy.apiServer.cidr=fd00::1/128"
expect_render valid-ipv6-subnet "networkPolicy.apiServer.cidr=::/64"
expect_render valid-wide-range-unenforced \
  "networkPolicy.apiServer.enforceNarrow=false" \
  "networkPolicy.apiServer.cidr=0.0.0.0/0"

# --- behavioral proofs: execute the rendered wait script against stubbed
# --- API-server and MySQL responses (no cluster, no database, no network)
BEHAVIOR_DIR="${TMP}/behavior"
mkdir -p "${BEHAVIOR_DIR}"
helm template church-platform "${CHART_SRC}" \
  --namespace church-platform-dev \
  --values "${CHART_SRC}/values-dev.yaml" > "${BEHAVIOR_DIR}/render.yaml" 2>/dev/null \
  || { echo "cannot render the chart for the behavioral wait proofs" >&2; exit 1; }

# Isolate the audit-ledger Deployment (the other Deployments also have a
# wait-for-migration init container for the in-cluster MySQL gate).
awk -v out="${BEHAVIOR_DIR}/ledger-deployment.yaml" '
  function flush() {
    if (cur_kind == "Deployment" && cur_name ~ /-audit-ledger$/) {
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
' "${BEHAVIOR_DIR}/render.yaml" \
  || { echo "cannot isolate the audit-ledger Deployment" >&2; exit 1; }

# Extract the wait-for-migration script body verbatim (14-space block).
awk '
  /- name: wait-for-migration$/ { found = 1; next }
  found && /^            - \|$/ { in_script = 1; next }
  in_script {
    if ($0 ~ /^              /) { sub(/^              /, ""); print; next }
    if ($0 ~ /^[[:space:]]*$/) { print ""; next }
    exit
  }
' "${BEHAVIOR_DIR}/ledger-deployment.yaml" > "${BEHAVIOR_DIR}/wait.sh"
grep -q 'MIGRATION_JOB_NAME' "${BEHAVIOR_DIR}/wait.sh" \
  || { echo "cannot extract the wait-for-migration script" >&2; exit 1; }

STUB_BIN="${BEHAVIOR_DIR}/bin"
mkdir -p "${STUB_BIN}"
cat > "${STUB_BIN}/curl" <<'STUB'
#!/usr/bin/env bash
set -eu
out=""
url=""
while [ $# -gt 0 ]; do
  case "$1" in
    -o) out="$2"; shift 2 ;;
    -w|-H|--cacert|--max-time) shift 2 ;;
    -sS) shift ;;
    *) url="$1"; shift ;;
  esac
done
printf '%s' "${url}" > "${STUB_DIR}/curl.url"
if [ -f "${STUB_DIR}/job.seq" ]; then
  code="$(head -1 "${STUB_DIR}/job.seq")"
  tail -n +2 "${STUB_DIR}/job.seq" > "${STUB_DIR}/job.seq.tmp"
  mv "${STUB_DIR}/job.seq.tmp" "${STUB_DIR}/job.seq"
else
  code="$(cat "${STUB_DIR}/job.code")"
fi
printf '%s' "$(( $(cat "${STUB_DIR}/curl.calls" 2>/dev/null || echo 0) + 1 ))" > "${STUB_DIR}/curl.calls"
if [ "${code}" = "curl-error" ]; then
  echo "stub curl: connection refused" >&2
  exit 7
fi
case "${code}" in
  200) cp "${STUB_DIR}/job.json" "${out}" ;;
  404) printf '{"kind":"Status","code":404}' > "${out}" ;;
  403) printf '{"kind":"Status","code":403}' > "${out}" ;;
esac
printf '%s' "${code}"
STUB
cat > "${STUB_BIN}/mysql" <<'STUB'
#!/usr/bin/env python3
# SQL-aware stub: logs its argv and evaluates the run-record SELECT against
# ${STUB_DIR}/runs (one `release_key|revision|job_name|recorded_at` per line).
# A mutated query therefore changes the answer; a stub that ignored its
# arguments could not tell a correct query from one that dropped a predicate.
import os
import re
import sys
from datetime import datetime, timedelta

stub_dir = os.environ["STUB_DIR"]
with open(os.path.join(stub_dir, "mysql.argv"), "a") as log:
    log.write(" ".join(sys.argv[1:]) + "\n")
if os.path.exists(os.path.join(stub_dir, "mysql.fail")):
    print("stub mysql: access denied for the runtime identity", file=sys.stderr)
    sys.exit(1)
args = sys.argv[1:]
sql = None
for index, arg in enumerate(args):
    if arg == "-e" and index + 1 < len(args):
        sql = args[index + 1]
if sql is None:
    print("stub mysql: no -e statement", file=sys.stderr)
    sys.exit(1)
if " WHERE " not in sql:
    print("stub mysql: unrecognized statement: " + sql, file=sys.stderr)
    sys.exit(1)
filters = {}
for predicate in sql.split(" WHERE ", 1)[1].split(" AND "):
    predicate = predicate.strip()
    match = re.fullmatch(r"release_key='([^']*)'", predicate)
    if match:
        filters["release_key"] = match.group(1)
        continue
    match = re.fullmatch(r"revision=(\d+)", predicate)
    if match:
        filters["revision"] = int(match.group(1))
        continue
    match = re.fullmatch(r"job_name='([^']*)'", predicate)
    if match:
        filters["job_name"] = match.group(1)
        continue
    match = re.fullmatch(r"recorded_at >= '([^']*)' - INTERVAL (\d+) SECOND", predicate)
    if match:
        filters["threshold"] = datetime.strptime(match.group(1), "%Y-%m-%d %H:%M:%S") \
            - timedelta(seconds=int(match.group(2)))
        continue
    print("stub mysql: unrecognized predicate: " + predicate, file=sys.stderr)
    sys.exit(1)
if not filters:
    print("stub mysql: statement has no predicates", file=sys.stderr)
    sys.exit(1)
count = 0
runs = os.path.join(stub_dir, "runs")
if os.path.exists(runs):
    for line in open(runs):
        line = line.strip()
        if not line:
            continue
        row_key, row_revision, row_job, row_at = line.split("|")
        if "release_key" in filters and row_key != filters["release_key"]:
            continue
        if "revision" in filters and int(row_revision) != filters["revision"]:
            continue
        if "job_name" in filters and row_job != filters["job_name"]:
            continue
        if "threshold" in filters and datetime.strptime(row_at, "%Y-%m-%d %H:%M:%S") < filters["threshold"]:
            continue
        count += 1
print(count)
STUB
cat > "${STUB_BIN}/sleep" <<'STUB'
#!/usr/bin/env bash
if [ -f "${STUB_DIR}/sleep.seconds" ]; then
  exec /bin/sleep "$(cat "${STUB_DIR}/sleep.seconds")"
fi
STUB
# The token path does not exist on the test host; supply the token without
# modifying the script under test (curl's --cacert is ignored by the stub).
cat > "${STUB_BIN}/cat" <<'STUB'
#!/usr/bin/env bash
for arg in "$@"; do
  case "$arg" in
    */serviceaccount/token) echo "stub-token"; exit 0 ;;
  esac
done
exec /bin/cat "$@"
STUB
chmod +x "${STUB_BIN}/curl" "${STUB_BIN}/mysql" "${STUB_BIN}/sleep" "${STUB_BIN}/cat"

wait_pass=0
wait_failed=0
wait_case_dir() {
  mkdir -p "${BEHAVIOR_DIR}/$1"
  printf '%s' "${BEHAVIOR_DIR}/$1"
}
job_body() { # dir conditions_json
  printf '{"status":{"startTime":"2026-12-19T10:00:00Z","conditions":[%s]}}\n' "$2" > "$1/job.json"
}
run_row() { # dir release_key revision job_name recorded_at
  printf '%s|%s|%s|%s\n' "$2" "$3" "$4" "$5" >> "$1/runs"
}
WAIT_RELEASE_KEY=church-platform-dev/church-platform
WAIT_JOB=church-platform-audit-ledger-migration-1
run_wait_case() { # name expected_status expected_fragment
  local name="$1" want_status="$2" want_fragment="$3"
  local dir="${BEHAVIOR_DIR}/${name}"
  PATH="${STUB_BIN}:${PATH}" STUB_DIR="${dir}" \
    KUBERNETES_SERVICE_HOST="${KUBERNETES_SERVICE_HOST:-127.0.0.1}" KUBERNETES_SERVICE_PORT=6443 \
    POD_NAMESPACE=church-platform-dev \
    MIGRATION_JOB_NAME="${WAIT_JOB}" \
    MIGRATION_REVISION=1 WAIT_TIMEOUT_SECONDS=2 POLL_SECONDS=1 \
    AUDIT_DB_HOST=audit-db AUDIT_DB_PORT=3311 \
    AUDIT_DB_DATABASE=church_audit_ledger_db AUDIT_DB_USER=audit_app \
    AUDIT_DB_RELEASE_KEY="${WAIT_RELEASE_KEY}" \
    AUDIT_DB_PASSWORD=test \
    bash "${BEHAVIOR_DIR}/wait.sh" > "${dir}/out.txt" 2>&1
  local status=$?
  if [[ ${status} -eq ${want_status} ]] && grep -qF -- "${want_fragment}" "${dir}/out.txt"; then
    echo "WAIT-OK     ${name} (exit ${status}) -> ${want_fragment}"
    wait_pass=$((wait_pass + 1))
  else
    echo "WAIT-FAIL   ${name} (exit ${status}, wanted ${want_status})"
    tail -4 "${dir}/out.txt"
    wait_failed=$((wait_failed + 1))
  fi
}

# A Complete Job with a matching run record admits pods.
d="$(wait_case_dir wait-complete-record)"; job_body "$d" '{"type":"Complete","status":"True"}'; run_row "$d" "${WAIT_RELEASE_KEY}" 1 "${WAIT_JOB}" "2026-12-19 10:00:30"; echo 200 > "${d}/job.code"
run_wait_case wait-complete-record 0 "admitting ledger pods"
# The stub received the whole predicate, not a bare count: the behavioral
# proofs below are only meaningful if the SQL actually reaches the stub.
if grep -qF "release_key='${WAIT_RELEASE_KEY}' AND revision=1 AND job_name='${WAIT_JOB}' AND recorded_at >= '2026-12-19 10:00:00' - INTERVAL 300 SECOND" "${d}/mysql.argv" 2>/dev/null; then
  echo "WAIT-OK     wait-complete-record stub received the full run-record predicate"
  wait_pass=$((wait_pass + 1))
else
  echo "WAIT-FAIL   wait-complete-record stub did not receive the full run-record predicate"
  cat "${d}/mysql.argv" 2>/dev/null || true
  wait_failed=$((wait_failed + 1))
fi

# A restored database (no run record from this Job) is refused.
d="$(wait_case_dir wait-restored-database)"; job_body "$d" '{"type":"Complete","status":"True"}'; echo 200 > "${d}/job.code"
run_wait_case wait-restored-database 1 "holds no run record"

# A record from another release sharing the database is refused.
d="$(wait_case_dir wait-record-other-release)"; job_body "$d" '{"type":"Complete","status":"True"}'; run_row "$d" "other-release" 1 "${WAIT_JOB}" "2026-12-19 10:00:30"; echo 200 > "${d}/job.code"
run_wait_case wait-record-other-release 1 "holds no run record"

# A record for another revision is refused.
d="$(wait_case_dir wait-record-other-revision)"; job_body "$d" '{"type":"Complete","status":"True"}'; run_row "$d" "${WAIT_RELEASE_KEY}" 2 "${WAIT_JOB}" "2026-12-19 10:00:30"; echo 200 > "${d}/job.code"
run_wait_case wait-record-other-revision 1 "holds no run record"

# A record written by another Job object at the same revision is refused.
d="$(wait_case_dir wait-record-other-job)"; job_body "$d" '{"type":"Complete","status":"True"}'; run_row "$d" "${WAIT_RELEASE_KEY}" 1 "church-platform-audit-ledger-migration-1-deadbeef00" "2026-12-19 10:00:30"; echo 200 > "${d}/job.code"
run_wait_case wait-record-other-job 1 "holds no run record"

# A record older than the clock-skew window is refused.
d="$(wait_case_dir wait-record-stale)"; job_body "$d" '{"type":"Complete","status":"True"}'; run_row "$d" "${WAIT_RELEASE_KEY}" 1 "${WAIT_JOB}" "2026-12-19 09:00:00"; echo 200 > "${d}/job.code"
run_wait_case wait-record-stale 1 "holds no run record"

# A record inside the 300s clock-skew window is accepted (the window is not
# trivially narrow).
d="$(wait_case_dir wait-record-skew-window)"; job_body "$d" '{"type":"Complete","status":"True"}'; run_row "$d" "${WAIT_RELEASE_KEY}" 1 "${WAIT_JOB}" "2026-12-19 09:59:00"; echo 200 > "${d}/job.code"
run_wait_case wait-record-skew-window 0 "admitting ledger pods"

# A matching marker row alone cannot admit pods while the Job is not Complete.
d="$(wait_case_dir wait-marker-without-complete)"; job_body "$d" ''; run_row "$d" "${WAIT_RELEASE_KEY}" 1 "${WAIT_JOB}" "2026-12-19 10:00:30"; echo 200 > "${d}/job.code"; echo 0.2 > "${d}/sleep.seconds"
run_wait_case wait-marker-without-complete 1 "timed out after"

# A failed Job is reported, not waited on silently.
d="$(wait_case_dir wait-job-failed)"; job_body "$d" '{"type":"Failed","status":"True","reason":"BackoffLimitExceeded","message":"Job has reached the specified backoff limit"}'; echo 200 > "${d}/job.code"
run_wait_case wait-job-failed 1 "failed; the ledger will not start"

# Missing RBAC fails fast with the actionable message.
d="$(wait_case_dir wait-rbac-denied)"; job_body "$d" '{"type":"Complete","status":"True"}'; echo 403 > "${d}/job.code"
run_wait_case wait-rbac-denied 1 "cannot read migration Job"

# The database being unreadable is reported, not silently retried.
d="$(wait_case_dir wait-record-unreadable)"; job_body "$d" '{"type":"Complete","status":"True"}'; run_row "$d" "${WAIT_RELEASE_KEY}" 1 "${WAIT_JOB}" "2026-12-19 10:00:30"; echo 200 > "${d}/job.code"; touch "${d}/mysql.fail"
run_wait_case wait-record-unreadable 1 "could not be verified"

# The wait polls: two 404s (Job not created yet) before the 200.
d="$(wait_case_dir wait-polls)"; job_body "$d" '{"type":"Complete","status":"True"}'; run_row "$d" "${WAIT_RELEASE_KEY}" 1 "${WAIT_JOB}" "2026-12-19 10:00:30"; printf '404\n404\n200\n' > "${d}/job.seq"
run_wait_case wait-polls 0 "admitting ledger pods"
if [[ "$(cat "${d}/curl.calls" 2>/dev/null)" == "3" ]]; then
  echo "WAIT-OK     wait-polls issued 3 API reads (loop, not one-shot)"
  wait_pass=$((wait_pass + 1))
else
  echo "WAIT-FAIL   wait-polls did not poll (curl calls: $(cat "${d}/curl.calls" 2>/dev/null || echo none))"
  wait_failed=$((wait_failed + 1))
fi

# An IPv6 KUBERNETES_SERVICE_HOST must be bracketed in the URL authority.
d="$(wait_case_dir wait-ipv6-api-host)"; job_body "$d" '{"type":"Complete","status":"True"}'; run_row "$d" "${WAIT_RELEASE_KEY}" 1 "${WAIT_JOB}" "2026-12-19 10:00:30"; echo 200 > "${d}/job.code"
KUBERNETES_SERVICE_HOST=fd00::1 run_wait_case wait-ipv6-api-host 0 "admitting ledger pods"
if grep -qF 'https://[fd00::1]:6443/apis/batch/v1/namespaces/church-platform-dev/jobs/' "${d}/curl.url" 2>/dev/null; then
  echo "WAIT-OK     wait-ipv6-api-host bracketed the API host (https://[fd00::1]:6443)"
  wait_pass=$((wait_pass + 1))
else
  echo "WAIT-FAIL   wait-ipv6-api-host did not bracket the API host (got: $(cat "${d}/curl.url" 2>/dev/null || echo none))"
  wait_failed=$((wait_failed + 1))
fi

echo "----"
echo "rejected: ${pass}, not rejected: ${failed}"
echo "valid renders: ${accepted} accepted, ${accepted_failed} failed"
echo "wait behavior: ${wait_pass} passed, ${wait_failed} failed"
[[ ${failed} -eq 0 && ${wait_failed} -eq 0 && ${accepted_failed} -eq 0 ]]
