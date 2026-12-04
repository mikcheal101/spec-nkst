#!/usr/bin/env bash
# Secret-sourcing and rotation verification (FR-015, FR-017, FR-018, FR-020,
# FR-037, SC-003, SC-007).
#
# The script never prints a secret value. Scans report only the surface and a
# match count, so evidence can be retained safely.
set -euo pipefail
umask 077

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"
CHART_DIR="${REPO_ROOT}/deploy/helm/church-platform"

ENVIRONMENT="${ENVIRONMENT:-staging}"
RELEASE="${RELEASE:-church-platform}"
NAMESPACE="${NAMESPACE:-}"
DRY_RUN="false"
ALLOW_MUTATION="false"
PROMOTION="false"
EVIDENCE_DIR="${EVIDENCE_DIR:-${REPO_ROOT}/specs/012-k8s-deployment/evidence}"
ROTATION_BUDGET_SECONDS="${ROTATION_BUDGET_SECONDS:-600}"

OLD_TOKEN="${OLD_TOKEN:-}"
NEW_TOKEN="${NEW_TOKEN:-}"
AUTH_PROBE_URL="${AUTH_PROBE_URL:-}"
ROTATE_JWT_CMD="${ROTATE_JWT_CMD:-}"
TELEMETRY_SCAN_CMD="${TELEMETRY_SCAN_CMD:-}"
IMAGE_SCAN_CMD="${IMAGE_SCAN_CMD:-}"

usage() {
  cat <<'EOF'
Usage: verify-secrets.sh [options]

  --environment NAME         dev|staging|production (default: staging)
  --namespace NAME           release namespace (default derived from environment)
  --release NAME             Helm release name (default: church-platform)
  --evidence-dir PATH        evidence output directory
  --rotation-budget SECONDS  maximum recovery time (default: 600)
  --promotion                treat skipped checks as failures
  --allow-cluster-mutation   permit force-sync and workload restarts
  --dry-run                  print planned checks without cluster access
  -h, --help                 show this help

Optional real-rotation inputs:
  OLD_TOKEN, NEW_TOKEN, AUTH_PROBE_URL  prove old signing key rejected/new accepted
  ROTATE_JWT_CMD                        command that rotates the signing key in the store
  TELEMETRY_SCAN_CMD                    command printing telemetry for secret scanning
  IMAGE_SCAN_CMD                        command scanning images for embedded secrets
EOF
}

log()  { printf '[verify-secrets] %s\n' "$*"; }
fail() { printf '[verify-secrets] ERROR: %s\n' "$*" >&2; exit 2; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --environment) ENVIRONMENT="$2"; shift 2 ;;
    --namespace) NAMESPACE="$2"; shift 2 ;;
    --release) RELEASE="$2"; shift 2 ;;
    --evidence-dir) EVIDENCE_DIR="$2"; shift 2 ;;
    --rotation-budget) ROTATION_BUDGET_SECONDS="$2"; shift 2 ;;
    --promotion) PROMOTION="true"; shift ;;
    --allow-cluster-mutation) ALLOW_MUTATION="true"; shift ;;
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

VALUES_FILE="${CHART_DIR}/values-${ENVIRONMENT}.yaml"
[[ -f "${VALUES_FILE}" ]] || fail "values file not found: ${VALUES_FILE}"

value_of() {
  local key="$1"
  awk -v key="${key}" '$0 ~ "^[[:space:]]*"key":" { sub(/^[^:]*:[[:space:]]*/, ""); gsub(/"/, ""); print; exit }' "${VALUES_FILE}"
}
# Read a key from the uniquely named `names:` block under `secrets`, avoiding
# collisions with images.auth / workloads.auth.
value_in_names() {
  local key="$1"
  awk -v key="${key}" '
    function indent(s) { match(s, /^[ ]*/); return RLENGTH }
    /^[[:space:]]*names:[[:space:]]*$/ { inblock=1; blockindent=indent($0); next }
    inblock {
      if ($0 ~ /^[[:space:]]*#/ || $0 ~ /^[[:space:]]*$/) next
      if (indent($0) <= blockindent) { inblock=0; next }
      if ($0 ~ "^[[:space:]]*" key ":[[:space:]]*") { sub(/^[^:]*:[[:space:]]*/, ""); gsub(/"/, ""); print; exit }
    }
  ' "${VALUES_FILE}"
}
DB_SECRET="$(value_in_names db)"
AUTH_SECRET="$(value_in_names auth)"
BACKUP_SECRET="$(value_in_names backup)"
REDIS_SECRET="$(value_in_names redis)"
METRICS_SECRET="$(value_in_names metrics)"
[[ -n "${DB_SECRET}" && -n "${AUTH_SECRET}" && -n "${BACKUP_SECRET}" && -n "${REDIS_SECRET}" && -n "${METRICS_SECRET}" ]] || fail "unable to read secret names from ${VALUES_FILE}"

RESULTS_FILE="$(mktemp "${TMPDIR:-/tmp}/secret-results.XXXXXX")"
CANARY_FILE="$(mktemp "${TMPDIR:-/tmp}/secret-canaries.XXXXXX")"
SCAN_FILE="$(mktemp "${TMPDIR:-/tmp}/secret-scan.XXXXXX")"
chmod 600 "${CANARY_FILE}" "${SCAN_FILE}"
trap 'rm -f "${RESULTS_FILE}" "${CANARY_FILE}" "${SCAN_FILE}"' EXIT

sanitize() { printf '%s' "$1" | tr '\t\n\r' '   ' | sed -E 's/[[:space:]]+/ /g; s/^ //; s/ $//' | cut -c1-600; }
record() {
  local name="$1" status="$2" expected="$3" actual="$4" check="$5"
  printf '%s\t%s\t%s\t%s\t%s\n' "${name}" "${status}" "$(sanitize "${expected}")" "$(sanitize "${actual}")" "${check}" >>"${RESULTS_FILE}"
  log "${name}: ${status}${actual:+ (${actual})}"
}

collect_canaries() {
  local provided="${SECRET_CANARY_VALUES:-}"
  if [[ -n "${provided}" ]]; then
    printf '%s\n' "${provided}" | tr ', ' '\n\n' | awk 'length($0) >= 8' >"${CANARY_FILE}"
  fi
  if [[ "${DRY_RUN}" == "true" ]]; then return 0; fi
  command -v kubectl >/dev/null 2>&1 || return 0
  local secret
  for secret in "${DB_SECRET}" "${AUTH_SECRET}" "${BACKUP_SECRET}" "${REDIS_SECRET}" "${METRICS_SECRET}"; do
    kubectl get secret "${secret}" -n "${NAMESPACE}" -o json 2>/dev/null \
      | python3 -c 'import base64,json,sys
try:
    data = json.load(sys.stdin).get("data", {})
except Exception:
    sys.exit(0)
for value in data.values():
    try:
        text = base64.b64decode(value).decode("utf-8")
    except Exception:
        continue
    if len(text) >= 8:
        print(text)' >>"${CANARY_FILE}" 2>/dev/null || true
  done
  sort -u "${CANARY_FILE}" -o "${CANARY_FILE}"
}

scan_text_file() {
  local surface="$1" file="$2"
  [[ -s "${CANARY_FILE}" ]] || return 0
  local count
  count="$(grep -F -c -f "${CANARY_FILE}" "${file}" 2>/dev/null || true)"
  if [[ "${count:-0}" -gt 0 ]]; then
    printf '%s\n' "${surface}" >>"${SCAN_FILE}"
  fi
  return 0
}

scan_command_output() {
  local surface="$1"
  shift
  if "$@" >"${SCAN_FILE}.tmp" 2>/dev/null; then
    scan_text_file "${surface}" "${SCAN_FILE}.tmp"
  fi
  rm -f "${SCAN_FILE}.tmp"
}

scan_surfaces() {
  local name="no-secret-in-surfaces" check="secret-sourcing"
  if [[ "${DRY_RUN}" == "true" ]]; then
    record "${name}" "skipped" "0 secret values in manifests/images/logs/telemetry/responses/output" "dry-run" "${check}"
    return
  fi
  : >"${SCAN_FILE}"
  if [[ ! -s "${CANARY_FILE}" ]]; then
    # Never pass vacuously: without canary values there was nothing to scan.
    record "${name}" "skipped" "0 secret values in manifests/images/logs/telemetry/responses/output" "no canary secret values available to scan" "${check}"
    return
  fi
  if [[ -s "${CANARY_FILE}" ]]; then
    # Rendered manifests and Helm release state.
    helm template "${RELEASE}" "${CHART_DIR}" --namespace "${NAMESPACE}" \
      --values "${VALUES_FILE}" >"${SCAN_FILE}.render" 2>/dev/null || true
    scan_text_file "rendered-manifests" "${SCAN_FILE}.render"
    if command -v kubectl >/dev/null 2>&1; then
      scan_command_output "helm-release-manifest" helm get manifest "${RELEASE}" -n "${NAMESPACE}"
      scan_command_output "helm-release-values" helm get values "${RELEASE}" -n "${NAMESPACE}" -a
      scan_command_output "pod-logs" kubectl logs -n "${NAMESPACE}" -l "app.kubernetes.io/instance=${RELEASE},app.kubernetes.io/component" --all-containers --tail=2000
      scan_command_output "events" kubectl get events -n "${NAMESPACE}"
    fi
    # Client-visible responses (no token; must not leak secret material).
    local body="${SCAN_FILE}.body" headers="${SCAN_FILE}.headers"
    curl -sS -D "${headers}" -o "${body}" "https://${WEB_HOST:-$(value_of webHost)}/" 2>/dev/null || true
    cat "${body}" "${headers}" 2>/dev/null >"${SCAN_FILE}.client" || true
    scan_text_file "client-response" "${SCAN_FILE}.client"
    if [[ -n "${TELEMETRY_SCAN_CMD}" ]]; then
      scan_command_output "telemetry" sh -c "${TELEMETRY_SCAN_CMD}"
    fi
    rm -f "${SCAN_FILE}.render" "${SCAN_FILE}.body" "${SCAN_FILE}.headers" "${SCAN_FILE}.client"
  fi
  if [[ -s "${SCAN_FILE}" ]]; then
    record "${name}" "fail" "0 secret values in manifests/images/logs/telemetry/responses/output" "matched in: $(paste -sd, "${SCAN_FILE}")" "${check}"
  else
    record "${name}" "pass" "0 secret values in manifests/images/logs/telemetry/responses/output" "0 matches on scanned surfaces" "${check}"
  fi
}

check_external_sync() {
  local name="externalsecret-sync" check="secret-sourcing"
  if [[ "${DRY_RUN}" == "true" ]]; then
    record "${name}" "skipped" "ExternalSecrets Ready=True and target Secrets populated" "dry-run" "${check}"; return
  fi
  command -v kubectl >/dev/null 2>&1 || { record "${name}" "fail" "ExternalSecrets Ready=True and target Secrets populated" "kubectl missing" "${check}"; return; }
  local failures=() secret ready keys expected
  for entry in "${DB_SECRET}:DB_PASSWORD,DB_ROOT_PASSWORD" "${AUTH_SECRET}:JWT_SECRET,INTERNAL_AUTH_TOKEN,AUTH_BACKFILL_LEGACY_ROOT_PASSWORD" "${BACKUP_SECRET}:" "${REDIS_SECRET}:REDIS_PASSWORD" "${METRICS_SECRET}:METRICS_SCRAPE_TOKEN"; do
    secret="${entry%%:*}"
    expected="${entry#*:}"
    ready="$(kubectl get externalsecret "${secret}" -n "${NAMESPACE}" -o jsonpath='{.status.conditions[?(@.type=="Ready")].status}' 2>/dev/null || true)"
    [[ "${ready}" == "True" ]] || failures+=("${secret}:not-ready")
    keys="$(kubectl get secret "${secret}" -n "${NAMESPACE}" -o jsonpath='{.data}' 2>/dev/null || true)"
    if [[ -z "${keys}" ]]; then
      failures+=("${secret}:missing-secret")
    else
      local key
      IFS=',' read -ra required <<<"${expected}"
      for key in "${required[@]}"; do
        [[ -z "${key}" ]] && continue
        kubectl get secret "${secret}" -n "${NAMESPACE}" -o jsonpath="{.data.${key}}" 2>/dev/null | grep -q . \
          || failures+=("${secret}:${key}-missing")
      done
    fi
  done
  if [[ ${#failures[@]} -eq 0 ]]; then
    record "${name}" "pass" "ExternalSecrets Ready=True and target Secrets populated" "db/auth/backup/redis/metrics synced" "${check}"
  else
    record "${name}" "fail" "ExternalSecrets Ready=True and target Secrets populated" "${failures[*]}" "${check}"
  fi
}

check_fail_closed_refs() {
  local name="fail-closed-secret-refs" check="secret-sourcing"
  if [[ "${DRY_RUN}" == "true" ]]; then
    record "${name}" "skipped" "no optional:true secret refs; required keys wired" "dry-run" "${check}"; return
  fi
  command -v kubectl >/dev/null 2>&1 || { record "${name}" "fail" "no optional:true secret refs; required keys wired" "kubectl missing" "${check}"; return; }
  local manifests
  manifests="$(kubectl get deployments,statefulsets,cronjobs -n "${NAMESPACE}" -o yaml 2>/dev/null || true)"
  if printf '%s' "${manifests}" | grep -qE 'optional:[[:space:]]*true'; then
    record "${name}" "fail" "no optional:true secret refs; required keys wired" "optional secret reference found" "${check}"
  elif ! printf '%s' "${manifests}" | grep -q 'INTERNAL_AUTH_TOKEN' \
    || ! printf '%s' "${manifests}" | grep -q 'METRICS_SCRAPE_TOKEN'; then
    record "${name}" "fail" "no optional:true secret refs; required keys wired" "required service/scrape token not wired" "${check}"
  else
    record "${name}" "pass" "no optional:true secret refs; required keys wired" "all secret refs required" "${check}"
  fi
}

image_ids() {
  kubectl get pods -n "${NAMESPACE}" -l "app.kubernetes.io/instance=${RELEASE},app.kubernetes.io/component=$1" \
    -o jsonpath='{range .items[*]}{range .status.containerStatuses[*]}{.imageID}{"\n"}{end}{end}' 2>/dev/null | sort -u
}

# Send a bearer token from a 0600 curl config file. Passing it via -H puts it
# in the process table, which any local user can read.
curl_with_bearer() {
  local token="$1" url="$2" cfg code
  cfg="$(mktemp "${TMPDIR:-/tmp}/curl-auth.XXXXXX")"
  chmod 600 "${cfg}"
  printf 'header = "Authorization: Bearer %s"\n' "${token}" >"${cfg}"
  code="$(curl -sS -K "${cfg}" -o /dev/null -w '%{http_code}' --connect-timeout 10 --max-time 20 "${url}" 2>/dev/null || true)"
  rm -f "${cfg}"
  printf '%s' "${code}"
}

check_rotation() {
  local name="rotation-without-rebuild" check="secret-rotation"
  if [[ "${DRY_RUN}" == "true" ]]; then
    record "${name}" "skipped" "rotated values in use, 0 image rebuilds, recovery <= ${ROTATION_BUDGET_SECONDS}s" "dry-run" "${check}"; return
  fi
  if [[ "${ALLOW_MUTATION}" != "true" ]]; then
    record "${name}" "skipped" "rotated values in use, 0 image rebuilds, recovery <= ${ROTATION_BUDGET_SECONDS}s" "cluster mutation not allowed" "${check}"; return
  fi
  command -v kubectl >/dev/null 2>&1 || { record "${name}" "fail" "rotated values in use, 0 image rebuilds" "kubectl missing" "${check}"; return; }
  local before after start elapsed rv_before rv_after
  before="$( { image_ids api-service; image_ids auth; } 2>/dev/null || true)"
  rv_before="$(kubectl get secret "${AUTH_SECRET}" -n "${NAMESPACE}" -o jsonpath='{.metadata.resourceVersion}' 2>/dev/null || true)"
  if [[ -z "${rv_before}" ]]; then
    record "${name}" "fail" "rotated values in use, 0 image rebuilds" "cannot read the auth secret; rotation is unproven" "${check}"; return
  fi
  start="$(date +%s)"
  if ! kubectl annotate externalsecret "${AUTH_SECRET}" -n "${NAMESPACE}" \
    "force-sync=$(date +%s)" --overwrite >/dev/null 2>&1; then
    record "${name}" "fail" "rotated values in use, 0 image rebuilds" "ExternalSecret force-sync failed" "${check}"; return
  fi
  for _ in $(seq 1 60); do
    [[ "$(kubectl get externalsecret "${AUTH_SECRET}" -n "${NAMESPACE}" -o jsonpath='{.status.conditions[?(@.type=="Ready")].status}' 2>/dev/null || true)" == "True" ]] && break
    sleep 5
  done
  rv_after="$(kubectl get secret "${AUTH_SECRET}" -n "${NAMESPACE}" -o jsonpath='{.metadata.resourceVersion}' 2>/dev/null || true)"
  if [[ -z "${rv_after}" || "${rv_after}" == "${rv_before}" ]]; then
    record "${name}" "fail" "rotated values in use, 0 image rebuilds" "secret resourceVersion did not change; no rotation occurred" "${check}"; return
  fi
  if ! kubectl rollout restart deployment/"${RELEASE}-api-service" -n "${NAMESPACE}" >/dev/null 2>&1; then
    record "${name}" "fail" "rotated values in use, 0 image rebuilds" "api-service restart failed" "${check}"; return
  fi
  if ! kubectl rollout restart deployment/"${RELEASE}-auth" -n "${NAMESPACE}" >/dev/null 2>&1; then
    record "${name}" "fail" "rotated values in use, 0 image rebuilds" "auth restart failed" "${check}"; return
  fi
  for deployment in api-service auth; do
    if ! kubectl rollout status deployment/"${RELEASE}-${deployment}" -n "${NAMESPACE}" --timeout="${ROTATION_BUDGET_SECONDS}s" >/dev/null 2>&1; then
      record "${name}" "fail" "rotated values in use, 0 image rebuilds" "${deployment} rollout did not complete" "${check}"; return
    fi
  done
  elapsed="$(( $(date +%s) - start ))"
  after="$( { image_ids api-service; image_ids auth; } 2>/dev/null || true)"
  if [[ -n "${before}" && "${before}" == "${after}" && "${elapsed}" -le "${ROTATION_BUDGET_SECONDS}" ]]; then
    record "${name}" "pass" "rotated values in use, 0 image rebuilds, recovery <= ${ROTATION_BUDGET_SECONDS}s" "elapsed=${elapsed}s resourceVersion_changed=yes imageIds unchanged" "${check}"
  else
    record "${name}" "fail" "rotated values in use, 0 image rebuilds, recovery <= ${ROTATION_BUDGET_SECONDS}s" "elapsed=${elapsed}s imageIds_changed=$([[ "${before}" == "${after}" ]] && echo no || echo yes)" "${check}"
  fi
}

check_revoked_key_rotation() {
  local name="revoked-signing-key-rotation" check="secret-rotation"
  if [[ "${DRY_RUN}" == "true" || -z "${OLD_TOKEN}" || -z "${NEW_TOKEN}" || -z "${AUTH_PROBE_URL}" || -z "${ROTATE_JWT_CMD}" ]]; then
    record "${name}" "skipped" "old key rejected 401, new key accepted 2xx, elapsed captured" "rotation inputs not supplied" "${check}"; return
  fi
  local start elapsed old_code new_code
  start="$(date +%s)"
  if ! sh -c "${ROTATE_JWT_CMD}" >/dev/null 2>&1; then
    record "${name}" "fail" "old key rejected 401, new key accepted 2xx, elapsed captured" "rotation command failed" "${check}"; return
  fi
  kubectl annotate externalsecret "${AUTH_SECRET}" -n "${NAMESPACE}" \
    "force-sync=$(date +%s)" --overwrite >/dev/null 2>&1 || true
  sleep 10
  kubectl rollout restart deployment/"${RELEASE}-auth" -n "${NAMESPACE}" >/dev/null 2>&1 || true
  if ! kubectl rollout status deployment/"${RELEASE}-auth" -n "${NAMESPACE}" --timeout="${ROTATION_BUDGET_SECONDS}s" >/dev/null 2>&1; then
    record "${name}" "fail" "old key rejected 401, new key accepted 2xx, elapsed captured" "auth rollout did not complete" "${check}"; return
  fi
  old_code="$(curl_with_bearer "${OLD_TOKEN}" "${AUTH_PROBE_URL}")"
  new_code="$(curl_with_bearer "${NEW_TOKEN}" "${AUTH_PROBE_URL}")"
  elapsed="$(( $(date +%s) - start ))"
  if [[ "${old_code}" == "401" && "${new_code}" =~ ^2 && "${elapsed}" -le "${ROTATION_BUDGET_SECONDS}" ]]; then
    record "${name}" "pass" "old key rejected 401, new key accepted 2xx, elapsed captured" "old=${old_code} new=${new_code} elapsed=${elapsed}s" "${check}"
  else
    record "${name}" "fail" "old key rejected 401, new key accepted 2xx, elapsed captured" "old=${old_code} new=${new_code} elapsed=${elapsed}s" "${check}"
  fi
}

check_repo_scan() {
  local name="repository-secret-scan" check="secret-sourcing"
  if [[ "${DRY_RUN}" == "true" ]]; then
    record "${name}" "skipped" "0 committed secret material" "dry-run" "${check}"; return
  fi
  if command -v gitleaks >/dev/null 2>&1; then
    if gitleaks detect --no-git --no-banner --redact -s "${REPO_ROOT}" >/dev/null 2>&1; then
      record "${name}" "pass" "0 committed secret material" "gitleaks clean" "${check}"
    else
      record "${name}" "fail" "0 committed secret material" "gitleaks findings" "${check}"
    fi
    return
  fi
  local findings
  findings="$(git -C "${REPO_ROOT}" grep -InE 'BEGIN (RSA |EC |OPENSSH )?PRIVATE KEY|AKIA[0-9A-Z]{16}' -- . 2>/dev/null | head -5 || true)"
  if [[ -n "${findings}" ]]; then
    record "${name}" "fail" "0 committed secret material" "high-risk pattern found in git" "${check}"
  else
    record "${name}" "pass" "0 committed secret material" "no private-key/AWS-key patterns (gitleaks not installed)" "${check}"
  fi
}

check_image_scan() {
  local name="image-secret-scan" check="secret-sourcing"
  if [[ -z "${IMAGE_SCAN_CMD}" ]]; then
    record "${name}" "skipped" "0 embedded secrets in images" "image scanner not configured" "${check}"; return
  fi
  if [[ "${DRY_RUN}" == "true" ]]; then
    record "${name}" "skipped" "0 embedded secrets in images" "dry-run" "${check}"; return
  fi
  if sh -c "${IMAGE_SCAN_CMD}" >/dev/null 2>&1; then
    record "${name}" "pass" "0 embedded secrets in images" "scanner clean" "${check}"
  else
    record "${name}" "fail" "0 embedded secrets in images" "scanner findings" "${check}"
  fi
}

write_evidence() {
  if [[ "${DRY_RUN}" == "true" ]]; then return 0; fi
  mkdir -p "${EVIDENCE_DIR}"
  local out="${EVIDENCE_DIR}/secrets-${ENVIRONMENT}-$(date -u +%Y%m%dT%H%M%SZ).json"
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
    "recordId": f"secrets-{env}-{datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%dT%H%M%SZ')}",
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
  local required=(helm curl)
  for tool in "${required[@]}"; do command -v "${tool}" >/dev/null 2>&1 || fail "${tool} is required"; done
  log "verifying secret sourcing/rotation for ${RELEASE} (${ENVIRONMENT}) in ${NAMESPACE}"
  collect_canaries
  check_external_sync
  check_fail_closed_refs
  scan_surfaces
  check_rotation
  check_revoked_key_rotation
  check_repo_scan
  check_image_scan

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
  if [[ "${failures}" -gt 0 ]]; then fail "${failures} check(s) failed; promotion is blocked"; fi
  log "all required secret checks passed"
}

main
