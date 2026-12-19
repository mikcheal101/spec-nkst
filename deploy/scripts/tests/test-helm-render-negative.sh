#!/usr/bin/env bash
# Negative proofs for the audit-ledger migration assertions in
# deploy/scripts/validate-helm-render.sh. Each case breaks exactly one guarded
# property in a throwaway chart copy and requires the validator to reject it
# with the expected message.
#
# Offline by construction: helm lint/template only, no cluster, no registry and
# no network. Requires helm on PATH (same requirement as the validator).
#
# Usage: bash deploy/scripts/tests/test-helm-render-negative.sh
set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DEPLOY_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
REPO_ROOT="$(cd "${DEPLOY_DIR}/../.." && pwd)"
CHART_SRC="${REPO_ROOT}/deploy/helm/church-platform"
VALIDATE="${DEPLOY_DIR}/validate-helm-render.sh"

command -v helm >/dev/null 2>&1 || { echo "helm is required" >&2; exit 1; }
[[ -x "${VALIDATE}" ]] || { echo "validator not executable: ${VALIDATE}" >&2; exit 1; }

TMP="$(mktemp -d "${TMPDIR:-/tmp}/migration-negtest.XXXXXX")"
trap 'rm -rf "${TMP}"' EXIT

pass=0
failed=0

mutate() { # file old new
  python3 - "$1" "$2" "$3" <<'PY'
import sys
path, old, new = sys.argv[1:4]
text = open(path).read()
if old not in text:
    sys.exit("mutation pattern not found: " + old)
open(path, "w").write(text.replace(old, new, 1))
PY
}

run_case() { # name expected_fragment mutation_command
  local name="$1" expected="$2" mutation="$3"
  local dir="${TMP}/${name}"
  mkdir -p "${dir}"
  cp -R "${CHART_SRC}" "${dir}/chart"
  if ! ( cd "${dir}/chart" && eval "${mutation}" ); then
    echo "SETUP-FAIL  ${name}"
    failed=$((failed + 1))
    return
  fi
  local out status
  out="$(KEEP_RENDER=false ENVIRONMENTS=dev CHART_DIR="${dir}/chart" "${VALIDATE}" 2>&1)"
  status=$?
  if [[ ${status} -ne 0 ]] && grep -qF -- "${expected}" <<<"${out}"; then
    echo "REJECTED    ${name} -> ${expected}"
    pass=$((pass + 1))
  else
    echo "NOT-REJECTED ${name} (status=${status})"
    tail -4 <<<"${out}"
    failed=$((failed + 1))
  fi
}

JOB=templates/audit-ledger-migration-job.yaml
DEPLOYMENT=templates/audit-ledger-deployment.yaml
POLICY=templates/networkpolicy-audit-ledger-migration.yaml

# --- migration Job / NetworkPolicy boundary --------------------------------
run_case policy-deleted \
  "missing the audit-ledger migration NetworkPolicy" \
  "rm ${POLICY}"

run_case selector-drift \
  "selector does not match the Job pod labels" \
  "mutate ${POLICY} '      app.kubernetes.io/component: audit-ledger-migration' '      app.kubernetes.io/component: audit-ledger'"

run_case wrong-audit-port \
  "unexpected egress port 3306" \
  "mutate ${POLICY} 'port: {{ .Values.auditDb.port }}' 'port: 3306'"

run_case extra-egress-port \
  "unexpected egress port 9092" \
  "mutate ${POLICY} 'port: {{ .Values.auditDb.port }}' 'port: {{ .Values.auditDb.port }}
        - protocol: TCP
          port: 9092'"

run_case ingress-policy-type \
  "must be Egress-only" \
  "mutate ${POLICY} '  policyTypes:
    - Egress' '  policyTypes:
    - Egress
    - Ingress'"

run_case ipblock-peer \
  "must not allow ipBlock peers" \
  "mutate ${POLICY} '  policyTypes:' '  ingress:
    - from:
        - ipBlock:
            cidr: 0.0.0.0/0
  policyTypes:'"

run_case istio-egress-missing \
  "must allow Istio control-plane egress" \
  "mutate ${POLICY} '        - protocol: TCP
          port: 15010
        - protocol: TCP
          port: 15012
' ''"

run_case dns-port-duplicated \
  "DNS on UDP and TCP 53" \
  "mutate ${POLICY} '        - protocol: UDP
          port: 53' '        - protocol: UDP
          port: 53
        - protocol: UDP
          port: 53'"

run_case job-is-hook \
  "must not be a Helm hook" \
  "mutate ${JOB} '    app.kubernetes.io/component: audit-ledger-migration' '    app.kubernetes.io/component: audit-ledger-migration
    helm.sh/hook: pre-install'"

run_case job-no-ttl \
  "must set ttlSecondsAfterFinished" \
  "mutate ${JOB} '  ttlSecondsAfterFinished: {{ .Values.auditDb.migration.ttlSecondsAfterFinished }}' ''"

run_case job-no-dependency-wait \
  "must wait for the audit DB and Secret" \
  "mutate ${JOB} 'name: wait-for-migration-dependencies' 'name: dependency-wait'"

run_case job-secret-not-optional \
  "must mount the audit Secret as optional" \
  "mutate ${JOB} '            optional: true' '            optional: false'"

run_case job-reads-configmap \
  "must not read release ConfigMaps" \
  "mutate ${JOB} '          env:
            # Self-contained' '          envFrom:
            - configMapRef:
                name: shared-config
          env:
            # Self-contained'"

run_case job-url-drift \
  "datasource URL drifts from the runtime ConfigMap" \
  "mutate ${JOB} '              value: {{ include \"church-platform.auditDbUrl\" . | quote }}' '              value: {{ printf \"jdbc:mysql://audit-db.example:3306/church_audit_ledger_db?useSSL=false&serverTimezone=UTC\" | quote }}'"

# --- rollout gate: Deployment waits, Job publishes after Liquibase ---------
run_case deployment-gate-removed \
  "must gate on the migration marker" \
  "mutate ${DEPLOYMENT} '- name: wait-for-migration' '- name: wait-for-marker'"

run_case deployment-gate-wrong-credential \
  "must read the marker with the runtime credential" \
  "mutate ${DEPLOYMENT} 'key: AUDIT_DB_PASSWORD' 'key: AUDIT_DB_RUNTIME_PASSWORD'"

run_case deployment-gate-revision-drift \
  "gate revision drifts" \
  "mutate ${DEPLOYMENT} 'value: {{ .Release.Revision | quote }}' 'value: \"0\"'"

run_case job-migrate-not-init \
  "must run Liquibase as an init container" \
  "mutate ${JOB} '- name: migrate' '- name: migrate-db'"

run_case job-gate-publisher-removed \
  "must publish the gate from a post-migration container" \
  "mutate ${JOB} '- name: publish-migration-gate' '- name: publish-gate'"

run_case job-gate-insert-removed \
  "must insert the gate revision marker" \
  "mutate ${JOB} 'INSERT INTO' 'REPLACE INTO'"

run_case job-gate-grant-removed \
  "must grant the runtime identity read access" \
  "mutate ${JOB} 'GRANT SELECT ON' 'GRANT UPDATE ON'"

run_case job-gate-revision-drift \
  "gate revision drifts" \
  "mutate ${JOB} 'value: {{ .Release.Revision | quote }}' 'value: \"0\"'"

echo "----"
echo "rejected: ${pass}, not rejected: ${failed}"
[[ ${failed} -eq 0 ]]
