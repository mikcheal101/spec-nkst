#!/usr/bin/env bash
# Produce the promotion evidence that verify-deployment.sh consumes.
#
# Owner scripts (verify-*.sh) write one JSON file per run. This collector:
#   1. optionally runs every owner script in promotion mode,
#   2. aggregates its checks into one `<check>.result` per contract check,
#   3. hashes the results into `manifest.json`.
#
# With PROMOTION_MANIFEST_KEY set, the manifest is HMAC-signed and bound to the
# environment, namespace, release, chart version, Helm revision and image set.
# verify-deployment.sh refuses an unsigned manifest for production.
set -euo pipefail
umask 077

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"
CHART_DIR="${REPO_ROOT}/deploy/helm/church-platform"
MANIFEST_TOOL="${SCRIPT_DIR}/lib/promotion_manifest.py"
# shellcheck source=lib/target_binding.sh
source "${SCRIPT_DIR}/lib/target_binding.sh"

ENVIRONMENT="${ENVIRONMENT:-staging}"
RELEASE="${RELEASE:-church-platform}"
NAMESPACE=""
EVIDENCE_DIR="${REPO_ROOT}/specs/012-k8s-deployment/evidence"
RESULTS_DIR=""
FROM_EVIDENCE=""
RUN_SCRIPTS="true"
ALLOW_CLUSTER_MUTATION="false"
RUNNER="${PROMOTION_RUNNER:-${USER:-unknown}}"

usage() {
  cat <<'EOF'
Usage: collect-promotion-evidence.sh [options]

  --environment NAME          dev|staging|production (default: staging)
  --namespace NAME            target namespace (default derived from environment)
  --release NAME              Helm release name (default: church-platform)
  --evidence-dir PATH         directory holding owner JSON evidence
  --results-dir PATH          where <check>.result + manifest.json are written
                              (default: <evidence-dir>/checks)
  --from-evidence PATH        convert existing owner JSON instead of running scripts
  --allow-cluster-mutation    pass through to scripts that mutate the cluster
  -h, --help                  show this help

Owner scripts are run with `--promotion`, so a skipped check is a failure.
Set PROMOTION_MANIFEST_KEY to sign the manifest. Production promotion requires
a signed manifest: verify-deployment.sh rejects unsigned evidence there.

Examples:

  # Run every verifier against a live release and build signed evidence.
  PROMOTION_MANIFEST_KEY=... deploy/scripts/collect-promotion-evidence.sh \
    --environment staging --namespace church-platform-staging

  # Convert JSON evidence that was produced earlier.
  deploy/scripts/collect-promotion-evidence.sh --from-evidence specs/012-k8s-deployment/evidence
EOF
}

log()  { printf '[collect-evidence] %s\n' "$*"; }
fail() { printf '[collect-evidence] ERROR: %s\n' "$*" >&2; exit 1; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --environment) ENVIRONMENT="$2"; shift 2 ;;
    --namespace) NAMESPACE="$2"; shift 2 ;;
    --release) RELEASE="$2"; shift 2 ;;
    --evidence-dir) EVIDENCE_DIR="$2"; shift 2 ;;
    --results-dir) RESULTS_DIR="$2"; shift 2 ;;
    --from-evidence) FROM_EVIDENCE="$2"; RUN_SCRIPTS="false"; shift 2 ;;
    --allow-cluster-mutation) ALLOW_CLUSTER_MUTATION="true"; shift ;;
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

if [[ "${RUN_SCRIPTS}" == "false" ]]; then
  EVIDENCE_DIR="$(cd "${FROM_EVIDENCE}" && pwd)" || fail "evidence directory not found: ${FROM_EVIDENCE}"
fi
RESULTS_DIR="${RESULTS_DIR:-${EVIDENCE_DIR}/checks}"

command -v python3 >/dev/null 2>&1 || fail "python3 is required to build the manifest"
[[ -f "${MANIFEST_TOOL}" ]] || fail "manifest tool missing at ${MANIFEST_TOOL}"
[[ -f "${CHART_DIR}/Chart.yaml" ]] || fail "chart not found at ${CHART_DIR}"

chart_version="$(chart_version "${CHART_DIR}")"
app_version="$(app_version "${CHART_DIR}")"
[[ -n "${chart_version}" && -n "${app_version}" ]] || fail "unable to read chart version from ${CHART_DIR}/Chart.yaml"

VALUES_FILE="${CHART_DIR}/values-${ENVIRONMENT}.yaml"
[[ -f "${VALUES_FILE}" ]] || fail "values file not found: ${VALUES_FILE}"

IMAGE_BINDING="$(image_binding "${CHART_DIR}" "${VALUES_FILE}" "${NAMESPACE}" 2>/dev/null || true)"
[[ -n "${IMAGE_BINDING}" ]] || fail "unable to derive image binding from ${VALUES_FILE}"

KUBE_CONTEXT=""
CLUSTER_UID=""
if command -v kubectl >/dev/null 2>&1; then
  KUBE_CONTEXT="$(kubectl config current-context 2>/dev/null || true)"
  CLUSTER_UID="$(kubectl get namespace kube-system -o jsonpath='{.metadata.uid}' 2>/dev/null || true)"
fi

if [[ "${RUN_SCRIPTS}" == "true" ]]; then
  mkdir -p "${EVIDENCE_DIR}"
  declare -a failures=()
  run_owner() {
    local script="$1"; shift
    [[ -x "${SCRIPT_DIR}/${script}" ]] || { failures+=("${script}: not executable"); return 0; }
    log "running ${script}"
    if ! "${SCRIPT_DIR}/${script}" "$@"; then
      failures+=("${script}")
    fi
  }

  run_owner verify-authz-boundaries.sh \
    --environment "${ENVIRONMENT}" --namespace "${NAMESPACE}" --release "${RELEASE}" \
    --evidence-dir "${EVIDENCE_DIR}" --promotion
  run_owner verify-availability-sli.sh \
    --environment "${ENVIRONMENT}" --evidence-dir "${EVIDENCE_DIR}" --promotion
  run_owner verify-backup-restore.sh \
    --environment "${ENVIRONMENT}" --namespace "${NAMESPACE}" --release "${RELEASE}" \
    --evidence-dir "${EVIDENCE_DIR}" --promotion
  run_owner verify-network-tls.sh \
    --environment "${ENVIRONMENT}" --namespace "${NAMESPACE}" --release "${RELEASE}" \
    --evidence-dir "${EVIDENCE_DIR}" --promotion
  run_owner verify-observability.sh \
    --environment "${ENVIRONMENT}" --evidence-dir "${EVIDENCE_DIR}" --promotion
  if [[ "${ALLOW_CLUSTER_MUTATION}" == "true" ]]; then
    run_owner verify-redis-recovery.sh \
      --environment "${ENVIRONMENT}" --namespace "${NAMESPACE}" --release "${RELEASE}" \
      --evidence-dir "${EVIDENCE_DIR}" --promotion --allow-cluster-mutation
    run_owner verify-rollout.sh \
      --environment "${ENVIRONMENT}" --namespace "${NAMESPACE}" --release "${RELEASE}" \
      --evidence-dir "${EVIDENCE_DIR}" --promotion --allow-cluster-mutation
  else
    run_owner verify-redis-recovery.sh \
      --environment "${ENVIRONMENT}" --namespace "${NAMESPACE}" --release "${RELEASE}" \
      --evidence-dir "${EVIDENCE_DIR}" --promotion
    run_owner verify-rollout.sh \
      --environment "${ENVIRONMENT}" --namespace "${NAMESPACE}" --release "${RELEASE}" \
      --evidence-dir "${EVIDENCE_DIR}" --promotion
  fi
  if [[ "${ALLOW_CLUSTER_MUTATION}" == "true" ]]; then
    run_owner verify-secrets.sh \
      --environment "${ENVIRONMENT}" --namespace "${NAMESPACE}" --release "${RELEASE}" \
      --evidence-dir "${EVIDENCE_DIR}" --promotion --allow-cluster-mutation
  else
    run_owner verify-secrets.sh \
      --environment "${ENVIRONMENT}" --namespace "${NAMESPACE}" --release "${RELEASE}" \
      --evidence-dir "${EVIDENCE_DIR}" --promotion
  fi

  if [[ "${#failures[@]}" -gt 0 ]]; then
    log "owner scripts reported failure: ${failures[*]}"
    log "(their per-check evidence is still aggregated; skipped/failed checks block promotion)"
  fi
fi

mkdir -p "${RESULTS_DIR}"
set +e
python3 "${MANIFEST_TOOL}" build \
  --evidence-dir "${EVIDENCE_DIR}" \
  --results-dir "${RESULTS_DIR}" \
  --environment "${ENVIRONMENT}" \
  --namespace "${NAMESPACE}" \
  --release "${RELEASE}" \
  --chart-version "${chart_version}" \
  --app-version "${app_version}" \
  --revision "$(live_revision "${RELEASE}" "${NAMESPACE}")" \
  --images "${IMAGE_BINDING}" \
  --runner "${RUNNER}" \
  --kube-context "${KUBE_CONTEXT}" \
  --cluster-uid "${CLUSTER_UID}"
build_status=$?
set -e

if [[ "${build_status}" -ne 0 ]]; then
  log "overall result: fail — promotion is blocked"
else
  log "overall result: pass"
fi
exit "${build_status}"
