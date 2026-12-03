#!/usr/bin/env bash
# FR-036 / Principle XI negative verification: the deployment must preserve the
# existing authentication, authorization, church-scoping, and data-ownership
# boundaries and must not widen privilege.
#
# This script never treats "it failed somehow" as evidence. Each negative test
# records the exact status/error and, where configured, proves the target state
# was unchanged.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"

ENVIRONMENT="${ENVIRONMENT:-staging}"
RELEASE="${RELEASE:-church-platform}"
NAMESPACE="${NAMESPACE:-}"
API_HOST="${API_HOST:-}"
WEB_HOST="${WEB_HOST:-}"
DRY_RUN="false"
PROMOTION="false"
ALLOW_CLUSTER_PROBES="false"
EVIDENCE_DIR="${EVIDENCE_DIR:-${REPO_ROOT}/specs/012-k8s-deployment/evidence}"

CHURCH_A_TOKEN="${CHURCH_A_TOKEN:-}"
CROSS_CHURCH_PATH="${CROSS_CHURCH_PATH:-}"
NON_ADMIN_TOKEN="${NON_ADMIN_TOKEN:-}"
ADMIN_PROBE_METHOD="${ADMIN_PROBE_METHOD:-POST}"
ADMIN_PROBE_PATH="${ADMIN_PROBE_PATH:-/api/v1/roles}"
CROSS_CHURCH_STATE_CMD="${CROSS_CHURCH_STATE_CMD:-}"
RBAC_STATE_CMD="${RBAC_STATE_CMD:-}"
AUDIT_LOG_CMD="${AUDIT_LOG_CMD:-}"

usage() {
  cat <<'EOF'
Usage: verify-authz-boundaries.sh [options]

  --environment NAME        dev|staging|production (default: staging)
  --namespace NAME          release namespace (default derived from environment)
  --release NAME            Helm release name (default: church-platform)
  --api-host HOST           public API host
  --web-host HOST           public web host
  --evidence-dir PATH       evidence output directory
  --church-a-token TOKEN    token for a user in church A
  --cross-church-path PATH  target path owned by church B, e.g. /api/v1/members/<id>
  --non-admin-token TOKEN   token for a non-privileged user
  --admin-probe-path PATH   privileged endpoint probed with the non-admin token
  --cross-church-state-cmd  command printing a stable hash of the target row
  --rbac-state-cmd          command printing a stable hash of role/permission state
  --audit-log-cmd           command printing matching audit-log lines
  --allow-cluster-probes    run kubectl RBAC checks against the cluster
  --promotion               treat skipped checks as failures
  --dry-run                 print the planned checks without network access
  -h, --help                show this help
EOF
}

log()  { printf '[verify-authz-boundaries] %s\n' "$*"; }
fail() { printf '[verify-authz-boundaries] ERROR: %s\n' "$*" >&2; exit 2; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --environment) ENVIRONMENT="$2"; shift 2 ;;
    --namespace) NAMESPACE="$2"; shift 2 ;;
    --release) RELEASE="$2"; shift 2 ;;
    --api-host) API_HOST="$2"; shift 2 ;;
    --web-host) WEB_HOST="$2"; shift 2 ;;
    --evidence-dir) EVIDENCE_DIR="$2"; shift 2 ;;
    --church-a-token) CHURCH_A_TOKEN="$2"; shift 2 ;;
    --cross-church-path) CROSS_CHURCH_PATH="$2"; shift 2 ;;
    --non-admin-token) NON_ADMIN_TOKEN="$2"; shift 2 ;;
    --admin-probe-method) ADMIN_PROBE_METHOD="$2"; shift 2 ;;
    --admin-probe-path) ADMIN_PROBE_PATH="$2"; shift 2 ;;
    --cross-church-state-cmd) CROSS_CHURCH_STATE_CMD="$2"; shift 2 ;;
    --rbac-state-cmd) RBAC_STATE_CMD="$2"; shift 2 ;;
    --audit-log-cmd) AUDIT_LOG_CMD="$2"; shift 2 ;;
    --allow-cluster-probes) ALLOW_CLUSTER_PROBES="true"; shift ;;
    --promotion) PROMOTION="true"; shift ;;
    --dry-run) DRY_RUN="true"; shift ;;
    -h|--help) usage; exit 0 ;;
    *) fail "unknown argument: $1" ;;
  esac
done

VALUES_FILE="${REPO_ROOT}/deploy/helm/church-platform/values-${ENVIRONMENT}.yaml"
if [[ -z "${NAMESPACE}" ]]; then
  case "${ENVIRONMENT}" in
    dev) NAMESPACE="church-platform-dev" ;;
    staging) NAMESPACE="church-platform-staging" ;;
    production) NAMESPACE="church-platform" ;;
    *) NAMESPACE="church-platform-${ENVIRONMENT}" ;;
  esac
fi

value_of() {
  local key="$1"
  awk -v key="${key}" '$0 ~ "^[[:space:]]*"key":" { sub(/^[^:]*:[[:space:]]*/, ""); gsub(/"/, ""); print; exit }' "${VALUES_FILE}"
}
[[ -n "${API_HOST}" ]] || API_HOST="$(value_of apiHost)"
[[ -n "${WEB_HOST}" ]] || WEB_HOST="$(value_of webHost)"
strip_scheme() { printf '%s' "$1" | sed -E 's#^[a-zA-Z]+://##; s#/.*$##'; }
api_authority="$(strip_scheme "${API_HOST}")"
web_authority="$(strip_scheme "${WEB_HOST}")"

RESULTS_FILE="$(mktemp "${TMPDIR:-/tmp}/authz-results.XXXXXX")"
trap 'rm -f "${RESULTS_FILE}"' EXIT
sanitize() { printf '%s' "$1" | tr '\t\n\r' '   ' | sed -E 's/[[:space:]]+/ /g; s/^ //; s/ $//' | cut -c1-800; }
record() {
  local name="$1" status="$2" expected="$3" actual="$4"
  printf '%s\t%s\t%s\t%s\n' "${name}" "${status}" "$(sanitize "${expected}")" "$(sanitize "${actual}")" >>"${RESULTS_FILE}"
  log "${name}: ${status}${actual:+ (${actual})}"
}

http_request() {
  local method="$1" url="$2" token="$3" body_file="$4"
  local args=(-sS -o "${body_file}" -w '%{http_code}' -X "${method}" --max-time 15 "${url}")
  if [[ -n "${token}" ]]; then args+=(-H "Authorization: Bearer ${token}"); fi
  if [[ "${method}" != "GET" ]]; then args+=(-H 'Content-Type: application/json' --data '{}'); fi
  curl "${args[@]}" 2>/dev/null || true
}

check_cross_church_denial() {
  local name="cross-church-denial"
  if [[ -z "${CHURCH_A_TOKEN}" || -z "${CROSS_CHURCH_PATH}" ]]; then
    record "${name}" "skipped" "HTTP 403/404 and target row unchanged" "token/path not supplied"
    return
  fi
  if [[ "${DRY_RUN}" == "true" ]]; then
    record "${name}" "skipped" "HTTP 403/404 and target row unchanged" "dry-run: GET https://${api_authority}${CROSS_CHURCH_PATH}"
    return
  fi
  local before="" after="" body code
  if [[ -n "${CROSS_CHURCH_STATE_CMD}" ]]; then before="$(eval "${CROSS_CHURCH_STATE_CMD}" 2>/dev/null || true)"; fi
  body="$(mktemp "${TMPDIR:-/tmp}/authz-body.XXXXXX")"
  code="$(http_request GET "https://${api_authority}${CROSS_CHURCH_PATH}" "${CHURCH_A_TOKEN}" "${body}")"
  if [[ -n "${CROSS_CHURCH_STATE_CMD}" ]]; then after="$(eval "${CROSS_CHURCH_STATE_CMD}" 2>/dev/null || true)"; fi
  if [[ ( "${code}" == "403" || "${code}" == "404" ) && "${before}" == "${after}" ]] && ! grep -qiE '"churchId"[[:space:]]*:' "${body}"; then
    record "${name}" "pass" "HTTP 403/404 and target row unchanged" "status=${code} state_unchanged=${before:+yes}"
  else
    record "${name}" "fail" "HTTP 403/404 and target row unchanged" "status=${code} state_unchanged=$([[ "${before}" == "${after}" ]] && echo yes || echo no)"
  fi
  rm -f "${body}"
}

check_privilege_escalation() {
  local name="privilege-escalation-denial"
  if [[ -z "${NON_ADMIN_TOKEN}" ]]; then
    record "${name}" "skipped" "HTTP 401/403/404 and no permission record changed" "non-admin token not supplied"
    return
  fi
  if [[ "${DRY_RUN}" == "true" ]]; then
    record "${name}" "skipped" "HTTP 401/403/404 and no permission record changed" "dry-run: ${ADMIN_PROBE_METHOD} https://${api_authority}${ADMIN_PROBE_PATH}"
    return
  fi
  local before="" after="" body code
  if [[ -n "${RBAC_STATE_CMD}" ]]; then before="$(eval "${RBAC_STATE_CMD}" 2>/dev/null || true)"; fi
  body="$(mktemp "${TMPDIR:-/tmp}/authz-body.XXXXXX")"
  code="$(http_request "${ADMIN_PROBE_METHOD}" "https://${api_authority}${ADMIN_PROBE_PATH}" "${NON_ADMIN_TOKEN}" "${body}")"
  if [[ -n "${RBAC_STATE_CMD}" ]]; then after="$(eval "${RBAC_STATE_CMD}" 2>/dev/null || true)"; fi
  if [[ ( "${code}" == "401" || "${code}" == "403" || "${code}" == "404" ) && "${before}" == "${after}" ]]; then
    record "${name}" "pass" "HTTP 401/403/404 and no permission record changed" "status=${code}"
  else
    record "${name}" "fail" "HTTP 401/403/404 and no permission record changed" "status=${code} state_unchanged=$([[ "${before}" == "${after}" ]] && echo yes || echo no)"
  fi
  rm -f "${body}"
}

check_internal_surface_denial() {
  local name="internal-surface-denial"
  if [[ "${DRY_RUN}" == "true" ]]; then
    record "${name}" "skipped" "internal paths 404 with no credential/scope data" "dry-run"
    return
  fi
  local failures=() body code path authority
  for authority in "${api_authority}" "${web_authority}"; do
    for path in /api/v1/internal/scopes /internal/v1/credentials /actuator/health; do
      body="$(mktemp "${TMPDIR:-/tmp}/authz-body.XXXXXX")"
      code="$(http_request GET "https://${authority}${path}" "" "${body}")"
      if [[ "${code}" != "404" ]] || grep -qiE 'scope|credential|token|actuator|health' "${body}"; then
        failures+=("${authority}${path}=${code}")
      fi
      rm -f "${body}"
    done
  done
  if [[ ${#failures[@]} -eq 0 ]]; then
    record "${name}" "pass" "internal paths 404 with no credential/scope data" "all denied with 404"
  else
    record "${name}" "fail" "internal paths 404 with no credential/scope data" "${failures[*]}"
  fi
}

check_announcement_boundary() {
  local name="announcement-boundary"
  if [[ "${DRY_RUN}" == "true" ]]; then
    record "${name}" "skipped" "HTTP 503 and no SPA index fallback" "dry-run"
    return
  fi
  local body code
  body="$(mktemp "${TMPDIR:-/tmp}/authz-body.XXXXXX")"
  code="$(http_request GET "https://${web_authority}/api/v1/announcements" "" "${body}")"
  if [[ "${code}" == "503" ]] && ! grep -qiE '<html|index\.html|church' "${body}"; then
    record "${name}" "pass" "HTTP 503 and no SPA index fallback" "status=${code}"
  else
    record "${name}" "fail" "HTTP 503 and no SPA index fallback" "status=${code}"
  fi
  rm -f "${body}"
}

check_service_account_least_privilege() {
  local name="service-account-least-privilege"
  if [[ "${ALLOW_CLUSTER_PROBES}" != "true" ]]; then
    record "${name}" "skipped" "no wildcard/cluster-admin RBAC for workload SAs" "cluster probes disabled"
    return
  fi
  command -v kubectl >/dev/null 2>&1 || { record "${name}" "fail" "no wildcard/cluster-admin RBAC for workload SAs" "kubectl missing"; return; }
  local failures=() component sa output
  for component in web api-service auth; do
    sa="system:serviceaccount:${NAMESPACE}:${RELEASE}-${component}"
    output="$(kubectl auth can-i --list --as="${sa}" -n "${NAMESPACE}" 2>&1 || true)"
    if printf '%s' "${output}" | grep -qE '^\s*\*\s|\[.*\*\s|cluster-admin'; then
      failures+=("${component}:wildcard")
    fi
    if [[ "$(kubectl auth can-i create clusterrolebindings --as="${sa}" 2>/dev/null || true)" == "yes" ]]; then
      failures+=("${component}:clusterrolebinding")
    fi
  done
  if [[ ${#failures[@]} -eq 0 ]]; then
    record "${name}" "pass" "no wildcard/cluster-admin RBAC for workload SAs" "web/api-service/auth least privilege"
  else
    record "${name}" "fail" "no wildcard/cluster-admin RBAC for workload SAs" "${failures[*]}"
  fi
}

check_no_cluster_bindings() {
  local name="no-cluster-role-bindings"
  if [[ "${ALLOW_CLUSTER_PROBES}" != "true" ]]; then
    record "${name}" "skipped" "no ClusterRoleBinding grants to workload SAs" "cluster probes disabled"
    return
  fi
  local matches
  matches="$(kubectl get clusterrolebindings -o json 2>/dev/null \
    | grep -Eo "${RELEASE}-(web|api-service|auth)" | sort -u | tr '\n' ' ' || true)"
  if [[ -z "${matches}" ]]; then
    record "${name}" "pass" "no ClusterRoleBinding grants to workload SAs" "none found"
  else
    record "${name}" "fail" "no ClusterRoleBinding grants to workload SAs" "${matches}"
  fi
}

check_audit_evidence() {
  local name="audit-evidence"
  if [[ -z "${AUDIT_LOG_CMD}" ]]; then
    record "${name}" "skipped" "denial event present in audit log" "audit command not supplied"
    return
  fi
  if [[ "${DRY_RUN}" == "true" ]]; then
    record "${name}" "skipped" "denial event present in audit log" "dry-run"
    return
  fi
  local output
  output="$(eval "${AUDIT_LOG_CMD}" 2>/dev/null || true)"
  if [[ -n "${output}" ]]; then
    record "${name}" "pass" "denial event present in audit log" "audit excerpt captured"
  else
    record "${name}" "fail" "denial event present in audit log" "no matching audit event"
  fi
}

write_evidence() {
  if [[ "${DRY_RUN}" == "true" ]]; then return 0; fi
  mkdir -p "${EVIDENCE_DIR}"
  local out="${EVIDENCE_DIR}/authz-boundaries-${ENVIRONMENT}-$(date -u +%Y%m%dT%H%M%SZ).json"
  python3 - "${RESULTS_FILE}" "${out}" "${ENVIRONMENT}" "${NAMESPACE}" "${RELEASE}" <<'PY'
import json, sys, datetime
results, out, env, ns, release = sys.argv[1:6]
checks = []
with open(results, encoding="utf-8") as handle:
    for line in handle:
        name, status, expected, actual = line.rstrip("\n").split("\t")
        checks.append({"name": name, "contractCheck": "authz-boundaries", "status": status,
                       "expected": expected, "actual": actual})
record = {
    "recordId": f"authz-boundaries-{env}-{datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%dT%H%M%SZ')}",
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
  command -v curl >/dev/null 2>&1 || fail "curl is required"
  log "verifying authz boundaries for ${RELEASE} (${ENVIRONMENT}) in ${NAMESPACE}"
  check_cross_church_denial
  check_privilege_escalation
  check_internal_surface_denial
  check_announcement_boundary
  check_service_account_least_privilege
  check_no_cluster_bindings
  check_audit_evidence

  local failures=0
  while IFS=$'\t' read -r name status _ _; do
    if [[ "${status}" == "fail" ]]; then failures=$((failures + 1)); fi
    if [[ "${PROMOTION}" == "true" && "${status}" == "skipped" ]]; then
      log "promotion gate: ${name} was skipped"
      failures=$((failures + 1))
    fi
  done <"${RESULTS_FILE}"

  if [[ "${DRY_RUN}" != "true" ]]; then
    log "evidence: $(write_evidence)"
  fi
  if [[ "${failures}" -gt 0 ]]; then fail "${failures} check(s) failed; promotion is blocked"; fi
  log "all required authz checks passed"
}

main
