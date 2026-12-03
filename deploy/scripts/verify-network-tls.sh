#!/usr/bin/env bash
# Negative and positive verification for the public edge, internal identity hop,
# data-service isolation, and plaintext DB rejection.
#
# Every check records what was expected, what was observed, and an exact failure
# string for negative tests. A promotion run must produce a record whose
# public-tls, http-redirect, internal-mtls, dependency-connectivity, and
# internal-surface-exposure results are all `pass`.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"

ENVIRONMENT="${ENVIRONMENT:-staging}"
RELEASE="${RELEASE:-church-platform}"
NAMESPACE="${NAMESPACE:-}"
WEB_HOST="${WEB_HOST:-}"
API_HOST="${API_HOST:-}"
DRY_RUN="false"
ALLOW_CLUSTER_PROBES="false"
EVIDENCE_DIR="${EVIDENCE_DIR:-${REPO_ROOT}/specs/012-k8s-deployment/evidence}"
PROMOTION="false"

usage() {
  cat <<'EOF'
Usage: verify-network-tls.sh [options]

  --environment NAME       dev|staging|production (default: staging)
  --namespace NAME         release namespace (default derived from environment)
  --release NAME           Helm release name (default: church-platform)
  --web-host HOST          public web host (default from values file)
  --api-host HOST          public API host (default from values file)
  --evidence-dir PATH      evidence output directory
  --allow-cluster-probes   run temporary in-cluster negative probe pods
  --promotion              treat skipped checks as failures (promotion gate)
  --dry-run                print the planned checks without network access
  -h, --help               show this help

Environment for real cluster probes:
  MYSQL_APP_USER, MYSQL_APP_PASSWORD (or DB secret read from the cluster)
EOF
}

log()  { printf '[verify-network-tls] %s\n' "$*"; }
fail() { printf '[verify-network-tls] ERROR: %s\n' "$*" >&2; exit 2; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --environment) ENVIRONMENT="$2"; shift 2 ;;
    --namespace) NAMESPACE="$2"; shift 2 ;;
    --release) RELEASE="$2"; shift 2 ;;
    --web-host) WEB_HOST="$2"; shift 2 ;;
    --api-host) API_HOST="$2"; shift 2 ;;
    --evidence-dir) EVIDENCE_DIR="$2"; shift 2 ;;
    --allow-cluster-probes) ALLOW_CLUSTER_PROBES="true"; shift ;;
    --promotion) PROMOTION="true"; shift ;;
    --dry-run) DRY_RUN="true"; shift ;;
    -h|--help) usage; exit 0 ;;
    *) fail "unknown argument: $1" ;;
  esac
done

VALUES_FILE="${REPO_ROOT}/deploy/helm/church-platform/values-${ENVIRONMENT}.yaml"
[[ -f "${VALUES_FILE}" ]] || fail "values file not found: ${VALUES_FILE}"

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
  awk -v key="${key}" '
    $0 ~ "^[[:space:]]*"key":" { sub(/^[^:]*:[[:space:]]*/, ""); gsub(/"/, ""); print; exit }
  ' "${VALUES_FILE}"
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
[[ -n "${WEB_HOST}" ]] || WEB_HOST="$(value_of webHost)"
[[ -n "${API_HOST}" ]] || API_HOST="$(value_of apiHost)"
[[ -n "${WEB_HOST}" && -n "${API_HOST}" ]] || fail "unable to determine web/api hosts"

strip_scheme() { printf '%s' "$1" | sed -E 's#^[a-zA-Z]+://##; s#/.*$##'; }
web_authority="$(strip_scheme "${WEB_HOST}")"
api_authority="$(strip_scheme "${API_HOST}")"

RESULTS_FILE="$(mktemp "${TMPDIR:-/tmp}/network-tls-results.XXXXXX")"
trap 'rm -f "${RESULTS_FILE}"' EXIT

sanitize() { printf '%s' "$1" | tr '\t\n\r' '   ' | sed -E 's/[[:space:]]+/ /g; s/^ //; s/ $//' | cut -c1-600; }

record() {
  local name="$1" status="$2" expected="$3" actual="$4" check="$5"
  printf '%s\t%s\t%s\t%s\t%s\n' "${name}" "${status}" "$(sanitize "${expected}")" "$(sanitize "${actual}")" "${check}" >>"${RESULTS_FILE}"
  log "${name}: ${status}${actual:+ (${actual})}"
}

plan() {
  local command="$1"
  if [[ "${DRY_RUN}" == "true" ]]; then
    log "DRY-RUN: ${command}"
    return 0
  fi
  return 1
}

require_tools() {
  command -v curl >/dev/null 2>&1 || fail "curl is required"
  command -v openssl >/dev/null 2>&1 || fail "openssl is required"
  if [[ "${ALLOW_CLUSTER_PROBES}" == "true" ]]; then
    command -v kubectl >/dev/null 2>&1 || fail "kubectl is required for cluster probes"
  fi
}

openssl_cert() {
  openssl s_client -connect "${web_authority%%:*}:443" -servername "${web_authority%%:*}" \
    -showcerts </dev/null 2>/dev/null | openssl x509 -noout "$@" 2>/dev/null
}

check_public_tls() {
  local name="public-tls" check="public-tls"
  if plan "openssl s_client -connect ${web_authority}:443 -servername ${web_authority} && curl https://${web_authority}/"; then
    record "${name}" "skipped" "trusted cert, TLS 1.2+ on ${web_authority}" "dry-run" "${check}"; return
  fi
  local body status verify protocol expiry
  body="$(curl -sS -o /dev/null -w '%{http_code} %{ssl_verify_result}' "https://${web_authority}/" 2>&1 || true)"
  status="${body%% *}"; verify="${body##* }"
  protocol="$(openssl s_client -connect "${web_authority%%:*}:443" -servername "${web_authority%%:*}" </dev/null 2>/dev/null \
    | awk -F': *' '/^ *Protocol *:/{print $2; exit}')"
  expiry="$(openssl_cert -checkend $((14 * 86400)) >/dev/null 2>&1 && echo "not-after>=14d" || echo "expires<14d")"
  if [[ "${verify}" == "0" && ( "${protocol}" == "TLSv1.2" || "${protocol}" == "TLSv1.3" ) && "${expiry}" == "not-after>=14d" ]]; then
    record "${name}" "pass" "trusted cert, TLS 1.2+, >=14d validity" "http=${status} verify=${verify} protocol=${protocol} ${expiry}" "${check}"
  else
    record "${name}" "fail" "trusted cert, TLS 1.2+, >=14d validity" "http=${status} verify=${verify} protocol=${protocol} ${expiry}" "${check}"
  fi
}

check_http_redirect() {
  local name="http-redirect" check="http-redirect"
  if plan "curl -sSI http://${web_authority}/"; then
    record "${name}" "skipped" "301/308 to https" "dry-run" "${check}"; return
  fi
  local headers code location
  headers="$(curl -sSI "http://${web_authority}/" 2>&1 || true)"
  code="$(printf '%s' "${headers}" | awk 'NR==1{print $2}')"
  location="$(printf '%s\n' "${headers}" | awk 'tolower($1)=="location:"{print $2; exit}' | tr -d '\r')"
  if [[ ( "${code}" == "301" || "${code}" == "308" ) && "${location}" == https://* ]]; then
    record "${name}" "pass" "301/308 to https" "status=${code} location=${location}" "${check}"
  else
    record "${name}" "fail" "301/308 to https" "status=${code} location=${location:-none}" "${check}"
  fi
}

check_hsts() {
  local name="hsts" check="public-tls"
  if plan "curl -sSI https://${web_authority}/ | grep -i strict-transport-security"; then
    record "${name}" "skipped" "HSTS max-age>=31536000" "dry-run" "${check}"; return
  fi
  local header
  header="$(curl -sSI "https://${web_authority}/" 2>/dev/null | awk 'tolower($1)=="strict-transport-security:"{print; exit}' | tr -d '\r')"
  if printf '%s' "${header}" | grep -qiE 'max-age=[1-9][0-9]{6,}'; then
    record "${name}" "pass" "HSTS max-age>=31536000" "${header}" "${check}"
  else
    record "${name}" "fail" "HSTS max-age>=31536000" "${header:-missing}" "${check}"
  fi
}

openssl_negative() {
  local name="$1" expected="$2" check="$3" detail="$4"
  shift 4
  if plan "openssl s_client -connect ${web_authority}:443 -servername ${web_authority} ${detail}"; then
    record "${name}" "skipped" "${expected}" "dry-run" "${check}"; return
  fi
  local output
  if output="$(openssl s_client -connect "${web_authority%%:*}:443" -servername "${web_authority%%:*}" "$@" </dev/null 2>&1)"; then
    # A successful handshake with the obsolete protocol/cipher is a failure.
    if printf '%s' "${output}" | grep -qE '^ *Protocol *: *TLSv1(\.[01])?$|^ *Protocol *: *SSLv3$|Cipher *:.*(3DES|RC4|NULL|EXPORT)'; then
      record "${name}" "fail" "${expected}" "handshake succeeded" "${check}"
    else
      record "${name}" "pass" "${expected}" "handshake did not negotiate the obsolete option" "${check}"
    fi
  else
    local reason
    reason="$(printf '%s\n' "${output}" | grep -m1 -iE 'alert|error|no ciphers|handshake failure|unsupported protocol' || printf '%s' "${output}" | head -1)"
    if printf '%s' "${output}" | grep -qiE 'unknown option|option .* not recognized|no ciphers available'; then
      # The local OpenSSL cannot offer this option; this is not server evidence.
      # Promotion stays blocked unless a scanner that can offer the protocol/cipher
      # provides the negative result.
      record "${name}" "skipped" "${expected}" "local client cannot test: ${reason}" "${check}"
    else
      record "${name}" "pass" "${expected}" "${reason:-handshake rejected}" "${check}"
    fi
  fi
}

check_tls_baseline_negatives() {
  openssl_negative "tls1.0-rejected" "TLS 1.0 handshake must fail" "public-tls" "-tls1" -tls1
  openssl_negative "tls1.1-rejected" "TLS 1.1 handshake must fail" "public-tls" "-tls1_1" -tls1_1
  openssl_negative "ssl3-rejected" "SSLv3 handshake must fail" "public-tls" "-ssl3" -ssl3
  openssl_negative "weak-cipher-3des-rejected" "3DES suite must be rejected" "public-tls" "-cipher 3DES" -cipher 3DES
  openssl_negative "weak-cipher-rc4-rejected" "RC4 suite must be rejected" "public-tls" "-cipher RC4" -cipher RC4
  openssl_negative "weak-cipher-null-rejected" "NULL cipher suite must be rejected" "public-tls" "-cipher NULL" -cipher NULL
  openssl_negative "weak-cipher-export-rejected" "EXPORT cipher suite must be rejected" "public-tls" "-cipher EXPORT" -cipher EXPORT
}

check_internal_surface_exposure() {
  local name="internal-surface-exposure" check="internal-surface-exposure"
  local paths=("/actuator/health" "/api/v1/internal/scopes" "/internal/v1/credentials")
  if plan "curl each internal path on https://${api_authority} and https://${web_authority}, expect 404"; then
    record "${name}" "skipped" "internal paths 404 with no body data" "dry-run" "${check}"; return
  fi
  local failures=() path code body
  for path in "${paths[@]}"; do
    for authority in "${api_authority}" "${web_authority}"; do
      body="$(mktemp "${TMPDIR:-/tmp}/surface.XXXXXX")"
      code="$(curl -sS -o "${body}" -w '%{http_code}' "https://${authority}${path}" 2>/dev/null || true)"
      if [[ "${code}" != "404" ]] || grep -qiE 'scope|credential|token|actuator' "${body}"; then
        failures+=("${authority}${path}=${code}")
      fi
      rm -f "${body}"
    done
  done
  if [[ ${#failures[@]} -eq 0 ]]; then
    record "${name}" "pass" "internal paths 404 with no body data" "all denied with 404" "${check}"
  else
    record "${name}" "fail" "internal paths 404 with no body data" "leaks: ${failures[*]}" "${check}"
  fi
}

check_data_service_isolation() {
  local name="data-service-isolation" check="internal-surface-exposure"
  if [[ "${DRY_RUN}" == "true" ]]; then
    record "${name}" "skipped" "mysql/redis/auth ClusterIP only" "dry-run" "${check}"; return
  fi
  command -v kubectl >/dev/null 2>&1 || { record "${name}" "fail" "mysql/redis/auth ClusterIP only" "kubectl missing" "${check}"; return; }
  local failures=() svc type
  for svc in "${RELEASE}-mysql" "${RELEASE}-redis" "${RELEASE}-auth"; do
    type="$(kubectl get service "${svc}" -n "${NAMESPACE}" -o jsonpath='{.spec.type}' 2>/dev/null || true)"
    [[ "${type}" == "ClusterIP" ]] || failures+=("${svc}=${type:-missing}")
  done
  if [[ ${#failures[@]} -eq 0 ]]; then
    record "${name}" "pass" "mysql/redis/auth ClusterIP only" "all ClusterIP" "${check}"
  else
    record "${name}" "fail" "mysql/redis/auth ClusterIP only" "${failures[*]}" "${check}"
  fi
}

check_certificate_renewal() {
  local name="certificate-renewal" check="public-tls"
  if [[ "${DRY_RUN}" == "true" ]]; then
    record "${name}" "skipped" "Certificate Ready, renewBefore>=336h, expiry alert" "dry-run" "${check}"; return
  fi
  command -v kubectl >/dev/null 2>&1 || { record "${name}" "fail" "Certificate Ready, renewBefore>=336h, expiry alert" "kubectl missing" "${check}"; return; }
  local ready renew rule
  ready="$(kubectl get certificate "${RELEASE}-public-tls" -n "${NAMESPACE}" \
    -o jsonpath='{.status.conditions[?(@.type=="Ready")].status}' 2>/dev/null || true)"
  renew="$(kubectl get certificate "${RELEASE}-public-tls" -n "${NAMESPACE}" \
    -o jsonpath='{.spec.renewBefore}' 2>/dev/null || true)"
  rule="$(kubectl get prometheusrule -n "${NAMESPACE}" -l app.kubernetes.io/part-of=church-platform \
    -o name 2>/dev/null | head -1 || true)"
  local renew_seconds=0
  if [[ "${renew}" =~ ^([0-9]+)h$ ]]; then renew_seconds=$((BASH_REMATCH[1] * 3600)); fi
  if [[ "${renew}" =~ ^([0-9]+)m$ ]]; then renew_seconds=$((BASH_REMATCH[1] * 60)); fi
  if [[ "${ready}" == "True" && "${renew_seconds}" -ge 1209600 && -n "${rule}" ]]; then
    record "${name}" "pass" "Certificate Ready, renewBefore>=336h, expiry alert" "ready=${ready} renewBefore=${renew} rule=${rule}" "${check}"
  else
    record "${name}" "fail" "Certificate Ready, renewBefore>=336h, expiry alert" "ready=${ready:-missing} renewBefore=${renew:-missing} rule=${rule:-missing}" "${check}"
  fi
}

run_probe_pod() {
  local name="$1" image="$2" command="$3"
  kubectl run "${name}" -n "${NAMESPACE}" --rm -i --restart=Never --image="${image}" \
    --command -- sh -c "${command}" 2>&1
}

run_mtls_identity_probe() {
  local name="$1" pod custom auth_secret output
  pod="$(kubectl get pods -n "${NAMESPACE}" \
    -l "app.kubernetes.io/part-of=church-platform,app.kubernetes.io/component=api-service" \
    -o jsonpath='{.items[0].metadata.name}' 2>/dev/null || true)"
  auth_secret="$(value_in_names auth)"
  if [[ -z "${pod}" || -z "${auth_secret}" ]]; then
    printf 'missing api-service pod or auth secret name'
    return 0
  fi
  custom="$(mktemp "${TMPDIR:-/tmp}/mtls-debug.XXXXXX")"
  cat >"${custom}" <<YAML
env:
  - name: INTERNAL_AUTH_TOKEN
    valueFrom:
      secretKeyRef:
        name: ${auth_secret}
        key: INTERNAL_AUTH_TOKEN
YAML
  # Run from an ephemeral container inside a running api-service pod so the
  # request carries the real mesh workload identity. The token is injected from
  # the secret reference and is never printed.
  output="$(kubectl debug -n "${NAMESPACE}" -i "${pod}" \
    --image=curlimages/curl:8.10.1 --custom="${custom}" -- \
    sh -c "curl -sS -o /dev/null -w '%{http_code}' --max-time 10 -H \"X-Internal-Service-Token: \$INTERNAL_AUTH_TOKEN\" http://${RELEASE}-auth:81/internal/v1/credentials" 2>&1 || true)"
  rm -f "${custom}"
  printf '%s' "${output}"
}

check_internal_mtls() {
  local name="internal-mtls" check="internal-mtls"
  local expected="valid api-service identity call succeeds; non-mesh caller rejected with no token issued"
  if [[ "${ALLOW_CLUSTER_PROBES}" != "true" ]]; then
    record "${name}" "skipped" "${expected}" "cluster probes disabled" "${check}"; return
  fi
  local negative positive code neg_ok="false" pos_ok="false"
  negative="$(run_probe_pod "mtls-negative-$$" curlimages/curl:8.10.1 \
    "curl -sS -o /dev/null -w '%{http_code}' --max-time 5 http://${RELEASE}-auth:81/internal/v1/credentials" 2>&1 || true)"
  positive="$(run_mtls_identity_probe "mtls-positive-$$")"
  code="$(printf '%s\n' "${positive}" | grep -m1 -oE '[0-9]{3}' || true)"
  if printf '%s' "${negative}" | grep -qE '000|401|403|reset|refused|handshake'; then neg_ok="true"; fi
  case "${code}" in
    200|204|400|405) pos_ok="true" ;;
  esac
  if [[ "${neg_ok}" == "true" && "${pos_ok}" == "true" ]]; then
    record "${name}" "pass" "${expected}" "positive http=${code}; negative=${negative}" "${check}"
  else
    record "${name}" "fail" "${expected}" "positive http=${code:-none} (${positive}); negative=${negative:-none}" "${check}"
  fi
}

check_plaintext_db_rejection() {
  local name="plaintext-db-rejection" check="dependency-connectivity"
  local expected="exact ERROR 3159 secure-transport rejection and zero rows read"
  if [[ "${ALLOW_CLUSTER_PROBES}" != "true" ]]; then
    record "${name}" "skipped" "${expected}" "cluster probes disabled" "${check}"; return
  fi
  local output probe="db-plaintext-$$" observed rows_read
  # The password travels via MYSQL_PWD, never as a process argument. The marker
  # is printed only if the query actually executes, proving zero rows were read.
  output="$(run_probe_pod "${probe}" mysql:8.0 \
    "export MYSQL_PWD=\"\${MYSQL_APP_PASSWORD:-wrong}\"; mysql -h ${RELEASE}-mysql -P 3306 -u \"\${MYSQL_APP_USER:-sa}\" --ssl-mode=DISABLED -N -e \"SELECT 'ROWS_READ'\"; printf 'mysql_exit=%s' \"\$?\"" 2>&1 || true)"
  observed="$(printf '%s\n' "${output}" | grep -m1 -oE 'ERROR 3159( \(HY000\))?' || true)"
  if printf '%s' "${output}" | grep -q 'ROWS_READ'; then rows_read="1"; else rows_read="0"; fi
  if [[ -n "${observed}" && "${rows_read}" == "0" ]]; then
    record "${name}" "pass" "${expected}" "expectedError=ERROR 3159 observedError=${observed} rows_read=0" "${check}"
  else
    record "${name}" "fail" "${expected}" "expectedError=ERROR 3159 observedError=${observed:-none} rows_read=${rows_read} output=${output:-none}" "${check}"
  fi
}

write_evidence() {
  if [[ "${DRY_RUN}" == "true" ]]; then return 0; fi
  mkdir -p "${EVIDENCE_DIR}"
  local out="${EVIDENCE_DIR}/network-tls-${ENVIRONMENT}-$(date -u +%Y%m%dT%H%M%SZ).json"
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
    "recordId": f"network-tls-{env}-{datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%dT%H%M%SZ')}",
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
  require_tools
  log "verifying ${RELEASE} (${ENVIRONMENT}) in ${NAMESPACE}: web=${web_authority} api=${api_authority}"
  check_public_tls
  check_http_redirect
  check_hsts
  check_tls_baseline_negatives
  check_internal_surface_exposure
  check_data_service_isolation
  check_certificate_renewal
  check_internal_mtls
  check_plaintext_db_rejection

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
  if [[ "${failures}" -gt 0 ]]; then
    fail "${failures} check(s) failed; promotion is blocked"
  fi
  log "all required checks passed"
}

main
