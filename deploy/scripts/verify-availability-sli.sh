#!/usr/bin/env bash
# Public availability SLI verification (FR-025, SC-010).
#
# The source of record is an external synthetic probe (or equivalent edge
# metric) evaluated over a rolling 30-day window at the public entry point.
set -euo pipefail
umask 077

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"
CHART_DIR="${REPO_ROOT}/deploy/helm/church-platform"

ENVIRONMENT="${ENVIRONMENT:-staging}"
PROMETHEUS_URL="${PROMETHEUS_URL:-}"
PROBE_JOB="${PROBE_JOB:-church-platform-public}"
WINDOW="${WINDOW:-30d}"
TARGET="${TARGET:-99.9}"
PROBE_INTERVAL_SECONDS="${PROBE_INTERVAL_SECONDS:-60}"
DRY_RUN="false"
PROMOTION="false"
EVIDENCE_DIR="${EVIDENCE_DIR:-${REPO_ROOT}/specs/012-k8s-deployment/evidence}"

usage() {
  cat <<'EOF'
Usage: verify-availability-sli.sh [options]

  --environment NAME     dev|staging|production (default: staging)
  --prometheus-url URL   Prometheus base URL (or PROMETHEUS_URL)
  --probe-job NAME       external synthetic probe job (default: church-platform-public)
  --window WINDOW        rolling window (default: 30d)
  --target PERCENT       availability target (default: 99.9)
  --evidence-dir PATH    evidence output directory
  --promotion            treat skipped checks as failures
  --dry-run              print queries without calling Prometheus
  -h, --help             show this help
EOF
}

log()  { printf '[verify-availability-sli] %s\n' "$*"; }
fail() { printf '[verify-availability-sli] ERROR: %s\n' "$*" >&2; exit 2; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --environment) ENVIRONMENT="$2"; shift 2 ;;
    --prometheus-url) PROMETHEUS_URL="$2"; shift 2 ;;
    --probe-job) PROBE_JOB="$2"; shift 2 ;;
    --window) WINDOW="$2"; shift 2 ;;
    --target) TARGET="$2"; shift 2 ;;
    --evidence-dir) EVIDENCE_DIR="$2"; shift 2 ;;
    --promotion) PROMOTION="true"; shift ;;
    --dry-run) DRY_RUN="true"; shift ;;
    -h|--help) usage; exit 0 ;;
    *) fail "unknown argument: $1" ;;
  esac
done

if [[ "${ENVIRONMENT}" == "production" ]]; then
  [[ "${WINDOW}" == "30d" ]] || fail "production SLI must use a 30d window (got '${WINDOW}')"
  python3 -c "raise SystemExit(0 if float('${TARGET}') >= 99.9 else 1)" \
    || fail "production SLI target must be >= 99.9 (got '${TARGET}')"
fi

RESULTS_FILE="$(mktemp "${TMPDIR:-/tmp}/sli-results.XXXXXX")"
trap 'rm -f "${RESULTS_FILE}"' EXIT
sanitize() { printf '%s' "$1" | tr '\t\n\r' '   ' | sed -E 's/[[:space:]]+/ /g; s/^ //; s/ $//' | cut -c1-600; }
record() {
  local name="$1" status="$2" expected="$3" actual="$4"
  printf '%s\t%s\t%s\t%s\n' "${name}" "${status}" "$(sanitize "${expected}")" "$(sanitize "${actual}")" >>"${RESULTS_FILE}"
  log "${name}: ${status}${actual:+ (${actual})}"
}

prom_query() {
  local query="$1"
  curl -fsS --get --data-urlencode "query=${query}" "${PROMETHEUS_URL%/}/api/v1/query" 2>/dev/null
}

check_sli() {
  local name="availability-sli-30d" query
  query="avg_over_time(probe_success{job=\"${PROBE_JOB}\"}[${WINDOW}]) * 100"
  if [[ "${DRY_RUN}" == "true" ]]; then
    record "${name}" "skipped" "ratio >= ${TARGET}% over ${WINDOW}" "dry-run query: ${query}"; return
  fi
  if [[ -z "${PROMETHEUS_URL}" ]]; then
    record "${name}" "skipped" "ratio >= ${TARGET}% over ${WINDOW}" "PROMETHEUS_URL not set"; return
  fi
  local response value samples expected
  response="$(prom_query "${query}" || true)"
  value="$(printf '%s' "${response}" | python3 -c 'import json,sys
try:
    d=json.load(sys.stdin)
    print(d["data"]["result"][0]["value"][1])
except Exception:
    pass' 2>/dev/null || true)"
  samples="$(prom_query "count_over_time(probe_success{job=\"${PROBE_JOB}\"}[${WINDOW}])" | python3 -c 'import json,sys
try:
    d=json.load(sys.stdin)
    print(d["data"]["result"][0]["value"][1])
except Exception:
    pass' 2>/dev/null || true)"
  # A 30-day SLI is only meaningful if the window is actually covered. One
  # successful sample must not read as 100%.
  expected="$(python3 - "${WINDOW}" "${PROBE_INTERVAL_SECONDS}" <<'PY'
import re, sys
window, interval = sys.argv[1], float(sys.argv[2])
match = re.fullmatch(r"(\d+)([smhdw])", window)
if not match:
    print("0"); raise SystemExit
value, unit = int(match.group(1)), match.group(2)
seconds = value * {"s": 1, "m": 60, "h": 3600, "d": 86400, "w": 604800}[unit]
print(int(seconds / interval))
PY
)"
  if [[ -n "${value}" ]] && python3 - "${value}" "${TARGET}" <<'PY'
import sys
raise SystemExit(0 if float(sys.argv[1]) >= float(sys.argv[2]) else 1)
PY
  then
    if [[ -n "${samples}" && -n "${expected}" && "${expected}" -gt 0 ]] \
       && python3 - "${samples}" "${expected}" <<'PY'
import sys
raise SystemExit(0 if float(sys.argv[1]) >= 0.9 * float(sys.argv[2]) else 1)
PY
    then
      record "${name}" "pass" "ratio >= ${TARGET}% over ${WINDOW} with >=90% sample coverage" "observed=${value}% samples=${samples}/${expected}"
    else
      record "${name}" "fail" "ratio >= ${TARGET}% over ${WINDOW} with >=90% sample coverage" "observed=${value}% samples=${samples:-0}/${expected:-?} (insufficient coverage)"
    fi
  else
    record "${name}" "fail" "ratio >= ${TARGET}% over ${WINDOW} with >=90% sample coverage" "observed=${value:-no-data}%"
  fi
}

check_alert_rule() {
  local name="availability-alert-rule" query
  query='ALERTS{alertname="ChurchPlatformAvailabilityBelowSLO"}'
  if [[ "${DRY_RUN}" == "true" ]]; then
    record "${name}" "skipped" "ChurchPlatformAvailabilityBelowSLO rule loaded" "dry-run"; return
  fi
  if [[ -z "${PROMETHEUS_URL}" ]]; then
    record "${name}" "skipped" "ChurchPlatformAvailabilityBelowSLO rule loaded" "PROMETHEUS_URL not set"; return
  fi
  local loaded
  loaded="$(curl -fsS "${PROMETHEUS_URL%/}/api/v1/rules?type=alert" 2>/dev/null \
    | python3 -c 'import json,sys
try:
    d=json.load(sys.stdin)
    names=[r.get("name") for g in d["data"]["groups"] for r in g["rules"]]
    print("yes" if "ChurchPlatformAvailabilityBelowSLO" in names else "no")
except Exception:
    print("unknown")' 2>/dev/null || true)"
  if [[ "${loaded}" == "yes" ]]; then
    record "${name}" "pass" "ChurchPlatformAvailabilityBelowSLO rule loaded" "rule loaded"
  elif [[ "${loaded}" == "unknown" ]]; then
    record "${name}" "skipped" "ChurchPlatformAvailabilityBelowSLO rule loaded" "rules API unavailable"
  else
    record "${name}" "fail" "ChurchPlatformAvailabilityBelowSLO rule loaded" "rule missing"
  fi
}

check_probe_freshness() {
  local name="synthetic-probe-fresh" query
  query="up{job=\"${PROBE_JOB}\"}"
  if [[ "${DRY_RUN}" == "true" ]]; then
    record "${name}" "skipped" "synthetic probe target up" "dry-run query: ${query}"; return
  fi
  if [[ -z "${PROMETHEUS_URL}" ]]; then
    record "${name}" "skipped" "synthetic probe target up" "PROMETHEUS_URL not set"; return
  fi
  local value
  value="$(prom_query "${query}" | python3 -c 'import json,sys
try:
    d=json.load(sys.stdin)
    print(d["data"]["result"][0]["value"][1])
except Exception:
    pass' 2>/dev/null || true)"
  if [[ "${value}" == "1" ]]; then
    record "${name}" "pass" "synthetic probe target up" "up=1"
  else
    record "${name}" "fail" "synthetic probe target up" "up=${value:-no-data}"
  fi
}

write_evidence() {
  if [[ "${DRY_RUN}" == "true" ]]; then return 0; fi
  mkdir -p "${EVIDENCE_DIR}"
  local out="${EVIDENCE_DIR}/availability-sli-${ENVIRONMENT}-$(date -u +%Y%m%dT%H%M%SZ).json"
  python3 - "${RESULTS_FILE}" "${out}" "${ENVIRONMENT}" "${TARGET}" "${WINDOW}" "${PROBE_JOB}" <<'PY'
import json, sys, datetime
results, out, env, target, window, probe = sys.argv[1:7]
checks = []
with open(results, encoding="utf-8") as handle:
    for line in handle:
        name, status, expected, actual = line.rstrip("\n").split("\t")
        checks.append({"name": name, "contractCheck": "availability-sli", "status": status,
                       "expected": expected, "actual": actual})
record = {
    "recordId": f"availability-sli-{env}-{datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%dT%H%M%SZ')}",
    "environment": env,
    "targetPercent": float(target),
    "window": window,
    "sourceOfRecord": f"external synthetic probe job {probe}",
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
  command -v curl >/dev/null 2>&1 || fail "curl is required"
  log "verifying ${WINDOW} public availability SLI (target ${TARGET}%) for ${ENVIRONMENT}"
  check_sli
  check_alert_rule
  check_probe_freshness

  local failures=0
  while IFS=$'\t' read -r name status _ _; do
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
  if [[ "${failures}" -gt 0 ]]; then fail "${failures} SLI check(s) failed; promotion is blocked"; fi
  log "availability SLI checks passed"
}

main
