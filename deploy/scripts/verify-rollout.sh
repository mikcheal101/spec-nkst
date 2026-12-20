#!/usr/bin/env bash
# Rollout safety, failed-release (fix-forward), migration-gate, and
# production-load verification (FR-005, FR-006, FR-007, FR-031, SC-004,
# SC-005, SC-006).
#
# Cluster-mutating checks are opt-in. Without --allow-cluster-mutation the
# script records a skip and, in --promotion mode, blocks the gate.
set -euo pipefail
umask 077

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"
CHART_DIR="${REPO_ROOT}/deploy/helm/church-platform"

ENVIRONMENT="${ENVIRONMENT:-staging}"
RELEASE="${RELEASE:-church-platform}"
NAMESPACE="${NAMESPACE:-}"
VALUES_FILE=""
DRY_RUN="false"
PROMOTION="false"
ALLOW_MUTATION="false"
EVIDENCE_DIR="${EVIDENCE_DIR:-${REPO_ROOT}/specs/012-k8s-deployment/evidence}"
ROLLOUT_BUDGET_SECONDS="${ROLLOUT_BUDGET_SECONDS:-900}"
ROLLBACK_BUDGET_SECONDS="${ROLLBACK_BUDGET_SECONDS:-300}"
LOAD_COMMAND="${LOAD_COMMAND:-}"
LOAD_DURATION="${LOAD_DURATION:-2m}"
BAD_DIGEST="${BAD_DIGEST:-sha256:deadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeef}"

usage() {
  cat <<'EOF'
Usage: verify-rollout.sh [options]

  --environment NAME        dev|staging|production (default: staging)
  --namespace NAME          release namespace (default derived from environment)
  --release NAME            Helm release name (default: church-platform)
  --values PATH             values file (default chart values-<env>.yaml)
  --evidence-dir PATH       evidence output directory
  --allow-cluster-mutation  run bad-release/migration/rollback/load checks
  --load-command CMD        load generator command (200 users, 100 req/s profile)
  --dry-run                 print planned checks without cluster access
  --promotion               treat skipped checks as failures
  -h, --help                show this help

Load command must print a summary containing failed-request counts (k6, hey,
vegeta, or an equivalent tool). The script records the command and elapsed time.
EOF
}

log()  { printf '[verify-rollout] %s\n' "$*"; }
fail() { printf '[verify-rollout] ERROR: %s\n' "$*" >&2; exit 2; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --environment) ENVIRONMENT="$2"; shift 2 ;;
    --namespace) NAMESPACE="$2"; shift 2 ;;
    --release) RELEASE="$2"; shift 2 ;;
    --values) VALUES_FILE="$2"; shift 2 ;;
    --evidence-dir) EVIDENCE_DIR="$2"; shift 2 ;;
    --allow-cluster-mutation) ALLOW_MUTATION="true"; shift ;;
    --load-command) LOAD_COMMAND="$2"; shift 2 ;;
    --dry-run) DRY_RUN="true"; shift ;;
    --promotion) PROMOTION="true"; shift ;;
    -h|--help) usage; exit 0 ;;
    *) fail "unknown argument: $1" ;;
  esac
done

if [[ -z "${NAMESPACE}" ]]; then
  case "${ENVIRONMENT}" in
    dev) NAMESPACE="church-platform-dev" ;;
    staging) NAMESPACE="church-platform-staging" ;;
    production) NAMESPACE="church-platform" ;;
    *) NAMESPACE="church-platform-${ENVIRONMENT}" ;;
  esac
fi
[[ -n "${VALUES_FILE}" ]] || VALUES_FILE="${CHART_DIR}/values-${ENVIRONMENT}.yaml"
[[ -f "${VALUES_FILE}" ]] || fail "values file not found: ${VALUES_FILE}"

RESULTS_FILE="$(mktemp "${TMPDIR:-/tmp}/rollout-results.XXXXXX")"
TMP_VALUES="$(mktemp "${TMPDIR:-/tmp}/rollout-values.XXXXXX")"
trap 'rm -f "${RESULTS_FILE}" "${TMP_VALUES}"' EXIT
sanitize() { printf '%s' "$1" | tr '\t\n\r' '   ' | sed -E 's/[[:space:]]+/ /g; s/^ //; s/ $//' | cut -c1-800; }
record() {
  local name="$1" status="$2" expected="$3" actual="$4" check="$5"
  printf '%s\t%s\t%s\t%s\t%s\n' "${name}" "${status}" "$(sanitize "${expected}")" "$(sanitize "${actual}")" "${check}" >>"${RESULTS_FILE}"
  log "${name}: ${status}${actual:+ (${actual})}"
}

require_mutation() {
  if [[ "${DRY_RUN}" == "true" || "${ALLOW_MUTATION}" != "true" ]]; then return 1; fi
  return 0
}

current_revision() {
  helm list -n "${NAMESPACE}" -f "^${RELEASE}$" -o json 2>/dev/null \
    | python3 -c 'import json,sys
try:
    print(json.load(sys.stdin)[0]["revision"])
except Exception:
    pass' 2>/dev/null || true
}

release_status() {
  helm status "${RELEASE}" -n "${NAMESPACE}" -o json 2>/dev/null \
    | python3 -c 'import json,sys
try:
    print(json.load(sys.stdin)["info"]["status"])
except Exception:
    pass' 2>/dev/null || true
}

latest_migration_job() {
  kubectl get jobs -n "${NAMESPACE}" \
    -l "app.kubernetes.io/instance=${RELEASE},app.kubernetes.io/component=mysql-migration" \
    --sort-by=.metadata.creationTimestamp \
    -o jsonpath='{.items[*].metadata.name}' 2>/dev/null | awk '{print $NF}'
}

# No --atomic anywhere in this script: the chart always renders the MySQL
# migration Job (and by default the audit-ledger one), so an automatic rollback
# re-applies the previous revision's migration Job against a partially migrated
# schema and hides the failure. A failed release stays failed for inspection and
# is recovered by fixing forward with the good values.
fix_forward() {
  helm upgrade "${RELEASE}" "${CHART_DIR}" --namespace "${NAMESPACE}" \
    --values "${VALUES_FILE}" --wait --timeout 15m >/dev/null 2>&1
}

check_probe_configuration() {
  local name="probe-configuration" check="probe-behavior"
  if [[ "${DRY_RUN}" == "true" ]]; then
    record "${name}" "skipped" "startup/readiness/liveness configured on every app workload" "dry-run" "${check}"; return
  fi
  command -v kubectl >/dev/null 2>&1 || { record "${name}" "fail" "startup/readiness/liveness configured" "kubectl missing" "${check}"; return; }
  local failures=() workload probes
  for workload in "${RELEASE}-web" "${RELEASE}-api-service" "${RELEASE}-auth"; do
    probes="$(kubectl get deployment "${workload}" -n "${NAMESPACE}" -o json 2>/dev/null \
      | python3 -c 'import json,sys
try:
    c=json.load(sys.stdin)["spec"]["template"]["spec"]["containers"][0]
except Exception:
    print("missing"); raise SystemExit
missing=[p for p in ("startupProbe","readinessProbe","livenessProbe") if p not in c]
print(",".join(missing) if missing else "ok")' 2>/dev/null || true)"
    [[ "${probes}" == "ok" ]] || failures+=("${workload}:${probes:-missing}")
  done
  if [[ ${#failures[@]} -eq 0 ]]; then
    record "${name}" "pass" "startup/readiness/liveness configured on every app workload" "web/api-service/auth configured" "${check}"
  else
    record "${name}" "fail" "startup/readiness/liveness configured on every app workload" "${failures[*]}" "${check}"
  fi
}

check_bad_release_rejected() {
  local name="bad-release-rejected" check="promotion-gate"
  if ! require_mutation; then
    record "${name}" "skipped" "bad release rejected, previous revision keeps serving, release stays failed" "mutation not allowed" "${check}"; return
  fi
  local output rc status image available cleanup result
  set +e
  output="$(helm upgrade "${RELEASE}" "${CHART_DIR}" --namespace "${NAMESPACE}" \
    --values "${VALUES_FILE}" --set "images.web.digest=${BAD_DIGEST}" \
    --wait --timeout 5m 2>&1)"
  rc=$?
  set -e
  status="$(release_status)"
  image="$(kubectl get deployment "${RELEASE}-web" -n "${NAMESPACE}" \
    -o jsonpath='{.spec.template.spec.containers[0].image}' 2>/dev/null || true)"
  available="$(kubectl get deployment "${RELEASE}-web" -n "${NAMESPACE}" \
    -o jsonpath='{.status.availableReplicas}' 2>/dev/null || true)"
  # No rollback: the bad revision must stay visible as failed, the old
  # ReplicaSet keeps serving, and the bad image stays in the spec for
  # inspection. A silent rollback is what we are forbidding.
  result="fail"
  if [[ "${rc}" -ne 0 && "${status}" == "failed" \
        && "${image}" == *"${BAD_DIGEST}"* && "${available:-0}" -ge 1 ]]; then
    result="pass"
  fi
  cleanup="not-run"
  if [[ "${status}" == "failed" ]]; then
    if fix_forward; then cleanup="fix-forward upgrade succeeded"; else cleanup="fix-forward upgrade FAILED"; fi
  fi
  if [[ "${result}" == "pass" && "${cleanup}" == "fix-forward upgrade succeeded" ]]; then
    record "${name}" "pass" "bad release rejected, previous revision keeps serving, release stays failed" \
      "helm_exit=${rc} release=failed bad_digest_applied=yes available_replicas=${available} cleanup=fix-forward" "${check}"
  else
    record "${name}" "fail" "bad release rejected, previous revision keeps serving, release stays failed" \
      "helm_exit=${rc} release=${status:-unknown} image=${image} available_replicas=${available:-0} cleanup=${cleanup} helm_output=$(printf '%s' "${output}" | tail -1)" "${check}"
  fi
}

check_migration_gate() {
  local name="migration-gate-failure" check="migration-gate"
  if ! require_mutation; then
    record "${name}" "skipped" "failed migration blocks promotion and leaves data unchanged" "mutation not allowed" "${check}"; return
  fi
  local before after output rc status job_name job_failed cleanup result
  if ! before="$(mysql_row_hash)"; then
    record "${name}" "fail" "failed migration blocks promotion and leaves data unchanged" "cannot hash row counts before the migration" "${check}"; return
  fi
  cat >"${TMP_VALUES}" <<'EOF'
mysql:
  migration:
    statements:
      - "THIS IS NOT VALID SQL"
EOF
  # No --atomic: the release must remain failed so the operator can inspect
  # the failed migration Job. Rolling it back would re-apply the previous
  # revision's migration Job against the schema this attempt touched.
  set +e
  output="$(helm upgrade "${RELEASE}" "${CHART_DIR}" --namespace "${NAMESPACE}" \
    --values "${VALUES_FILE}" --values "${TMP_VALUES}" --wait --timeout 5m 2>&1)"
  rc=$?
  set -e
  status="$(release_status)"
  job_name="$(latest_migration_job)"
  job_failed=""
  if [[ -n "${job_name}" ]]; then
    job_failed="$(kubectl get job "${job_name}" -n "${NAMESPACE}" \
      -o jsonpath='{.status.conditions[?(@.type=="Failed")].status}' 2>/dev/null || true)"
  fi
  after="$(mysql_row_hash)" || true
  result="fail"
  if [[ "${rc}" -ne 0 && "${status}" == "failed" && "${job_failed}" == "True" \
        && -n "${after}" && "${before}" == "${after}" ]]; then
    result="pass"
  fi
  cleanup="not-run"
  if [[ "${status}" == "failed" ]]; then
    if fix_forward; then cleanup="fix-forward upgrade succeeded"; else cleanup="fix-forward upgrade FAILED"; fi
  fi
  if [[ "${result}" == "pass" && "${cleanup}" == "fix-forward upgrade succeeded" ]]; then
    record "${name}" "pass" "failed migration blocks promotion and leaves data unchanged" \
      "helm_exit=${rc} release=failed job=${job_name} job_failed=True data_hash_unchanged=yes cleanup=fix-forward" "${check}"
  else
    record "${name}" "fail" "failed migration blocks promotion and leaves data unchanged" \
      "helm_exit=${rc} release=${status:-unknown} job=${job_name:-none} job_failed=${job_failed:-no} data_hash_unchanged=$([[ -n "${after}" && "${before}" == "${after}" ]] && echo yes || echo no) cleanup=${cleanup} helm_output=$(printf '%s' "${output}" | tail -1)" "${check}"
  fi
}

# Fails (non-zero, no output) when the query cannot run. Hash-of-empty is not
# evidence: before/after would compare equal and the gate would pass.
mysql_row_hash() {
  local rows
  rows="$(kubectl exec -n "${NAMESPACE}" "statefulset/${RELEASE}-mysql" -- sh -c \
    'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -u root -N -e "SELECT COUNT(*) FROM church_api_db.members; SELECT COUNT(*) FROM church_auth_db.users;"' 2>/dev/null)" \
    || return 1
  [[ -n "$(printf '%s' "${rows}" | tr -d '[:space:]')" ]] || return 1
  if command -v sha256sum >/dev/null 2>&1; then
    printf '%s' "${rows}" | sha256sum | awk '{print $1}'
  else
    printf '%s' "${rows}" | shasum -a 256 | awk '{print $1}'
  fi
}

check_rollback_time() {
  local name="rollback-time" check="promotion-gate"
  if ! require_mutation; then
    record "${name}" "skipped" "rollback restores previous revision within ${ROLLBACK_BUDGET_SECONDS}s" "mutation not allowed" "${check}"; return
  fi
  local previous start elapsed original
  previous="$(helm history "${RELEASE}" -n "${NAMESPACE}" -o json 2>/dev/null \
    | python3 -c 'import json,sys
try:
    rows=json.load(sys.stdin)
    deployed=[r for r in rows if r.get("status")=="deployed"]
    print(deployed[-2]["revision"])
except Exception:
    pass' 2>/dev/null || true)"
  if [[ -z "${previous}" ]]; then
    record "${name}" "skipped" "rollback restores previous revision within ${ROLLBACK_BUDGET_SECONDS}s" "no previous deployed revision" "${check}"; return
  fi
  original="$(current_revision)"
  start="$(date +%s)"
  if helm rollback "${RELEASE}" "${previous}" -n "${NAMESPACE}" --wait --timeout "${ROLLBACK_BUDGET_SECONDS}s" >/dev/null 2>&1; then
    elapsed="$(( $(date +%s) - start ))"
    # Do not leave the release on an older revision.
    helm rollback "${RELEASE}" "${original}" -n "${NAMESPACE}" --wait --timeout "${ROLLBACK_BUDGET_SECONDS}s" >/dev/null 2>&1 \
      || record "${name}" "fail" "rollback restores previous revision within ${ROLLBACK_BUDGET_SECONDS}s" "failed to roll forward to revision ${original}" "${check}"
    if [[ "${elapsed}" -le "${ROLLBACK_BUDGET_SECONDS}" ]]; then
      record "${name}" "pass" "rollback restores previous revision within ${ROLLBACK_BUDGET_SECONDS}s" "from=${original} to=${previous} elapsed=${elapsed}s rolled_forward=true" "${check}"
    else
      record "${name}" "fail" "rollback restores previous revision within ${ROLLBACK_BUDGET_SECONDS}s" "elapsed=${elapsed}s" "${check}"
    fi
  else
    record "${name}" "fail" "rollback restores previous revision within ${ROLLBACK_BUDGET_SECONDS}s" "rollback failed" "${check}"
  fi
}

check_load_rollout() {
  local name="rolling-update-zero-failed-requests" check="rollout-timing"
  if [[ "${DRY_RUN}" == "true" || "${ALLOW_MUTATION}" != "true" || -z "${LOAD_COMMAND}" ]]; then
    record "${name}" "skipped" "0 failed requests at 200 users/100 req/s during rollout, <= ${ROLLOUT_BUDGET_SECONDS}s" "load command/mutation not configured" "${check}"; return
  fi
  local start elapsed load_out rc
  start="$(date +%s)"
  set +e
  sh -c "${LOAD_COMMAND}" >"${TMP_VALUES}.load" 2>&1 &
  load_pid=$!
  sleep 15
  if ! kubectl rollout restart deployment/"${RELEASE}-web" -n "${NAMESPACE}" >/dev/null 2>&1; then
    kill "${load_pid}" >/dev/null 2>&1 || true
    record "${name}" "fail" "0 failed requests at 200 users/100 req/s during rollout" "rollout restart failed" "${check}"; return
  fi
  if ! kubectl rollout status deployment/"${RELEASE}-web" -n "${NAMESPACE}" --timeout="${ROLLOUT_BUDGET_SECONDS}s" >/dev/null 2>&1; then
    kill "${load_pid}" >/dev/null 2>&1 || true
    record "${name}" "fail" "0 failed requests at 200 users/100 req/s during rollout" "rollout did not complete" "${check}"; return
  fi
  wait "${load_pid}"
  rc=$?
  set -e
  elapsed="$(( $(date +%s) - start ))"
  load_out="$(cat "${TMP_VALUES}.load" 2>/dev/null || true)"
  if [[ "${rc}" -eq 0 && "${elapsed}" -le "${ROLLOUT_BUDGET_SECONDS}" ]] \
     && printf '%s' "${load_out}" | grep -qiE '(failed|http_req_failed|errors?)[^0-9]*0([^0-9]|$)' \
     && ! printf '%s' "${load_out}" | grep -qiE '(failed|http_req_failed|errors?)[^0-9]*[1-9][0-9]*'; then
    record "${name}" "pass" "0 failed requests at 200 users/100 req/s during rollout" "elapsed=${elapsed}s $(printf '%s' "${load_out}" | tail -1)" "${check}"
  else
    record "${name}" "fail" "0 failed requests at 200 users/100 req/s during rollout" "rc=${rc} elapsed=${elapsed}s summary=$(printf '%s' "${load_out}" | tail -1)" "${check}"
  fi
  rm -f "${TMP_VALUES}.load"
}

write_evidence() {
  if [[ "${DRY_RUN}" == "true" ]]; then return 0; fi
  mkdir -p "${EVIDENCE_DIR}"
  local out="${EVIDENCE_DIR}/rollout-${ENVIRONMENT}-$(date -u +%Y%m%dT%H%M%SZ).json"
  python3 - "${RESULTS_FILE}" "${out}" "${ENVIRONMENT}" "${NAMESPACE}" "${RELEASE}" <<'PY'
import json, sys, datetime
results, out, env, ns, release = sys.argv[1:6]
checks = []
with open(results, encoding="utf-8") as handle:
    for line in handle:
        name, status, expected, actual, check = line.rstrip("\n").split("\t")
        checks.append({"name": name, "contractCheck": check, "status": status,
                       "expected": expected, "actual": actual})
record = {
    "recordId": f"rollout-{env}-{datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%dT%H%M%SZ')}",
    "environment": env,
    "namespace": ns,
    "release": release,
    "executedAt": datetime.datetime.now(datetime.timezone.utc).isoformat(),
    "checks": checks,
    "overallResult": "pass" if checks and all(c["status"] == "pass" for c in checks) else "fail",
}
with open(out, "w", encoding="utf-8") as handle:
    json.dump(record, handle, indent=2)
    handle.write("\n")
print(out)
PY
}

main() {
  command -v helm >/dev/null 2>&1 || fail "helm is required"
  command -v kubectl >/dev/null 2>&1 || fail "kubectl is required"
  log "verifying rollout behavior for ${RELEASE} (${ENVIRONMENT}) in ${NAMESPACE}"
  check_probe_configuration
  check_bad_release_rejected
  check_migration_gate
  check_rollback_time
  check_load_rollout

  local failures=0
  while IFS=$'\t' read -r name status _ _ _; do
    if [[ "${status}" == "fail" ]]; then failures=$((failures + 1)); fi
    if [[ "${status}" == "skipped" ]]; then
      log "not-run: ${name} was skipped; promotion requires every check to run"
      failures=$((failures + 1))
    fi
  done <"${RESULTS_FILE}"

  if [[ "${DRY_RUN}" == "true" ]]; then
    log "dry run: planned checks only; nothing is promoted"
    return 0
  fi
  local evidence
  evidence="$(write_evidence)" || fail "failed to write evidence for ${ENVIRONMENT}/${NAMESPACE}"
  log "evidence: ${evidence}"
  if [[ "${failures}" -gt 0 ]]; then fail "${failures} rollout check(s) failed; promotion is blocked"; fi
  log "rollout checks passed"
}

main
