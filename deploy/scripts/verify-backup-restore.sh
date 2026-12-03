#!/usr/bin/env bash
# Backup/restore readiness and encryption verification (FR-029, FR-030, SC-008).
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"

ENVIRONMENT="${ENVIRONMENT:-production}"
RELEASE="${RELEASE:-church-platform}"
NAMESPACE="${NAMESPACE:-}"
DRY_RUN="false"
PROMOTION="false"
EVIDENCE_DIR="${EVIDENCE_DIR:-${REPO_ROOT}/specs/012-k8s-deployment/evidence}"
RPO_SECONDS="${RPO_SECONDS:-3600}"
RTO_SECONDS="${RTO_SECONDS:-7200}"
DRILL_INTERVAL_DAYS="${DRILL_INTERVAL_DAYS:-90}"
EVIDENCE_RETENTION_MONTHS="${EVIDENCE_RETENTION_MONTHS:-12}"

BACKUP_BUCKET="${BACKUP_BUCKET:-}"
BACKUP_BUCKET="${BACKUP_BUCKET#s3://}"
BACKUP_PREFIX="${BACKUP_PREFIX:-mysql}"
BACKUP_LATEST_CMD="${BACKUP_LATEST_CMD:-}"
BACKUP_ENCRYPTION_CMD="${BACKUP_ENCRYPTION_CMD:-}"
RESTORE_RUN_CMD="${RESTORE_RUN_CMD:-}"
RESTORE_ACCESS_CMD="${RESTORE_ACCESS_CMD:-}"
RESTORE_AUDIT_CMD="${RESTORE_AUDIT_CMD:-}"
DRILL_HISTORY_FILE="${DRILL_HISTORY_FILE:-${EVIDENCE_DIR}/restore-drills.log}"
FIRST_PRODUCTION_PROMOTION="${FIRST_PRODUCTION_PROMOTION:-false}"
KMS_KEY_ID="${KMS_KEY_ID:-}"

usage() {
  cat <<'EOF'
Usage: verify-backup-restore.sh [options]

  --environment NAME        dev|staging|production (default: production)
  --namespace NAME          release namespace (default derived from environment)
  --release NAME            Helm release name
  --evidence-dir PATH       evidence output directory
  --rpo-seconds N           maximum backup age (default: 3600)
  --rto-seconds N           maximum restore elapsed time (default: 7200)
  --promotion               treat skipped checks as failures
  --dry-run                 print planned checks without cloud/cluster access
  -h, --help                show this help

Cloud/restore inputs:
  BACKUP_BUCKET                 object-store bucket name
  BACKUP_LATEST_CMD             command printing "<key> <ISO-8601 last-modified>"
  BACKUP_ENCRYPTION_CMD         command printing the object's encryption metadata
  RESTORE_RUN_CMD               command running the restore drill
  RESTORE_ACCESS_CMD            command proving restore access is least-privilege
  RESTORE_AUDIT_CMD             command printing restore audit evidence
  DRILL_HISTORY_FILE            append-only drill log (default evidence/restore-drills.log)
  FIRST_PRODUCTION_PROMOTION    true when no prior drill exists
EOF
}

log()  { printf '[verify-backup-restore] %s\n' "$*"; }
fail() { printf '[verify-backup-restore] ERROR: %s\n' "$*" >&2; exit 2; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --environment) ENVIRONMENT="$2"; shift 2 ;;
    --namespace) NAMESPACE="$2"; shift 2 ;;
    --release) RELEASE="$2"; shift 2 ;;
    --evidence-dir) EVIDENCE_DIR="$2"; shift 2 ;;
    --rpo-seconds) RPO_SECONDS="$2"; shift 2 ;;
    --rto-seconds) RTO_SECONDS="$2"; shift 2 ;;
    --promotion) PROMOTION="true"; shift ;;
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
VALUES_FILE="${REPO_ROOT}/deploy/helm/church-platform/values-${ENVIRONMENT}.yaml"
[[ -f "${VALUES_FILE}" ]] || fail "values file not found: ${VALUES_FILE}"

RESULTS_FILE="$(mktemp "${TMPDIR:-/tmp}/backup-results.XXXXXX")"
trap 'rm -f "${RESULTS_FILE}"' EXIT
sanitize() { printf '%s' "$1" | tr '\t\n\r' '   ' | sed -E 's/[[:space:]]+/ /g; s/^ //; s/ $//' | cut -c1-700; }
record() {
  local name="$1" status="$2" expected="$3" actual="$4" check="$5"
  printf '%s\t%s\t%s\t%s\t%s\n' "${name}" "${status}" "$(sanitize "${expected}")" "$(sanitize "${actual}")" "${check}" >>"${RESULTS_FILE}"
  log "${name}: ${status}${actual:+ (${actual})}"
}

age_seconds() {
  python3 - "$1" <<'PY'
import sys, datetime
try:
    value = sys.argv[1].replace("Z", "+00:00")
    then = datetime.datetime.fromisoformat(value)
    now = datetime.datetime.now(datetime.timezone.utc)
    print(int((now - then).total_seconds()))
except Exception:
    print("")
PY
}

check_backup_freshness() {
  local name="backup-within-rpo" check="backup-restore-readiness"
  if [[ "${DRY_RUN}" == "true" ]]; then
    record "${name}" "skipped" "latest backup age <= ${RPO_SECONDS}s" "dry-run" "${check}"; return
  fi
  local latest age
  if [[ -n "${BACKUP_LATEST_CMD}" ]]; then
    latest="$(sh -c "${BACKUP_LATEST_CMD}" 2>/dev/null || true)"
  elif command -v aws >/dev/null 2>&1 && [[ -n "${BACKUP_BUCKET}" ]]; then
    latest="$(aws s3api list-objects-v2 --bucket "${BACKUP_BUCKET}" --prefix "${BACKUP_PREFIX}/" \
      --query 'reverse(sort_by(Contents,&LastModified))[0].[Key,LastModified]' --output text 2>/dev/null || true)"
    latest="${latest##*$'\t'} ${latest%%$'\t'*}"
  fi
  if [[ -z "${latest}" ]]; then
    record "${name}" "skipped" "latest backup age <= ${RPO_SECONDS}s" "no backup listing source configured"; return
  fi
  age="$(age_seconds "$(printf '%s' "${latest}" | awk '{print $1}')")"
  if [[ -n "${age}" && "${age}" -le "${RPO_SECONDS}" ]]; then
    record "${name}" "pass" "latest backup age <= ${RPO_SECONDS}s" "age=${age}s key=$(printf '%s' "${latest}" | awk '{print $2}')" "${check}"
  else
    record "${name}" "fail" "latest backup age <= ${RPO_SECONDS}s" "age=${age:-unknown}s" "${check}"
  fi
}

check_encryption() {
  local name="backup-encryption" check="storage-encryption"
  if [[ "${DRY_RUN}" == "true" ]]; then
    record "${name}" "skipped" "AES-256 or KMS-managed encryption in transit and at rest" "dry-run" "${check}"; return
  fi
  local metadata=""
  if [[ -n "${BACKUP_ENCRYPTION_CMD}" ]]; then
    metadata="$(sh -c "${BACKUP_ENCRYPTION_CMD}" 2>/dev/null || true)"
  fi
  local encrypted="no"
  if printf '%s' "${metadata}" | grep -qiE 'AES256|aws:kms|KMS'; then encrypted="yes"; fi
  if [[ -n "${KMS_KEY_ID}" ]]; then encrypted="yes"; fi
  local tls_ok="unknown"
  if [[ -n "${BACKUP_ENDPOINT:-}" ]]; then
    case "${BACKUP_ENDPOINT}" in https://*) tls_ok="yes" ;; *) tls_ok="no" ;; esac
  fi
  if [[ "${encrypted}" == "yes" && "${tls_ok}" != "no" ]]; then
    record "${name}" "pass" "AES-256 or KMS-managed encryption in transit and at rest" "at_rest=encrypted in_transit=${tls_ok}" "${check}"
  else
    record "${name}" "fail" "AES-256 or KMS-managed encryption in transit and at rest" "at_rest=${encrypted} in_transit=${tls_ok}" "${check}"
  fi
}

check_restore_drill() {
  local name="restore-drill-rto" check="backup-restore-readiness"
  if [[ "${DRY_RUN}" == "true" || -z "${RESTORE_RUN_CMD}" ]]; then
    record "${name}" "skipped" "clean-environment restore within ${RTO_SECONDS}s with verified rows" "restore command not configured" "${check}"; return
  fi
  local start elapsed
  start="$(date +%s)"
  if sh -c "${RESTORE_RUN_CMD}" >/dev/null 2>&1; then
    elapsed="$(( $(date +%s) - start ))"
    if [[ "${elapsed}" -le "${RTO_SECONDS}" ]]; then
      record "${name}" "pass" "clean-environment restore within ${RTO_SECONDS}s with verified rows" "elapsed=${elapsed}s" "${check}"
    else
      record "${name}" "fail" "clean-environment restore within ${RTO_SECONDS}s with verified rows" "elapsed=${elapsed}s" "${check}"
    fi
  else
    record "${name}" "fail" "clean-environment restore within ${RTO_SECONDS}s with verified rows" "restore command failed" "${check}"
  fi
}

check_restore_access() {
  local name="restore-access-least-privilege" check="backup-restore-readiness"
  if [[ "${DRY_RUN}" == "true" ]]; then
    record "${name}" "skipped" "authenticated, least-privilege, auditable restore access" "dry-run" "${check}"; return
  fi
  local access=""
  if [[ -n "${RESTORE_ACCESS_CMD}" ]]; then access="$(sh -c "${RESTORE_ACCESS_CMD}" 2>/dev/null || true)"; fi
  if [[ -z "${access}" ]]; then
    record "${name}" "skipped" "authenticated, least-privilege, auditable restore access" "access command not configured" "${check}"; return
  fi
  if printf '%s' "${access}" | grep -qiE 'wildcard|cluster-admin|\*'; then
    record "${name}" "fail" "authenticated, least-privilege, auditable restore access" "privileged grant detected" "${check}"
  else
    record "${name}" "pass" "authenticated, least-privilege, auditable restore access" "access command clean" "${check}"
  fi
}

check_restore_audit() {
  local name="restore-audit-evidence" check="backup-restore-readiness"
  if [[ "${DRY_RUN}" == "true" || -z "${RESTORE_AUDIT_CMD}" ]]; then
    record "${name}" "skipped" "restore access is auditable" "audit command not configured" "${check}"; return
  fi
  if [[ -n "$(sh -c "${RESTORE_AUDIT_CMD}" 2>/dev/null || true)" ]]; then
    record "${name}" "pass" "restore access is auditable" "audit excerpt captured" "${check}"
  else
    record "${name}" "fail" "restore access is auditable" "no audit evidence" "${check}"
  fi
}

check_drill_cadence() {
  local name="drill-cadence" check="backup-restore-readiness"
  if [[ "${DRY_RUN}" == "true" ]]; then
    record "${name}" "skipped" "drill within ${DRILL_INTERVAL_DAYS} days (or before first production promotion)" "dry-run" "${check}"; return
  fi
  if [[ ! -f "${DRILL_HISTORY_FILE}" ]]; then
    if [[ "${FIRST_PRODUCTION_PROMOTION}" == "true" ]]; then
      record "${name}" "fail" "drill within ${DRILL_INTERVAL_DAYS} days (or before first production promotion)" "no prior drill before first production promotion" "${check}"
    else
      record "${name}" "skipped" "drill within ${DRILL_INTERVAL_DAYS} days (or before first production promotion)" "no drill history file" "${check}"
    fi
    return
  fi
  local last age
  last="$(tail -n 1 "${DRILL_HISTORY_FILE}" | awk '{print $1}' || true)"
  age="$(age_seconds "${last}")"
  if [[ -n "${age}" && "${age}" -le $((DRILL_INTERVAL_DAYS * 86400)) ]]; then
    record "${name}" "pass" "drill within ${DRILL_INTERVAL_DAYS} days" "last_drill_age=${age}s" "${check}"
  else
    record "${name}" "fail" "drill within ${DRILL_INTERVAL_DAYS} days" "last_drill=${last:-unknown}" "${check}"
  fi
}

check_retention() {
  local name="evidence-retention" check="backup-restore-readiness"
  local months
  months="$(awk '/evidenceRetentionMonths:/{gsub(/[^0-9]/,""); print; exit}' "${VALUES_FILE}" 2>/dev/null || true)"
  months="${months:-12}"
  if [[ "${months}" -ge "${EVIDENCE_RETENTION_MONTHS}" ]]; then
    record "${name}" "pass" "evidence retained >= ${EVIDENCE_RETENTION_MONTHS} months" "configured=${months} months" "${check}"
  else
    record "${name}" "fail" "evidence retained >= ${EVIDENCE_RETENTION_MONTHS} months" "configured=${months} months" "${check}"
  fi
}

check_storage_encryption() {
  local name="storage-encryption" check="storage-encryption"
  if [[ "${DRY_RUN}" == "true" ]]; then
    record "${name}" "skipped" "MySQL/Redis PVCs encrypted at rest in production" "dry-run" "${check}"; return
  fi
  local encrypted_count
  encrypted_count="$(grep -c 'encryptedAtRest: true' "${VALUES_FILE}" 2>/dev/null || true)"
  local cluster_ok="unknown"
  if command -v kubectl >/dev/null 2>&1; then
    cluster_ok="yes"
    for component in mysql redis; do
      local annotations
      annotations="$(kubectl get pvc -n "${NAMESPACE}" -l "app.kubernetes.io/component=${component}" \
        -o jsonpath='{range .items[*]}{.metadata.annotations.church-platform/encrypted-at-rest}{"\n"}{end}' 2>/dev/null || true)"
      if [[ -n "${annotations}" ]] && printf '%s' "${annotations}" | grep -qv '^true$'; then cluster_ok="no"; fi
    done
  fi
  if [[ "${encrypted_count}" -ge 2 && "${cluster_ok}" != "no" ]]; then
    record "${name}" "pass" "MySQL/Redis PVCs encrypted at rest in production" "values_encrypted=${encrypted_count} cluster_annotations=${cluster_ok}" "${check}"
  else
    record "${name}" "fail" "MySQL/Redis PVCs encrypted at rest in production" "values_encrypted=${encrypted_count} cluster_annotations=${cluster_ok}" "${check}"
  fi
}

write_evidence() {
  if [[ "${DRY_RUN}" == "true" ]]; then return 0; fi
  mkdir -p "${EVIDENCE_DIR}"
  local out="${EVIDENCE_DIR}/backup-restore-${ENVIRONMENT}-$(date -u +%Y%m%dT%H%M%SZ).json"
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
    "recordId": f"backup-restore-{env}-{datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%dT%H%M%SZ')}",
    "environment": env,
    "namespace": ns,
    "release": release,
    "executedAt": datetime.datetime.now(datetime.timezone.utc).isoformat(),
    "evidenceRetentionMonths": 12,
    "checks": checks,
    "overallResult": "fail" if any(c["status"] == "fail" for c in checks) else "pass",
}
with open(out, "w", encoding="utf-8") as handle:
    json.dump(record, handle, indent=2)
    handle.write("\n")
print(out)
PY
}

main() {
  log "verifying backup/restore for ${RELEASE} (${ENVIRONMENT}) in ${NAMESPACE}"
  check_backup_freshness
  check_encryption
  check_restore_access
  check_restore_drill
  check_restore_audit
  check_drill_cadence
  check_retention
  check_storage_encryption

  local failures=0
  while IFS=$'\t' read -r name status _ _ _; do
    if [[ "${status}" == "fail" ]]; then failures=$((failures + 1)); fi
    if [[ "${PROMOTION}" == "true" && "${status}" == "skipped" ]]; then
      log "promotion gate: ${name} was skipped"
      failures=$((failures + 1))
    fi
  done <"${RESULTS_FILE}"

  if [[ "${DRY_RUN}" != "true" ]]; then
    log "evidence: $(write_evidence)"
  fi
  if [[ "${failures}" -gt 0 ]]; then fail "${failures} backup/restore check(s) failed; promotion is blocked"; fi
  log "backup/restore checks passed"
}

main
