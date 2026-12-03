#!/usr/bin/env bash
# Aggregate the 16 canonical deployment-verification checks into a promotion record.
# Canonical owner of the check set:
#   specs/012-k8s-deployment/contracts/deployment-verification-contract.md (D1)
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"
EVIDENCE_DIR="${REPO_ROOT}/specs/012-k8s-deployment/evidence"
CONTRACT="${REPO_ROOT}/specs/012-k8s-deployment/contracts/deployment-verification-contract.md"

ENVIRONMENT="${ENVIRONMENT:-staging}"
RELEASE="${RELEASE:-church-platform}"
NAMESPACE="${NAMESPACE:-}"
RESULTS_DIR="${RESULTS_DIR:-${EVIDENCE_DIR}/checks}"
RECORD_PATH=""
DRY_RUN="false"
APPROVER="${APPROVER:-}"
APPROVER_EXPLICIT="false"
[[ -n "${APPROVER}" ]] && APPROVER_EXPLICIT="true"
APPROVAL_REF="${APPROVAL_REF:-}"
ROLLBACK_DECISION="${ROLLBACK_DECISION:-not-needed}"
RESULTS_MAX_AGE_SECONDS="${RESULTS_MAX_AGE_SECONDS:-86400}"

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
  --record PATH          output verification record (default evidence/records/...)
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
    --record) RECORD_PATH="$2"; shift 2 ;;
    --approver) APPROVER="$2"; APPROVER_EXPLICIT="true"; shift 2 ;;
    --approval-ref) APPROVAL_REF="$2"; shift 2 ;;
    --rollback-decision) ROLLBACK_DECISION="$2"; shift 2 ;;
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

if [[ "${ENVIRONMENT}" == "production" && "${DRY_RUN}" != "true" ]]; then
  [[ "${APPROVER_EXPLICIT}" == "true" ]] || fail "production promotion requires an explicit --approver"
  [[ -n "${APPROVAL_REF}" ]] || fail "production promotion requires --approval-ref"
fi

if [[ -z "${RECORD_PATH}" ]]; then
  RECORD_PATH="${EVIDENCE_DIR}/records/${ENVIRONMENT}-deployment-verification-record.md"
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
  result_file="${RESULTS_DIR}/${check}.result"
  if [[ "${DRY_RUN}" != "true" && -f "${result_file}" ]]; then
    age="$(( $(date +%s) - $(stat -f %m "${result_file}" 2>/dev/null || stat -c %Y "${result_file}" 2>/dev/null || date +%s) ))"
    if [[ "${age}" -gt "${RESULTS_MAX_AGE_SECONDS}" ]]; then
      result="stale"
    fi
  fi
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
| \`nonBypassable\` | true |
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
  log "dry run: missing checks recorded as pending"
  exit 0
fi

[[ "${overall}" == "pass" ]] || exit 1
