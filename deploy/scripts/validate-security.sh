#!/usr/bin/env bash
# Deployment security scan/checklist for rendered manifests and images
# (FR-015, FR-020, FR-034).
set -euo pipefail
umask 077

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"
CHART_DIR="${REPO_ROOT}/deploy/helm/church-platform"

ENVIRONMENT="${ENVIRONMENT:-staging}"
RELEASE="${RELEASE:-church-platform}"
DRY_RUN="false"
SKIP_IMAGE_SCAN="false"
IMAGE_SCAN_CMD="${IMAGE_SCAN_CMD:-}"

usage() {
  cat <<'EOF'
Usage: validate-security.sh [options]

  --environment NAME  dev|staging|production (default: staging)
  --release NAME      Helm release name (default: church-platform)
  --skip-image-scan   skip the optional image scanner
  --dry-run           print checks without scanning
  -h, --help          show this help

Image scanning uses IMAGE_SCAN_CMD when set, otherwise trivy if installed.
EOF
}

log()  { printf '[validate-security] %s\n' "$*"; }
fail() { printf '[validate-security] ERROR: %s\n' "$*" >&2; exit 1; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --environment) ENVIRONMENT="$2"; shift 2 ;;
    --release) RELEASE="$2"; shift 2 ;;
    --skip-image-scan) SKIP_IMAGE_SCAN="true"; shift ;;
    --dry-run) DRY_RUN="true"; shift ;;
    -h|--help) usage; exit 0 ;;
    *) fail "unknown argument: $1" ;;
  esac
done

VALUES_FILE="${CHART_DIR}/values-${ENVIRONMENT}.yaml"
[[ -f "${VALUES_FILE}" ]] || fail "values file not found: ${VALUES_FILE}"
command -v helm >/dev/null 2>&1 || fail "helm is required"

TMP_DIR="$(mktemp -d "${TMPDIR:-/tmp}/security-scan.XXXXXX")"
trap 'rm -rf "${TMP_DIR}"' EXIT
RENDERED="${TMP_DIR}/rendered.yaml"

if [[ "${DRY_RUN}" == "true" ]]; then
  log "dry-run: would render ${ENVIRONMENT} and scan manifests/images"
  exit 0
fi

helm template "${RELEASE}" "${CHART_DIR}" --namespace "church-platform-${ENVIRONMENT}" \
  --values "${VALUES_FILE}" >"${RENDERED}"

findings=0
report() {
  local check="$1" detail="$2"
  printf '[validate-security] FAIL %s: %s\n' "${check}" "${detail}" >&2
  findings=$((findings + 1))
}

# 1. No Kubernetes Secret objects: runtime secrets come from External Secrets.
if grep -q '^kind: Secret$' "${RENDERED}"; then
  report "secret-object" "rendered manifests contain a Kubernetes Secret"
fi

# 2. No embedded private keys or obvious credential literals.
if grep -qE 'BEGIN (RSA |EC |OPENSSH )?PRIVATE KEY|AKIA[0-9A-Z]{16}' "${RENDERED}"; then
  report "secret-material" "rendered manifests contain private-key/AWS-key material"
fi

# 3. No privileged or host-namespace workloads.
for pattern in 'privileged: true' 'allowPrivilegeEscalation: true' 'hostNetwork: true' \
  'hostPID: true' 'hostIPC: true' 'runAsUser: 0' 'hostPath:'; do
  if grep -q "${pattern}" "${RENDERED}"; then report "pod-hardening" "${pattern}"; fi
done

# 4. Data services must not be externally exposed.
if grep -qE '^kind: Service$' "${RENDERED}"; then
  if grep -qE 'type: "?(NodePort|LoadBalancer)"?' "${RENDERED}"; then
    report "service-exposure" "NodePort/LoadBalancer Service found"
  fi
fi

# 5. Deny-by-default NetworkPolicy must be present.
grep -q 'default-deny' "${RENDERED}" || report "network-policy" "deny-by-default policy missing"

# 6. No floating latest tags in any image reference.
if grep -qE 'image: [^[:space:]]+:latest([[:space:]]|$)' "${RENDERED}"; then
  report "image-tag" "floating :latest tag found"
fi

# 7. Image scan when a scanner is available.
if [[ "${SKIP_IMAGE_SCAN}" != "true" ]]; then
  images="$(grep -oE 'image: [^[:space:]]+' "${RENDERED}" | awk '{print $2}' | sort -u)"
  if [[ -z "${images}" ]]; then
    report "image-scan" "no images found in the rendered chart"
  elif [[ -n "${IMAGE_SCAN_CMD}" ]]; then
    while IFS= read -r image; do
      [[ -n "${image}" ]] || continue
      # Pass the image as a positional argument; never interpolate it into the
      # command string (a values-file change must not become code execution).
      if ! printf '%s' "${image}" | grep -qE '^[A-Za-z0-9._/:@-]+$'; then
        report "image-scan" "invalid image reference in values: ${image}"
        continue
      fi
      sh -c "${IMAGE_SCAN_CMD} \"\$1\"" _ "${image}" >/dev/null 2>&1 \
        || report "image-scan" "scanner rejected ${image}"
    done <<<"${images}"
  elif command -v trivy >/dev/null 2>&1; then
    while IFS= read -r image; do
      [[ -n "${image}" ]] || continue
      trivy image --quiet --exit-code 1 --severity HIGH,CRITICAL "${image}" >/dev/null 2>&1 \
        || report "image-scan" "trivy found HIGH/CRITICAL in ${image}"
    done <<<"${images}"
  else
    report "image-scan" "no image scanner configured; image scan is not-run (use --skip-image-scan only with a recorded exception)"
  fi
fi

# 8. Repository secret scan when available.
if command -v gitleaks >/dev/null 2>&1; then
  gitleaks detect --no-git --no-banner --redact -s "${REPO_ROOT}" >/dev/null 2>&1 \
    || report "repo-secret-scan" "gitleaks findings"
else
  if git -C "${REPO_ROOT}" grep -InE 'BEGIN (RSA |EC |OPENSSH )?PRIVATE KEY' -- . >/dev/null 2>&1; then
    report "repo-secret-scan" "private key material committed"
  fi
fi

if [[ "${findings}" -gt 0 ]]; then
  fail "${findings} security finding(s); promotion is blocked"
fi
log "${ENVIRONMENT}: security scan passed"
