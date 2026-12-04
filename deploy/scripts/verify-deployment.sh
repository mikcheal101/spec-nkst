#!/usr/bin/env bash
# Aggregate the 16 canonical deployment-verification checks into a promotion record.
# Canonical owner of the check set:
#   specs/012-k8s-deployment/contracts/deployment-verification-contract.md (D1)
set -euo pipefail
umask 077

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"
EVIDENCE_DIR="${REPO_ROOT}/specs/012-k8s-deployment/evidence"
CONTRACT="${REPO_ROOT}/specs/012-k8s-deployment/contracts/deployment-verification-contract.md"
CHART_DIR="${REPO_ROOT}/deploy/helm/church-platform"
MANIFEST_TOOL="${SCRIPT_DIR}/lib/promotion_manifest.py"
# shellcheck source=lib/target_binding.sh
source "${SCRIPT_DIR}/lib/target_binding.sh"

ENVIRONMENT="${ENVIRONMENT:-staging}"
RELEASE="${RELEASE:-church-platform}"
NAMESPACE="${NAMESPACE:-}"
RESULTS_DIR="${RESULTS_DIR:-${EVIDENCE_DIR}/checks}"
MANIFEST_PATH=""
RECORD_PATH=""
DRY_RUN="false"
APPROVER="${APPROVER:-}"
APPROVER_EXPLICIT="false"
APPROVAL_REF="${APPROVAL_REF:-}"
ROLLBACK_DECISION="${ROLLBACK_DECISION:-not-needed}"
RESULTS_MAX_AGE_SECONDS="${RESULTS_MAX_AGE_SECONDS:-86400}"
EVIDENCE_SIGNED="false"
EVIDENCE_REVISION="unknown"
EVIDENCE_IMAGES=""
EVIDENCE_CONTEXT=""
EVIDENCE_CLUSTER_UID=""

CANONICAL_CHECKS=(
  public-tls
  http-redirect
  internal-mtls
  dependency-connectivity
  probe-behavior
  secret-sourcing
  secret-rotation
  backup-restore-readiness
  migration-gate
  authz-boundaries
  promotion-gate
  storage-encryption
  availability-sli
  observability-alerting
  internal-surface-exposure
  rollout-timing
)

usage() {
  cat <<'EOF'
Usage: verify-deployment.sh [options]

  --environment NAME     dev|staging|production (default: staging)
  --namespace NAME       target namespace (default derived from environment)
  --release NAME         Helm release name (default: church-platform)
  --results-dir PATH     directory containing <check>.result files
  --manifest PATH        evidence manifest (default: <results-dir>/manifest.json)
  --record PATH          output verification record (default evidence/records/...)

  Evidence is only accepted from a manifest produced by
  `deploy/scripts/collect-promotion-evidence.sh`. Loose or hand-written
  <check>.result files are rejected. Production requires a manifest signed with
  PROMOTION_MANIFEST_KEY.
  --approver NAME        operator identity recorded in the record (required for production)
  --approval-ref REF     change/approval reference (required for production)
  --rollback-decision D  not-needed|rolled-back|deferred (default: not-needed)
  --dry-run              render the record with pending checks and exit 0
  -h, --help             show this help

Each <check>.result file must start with `pass` or `fail`; remaining lines are
evidence notes. This script does not invent evidence: missing results fail a
real run but are recorded as `pending` in a dry run.
EOF
}

log()  { printf '[verify-deployment] %s\n' "$*"; }
fail() { printf '[verify-deployment] ERROR: %s\n' "$*" >&2; exit 1; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --environment) ENVIRONMENT="$2"; shift 2 ;;
    --namespace) NAMESPACE="$2"; shift 2 ;;
    --release) RELEASE="$2"; shift 2 ;;
    --results-dir) RESULTS_DIR="$2"; shift 2 ;;
    --manifest) MANIFEST_PATH="$2"; shift 2 ;;
    --record) RECORD_PATH="$2"; shift 2 ;;
    --approver) APPROVER="$2"; APPROVER_EXPLICIT="true"; shift 2 ;;
    --approval-ref) APPROVAL_REF="$2"; shift 2 ;;
    --rollback-decision) ROLLBACK_DECISION="$2"; shift 2 ;;
    --dry-run) DRY_RUN="true"; shift ;;
    -h|--help) usage; exit 0 ;;
    *) fail "unknown argument: $1" ;;
  esac
done

case "${ENVIRONMENT}" in
  dev|staging|production) ;;
  *) fail "environment must be dev, staging or production (got '${ENVIRONMENT}')" ;;
esac

if [[ -z "${NAMESPACE}" ]]; then
  case "${ENVIRONMENT}" in
    dev) NAMESPACE="church-platform-dev" ;;
    staging) NAMESPACE="church-platform-staging" ;;
    production) NAMESPACE="church-platform" ;;
  esac
fi

if [[ "${ENVIRONMENT}" == "production" && "${DRY_RUN}" != "true" ]]; then
  [[ "${APPROVER_EXPLICIT}" == "true" ]] || fail "production promotion requires an explicit --approver"
  [[ -n "$(printf '%s' "${APPROVER}" | tr -d '[:space:]')" ]] \
    || fail "production promotion requires a non-empty --approver"
  [[ -n "$(printf '%s' "${APPROVAL_REF}" | tr -d '[:space:]')" ]] \
    || fail "production promotion requires a non-empty --approval-ref"
fi

MANIFEST_PATH="${MANIFEST_PATH:-${RESULTS_DIR}/manifest.json}"
if [[ -z "${RECORD_PATH}" ]]; then
  RECORD_PATH="${EVIDENCE_DIR}/records/${ENVIRONMENT}-deployment-verification-record.md"
fi
if [[ "${DRY_RUN}" == "true" ]]; then
  # Never let a dry run overwrite a real record.
  RECORD_PATH="${RECORD_PATH%.md}.dryrun.md"
fi

[[ -f "${CONTRACT}" ]] || fail "verification contract not found at ${CONTRACT}"
mkdir -p "${RESULTS_DIR}" "$(dirname "${RECORD_PATH}")"

# Guard against contract drift before producing evidence.
contract_checks="$(
  awk '/^## Required Checks/{f=1;next}/^## Promotion Rule/{f=0}f' "${CONTRACT}" \
    | grep -oE '^\| `[a-z0-9-]+`' \
    | sed -E 's/^\| `//; s/`$//' \
    | sort
)"
expected_sorted="$(printf '%s\n' "${CANONICAL_CHECKS[@]}" | sort)"
[[ "${contract_checks}" == "${expected_sorted}" ]] \
  || fail "canonical check set drifted from the verification contract"

command -v python3 >/dev/null 2>&1 || fail "python3 is required to verify the evidence manifest"
[[ -f "${MANIFEST_TOOL}" ]] || fail "manifest tool missing at ${MANIFEST_TOOL}"

VALUES_FILE="${CHART_DIR}/values-${ENVIRONMENT}.yaml"
[[ -f "${VALUES_FILE}" ]] || fail "values file not found: ${VALUES_FILE}"
CHART_VERSION="$(chart_version "${CHART_DIR}")"
IMAGE_BINDING="$(image_binding "${CHART_DIR}" "${VALUES_FILE}" "${NAMESPACE}" 2>/dev/null || true)"
LIVE_REVISION="$(live_revision "${RELEASE}" "${NAMESPACE}")"

if [[ "${DRY_RUN}" != "true" ]]; then
  [[ -f "${MANIFEST_PATH}" ]] \
    || fail "no evidence manifest at ${MANIFEST_PATH}; run deploy/scripts/collect-promotion-evidence.sh first"

  verify_args=(
    --manifest "${MANIFEST_PATH}"
    --results-dir "${RESULTS_DIR}"
    --environment "${ENVIRONMENT}"
    --namespace "${NAMESPACE}"
    --release "${RELEASE}"
    --chart-version "${CHART_VERSION}"
  )
  if [[ -n "${IMAGE_BINDING}" ]]; then verify_args+=(--images "${IMAGE_BINDING}"); fi
  if [[ "${LIVE_REVISION}" != "unknown" ]]; then verify_args+=(--revision "${LIVE_REVISION}"); fi

  EVIDENCE_SUMMARY="$(python3 "${MANIFEST_TOOL}" verify "${verify_args[@]}")" \
    || fail "evidence manifest failed verification; run collect-promotion-evidence.sh for this release"

  EVIDENCE_SIGNED="$(printf '%s' "${EVIDENCE_SUMMARY}" | python3 -c 'import json,sys; print(str(json.load(sys.stdin)["signed"]).lower())')"
  EVIDENCE_REVISION="$(printf '%s' "${EVIDENCE_SUMMARY}" | python3 -c 'import json,sys; print(json.load(sys.stdin).get("revision") or "unknown")')"
  EVIDENCE_CONTEXT="$(printf '%s' "${EVIDENCE_SUMMARY}" | python3 -c 'import json,sys; print(json.load(sys.stdin).get("kubeContext") or "")')"
  EVIDENCE_CLUSTER_UID="$(printf '%s' "${EVIDENCE_SUMMARY}" | python3 -c 'import json,sys; print(json.load(sys.stdin).get("clusterUid") or "")')"
  EVIDENCE_IMAGES="${IMAGE_BINDING}"

  if [[ "${ENVIRONMENT}" == "production" && "${EVIDENCE_SIGNED}" != "true" ]]; then
    fail "production promotion requires a signed evidence manifest (set PROMOTION_MANIFEST_KEY when collecting evidence)"
  fi
  [[ -n "${IMAGE_BINDING}" ]] || fail "unable to derive image binding from ${VALUES_FILE}"

  manifest_age="$(python3 - "${MANIFEST_PATH}" <<'PY'
import json, sys
from datetime import datetime, timezone
try:
    executed = json.load(open(sys.argv[1], encoding="utf-8")).get("executedAt", "")
    stamp = datetime.strptime(executed, "%Y-%m-%dT%H:%M:%SZ").replace(tzinfo=timezone.utc)
    print(int((datetime.now(timezone.utc) - stamp).total_seconds()))
except Exception:
    print(-1)
PY
)"
  [[ "${manifest_age}" -ge 0 ]] || fail "manifest executedAt is missing or unparseable"
  [[ "${manifest_age}" -le "${RESULTS_MAX_AGE_SECONDS}" ]] \
    || fail "evidence is ${manifest_age}s old; maximum accepted age is ${RESULTS_MAX_AGE_SECONDS}s"
  log "evidence verified (signed=${EVIDENCE_SIGNED}, revision=${EVIDENCE_REVISION}, age=${manifest_age}s)"
fi

read_result() {
  local check="$1" file="${RESULTS_DIR}/$1.result"
  if [[ -f "${file}" ]]; then
    head -n1 "${file}" | tr -d '[:space:]'
  else
    printf 'missing'
  fi
}

result_evidence() {
  local file="${RESULTS_DIR}/$1.result"
  if [[ -f "${file}" ]]; then
    tail -n +2 "${file}" | tr '\n' ' ' | sed -E 's/[[:space:]]+/ /g' | cut -c1-240
  else
    printf 'no result file at %s' "${file#${REPO_ROOT}/}"
  fi
}

overall="pass"
rows=""
failed_checks=()
for check in "${CANONICAL_CHECKS[@]}"; do
  result="$(read_result "${check}")"
  case "${result}" in
    pass) ;;
    fail) overall="fail"; failed_checks+=("${check}") ;;
    missing|"")
      if [[ "${DRY_RUN}" == "true" ]]; then
        result="pending"
      else
        result="fail"; overall="fail"; failed_checks+=("${check}")
      fi
      ;;
    *)
      if [[ "${DRY_RUN}" == "true" ]]; then
        result="pending"
      else
        result="fail"; overall="fail"; failed_checks+=("${check}")
      fi
      ;;
  esac
  rows+="| \`${check}\` | ${result} | $(result_evidence "${check}") |"$'\n'
done

if [[ "${ENVIRONMENT}" == "production" && "${DRY_RUN}" != "true" ]]; then
  if grep -qE 'sha256:0{64}' "${REPO_ROOT}/deploy/helm/church-platform/values-production.yaml"; then
    overall="fail"
    failed_checks+=("release-digests-placeholder")
    log "production image digests are still placeholders"
  fi
fi

if [[ "${DRY_RUN}" != "true" && "${overall}" != "pass" ]]; then
  log "failing checks: ${failed_checks[*]}"
fi

if [[ "${DRY_RUN}" == "true" ]]; then
  overall="pending"
fi

executed_at="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
record_id="${ENVIRONMENT}-$(date -u +%Y%m%dT%H%M%SZ)"
if [[ -z "${APPROVER}" ]]; then
  APPROVER="${USER:-unknown}"
fi
if [[ "${overall}" != "pass" && "${ROLLBACK_DECISION}" == "not-needed" && "${DRY_RUN}" != "true" ]]; then
  ROLLBACK_DECISION="deferred"
fi

cat >"${RECORD_PATH}" <<EOF
# Deployment Verification Record

> Generated by \`deploy/scripts/verify-deployment.sh\`. Canonical check set owned by
> \`specs/012-k8s-deployment/contracts/deployment-verification-contract.md\` (D1 / FR-035).

| Field | Value |
|---|---|
| \`recordId\` | ${record_id} |
| \`releaseId\` | ${RELEASE} |
| \`environment\` | ${ENVIRONMENT} |
| \`namespace\` | ${NAMESPACE} |
| \`executedAt\` | ${executed_at} |
| \`approver\` | ${APPROVER} |
| \`approvalRef\` | ${APPROVAL_REF:-not-required} |
| \`nonBypassable\` | ${EVIDENCE_SIGNED} |
| \`manifest\` | ${MANIFEST_PATH#${REPO_ROOT}/} |
| \`evidenceSigned\` | ${EVIDENCE_SIGNED} |
| \`helmRevision\` | ${EVIDENCE_REVISION} |
| \`imageSet\` | ${EVIDENCE_IMAGES:-unknown} |
| \`kubeContext\` | ${EVIDENCE_CONTEXT:-unknown} |
| \`clusterUid\` | ${EVIDENCE_CLUSTER_UID:-unknown} |
| \`overallResult\` | ${overall} |
| \`rollbackDecision\` | ${ROLLBACK_DECISION} |

## Required Checks

| Check | Result | Evidence |
|---|---|---|
${rows}
## Promotion Rule

Promotion is forbidden unless every required check is \`pass\`. A failed record must
name the failing check, its evidence, and the rollback decision. This record is the
only evidence source for \`TBD-K8S-DEPLOY\` / deferred FR-055/T134/T136 closure.
EOF

log "record written to ${RECORD_PATH}"
log "overall result: ${overall}"

if [[ "${DRY_RUN}" == "true" ]]; then
  log "dry run: missing checks recorded as pending (no manifest required)"
  log "dry run: record written to ${RECORD_PATH} — this file is not promotion evidence"
  exit 0
fi

[[ "${overall}" == "pass" ]] || exit 1
