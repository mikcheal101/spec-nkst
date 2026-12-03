#!/usr/bin/env bash
# Rollout safety, atomic rollback, migration-gate, and production-load
# verification (FR-005, FR-006, FR-007, FR-031, SC-004, SC-005, SC-006).
#
# Cluster-mutating checks are opt-in. Without --allow-cluster-mutation the
# script records a skip and, in --promotion mode, blocks the gate.
set -euo pipefail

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

check_bad_release_atomic() {
  local name="bad-release-atomic" check="promotion-gate"
  if ! require_mutation; then
    record "${name}" "skipped" "bad release rejected and previous revision restored" "mutation not allowed" "${check}"; return
  fi
  local previous output rc start elapsed image
  previous="$(current_revision)"
  start="$(date +%s)"
  set +e
  output="$(helm upgrade "${RELEASE}" "${CHART_DIR}" --namespace "${NAMESPACE}" \
    --values "${VALUES_FILE}" --set "images.web.digest=${BAD_DIGEST}" \
    --atomic --timeout 5m 2>&1)"
  rc=$?
  set -e
  elapsed="$(( $(date +%s) - start ))"
  image="$(kubectl get deployment "${RELEASE}-web" -n "${NAMESPACE}" \
    -o jsonpath='{.spec.template.spec.containers[0].image}' 2>/dev/null || true)"
  if [[ "${rc}" -ne 0 && "${image}" != *"${BAD_DIGEST}"* ]]; then
    record "${name}" "pass" "bad release rejected and previous revision restored" "helm_exit=${rc} revision=${previous:-unknown} elapsed=${elapsed}s" "${check}"
  else
    record "${name}" "fail" "bad release rejected and previous revision restored" "helm_exit=${rc} image=${image}" "${check}"
  fi
}

check_migration_gate() {
  local name="migration-gate-failure" check="migration-gate"
  if ! require_mutation; then
    record "${name}" "skipped" "failed migration blocks promotion and leaves data unchanged" "mutation not allowed" "${check}"; return
  fi
  local before after output rc
  before="$(mysql_row_hash)"
  cat >"${TMP_VALUES}" <<'EOF'
mysql:
  migration:
    statements:
      - "THIS IS NOT VALID SQL"
EOF
  set +e
  output="$(helm upgrade "${RELEASE}" "${CHART_DIR}" --namespace "${NAMESPACE}" \
    --values "${VALUES_FILE}" --values "${TMP_VALUES}" --atomic --timeout 5m 2>&1)"
  rc=$?
  set -e
  after="$(mysql_row_hash)"
  if [[ "${rc}" -ne 0 && "${before}" == "${after}" ]]; then
    record "${name}" "pass" "failed migration blocks promotion and leaves data unchanged" "helm_exit=${rc} data_hash_unchanged=yes" "${check}"
  else
    record "${name}" "fail" "failed migration blocks promotion and leaves data unchanged" "helm_exit=${rc} data_hash_unchanged=$([[ "${before}" == "${after}" ]] && echo yes || echo no)" "${check}"
  fi
}

mysql_row_hash() {
  kubectl exec -n "${NAMESPACE}" "statefulset/${RELEASE}-mysql" -- sh -c \
    'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -u root -N -e "SELECT COUNT(*) FROM church_api_db.members; SELECT COUNT(*) FROM church_auth_db.users;"' 2>/dev/null \
    | sha256sum | awk '{print $1}' || true
}

check_rollback_time() {
  local name="rollback-time" check="promotion-gate"
  if ! require_mutation; then
    record "${name}" "skipped" "rollback restores previous revision within ${ROLLBACK_BUDGET_SECONDS}s" "mutation not allowed" "${check}"; return
  fi
  local previous start elapsed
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
  start="$(date +%s)"
  if helm rollback "${RELEASE}" "${previous}" -n "${NAMESPACE}" --wait --timeout "${ROLLBACK_BUDGET_SECONDS}s" >/dev/null 2>&1; then
    elapsed="$(( $(date +%s) - start ))"
    if [[ "${elapsed}" -le "${ROLLBACK_BUDGET_SECONDS}" ]]; then
      record "${name}" "pass" "rollback restores previous revision within ${ROLLBACK_BUDGET_SECONDS}s" "revision=${previous} elapsed=${elapsed}s" "${check}"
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
  kubectl rollout restart deployment/"${RELEASE}-web" -n "${NAMESPACE}" >/dev/null 2>&1
  kubectl rollout status deployment/"${RELEASE}-web" -n "${NAMESPACE}" --timeout="${ROLLOUT_BUDGET_SECONDS}s" >/dev/null 2>&1
  wait "${load_pid}"
  rc=$?
  set -e
  elapsed="$(( $(date +%s) - start ))"
  load_out="$(cat "${TMP_VALUES}.load" 2>/dev/null || true)"
  if [[ "${rc}" -eq 0 && "${elapsed}" -le "${ROLLOUT_BUDGET_SECONDS}" ]] \
    && ! printf '%s' "${load_out}" | grep -qiE '(failed|errors?)[^0-9]*[1-9][0-9]*'; then
    record "${name}" "pass" "0 failed requests at 200 users/100 req/s during rollout" "elapsed=${elapsed}s" "${check}"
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
    "overallResult": "fail" if any(c["status"] == "fail" for c in checks) else "pass",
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
  check_bad_release_atomic
  check_migration_gate
  check_rollback_time
  check_load_rollout

  local failures=0
  while IFS=$'\t' read -r name status _ _ _; do
    if [[ "${status}" == "fail" ]]; then failures=$((failures + 1)); fi
    if [[ "${PROMOTION}" == "true" && "${status}" == "skipped" ]]; then
      log "promotion gate: ${name} was skipped"
      failures=$((failures + 1))
    fi
  done <"${RESULTS_FILE}"

  if [[ "${DRY_RUN}" != "true" ]]; then
    log "evidence: $(write_evidence)"
  fi
  if [[ "${failures}" -gt 0 ]]; then fail "${failures} rollout check(s) failed; promotion is blocked"; fi
  log "rollout checks passed"
}

main
