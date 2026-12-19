#!/usr/bin/env bash
# Validate Helm rendering for every environment values file and enforce the
# environment/security contract that cannot be expressed in templates alone.
set -euo pipefail
umask 077

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"
CHART_DIR="${REPO_ROOT}/deploy/helm/church-platform"
CONTRACT="${REPO_ROOT}/specs/012-k8s-deployment/contracts/deployment-verification-contract.md"

RELEASE="${RELEASE:-church-platform}"
ENVIRONMENTS="${ENVIRONMENTS:-dev staging production}"
KEEP_RENDER="${KEEP_RENDER:-false}"

EXPECTED_CHECKS=(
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

log()  { printf '[validate-helm] %s\n' "$*"; }
fail() { printf '[validate-helm] ERROR: %s\n' "$*" >&2; exit 1; }

# Extract one rendered document (matched by kind and metadata name regex) into
# a file. Returns non-zero when the document is absent.
extract_doc() {
  local rendered="$1" kind="$2" name_re="$3" out="$4"
  awk -v kind="${kind}" -v name_re="${name_re}" -v out="${out}" '
    function flush() {
      if (cur_kind == kind && cur_name ~ name_re) {
        printf "%s", buf > out
        found = 1
      }
      buf = ""; cur_kind = ""; cur_name = ""
    }
    /^---[[:space:]]*$/ { flush(); next }
    {
      buf = buf $0 "\n"
      if (cur_kind == "" && $0 ~ /^kind: /) cur_kind = substr($0, 7)
      if (cur_name == "" && $0 ~ /^  name: /) cur_name = substr($0, 9)
    }
    END { flush(); exit(found ? 0 : 1) }
  ' "${rendered}"
}

command -v helm >/dev/null 2>&1 || fail "helm is required"

[[ -d "${CHART_DIR}" ]] || fail "chart not found at ${CHART_DIR}"
[[ -f "${CONTRACT}" ]] || fail "verification contract not found at ${CONTRACT}"

WORK_DIR="$(mktemp -d "${TMPDIR:-/tmp}/church-helm-render.XXXXXX")"
cleanup() {
  if [[ "${KEEP_RENDER}" == "true" ]]; then
    log "rendered output kept at ${WORK_DIR}"
  else
    rm -rf "${WORK_DIR}"
  fi
}
trap cleanup EXIT

namespace_for() {
  case "$1" in
    dev)        printf 'church-platform-dev' ;;
    staging)    printf 'church-platform-staging' ;;
    production) printf 'church-platform' ;;
    *)          printf 'church-platform-%s' "$1" ;;
  esac
}

# 1. Canonical 16-check set must agree across contract, values.yaml, and this script.
contract_checks="$(
  awk '/^## Required Checks/{f=1;next}/^## Promotion Rule/{f=0}f' "${CONTRACT}" \
    | grep -oE '^\| `[a-z0-9-]+`' \
    | sed -E 's/^\| `//; s/`$//' \
    | sort
)"
[[ -n "${contract_checks}" ]] || fail "could not extract required checks from contract"

expected_sorted="$(printf '%s\n' "${EXPECTED_CHECKS[@]}" | sort)"
if [[ "${contract_checks}" != "${expected_sorted}" ]]; then
  fail "contract required checks drifted from the canonical 16-check set"
fi

for check in "${EXPECTED_CHECKS[@]}"; do
  grep -q -- "- ${check}$" "${CHART_DIR}/values.yaml" \
    || fail "values.yaml verification.requiredChecks is missing '${check}'"
done

# 2. Lint and render each environment.
for env_name in ${ENVIRONMENTS}; do
  values_file="${CHART_DIR}/values-${env_name}.yaml"
  [[ -f "${values_file}" ]] || fail "missing values file ${values_file}"
  ns="$(namespace_for "${env_name}")"
  rendered="${WORK_DIR}/${env_name}.yaml"

  # Production refuses placeholder digests. Render with synthetic, correctly
  # formatted digests so the rest of the chart can be validated, then assert
  # below that the real placeholder values are rejected.
  render_args=()
  if [[ "${env_name}" == "production" ]]; then
    render_args=(
      --set "images.web.digest=sha256:$(printf 'a%.0s' {1..64})"
      --set "images.apiService.digest=sha256:$(printf 'b%.0s' {1..64})"
      --set "images.auth.digest=sha256:$(printf 'c%.0s' {1..64})"
      --set "images.auditLedger.digest=sha256:$(printf 'd%.0s' {1..64})"
    )
  fi

  log "helm lint (${env_name})"
  helm lint "${CHART_DIR}" --values "${values_file}" --strict ${render_args[@]+"${render_args[@]}"} >/dev/null

  log "helm template (${env_name})"
  helm template "${RELEASE}" "${CHART_DIR}" \
    --namespace "${ns}" \
    --values "${values_file}" ${render_args[@]+"${render_args[@]}"} >"${rendered}"

  [[ -s "${rendered}" ]] || fail "empty render for ${env_name}"

  for kind in Deployment StatefulSet Service ConfigMap NetworkPolicy PodDisruptionBudget ServiceMonitor PrometheusRule CronJob; do
    grep -q "kind: ${kind}" "${rendered}" \
      || fail "${env_name} render is missing ${kind}"
  done

  # Default-deny baseline must always be present when NetworkPolicy is enabled.
  grep -q "default-deny" "${rendered}" \
    || fail "${env_name} render is missing deny-by-default NetworkPolicy"

  # Secrets must never be rendered as literal values. A Kubernetes volume source
  # (`secret:` followed by `secretName:`) is not a literal; require an inline value.
  if grep -Eiq '^[[:space:]]*(password|secret|token|jwtSecret|internalAuthToken)[[:space:]]*:[[:space:]]*[^[:space:]]' "${rendered}"; then
    fail "${env_name} render contains a secret-shaped literal key"
  fi

  # The web gateway must not forward client-supplied identity headers from a
  # proxying location: nginx drops server-level proxy_set_header clears as soon
  # as a location declares its own.
  log "web nginx trust boundary (${env_name})"
  "${SCRIPT_DIR}/check-web-nginx-trust-boundary.sh" "${rendered}"

  # The web gateway no longer routes to the audit ledger; a stale upstream name
  # would make nginx fail to resolve it at startup.
  if grep -q "audit_ledger_service" "${rendered}"; then
    fail "${env_name} render still references the removed audit_ledger_service upstream"
  fi

  # Audit-ledger migration boundary (owner decision M2, option a): schema
  # migration runs in the pre-deploy hook Job with the migration identity; the
  # runtime Deployment must neither receive that identity nor run Liquibase.
  log "audit-ledger migration boundary (${env_name})"
  ledger_deployment="${WORK_DIR}/${env_name}-audit-ledger-deployment.yaml"
  ledger_migration="${WORK_DIR}/${env_name}-audit-ledger-migration.yaml"
  extract_doc "${rendered}" "Deployment" "-audit-ledger$" "${ledger_deployment}" \
    || fail "${env_name} render is missing the audit-ledger Deployment"
  extract_doc "${rendered}" "Job" "-audit-ledger-migration$" "${ledger_migration}" \
    || fail "${env_name} render is missing the audit-ledger migration Job"

  for key in SPRING_LIQUIBASE_USER SPRING_LIQUIBASE_PASSWORD AUDIT_DB_MIGRATOR_PASSWORD; do
    if grep -q -- "${key}" "${ledger_deployment}"; then
      fail "${env_name} audit-ledger Deployment still carries ${key}"
    fi
  done
  if ! grep -A1 -- '- name: SPRING_LIQUIBASE_ENABLED' "${ledger_deployment}" | grep -q 'value: "false"'; then
    fail "${env_name} audit-ledger Deployment must set SPRING_LIQUIBASE_ENABLED to \"false\""
  fi
  grep -q 'helm.sh/hook": pre-install,pre-upgrade' "${ledger_migration}" \
    || fail "${env_name} audit-ledger migration Job must be a pre-install/pre-upgrade hook"
  grep -q 'helm.sh/hook-delete-policy": before-hook-creation,hook-succeeded' "${ledger_migration}" \
    || fail "${env_name} audit-ledger migration Job must delete before hook creation and after success"
  for needle in 'name: SPRING_LIQUIBASE_USER' 'key: AUDIT_DB_MIGRATOR_PASSWORD' '--migration.only=true'; do
    grep -q -- "${needle}" "${ledger_migration}" \
      || fail "${env_name} audit-ledger migration Job is missing ${needle}"
  done

  # 3. Production-specific hardening.
  if [[ "${env_name}" == "production" ]]; then
    for component in web api-service auth audit-ledger-service; do
      grep -q "image: .*${component}@sha256:" "${rendered}" \
        || fail "production render must pin ${component} by digest"
    done
    if grep -qE 'image: [^[:space:]]+:latest([[:space:]]|$)' "${rendered}"; then
      fail "production render contains a floating :latest tag"
    fi
    grep -q "sslMode=REQUIRED" "${rendered}" \
      || fail "production render must require encrypted DB transport"
    grep -q "ChurchPlatformCertificateExpiring" "${rendered}" \
      || fail "production render is missing certificate expiry alert"
    grep -q "certmanager_certificate_expiration_timestamp_seconds" "${rendered}" \
      || fail "production certificate alert must use cert-manager expiry metric"
    grep -q "1209600" "${rendered}" \
      || fail "production certificate alert must fire at >=14 days (336h)"
  fi

  # 4. Placeholder digests must be rejected by the production guard.
  if [[ "${env_name}" == "production" ]]; then
    if helm template "${RELEASE}" "${CHART_DIR}" --namespace "${ns}" \
      --values "${values_file}" >/dev/null 2>&1; then
      fail "production render accepted placeholder image digests"
    fi
  fi

  # 5. Optional schema validation when kubeconform is installed.
  if command -v kubeconform >/dev/null 2>&1; then
    log "kubeconform (${env_name})"
    kubeconform -strict -summary -ignore-missing-schemas "${rendered}" >/dev/null \
      || fail "kubeconform rejected ${env_name} render"
  else
    log "kubeconform not installed; skipping cluster schema validation"
  fi

  log "${env_name}: OK"
done

log "all environments rendered and validated"
