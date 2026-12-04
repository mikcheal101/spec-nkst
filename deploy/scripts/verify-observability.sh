#!/usr/bin/env bash
# Observability verification for T066/T067 (FR-023, FR-024, FR-025).
#
# Static checks (always): the ServiceMonitor must target only services that expose
# /actuator/prometheus and must present the scrape credential; the data-service
# alert must read a real kube-state-metrics series.
#
# Optional live checks: `--live` port-forwards api-service/auth from the cluster
# and proves the scrape credential returns 200 with metrics while an anonymous
# request returns 401. `--prometheus-url` checks scrape targets and rule loading.
#
# promtool checks run automatically when promtool is installed (including the
# T067 rule unit test that test-fires ChurchPlatformDataServiceDown).
set -euo pipefail
umask 077

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"
CHART_DIR="${REPO_ROOT}/deploy/helm/church-platform"
TEST_TEMPLATE="${REPO_ROOT}/deploy/observability/tests/data-service-alerts.test.yaml.tmpl"

RELEASE="${RELEASE:-church-platform}"
ENVIRONMENT="${ENVIRONMENT:-staging}"
PROMETHEUS_URL="${PROMETHEUS_URL:-}"
EVIDENCE_DIR="${EVIDENCE_DIR:-${REPO_ROOT}/specs/012-k8s-deployment/evidence}"
DRY_RUN="false"
PROMOTION="false"
LIVE="false"
PROMTOOL="${PROMTOOL:-promtool}"

usage() {
  cat <<'EOF'
Usage: verify-observability.sh [options]

  --environment NAME     dev|staging|production (default: staging)
  --prometheus-url URL   Prometheus base URL (or PROMETHEUS_URL)
  --evidence-dir PATH    evidence output directory
  --live                 port-forward and scrape api-service/auth with the real token
  --promotion            treat skipped checks as failures
  --dry-run              skip live cluster/Prometheus checks
  -h, --help             show this help
EOF
}

log()  { printf '[verify-observability] %s\n' "$*"; }
fail() { printf '[verify-observability] ERROR: %s\n' "$*" >&2; exit 2; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --environment) ENVIRONMENT="$2"; shift 2 ;;
    --prometheus-url) PROMETHEUS_URL="$2"; shift 2 ;;
    --evidence-dir) EVIDENCE_DIR="$2"; shift 2 ;;
    --promotion) PROMOTION="true"; shift ;;
    --live) LIVE="true"; shift ;;
    --dry-run) DRY_RUN="true"; shift ;;
    -h|--help) usage; exit 0 ;;
    *) fail "unknown argument: $1" ;;
  esac
done

command -v helm >/dev/null 2>&1 || fail "helm is required"
VALUES_FILE="${CHART_DIR}/values-${ENVIRONMENT}.yaml"
[[ -f "${VALUES_FILE}" ]] || fail "values file not found: ${VALUES_FILE}"
[[ -f "${TEST_TEMPLATE}" ]] || fail "alert test template not found: ${TEST_TEMPLATE}"

WORK_DIR="$(mktemp -d "${TMPDIR:-/tmp}/church-observability.XXXXXX")"
RESULTS_FILE="${WORK_DIR}/results.tsv"
: >"${RESULTS_FILE}"
PORT_FORWARD_PID=""
cleanup() {
  if [[ -n "${PORT_FORWARD_PID}" ]]; then kill "${PORT_FORWARD_PID}" >/dev/null 2>&1 || true; fi
  rm -rf "${WORK_DIR}"
}
trap cleanup EXIT

sanitize() { printf '%s' "$1" | tr '\t\n\r' '   ' | sed -E 's/[[:space:]]+/ /g; s/^ //; s/ $//' | cut -c1-600; }
record() {
  local name="$1" status="$2" expected="$3" actual="$4"
  printf '%s\t%s\t%s\t%s\n' "${name}" "${status}" "$(sanitize "${expected}")" "$(sanitize "${actual}")" >>"${RESULTS_FILE}"
  log "${name}: ${status}${actual:+ (${actual})}"
}

RENDER_FILE="${WORK_DIR}/render.yaml"
helm template "${RELEASE}" "${CHART_DIR}" --namespace "${ENVIRONMENT}" \
  --values "${VALUES_FILE}" >"${RENDER_FILE}"

doc_for() {
  local source="$1"
  awk -v src="${source}" '
    /^# Source:/ { in_doc = index($0, src) > 0; next }
    in_doc { print }
  ' "${RENDER_FILE}"
}

NAMESPACE="$(doc_for templates/namespace.yaml | awk '/^  name:/{print $2; exit}')"
if [[ -z "${NAMESPACE}" ]]; then
  NAMESPACE="$(doc_for templates/servicemonitor.yaml | awk '/^  namespace:/{print $2; exit}')"
fi
[[ -n "${NAMESPACE}" ]] || fail "unable to determine namespace from rendered chart"
FULLNAME="$(doc_for templates/servicemonitor.yaml | awk '/^metadata:/{f=1} f && /^  name:/{print $2; exit}')"
FULLNAME="${FULLNAME:-church-platform}"

SERVICE_MONITOR="$(doc_for templates/servicemonitor.yaml)"
RULE_DOC="$(doc_for templates/prometheusrule-alerts.yaml)"
[[ -n "${SERVICE_MONITOR}" ]] || fail "ServiceMonitor was not rendered"
[[ -n "${RULE_DOC}" ]] || fail "PrometheusRule was not rendered"

# --- Static: ServiceMonitor targets only actuator-capable services -------------
if printf '%s\n' "${SERVICE_MONITOR}" | grep -q -- '- api-service' \
  && printf '%s\n' "${SERVICE_MONITOR}" | grep -q -- '- auth' \
  && ! printf '%s\n' "${SERVICE_MONITOR}" | grep -q -- '- web' \
  && printf '%s\n' "${SERVICE_MONITOR}" | grep -q 'path: /actuator/prometheus'; then
  record "service-monitor-targets" "pass" "only api-service/auth scrape /actuator/prometheus" "web target removed"
else
  record "service-monitor-targets" "fail" "only api-service/auth scrape /actuator/prometheus" "unexpected targets"
fi

if printf '%s\n' "${SERVICE_MONITOR}" | grep -q 'authorization:' \
  && printf '%s\n' "${SERVICE_MONITOR}" | grep -q 'METRICS_SCRAPE_TOKEN' \
  && printf '%s\n' "${SERVICE_MONITOR}" | grep -q 'credentials:'; then
  record "scrape-credential-wiring" "pass" "ServiceMonitor presents the scrape bearer token" "credentials from metrics Secret"
else
  record "scrape-credential-wiring" "fail" "ServiceMonitor presents the scrape bearer token" "authorization block missing"
fi

# --- Static: data-service alert uses a real metric source ---------------------
if printf '%s\n' "${RULE_DOC}" | grep -q 'kube_pod_status_ready' \
  && printf '%s\n' "${RULE_DOC}" | grep -q 'condition="true"' \
  && printf '%s\n' "${RULE_DOC}" | grep -q '(mysql|redis)' \
  && ! printf '%s\n' "${RULE_DOC}" | grep -q 'up{namespace=.*job=~".*mysql'; then
  record "data-service-metric-source" "pass" "alert reads kube_pod_status_ready" "kube-state-metrics source"
else
  record "data-service-metric-source" "fail" "alert reads kube_pod_status_ready" "legacy up{job=~mysql} source still present"
fi

# --- Rule syntax and test-fire via promtool (when installed) ------------------
printf '%s\n' "${RULE_DOC}" | awk '/^  groups:/{g=1} g{print}' | sed 's/^  //' >"${WORK_DIR}/prometheus-rules.yaml"

if command -v "${PROMTOOL}" >/dev/null 2>&1; then
  if "${PROMTOOL}" check rules "${WORK_DIR}/prometheus-rules.yaml" >"${WORK_DIR}/promtool-check.log" 2>&1; then
    record "prometheus-rule-syntax" "pass" "promtool check rules succeeds" "valid"
  else
    record "prometheus-rule-syntax" "fail" "promtool check rules succeeds" "$(tail -3 "${WORK_DIR}/promtool-check.log" | tr '\n' ' ')"
  fi

  sed -e "s/__NAMESPACE__/${NAMESPACE}/g" -e "s/__FULLNAME__/${FULLNAME}/g" \
    "${TEST_TEMPLATE}" >"${WORK_DIR}/data-service-alerts.test.yaml"
  if (cd "${WORK_DIR}" && "${PROMTOOL}" test rules data-service-alerts.test.yaml) >"${WORK_DIR}/promtool-test.log" 2>&1; then
    record "data-service-alert-unit-test" "pass" "ChurchPlatformDataServiceDown fires and stays quiet as specified" "promtool test rules passed"
  else
    record "data-service-alert-unit-test" "fail" "ChurchPlatformDataServiceDown fires and stays quiet as specified" "$(tail -5 "${WORK_DIR}/promtool-test.log" | tr '\n' ' ')"
  fi
else
  record "prometheus-rule-syntax" "skipped" "promtool check rules succeeds" "promtool not installed (run in CI)"
  record "data-service-alert-unit-test" "skipped" "ChurchPlatformDataServiceDown fires and stays quiet as specified" "promtool not installed (run in CI)"
fi

# --- Live scrape proof: token works, anonymous is rejected --------------------
scrape_component() {
  local component="$1" local_port="$2"
  local service_doc service port token status body
  service_doc="$(doc_for "templates/${component}-service.yaml")"
  service="$(printf '%s\n' "${service_doc}" | awk '/^metadata:/{f=1} f && /^  name:/{print $2; exit}')"
  port="$(printf '%s\n' "${service_doc}" | awk '/^  ports:/{f=1} f && /^    - name: http/{h=1} h && /^      port:/{print $2; exit}')"
  [[ -n "${service}" && -n "${port}" ]] || { record "actuator-scrape-${component}" "fail" "authenticated scrape returns metrics" "service/port not rendered"; return; }

  token="$(kubectl -n "${NAMESPACE}" get secret "${METRICS_SECRET}" \
    -o jsonpath='{.data.METRICS_SCRAPE_TOKEN}' 2>/dev/null \
    | python3 -c 'import base64,sys; print(base64.b64decode(sys.stdin.read()).decode())' 2>/dev/null || true)"
  if [[ -z "${token}" ]]; then
    record "actuator-scrape-${component}" "fail" "authenticated scrape returns metrics" "could not read ${METRICS_SECRET}/METRICS_SCRAPE_TOKEN"
    return
  fi

  kubectl -n "${NAMESPACE}" port-forward "svc/${service}" "${local_port}:${port}" >"${WORK_DIR}/port-forward-${component}.log" 2>&1 &
  PORT_FORWARD_PID=$!
  local ready="false"
  for _ in $(seq 1 30); do
    if curl -s -o /dev/null "http://127.0.0.1:${local_port}/actuator/prometheus"; then ready="true"; break; fi
    sleep 0.5
  done
  if [[ "${ready}" != "true" ]]; then
    record "actuator-scrape-${component}" "fail" "authenticated scrape returns metrics" "port-forward did not become ready"
    kill "${PORT_FORWARD_PID}" >/dev/null 2>&1 || true; PORT_FORWARD_PID=""
    return
  fi

  status="$(curl -s -o "${WORK_DIR}/metrics-${component}.txt" -w '%{http_code}' \
    -H "Authorization: Bearer ${token}" "http://127.0.0.1:${local_port}/actuator/prometheus" || true)"
  if [[ "${status}" == "200" ]] && grep -q '^# HELP' "${WORK_DIR}/metrics-${component}.txt"; then
    record "actuator-scrape-${component}" "pass" "authenticated scrape returns 200 with metrics" "http=200 metric_lines=$(grep -c '^# HELP' "${WORK_DIR}/metrics-${component}.txt")"
  else
    record "actuator-scrape-${component}" "fail" "authenticated scrape returns 200 with metrics" "http=${status:-no-response}"
  fi

  status="$(curl -s -o /dev/null -w '%{http_code}' "http://127.0.0.1:${local_port}/actuator/prometheus" || true)"
  if [[ "${status}" == "401" ]]; then
    record "actuator-anonymous-${component}" "pass" "anonymous scrape is rejected" "http=401"
  else
    record "actuator-anonymous-${component}" "fail" "anonymous scrape is rejected" "http=${status:-no-response}"
  fi

  kill "${PORT_FORWARD_PID}" >/dev/null 2>&1 || true
  PORT_FORWARD_PID=""
}

if [[ "${LIVE}" == "true" && "${DRY_RUN}" != "true" ]]; then
  command -v kubectl >/dev/null 2>&1 || fail "kubectl is required for --live"
  command -v curl >/dev/null 2>&1 || fail "curl is required for --live"
  METRICS_SECRET="$(doc_for templates/externalsecret-metrics.yaml | awk '/^  target:/{f=1} f && /^    name:/{print $2; exit}')"
  [[ -n "${METRICS_SECRET}" ]] || fail "metrics secret name not rendered"
  scrape_component api-service 18080
  scrape_component auth 18081
else
  record "actuator-scrape-api-service" "skipped" "authenticated scrape returns metrics" "use --live with cluster access"
  record "actuator-scrape-auth" "skipped" "authenticated scrape returns metrics" "use --live with cluster access"
  record "actuator-anonymous-api-service" "skipped" "anonymous scrape is rejected" "use --live with cluster access"
  record "actuator-anonymous-auth" "skipped" "anonymous scrape is rejected" "use --live with cluster access"
fi

# --- Live Prometheus proof (optional) ----------------------------------------
prom_query() {
  local query="$1"
  curl -fsS --get --data-urlencode "query=${query}" "${PROMETHEUS_URL%/}/api/v1/query" 2>/dev/null
}

prom_value() {
  python3 -c 'import json,sys
try:
    d=json.load(sys.stdin)
    r=d["data"]["result"]
    print(r[0]["value"][1] if r else "")
except Exception:
    print("")' 2>/dev/null || true
}

if [[ "${DRY_RUN}" == "true" ]]; then
  record "prometheus-targets-up" "skipped" "church-platform scrape targets are up" "dry-run"
  record "data-service-metric-present" "skipped" "kube-state-metrics exposes mysql/redis readiness" "dry-run"
  record "data-service-alert-loaded" "skipped" "ChurchPlatformDataServiceDown rule is loaded" "dry-run"
elif [[ -z "${PROMETHEUS_URL}" ]]; then
  record "prometheus-targets-up" "skipped" "church-platform scrape targets are up" "PROMETHEUS_URL not set"
  record "data-service-metric-present" "skipped" "kube-state-metrics exposes mysql/redis readiness" "PROMETHEUS_URL not set"
  record "data-service-alert-loaded" "skipped" "ChurchPlatformDataServiceDown rule is loaded" "PROMETHEUS_URL not set"
else
  up_total="$(prom_query "count(up{namespace=\"${NAMESPACE}\",job=~\".*church-platform.*\"})" | prom_value)"
  up_count="$(prom_query "count(up{namespace=\"${NAMESPACE}\",job=~\".*church-platform.*\"} == 1)" | prom_value)"
  if [[ -n "${up_total}" && -n "${up_count}" ]] \
     && python3 -c "import sys; sys.exit(0 if float('${up_total}') >= 3 and float('${up_count}') == float('${up_total}') else 1)"; then
    record "prometheus-targets-up" "pass" "all church-platform scrape targets are up" "up_targets=${up_count}/${up_total}"
  else
    record "prometheus-targets-up" "fail" "all church-platform scrape targets are up" "up_targets=${up_count:-no-data}/${up_total:-no-data} (expected >=3 and all up)"
  fi

  ds_ready="$(prom_query "count(kube_pod_status_ready{namespace=\"${NAMESPACE}\",condition=\"true\",pod=~\"${FULLNAME}-(mysql|redis)-[0-9]+\"})" | prom_value)"
  ds_total="$(prom_query "count(kube_pod_status_ready{namespace=\"${NAMESPACE}\",pod=~\"${FULLNAME}-(mysql|redis)-[0-9]+\"})" | prom_value)"
  if [[ "${ds_ready:-0}" == "2" && "${ds_total:-0}" == "2" ]]; then
    record "data-service-metric-present" "pass" "kube-state-metrics exposes mysql/redis readiness" "ready=${ds_ready}/${ds_total}"
  else
    record "data-service-metric-present" "fail" "kube-state-metrics exposes mysql/redis readiness" "ready=${ds_ready:-no-data}/${ds_total:-no-data} (expected 2/2)"
  fi

  loaded="$(curl -fsS "${PROMETHEUS_URL%/}/api/v1/rules?type=alert" 2>/dev/null \
    | python3 -c 'import json,sys
try:
    d=json.load(sys.stdin)
    names=[r.get("name") for g in d["data"]["groups"] for r in g["rules"]]
    print("yes" if "ChurchPlatformDataServiceDown" in names else "no")
except Exception:
    print("unknown")' 2>/dev/null || true)"
  if [[ "${loaded}" == "yes" ]]; then
    record "data-service-alert-loaded" "pass" "ChurchPlatformDataServiceDown rule is loaded" "rule loaded"
  elif [[ "${loaded}" == "unknown" ]]; then
    record "data-service-alert-loaded" "skipped" "ChurchPlatformDataServiceDown rule is loaded" "rules API unavailable"
  else
    record "data-service-alert-loaded" "fail" "ChurchPlatformDataServiceDown rule is loaded" "rule missing"
  fi
fi

# --- Evidence ----------------------------------------------------------------
write_evidence() {
  [[ "${DRY_RUN}" == "true" ]] && return 0
  mkdir -p "${EVIDENCE_DIR}"
  local out="${EVIDENCE_DIR}/observability-${ENVIRONMENT}-$(date -u +%Y%m%dT%H%M%SZ).json"
  python3 - "${RESULTS_FILE}" "${out}" "${ENVIRONMENT}" "${NAMESPACE}" <<'PY'
import datetime, json, sys
results, out, env, namespace = sys.argv[1:5]
checks = []
with open(results, encoding="utf-8") as handle:
    for line in handle:
        name, status, expected, actual = line.rstrip("\n").split("\t")
        checks.append({"name": name, "contractCheck": "observability-alerting",
                       "status": status, "expected": expected, "actual": actual})
record = {
    "recordId": f"observability-{env}-{datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%dT%H%M%SZ')}",
    "environment": env,
    "namespace": namespace,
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

if [[ "${DRY_RUN}" == "true" ]]; then
  log "dry run: planned checks only; nothing is promoted"
  exit 0
fi

failures=0
while IFS=$'\t' read -r name status _ _; do
  if [[ "${status}" == "fail" ]]; then failures=$((failures + 1)); fi
  if [[ "${status}" == "skipped" ]]; then
    log "not-run: ${name} was skipped; promotion requires every check to run"
    failures=$((failures + 1))
  fi
done <"${RESULTS_FILE}"

evidence="$(write_evidence)" || fail "failed to write evidence for ${ENVIRONMENT}/${NAMESPACE}"
log "evidence: ${evidence}"
if [[ "${failures}" -gt 0 ]]; then fail "${failures} observability check(s) failed; promotion is blocked"; fi
log "observability checks passed for ${ENVIRONMENT}"
