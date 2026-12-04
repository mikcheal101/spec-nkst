#!/usr/bin/env bash
# Redis cache-loss recovery and authoritative-data integrity verification
# (FR-028, FR-032, SC-009).
set -euo pipefail
umask 077

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"

ENVIRONMENT="${ENVIRONMENT:-staging}"
RELEASE="${RELEASE:-church-platform}"
NAMESPACE="${NAMESPACE:-}"
API_HOST="${API_HOST:-}"
DRY_RUN="false"
PROMOTION="false"
ALLOW_MUTATION="false"
RECOVERY_BUDGET_SECONDS="${RECOVERY_BUDGET_SECONDS:-600}"
EVIDENCE_DIR="${EVIDENCE_DIR:-${REPO_ROOT}/specs/012-k8s-deployment/evidence}"
CACHE_PROBE_CMD="${CACHE_PROBE_CMD:-}"

usage() {
  cat <<'EOF'
Usage: verify-redis-recovery.sh [options]

  --environment NAME        dev|staging|production (default: staging)
  --namespace NAME          release namespace (default derived from environment)
  --release NAME            Helm release name
  --api-host HOST           public API host (default from values file)
  --recovery-budget N       maximum recovery seconds (default: 600)
  --allow-cluster-mutation  flush/restart Redis to simulate cache loss
  --cache-probe-cmd CMD     optional command proving cache-dependent reads work
  --promotion               treat skipped checks as failures
  --dry-run                 print planned checks without cluster access
  -h, --help                show this help
EOF
}

log()  { printf '[verify-redis-recovery] %s\n' "$*"; }
fail() { printf '[verify-redis-recovery] ERROR: %s\n' "$*" >&2; exit 2; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --environment) ENVIRONMENT="$2"; shift 2 ;;
    --namespace) NAMESPACE="$2"; shift 2 ;;
    --release) RELEASE="$2"; shift 2 ;;
    --api-host) API_HOST="$2"; shift 2 ;;
    --recovery-budget) RECOVERY_BUDGET_SECONDS="$2"; shift 2 ;;
    --allow-cluster-mutation) ALLOW_MUTATION="true"; shift ;;
    --cache-probe-cmd) CACHE_PROBE_CMD="$2"; shift 2 ;;
    --promotion) PROMOTION="true"; shift ;;
    --dry-run) DRY_RUN="true"; shift ;;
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
VALUES_FILE="${REPO_ROOT}/deploy/helm/church-platform/values-${ENVIRONMENT}.yaml"
value_of() { awk -v key="$1" '$0 ~ "^[[:space:]]*"key":" { sub(/^[^:]*:[[:space:]]*/, ""); gsub(/"/, ""); print; exit }' "${VALUES_FILE}"; }
[[ -n "${API_HOST}" ]] || API_HOST="$(value_of apiHost)"
strip_scheme() { printf '%s' "$1" | sed -E 's#^[a-zA-Z]+://##; s#/.*$##'; }
api_authority="$(strip_scheme "${API_HOST}")"

RESULTS_FILE="$(mktemp "${TMPDIR:-/tmp}/redis-results.XXXXXX")"
trap 'rm -f "${RESULTS_FILE}"' EXIT
sanitize() { printf '%s' "$1" | tr '\t\n\r' '   ' | sed -E 's/[[:space:]]+/ /g; s/^ //; s/ $//' | cut -c1-600; }
record() {
  local name="$1" status="$2" expected="$3" actual="$4" check="$5"
  printf '%s\t%s\t%s\t%s\t%s\n' "${name}" "${status}" "$(sanitize "${expected}")" "$(sanitize "${actual}")" "${check}" >>"${RESULTS_FILE}"
  log "${name}: ${status}${actual:+ (${actual})}"
}

mysql_row_count() {
  kubectl exec -n "${NAMESPACE}" "statefulset/${RELEASE}-mysql" -- sh -c \
    'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -u root -N -e "SELECT COUNT(*) FROM church_api_db.members;"' 2>/dev/null | tr -d '[:space:]' || true
}

redis_dbsize() {
  kubectl exec -n "${NAMESPACE}" "statefulset/${RELEASE}-redis" -- \
    sh -c 'REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli --tls --cacert /tls/ca.crt -h 127.0.0.1 -p "$REDIS_PORT" DBSIZE' 2>/dev/null \
    | tr -d '[:space:]' || true
}

check_baseline() {
  local name="authoritative-baseline" check="backup-restore-readiness"
  if [[ "${DRY_RUN}" == "true" ]]; then
    record "${name}" "skipped" "MySQL row count captured before cache loss" "dry-run" "${check}"; return
  fi
  local rows
  rows="$(mysql_row_count)"
  if [[ -n "${rows}" ]]; then
    record "${name}" "pass" "MySQL row count captured before cache loss" "members=${rows}" "${check}"
  else
    record "${name}" "fail" "MySQL row count captured before cache loss" "cannot read MySQL" "${check}"
  fi
}

check_cache_loss_recovery() {
  local name="cache-loss-recovery" check="backup-restore-readiness"
  if [[ "${DRY_RUN}" == "true" || "${ALLOW_MUTATION}" != "true" ]]; then
    record "${name}" "skipped" "Redis loss recovered within ${RECOVERY_BUDGET_SECONDS}s with MySQL data intact" "mutation not allowed" "${check}"; return
  fi
  local before after start elapsed dbsize http_code pod_before pod_after
  before="$(mysql_row_count)"
  pod_before="$(kubectl get pods -n "${NAMESPACE}" -l "app.kubernetes.io/component=redis" -o jsonpath='{.items[0].metadata.uid}' 2>/dev/null || true)"
  if [[ -z "${before}" || -z "${pod_before}" ]]; then
    record "${name}" "fail" "Redis loss recovered within ${RECOVERY_BUDGET_SECONDS}s with MySQL data intact" "baseline unavailable (mysql=${before:-?} redis_pod=${pod_before:-?})" "${check}"; return
  fi
  start="$(date +%s)"
  if ! kubectl exec -n "${NAMESPACE}" "statefulset/${RELEASE}-redis" -- \
    sh -c 'REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli --tls --cacert /tls/ca.crt -h 127.0.0.1 -p "$REDIS_PORT" FLUSHALL' >/dev/null 2>&1; then
    record "${name}" "fail" "Redis loss recovered within ${RECOVERY_BUDGET_SECONDS}s with MySQL data intact" "FLUSHALL failed; cache loss not simulated" "${check}"; return
  fi
  dbsize="$(redis_dbsize)"
  if [[ "${dbsize}" != "0" ]]; then
    record "${name}" "fail" "Redis loss recovered within ${RECOVERY_BUDGET_SECONDS}s with MySQL data intact" "DBSIZE after flush is '${dbsize:-empty}', expected 0" "${check}"; return
  fi
  if ! kubectl delete pod -n "${NAMESPACE}" -l "app.kubernetes.io/component=redis" --wait=false >/dev/null 2>&1; then
    record "${name}" "fail" "Redis loss recovered within ${RECOVERY_BUDGET_SECONDS}s with MySQL data intact" "redis pod delete failed" "${check}"; return
  fi
  if ! kubectl rollout status statefulset/"${RELEASE}-redis" -n "${NAMESPACE}" --timeout="${RECOVERY_BUDGET_SECONDS}s" >/dev/null 2>&1; then
    record "${name}" "fail" "Redis loss recovered within ${RECOVERY_BUDGET_SECONDS}s with MySQL data intact" "redis rollout did not complete" "${check}"; return
  fi
  for deployment in api-service auth; do
    if ! kubectl rollout status deployment/"${RELEASE}-${deployment}" -n "${NAMESPACE}" --timeout="${RECOVERY_BUDGET_SECONDS}s" >/dev/null 2>&1; then
      record "${name}" "fail" "Redis loss recovered within ${RECOVERY_BUDGET_SECONDS}s with MySQL data intact" "${deployment} rollout did not complete" "${check}"; return
    fi
  done
  elapsed="$(( $(date +%s) - start ))"
  after="$(mysql_row_count)"
  pod_after="$(kubectl get pods -n "${NAMESPACE}" -l "app.kubernetes.io/component=redis" -o jsonpath='{.items[0].metadata.uid}' 2>/dev/null || true)"
  dbsize="$(redis_dbsize)"
  http_code="$(curl -sS -o /dev/null -w '%{http_code}' --max-time 10 "https://${api_authority}/actuator/health" 2>/dev/null || true)"
  if [[ -n "${before}" && "${before}" == "${after}" && -n "${pod_after}" && "${pod_after}" != "${pod_before}" \
        && "${elapsed}" -le "${RECOVERY_BUDGET_SECONDS}" && "${http_code}" =~ ^20[0-9]$ ]]; then
    record "${name}" "pass" "Redis loss recovered within ${RECOVERY_BUDGET_SECONDS}s with MySQL data intact" "elapsed=${elapsed}s members=${after} redis_keys=${dbsize:-0} new_pod=true http=${http_code}" "${check}"
  else
    record "${name}" "fail" "Redis loss recovered within ${RECOVERY_BUDGET_SECONDS}s with MySQL data intact" "elapsed=${elapsed}s before=${before:-?} after=${after:-?} new_pod=$([[ "${pod_after}" != "${pod_before}" ]] && echo true || echo false) http=${http_code:-none}" "${check}"
  fi
}

check_cache_dependent_read() {
  local name="cache-dependent-read" check="backup-restore-readiness"
  if [[ "${DRY_RUN}" == "true" || -z "${CACHE_PROBE_CMD}" ]]; then
    record "${name}" "skipped" "cache-dependent read succeeds after rebuild" "probe command not configured" "${check}"; return
  fi
  if sh -c "${CACHE_PROBE_CMD}" >/dev/null 2>&1; then
    record "${name}" "pass" "cache-dependent read succeeds after rebuild" "probe succeeded" "${check}"
  else
    record "${name}" "fail" "cache-dependent read succeeds after rebuild" "probe failed" "${check}"
  fi
}

write_evidence() {
  if [[ "${DRY_RUN}" == "true" ]]; then return 0; fi
  mkdir -p "${EVIDENCE_DIR}"
  local out="${EVIDENCE_DIR}/redis-recovery-${ENVIRONMENT}-$(date -u +%Y%m%dT%H%M%SZ).json"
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
    "recordId": f"redis-recovery-{env}-{datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%dT%H%M%SZ')}",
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
  command -v kubectl >/dev/null 2>&1 || fail "kubectl is required"
  command -v curl >/dev/null 2>&1 || fail "curl is required"
  log "verifying Redis cache-loss recovery for ${RELEASE} (${ENVIRONMENT}) in ${NAMESPACE}"
  check_baseline
  check_cache_loss_recovery
  check_cache_dependent_read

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
  if [[ "${failures}" -gt 0 ]]; then fail "${failures} Redis recovery check(s) failed; promotion is blocked"; fi
  log "Redis recovery checks passed"
}

main
