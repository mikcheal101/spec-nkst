#!/usr/bin/env bash
# Clean-environment install/upgrade smoke check for the single Helm entry point.
set -euo pipefail
umask 077

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"
CHART_DIR="${REPO_ROOT}/deploy/helm/church-platform"

ENVIRONMENT="${ENVIRONMENT:-staging}"
RELEASE="${RELEASE:-church-platform}"
NAMESPACE="${NAMESPACE:-}"
TIMEOUT="${TIMEOUT:-15m}"
DRY_RUN="false"
VALUES_FILE=""

usage() {
  cat <<'EOF'
Usage: smoke-deploy.sh [options]

  --environment NAME  dev|staging|production (default: staging)
  --namespace NAME    target namespace (default derived from environment)
  --release NAME      Helm release name (default: church-platform)
  --values PATH       explicit values file (default chart values-<env>.yaml)
  --timeout DURATION  Helm/rollout timeout (default: 15m)
  --dry-run           print the install and checks without touching a cluster
  -h, --help          show this help
EOF
}

log()  { printf '[smoke-deploy] %s\n' "$*"; }
fail() { printf '[smoke-deploy] ERROR: %s\n' "$*" >&2; exit 1; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --environment) ENVIRONMENT="$2"; shift 2 ;;
    --namespace) NAMESPACE="$2"; shift 2 ;;
    --release) RELEASE="$2"; shift 2 ;;
    --values) VALUES_FILE="$2"; shift 2 ;;
    --timeout) TIMEOUT="$2"; shift 2 ;;
    --dry-run) DRY_RUN="true"; shift ;;
    -h|--help) usage; exit 0 ;;
    *) fail "unknown argument: $1" ;;
  esac
done

if [[ -z "${VALUES_FILE}" ]]; then
  VALUES_FILE="${CHART_DIR}/values-${ENVIRONMENT}.yaml"
fi
[[ -f "${VALUES_FILE}" ]] || fail "values file not found: ${VALUES_FILE}"

if [[ -z "${NAMESPACE}" ]]; then
  case "${ENVIRONMENT}" in
    dev) NAMESPACE="church-platform-dev" ;;
    staging) NAMESPACE="church-platform-staging" ;;
    production) NAMESPACE="church-platform" ;;
    *) NAMESPACE="church-platform-${ENVIRONMENT}" ;;
  esac
fi

command -v helm >/dev/null 2>&1 || fail "helm is required"
command -v kubectl >/dev/null 2>&1 || fail "kubectl is required"

# No --atomic: the chart always renders the MySQL migration Job (and by
# default the audit-ledger one), so an automatic rollback would re-apply the
# previous revision's migration Job against a partially migrated schema.
# --wait still surfaces a failed release; recover it by fixing forward.
install_cmd=(helm upgrade --install "${RELEASE}" "${CHART_DIR}"
  --namespace "${NAMESPACE}" --create-namespace
  --values "${VALUES_FILE}" --wait --timeout "${TIMEOUT}")

if [[ "${DRY_RUN}" == "true" ]]; then
  printf '%q ' "${install_cmd[@]}"; printf '\n'
  for workload in \
    deployment/"${RELEASE}"-web \
    deployment/"${RELEASE}"-api-service \
    deployment/"${RELEASE}"-auth \
    statefulset/"${RELEASE}"-mysql \
    statefulset/"${RELEASE}"-redis; do
    printf 'kubectl rollout status %s -n %s --timeout=%s\n' "${workload}" "${NAMESPACE}" "${TIMEOUT}"
  done
  exit 0
fi

kubectl cluster-info >/dev/null 2>&1 || fail "no reachable Kubernetes cluster"

start_epoch="$(date +%s)"
log "installing ${RELEASE} (${ENVIRONMENT}) into ${NAMESPACE}"
if ! "${install_cmd[@]}"; then
  fail "helm upgrade failed; the release is left failed (no rollback). Inspect 'helm status ${RELEASE} -n ${NAMESPACE}', fix the cause, and re-run this script to fix forward. Never 'helm rollback' across a migration."
fi

for workload in \
  deployment/"${RELEASE}"-web \
  deployment/"${RELEASE}"-api-service \
  deployment/"${RELEASE}"-auth \
  statefulset/"${RELEASE}"-mysql \
  statefulset/"${RELEASE}"-redis; do
  log "waiting for ${workload}"
  kubectl rollout status "${workload}" --namespace "${NAMESPACE}" --timeout="${TIMEOUT}"
done

# Every application pod must be Ready (migration hook jobs are allowed to complete).
# Select on labels the pod templates actually carry. `app.kubernetes.io/part-of` only
# exists on top-level objects, so selecting it matched zero pods and made this gate a
# no-op. `app.kubernetes.io/component` selects the web/api-service/auth/broker pods.
pod_states="$(kubectl get pods --namespace "${NAMESPACE}" \
  --selector="app.kubernetes.io/instance=${RELEASE},app.kubernetes.io/component" \
  --field-selector=status.phase!=Succeeded \
  -o jsonpath='{range .items[*]}{.metadata.name}{" "}{.status.conditions[?(@.type=="Ready")].status}{"\n"}{end}')"
[[ -n "${pod_states}" ]] \
  || fail "no application pods matched app.kubernetes.io/instance=${RELEASE},app.kubernetes.io/component in ${NAMESPACE}"
not_ready="$(printf '%s\n' "${pod_states}" | awk 'NF && $2 != "True" {print $1}')"
[[ -z "${not_ready}" ]] || fail "pods not Ready: ${not_ready}"

# Data services must stay ClusterIP / headless.
for svc in "${RELEASE}-mysql" "${RELEASE}-redis"; do
  svc_type="$(kubectl get service "${svc}" --namespace "${NAMESPACE}" -o jsonpath='{.spec.type}')"
  [[ "${svc_type}" == "ClusterIP" ]] || fail "${svc} must be ClusterIP, found ${svc_type}"
done

elapsed="$(( $(date +%s) - start_epoch ))"
log "deployment healthy in ${elapsed}s (target <= 900s)"
[[ "${elapsed}" -le 900 ]] || fail "release exceeded the 15-minute objective (${elapsed}s)"
log "smoke deployment passed"
