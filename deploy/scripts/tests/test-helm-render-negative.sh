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

run_case() { # name expected_fragment mutation_command
  local name="$1" expected="$2" mutation="$3"
  local dir="${TMP}/${name}"
  mkdir -p "${dir}"
  cp -R "${CHART_SRC}" "${dir}/chart"
  if ! ( cd "${dir}/chart" && eval "${mutation}" ); then
    echo "SETUP-FAIL  ${name}"
    failed=$((failed + 1))
    return
  fi
  local out status
  out="$(KEEP_RENDER=false ENVIRONMENTS=dev CHART_DIR="${dir}/chart" "${VALIDATE}" 2>&1)"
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

run_case job-grant-option-check-removed \
  "must require GRANT OPTION" \
  "mutate ${JOB} \"grep -q 'WITH GRANT OPTION'\" \"grep -q 'GRANT OPTION'\""

run_case job-create-role-check-removed \
  "must require CREATE ROLE" \
  "mutate ${JOB} 'CREATE ROLE ON \\*\\.\\*|' ''"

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
  "API port excluded from Istio redirection" \
  "mutate ${DEPLOYMENT} 'traffic.sidecar.istio.io/excludeOutboundPorts: \"443\"' 'traffic.sidecar.istio.io/excludeOutboundPorts: \"8443\"'"

run_case deployment-gate-run-record-removed \
  "must verify the migration run record" \
  "mutate ${DEPLOYMENT} 'schema_migration_run' 'schema_migration_log'"

run_case deployment-gate-run-record-not-ordered \
  "must require a run record newer than the Job start" \
  "mutate ${DEPLOYMENT} 'recorded_at >= ' 'recorded_at <= '"

run_case deployment-gate-run-record-no-start-time \
  "must compare the run record with the Job startTime" \
  "mutate ${DEPLOYMENT} 's/.*\"startTime\":\"\\([^\"]*\\)\".*/\\1/p' 's/.*\"startTime\":\"\\([^\"]*\\)\".*/unknown/p'"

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
while [ $# -gt 0 ]; do
  case "$1" in
    -o) out="$2"; shift 2 ;;
    -w|-H|--cacert|--max-time) shift 2 ;;
    *) shift ;;
  esac
done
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
#!/usr/bin/env bash
set -eu
if [ -f "${STUB_DIR}/mysql.fail" ]; then
  echo "stub mysql: access denied for the runtime identity" >&2
  exit 1
fi
cat "${STUB_DIR}/runs" 2>/dev/null || echo 0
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
run_wait_case() { # name expected_status expected_fragment
  local name="$1" want_status="$2" want_fragment="$3"
  local dir="${BEHAVIOR_DIR}/${name}"
  PATH="${STUB_BIN}:${PATH}" STUB_DIR="${dir}" \
    KUBERNETES_SERVICE_HOST=127.0.0.1 KUBERNETES_SERVICE_PORT=6443 \
    POD_NAMESPACE=church-platform-dev \
    MIGRATION_JOB_NAME=church-platform-audit-ledger-migration-1 \
    MIGRATION_REVISION=1 WAIT_TIMEOUT_SECONDS=2 POLL_SECONDS=1 \
    AUDIT_DB_HOST=audit-db AUDIT_DB_PORT=3311 \
    AUDIT_DB_DATABASE=church_audit_ledger_db AUDIT_DB_USER=audit_app \
    AUDIT_DB_RELEASE_KEY=church-platform-dev/church-platform \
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
d="$(wait_case_dir wait-complete-record)"; job_body "$d" '{"type":"Complete","status":"True"}'; echo 1 > "${d}/runs"; echo 200 > "${d}/job.code"
run_wait_case wait-complete-record 0 "admitting ledger pods"

# A restored database (no run record from this Job) is refused.
d="$(wait_case_dir wait-restored-database)"; job_body "$d" '{"type":"Complete","status":"True"}'; echo 0 > "${d}/runs"; echo 200 > "${d}/job.code"
run_wait_case wait-restored-database 1 "holds no run record"

# A matching marker row alone cannot admit pods while the Job is not Complete.
d="$(wait_case_dir wait-marker-without-complete)"; job_body "$d" ''; echo 1 > "${d}/runs"; echo 200 > "${d}/job.code"; echo 0.2 > "${d}/sleep.seconds"
run_wait_case wait-marker-without-complete 1 "timed out after"

# A failed Job is reported, not waited on silently.
d="$(wait_case_dir wait-job-failed)"; job_body "$d" '{"type":"Failed","status":"True","reason":"BackoffLimitExceeded","message":"Job has reached the specified backoff limit"}'; echo 200 > "${d}/job.code"
run_wait_case wait-job-failed 1 "failed; the ledger will not start"

# Missing RBAC fails fast with the actionable message.
d="$(wait_case_dir wait-rbac-denied)"; job_body "$d" '{"type":"Complete","status":"True"}'; echo 403 > "${d}/job.code"
run_wait_case wait-rbac-denied 1 "cannot read migration Job"

# The database being unreadable is reported, not silently retried.
d="$(wait_case_dir wait-record-unreadable)"; job_body "$d" '{"type":"Complete","status":"True"}'; echo 1 > "${d}/runs"; echo 200 > "${d}/job.code"; touch "${d}/mysql.fail"
run_wait_case wait-record-unreadable 1 "could not be verified"

# The wait polls: two 404s (Job not created yet) before the 200.
d="$(wait_case_dir wait-polls)"; job_body "$d" '{"type":"Complete","status":"True"}'; echo 1 > "${d}/runs"; printf '404\n404\n200\n' > "${d}/job.seq"
run_wait_case wait-polls 0 "admitting ledger pods"
if [[ "$(cat "${d}/curl.calls" 2>/dev/null)" == "3" ]]; then
  echo "WAIT-OK     wait-polls issued 3 API reads (loop, not one-shot)"
  wait_pass=$((wait_pass + 1))
else
  echo "WAIT-FAIL   wait-polls did not poll (curl calls: $(cat "${d}/curl.calls" 2>/dev/null || echo none))"
  wait_failed=$((wait_failed + 1))
fi

echo "----"
echo "rejected: ${pass}, not rejected: ${failed}"
echo "wait behavior: ${wait_pass} passed, ${wait_failed} failed"
[[ ${failed} -eq 0 && ${wait_failed} -eq 0 ]]
