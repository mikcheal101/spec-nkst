#!/usr/bin/env bash
# Regression tests for the promotion evidence gate (B2/B3/B4 fixes).
#
# No cluster or Helm required: the manifest tool takes the image binding as an
# argument, so the hash/signature/binding logic is exercised offline.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DEPLOY_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
REPO_ROOT="$(cd "${DEPLOY_DIR}/../.." && pwd)"
TOOL="${DEPLOY_DIR}/lib/promotion_manifest.py"

TMP="$(mktemp -d "${TMPDIR:-/tmp}/promotion-gate-test.XXXXXX")"
trap 'rm -rf "${TMP}"' EXIT

PASS=0
FAIL=0
ok()   { PASS=$((PASS + 1)); printf 'ok   - %s\n' "$1"; }
nok()  { FAIL=$((FAIL + 1)); printf 'FAIL - %s\n' "$1"; }

CHECKS=(
  public-tls http-redirect internal-mtls dependency-connectivity probe-behavior
  secret-sourcing secret-rotation backup-restore-readiness migration-gate
  authz-boundaries promotion-gate storage-encryption availability-sli
  observability-alerting internal-surface-exposure rollout-timing
)
IMAGES="web=sha256:aaaa,api-service=sha256:bbbb,auth=sha256:cccc"

REAL_PROD_IMAGES="${IMAGES}"
if command -v helm >/dev/null 2>&1; then
  # shellcheck source=../lib/target_binding.sh
  source "${DEPLOY_DIR}/lib/target_binding.sh"
  REAL_PROD_IMAGES="$(image_binding "${REPO_ROOT}/deploy/helm/church-platform" \
    "${REPO_ROOT}/deploy/helm/church-platform/values-production.yaml" church-platform 2>/dev/null || true)"
  [[ -n "${REAL_PROD_IMAGES}" ]] || REAL_PROD_IMAGES="${IMAGES}"
fi

images_for() {
  case "$1" in production) printf '%s' "${REAL_PROD_IMAGES}" ;; *) printf '%s' "${IMAGES}" ;; esac
}

target_ns() {
  case "$1" in
    dev) printf 'church-platform-dev' ;;
    staging) printf 'church-platform-staging' ;;
    production) printf 'church-platform' ;;
  esac
}

make_evidence() {
  local dir="$1" environment="$2" status="${3:-pass}"
  mkdir -p "${dir}"
  python3 - "${dir}" "${environment}" "${status}" "${CHECKS[@]}" <<'PY'
import json, os, sys
directory, environment, status = sys.argv[1], sys.argv[2], sys.argv[3]
checks = sys.argv[4:]
namespace = {"dev": "church-platform-dev", "staging": "church-platform-staging",
             "production": "church-platform"}[environment]
record = {
    "recordId": "test",
    "environment": environment,
    "namespace": namespace,
    "release": "church-platform",
    "executedAt": "2026-01-01T00:00:00+00:00",
    "checks": [
        {"name": f"{c}-probe", "contractCheck": c, "status": status,
         "expected": "ok", "actual": "observed"}
        for c in checks
    ],
    "overallResult": "pass" if status == "pass" else "fail",
}
with open(os.path.join(directory, f"owner-{environment}.json"), "w", encoding="utf-8") as handle:
    json.dump(record, handle)
PY
}

build() {
  local evidence="$1" results="$2" environment="$3"
  python3 "${TOOL}" build --evidence-dir "${evidence}" --results-dir "${results}" \
    --environment "${environment}" --namespace "$(target_ns "${environment}")" \
    --release church-platform --chart-version 1.0.0 --app-version 1.0.0 \
    --revision 3 --images "$(images_for "${environment}")" --runner test >/dev/null 2>&1
}

verify() {
  local results="$1" environment="$2"
  python3 "${TOOL}" verify --manifest "${results}/manifest.json" --results-dir "${results}" \
    --environment "${environment}" --namespace "$(target_ns "${environment}")" \
    --release church-platform --chart-version 1.0.0 --revision 3 --images "$(images_for "${environment}")" \
    >/dev/null 2>&1
}

expect_ok()   { if "$@" >/dev/null 2>&1; then ok "$LABEL"; else nok "$LABEL"; fi; }
expect_fail() { if "$@" >/dev/null 2>&1; then nok "$LABEL"; else ok "$LABEL"; fi; }

# --- syntax ---------------------------------------------------------------
LABEL="all deploy scripts parse with bash -n"
if ( for file in "${DEPLOY_DIR}"/*.sh "${DEPLOY_DIR}"/lib/*.sh "${DEPLOY_DIR}"/tests/*.sh; do
       bash -n "${file}" || exit 1
     done ); then ok "${LABEL}"; else nok "${LABEL}"; fi

# --- B2: owner evidence is converted into results + manifest --------------
make_evidence "${TMP}/ev-staging" staging
LABEL="build produces a passing manifest from owner evidence"
expect_ok build "${TMP}/ev-staging" "${TMP}/res-staging" staging
LABEL="all 16 canonical results exist"
if [[ "$(ls "${TMP}/res-staging"/*.result 2>/dev/null | wc -l | tr -d ' ')" == "16" ]]; then
  ok "${LABEL}"; else nok "${LABEL}"; fi
LABEL="verified manifest is accepted"
expect_ok verify "${TMP}/res-staging" staging

# --- B3: results are bound to check, environment, namespace, release ------
LABEL="an edited result is rejected by its hash"
printf 'pass\ncheck=public-tls\nenvironment=staging\nnamespace=church-platform-staging\nrelease=church-platform\nexecutedAt=2026-01-01T00:00:00Z\n' \
  > "${TMP}/res-staging/public-tls.result"
expect_fail verify "${TMP}/res-staging" staging
build "${TMP}/ev-staging" "${TMP}/res-staging" staging

LABEL="a result copied from another check is rejected"
cp "${TMP}/res-staging/public-tls.result" "${TMP}/res-staging/http-redirect.result"
expect_fail verify "${TMP}/res-staging" staging
build "${TMP}/ev-staging" "${TMP}/res-staging" staging

LABEL="evidence for another environment is rejected"
make_evidence "${TMP}/ev-other" production
build "${TMP}/ev-other" "${TMP}/res-other" production
expect_fail verify "${TMP}/res-other" staging

LABEL="a manifest bound to another image set is rejected"
python3 "${TOOL}" verify --manifest "${TMP}/res-staging/manifest.json" \
  --results-dir "${TMP}/res-staging" --environment staging \
  --namespace church-platform-staging --release church-platform \
  --chart-version 1.0.0 --revision 3 --images "web=sha256:dead" >/dev/null 2>&1 \
  && nok "${LABEL}" || ok "${LABEL}"

LABEL="a missing canonical result is rejected"
rm -f "${TMP}/res-staging/rollout-timing.result"
expect_fail verify "${TMP}/res-staging" staging
build "${TMP}/ev-staging" "${TMP}/res-staging" staging

# --- B2: skipped checks cannot pass promotion -----------------------------
make_evidence "${TMP}/ev-skipped" staging skipped
LABEL="a skipped sub-check fails the contract check"
if build "${TMP}/ev-skipped" "${TMP}/res-skipped" staging; then
  nok "${LABEL}"
elif grep -q '^fail$' "${TMP}/res-skipped/public-tls.result"; then
  ok "${LABEL}"
else
  nok "${LABEL}"
fi

# --- B3: signing ----------------------------------------------------------
make_evidence "${TMP}/ev-prod" production
LABEL="signed manifest verifies with the right key"
if PROMOTION_MANIFEST_KEY=secret-key build "${TMP}/ev-prod" "${TMP}/res-prod" production \
   && PROMOTION_MANIFEST_KEY=secret-key verify "${TMP}/res-prod" production; then
  ok "${LABEL}"; else nok "${LABEL}"; fi

LABEL="signed manifest is rejected with the wrong key"
if PROMOTION_MANIFEST_KEY=other-key verify "${TMP}/res-prod" production; then
  nok "${LABEL}"; else ok "${LABEL}"; fi

LABEL="signed manifest is rejected when no key is available"
if verify "${TMP}/res-prod" production; then nok "${LABEL}"; else ok "${LABEL}"; fi

LABEL="unsigned manifest is rejected for production promotion"
build "${TMP}/ev-prod" "${TMP}/res-prod-unsigned" production
deploy_verify_prod() {
  env -u PROMOTION_MANIFEST_KEY "${DEPLOY_DIR}/verify-deployment.sh" \
    --environment production --namespace church-platform --results-dir "$1" \
    --record "${TMP}/prod-record.md" --approver tester --approval-ref CHG-1
}
if output="$(deploy_verify_prod "${TMP}/res-prod-unsigned" 2>&1)"; then
  nok "${LABEL}"
elif grep -q 'requires a signed evidence manifest' <<<"${output}"; then
  ok "${LABEL}"
else
  printf '%s\n' "${output}" >&2
  nok "${LABEL} (wrong rejection reason)"
fi

# --- B4: pod selectors match real pod labels ------------------------------
LABEL="smoke-deploy selects labels that pod templates actually carry"
if grep -q "app.kubernetes.io/instance=\${RELEASE},app.kubernetes.io/component" \
     "${DEPLOY_DIR}/smoke-deploy.sh" \
   && ! grep -q 'part-of=church-platform' "${DEPLOY_DIR}/smoke-deploy.sh"; then
  ok "${LABEL}"; else nok "${LABEL}"; fi

LABEL="migration init containers run as non-root"
for template in api-service-deployment.yaml auth-deployment.yaml; do
  block="$(awk '/name: wait-for-migration/,/^      containers:/' \
    "${REPO_ROOT}/deploy/helm/church-platform/templates/${template}")"
  if ! grep -q 'runAsUser: 999' <<<"${block}"; then
    nok "${LABEL} (${template})"; continue 2
  fi
done
ok "${LABEL}"

# --- dry run cannot overwrite a real record ------------------------------
LABEL="dry run writes beside the real record, never over it"
record="${TMP}/real-record.md"
printf 'REAL\n' > "${record}"
"${DEPLOY_DIR}/verify-deployment.sh" --environment staging \
  --namespace church-platform-staging --results-dir "${TMP}/res-staging" \
  --record "${record}" --dry-run >/dev/null 2>&1 || true
if [[ "$(cat "${record}")" == "REAL" && -f "${TMP}/real-record.dryrun.md" ]]; then
  ok "${LABEL}"; else nok "${LABEL}"; fi

printf '\n%d passed, %d failed\n' "${PASS}" "${FAIL}"
[[ "${FAIL}" -eq 0 ]]
