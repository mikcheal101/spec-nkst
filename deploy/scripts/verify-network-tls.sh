#!/usr/bin/env bash
# Negative and positive verification for the public edge, internal identity hop,
# data-service isolation, and plaintext DB rejection.
#
# Every check records what was expected, what was observed, and an exact failure
# string for negative tests. A promotion run must produce a record whose
# public-tls, http-redirect, internal-mtls, dependency-connectivity, and
# internal-surface-exposure results are all `pass`.
set -euo pipefail
umask 077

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
  local authority="$1"; shift
  openssl s_client -connect "${authority%%:*}:443" -servername "${authority%%:*}" \
    -showcerts </dev/null 2>/dev/null | openssl x509 -noout "$@" 2>/dev/null
}

# Contract FR-010: both the web and API hosts must be checked, not just the web host.
check_public_tls() {
  local authority="$1" name="$2" label="$3" check="public-tls"
  if plan "openssl s_client -connect ${authority}:443 -servername ${authority} && curl https://${authority}/"; then
    record "${name}" "skipped" "trusted cert, TLS 1.2+ on ${authority}" "dry-run" "${check}"; return
  fi
  local body status verify protocol expiry
  body="$(curl -sS --connect-timeout 10 --max-time 20 -o /dev/null -w '%{http_code} %{ssl_verify_result}' "https://${authority}/" 2>&1 || true)"
  status="${body%% *}"; verify="${body##* }"
  protocol="$(openssl s_client -connect "${authority%%:*}:443" -servername "${authority%%:*}" </dev/null 2>/dev/null \
    | awk -F': *' '/^ *Protocol *:/{print $2; exit}')"
  expiry="$(openssl_cert "${authority}" -checkend $((14 * 86400)) >/dev/null 2>&1 && echo "not-after>=14d" || echo "expires<14d")"
  if [[ "${verify}" == "0" && ( "${protocol}" == "TLSv1.2" || "${protocol}" == "TLSv1.3" ) && "${expiry}" == "not-after>=14d" ]]; then
    record "${name}" "pass" "trusted cert, TLS 1.2+, >=14d validity on ${label}" "http=${status} verify=${verify} protocol=${protocol} ${expiry}" "${check}"
  else
    record "${name}" "fail" "trusted cert, TLS 1.2+, >=14d validity on ${label}" "http=${status:-000} verify=${verify} protocol=${protocol:-none} ${expiry}" "${check}"
  fi
}

check_http_redirect() {
  local authority="$1" name="$2" label="$3" check="http-redirect"
  if plan "curl -sSI http://${authority}/"; then
    record "${name}" "skipped" "301/308 to https on ${label}" "dry-run" "${check}"; return
  fi
  local headers code location
  headers="$(curl -sSI --connect-timeout 10 --max-time 20 "http://${authority}/" 2>&1 || true)"
  code="$(printf '%s' "${headers}" | awk 'NR==1{print $2}')"
  location="$(printf '%s\n' "${headers}" | awk 'tolower($1)=="location:"{print $2; exit}' | tr -d '\r')"
  if [[ ( "${code}" == "301" || "${code}" == "308" ) && "${location}" == https://* ]]; then
    record "${name}" "pass" "301/308 to https on ${label}" "status=${code} location=${location}" "${check}"
  else
    record "${name}" "fail" "301/308 to https on ${label}" "status=${code:-none} location=${location:-none}" "${check}"
  fi
}

check_hsts() {
  local authority="$1" name="$2" label="$3" check="public-tls"
  if plan "curl -sSI https://${authority}/ | grep -i strict-transport-security"; then
    record "${name}" "skipped" "HSTS max-age>=31536000 on ${label}" "dry-run" "${check}"; return
  fi
  local header max_age
  header="$(curl -sSI --connect-timeout 10 --max-time 20 "https://${authority}/" 2>/dev/null \
    | awk 'tolower($1)=="strict-transport-security:"{print; exit}' | tr -d '\r')"
  max_age="$(printf '%s' "${header}" | sed -nE 's/.*max-age=([0-9]+).*/\1/p')"
  if [[ -n "${max_age}" && "${max_age}" -ge 31536000 ]]; then
    record "${name}" "pass" "HSTS max-age>=31536000 on ${label}" "max-age=${max_age}" "${check}"
  else
    record "${name}" "fail" "HSTS max-age>=31536000 on ${label}" "${header:-missing}" "${check}"
  fi
}

# A negative TLS probe only passes when the server actively rejected the
# obsolete protocol/cipher. An unreachable host proves nothing and must fail.
openssl_negative() {
  local authority="$1" name="$2" expected="$3" check="$4" detail="$5"
  shift 5
  if plan "openssl s_client -connect ${authority}:443 -servername ${authority} ${detail}"; then
    record "${name}" "skipped" "${expected}" "dry-run" "${check}"; return
  fi
  local output reason
  if output="$(openssl s_client -connect "${authority%%:*}:443" -servername "${authority%%:*}" "$@" </dev/null 2>&1)"; then
    record "${name}" "fail" "${expected}" "handshake succeeded with an obsolete option" "${check}"
    return
  fi
  if printf '%s' "${output}" | grep -qiE 'unknown option|option .* not recognized|no ciphers available'; then
    record "${name}" "skipped" "${expected}" "local client cannot test: $(printf '%s' "${output}" | head -1)" "${check}"
    return
  fi
  if printf '%s' "${output}" | grep -qiE 'connection refused|connection timed out|name or service not known|no route to host|connect:errno|network is unreachable'; then
    reason="$(printf '%s' "${output}" | grep -mixE 'connection refused|connection timed out|name or service not known|no route to host|connect:errno|network is unreachable' | head -1)"
    record "${name}" "fail" "${expected}" "host unreachable, cannot prove rejection: ${reason}" "${check}"
    return
  fi
  reason="$(printf '%s' "${output}" | grep -m1 -iE 'alert|error|handshake failure|unsupported protocol|wrong version' || printf '%s' "${output}" | head -1)"
  record "${name}" "pass" "${expected}" "${reason:-handshake rejected}" "${check}"
}

check_tls_baseline_negatives() {
  local authority="$1" suffix="$2"
  openssl_negative "${authority}" "tls1.0-rejected${suffix}" "TLS 1.0 handshake must fail" "public-tls" "-tls1" -tls1
  openssl_negative "${authority}" "tls1.1-rejected${suffix}" "TLS 1.1 handshake must fail" "public-tls" "-tls1_1" -tls1_1
  openssl_negative "${authority}" "ssl3-rejected${suffix}" "SSLv3 handshake must fail" "public-tls" "-ssl3" -ssl3
  openssl_negative "${authority}" "weak-cipher-3des-rejected${suffix}" "3DES suite must be rejected" "public-tls" "-cipher 3DES" -cipher 3DES
  openssl_negative "${authority}" "weak-cipher-rc4-rejected${suffix}" "RC4 suite must be rejected" "public-tls" "-cipher RC4" -cipher RC4
  openssl_negative "${authority}" "weak-cipher-null-rejected${suffix}" "NULL cipher suite must be rejected" "public-tls" "-cipher NULL" -cipher NULL
  openssl_negative "${authority}" "weak-cipher-export-rejected${suffix}" "EXPORT cipher suite must be rejected" "public-tls" "-cipher EXPORT" -cipher EXPORT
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

# Probe pods carry the labels the chart's NetworkPolicies allow, so a failed
# probe proves authentication/mTLS denial rather than a policy drop. Without
# these labels every probe would be blocked by default-deny and pass for the
# wrong reason.
run_probe_pod() {
  local name="$1" image="$2" command="$3" overrides="${4:-}"
  local args=(run "${name}" -n "${NAMESPACE}" --rm -i --restart=Never --image="${image}"
    --labels "app.kubernetes.io/instance=${RELEASE},app.kubernetes.io/component=api-service"
    --command)
  [[ -n "${overrides}" ]] && args+=(--overrides "${overrides}")
  args+=(-- sh -c "${command}")
  kubectl "${args[@]}" 2>&1
}

run_mtls_identity_probe() {
  local name="$1" pod custom auth_secret output
  pod="$(kubectl get pods -n "${NAMESPACE}" \
    -l "app.kubernetes.io/instance=${RELEASE},app.kubernetes.io/component=api-service" \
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
    "curl -sS -o /dev/null -w 'http=%{http_code}' --max-time 5 http://${RELEASE}-auth:81/internal/v1/credentials" 2>&1 || true)"
  positive="$(run_mtls_identity_probe "mtls-positive-$$")"
  code="$(printf '%s\n' "${positive}" | grep -m1 -oE '[0-9]{3}' || true)"
  # The probe pod is labelled so NetworkPolicy allows it. Any 2xx means the
  # credential-bearing endpoint accepted a non-mesh caller: a failure.
  if printf '%s' "${negative}" | grep -qE 'http=(000|401|403)'; then neg_ok="true"; fi
  case "${code}" in
    200|204) pos_ok="true" ;;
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
  local output probe="db-plaintext-$$" observed rows_read db_secret overrides
  db_secret="$(value_in_names db)"
  if [[ -z "${db_secret}" ]]; then
    record "${name}" "fail" "${expected}" "database secret name missing from values" "${check}"; return
  fi
  # Inject the real password from the Secret (never argv) so a wrong-password
  # error cannot masquerade as a TLS rejection.
  overrides="$(python3 - "${RELEASE}" "${db_secret}" <<'PY'
import json, sys
release, secret = sys.argv[1], sys.argv[2]
q = chr(39)
command = (
    'export MYSQL_PWD="$DB_PASSWORD"; '
    'mysql -h ' + release + '-mysql -P 3306 -u sa --ssl-mode=DISABLED -N '
    '-e "SELECT ' + q + 'ROWS_READ' + q + '"; '
    'printf "mysql_exit=%s" "$?"'
)
print(json.dumps({
    "apiVersion": "v1",
    "metadata": {"labels": {
        "app.kubernetes.io/instance": release,
        "app.kubernetes.io/component": "api-service",
    }},
    "spec": {"containers": [{
        "name": "db-plaintext",
        "image": "mysql:8.0",
        "command": ["sh", "-c", command],
        "env": [{"name": "DB_PASSWORD", "valueFrom": {
            "secretKeyRef": {"name": secret, "key": "DB_PASSWORD"}}}],
    }]},
}))
PY
)"
  output="$(run_probe_pod "${probe}" mysql:8.0 \
    "export MYSQL_PWD=\"\$DB_PASSWORD\"; mysql -h ${RELEASE}-mysql -P 3306 -u sa --ssl-mode=DISABLED -N -e \"SELECT 'ROWS_READ'\"; printf 'mysql_exit=%s' \"\$?\"" \
    "${overrides}" 2>&1 || true)"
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
    "overallResult": "pass" if checks and all(c["status"] == "pass" for c in checks) else "fail",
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
  check_public_tls "${web_authority}" "public-tls" "web"
  check_public_tls "${api_authority}" "public-tls-api" "api"
  check_http_redirect "${web_authority}" "http-redirect" "web"
  check_http_redirect "${api_authority}" "http-redirect-api" "api"
  check_hsts "${web_authority}" "hsts" "web"
  check_hsts "${api_authority}" "hsts-api" "api"
  check_tls_baseline_negatives "${web_authority}" ""
  check_tls_baseline_negatives "${api_authority}" "-api"
  check_internal_surface_exposure
  check_data_service_isolation
  check_certificate_renewal
  check_internal_mtls
  check_plaintext_db_rejection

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
  if [[ "${failures}" -gt 0 ]]; then
    fail "${failures} check(s) failed; promotion is blocked"
  fi
  log "all required checks passed"
}

main
