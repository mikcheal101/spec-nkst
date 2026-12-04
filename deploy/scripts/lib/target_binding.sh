#!/usr/bin/env bash
# Shared helpers that bind evidence to the artifact and the deployment target.
# Sourced by collect-promotion-evidence.sh and verify-deployment.sh so both
# compute the exact same binding strings.

chart_version() {
  awk '/^version:/{print $2; exit}' "$1/Chart.yaml"
}

app_version() {
  awk '/^appVersion:/{print $2; exit}' "$1/Chart.yaml" | tr -d '"'
}

# Stable string for the workloads' container images, taken from the fully
# rendered chart so registry prefixes, digests and init containers are all
# included. Changes whenever any deployed image reference changes.
# Usage: image_binding <chart-dir> <values-file> <namespace>
image_binding() {
  local chart="$1" values="$2" namespace="$3"
  command -v helm >/dev/null 2>&1 || { printf ''; return 0; }
  helm template church-platform "${chart}" --namespace "${namespace}" -f "${values}" 2>/dev/null | awk '
    /^kind: Deployment/ { in_deployment = 1; workload = "" }
    in_deployment && /^  name:/ { workload = $2 }
    in_deployment && /^[[:space:]]+image:/ {
      image = $2; gsub(/"/, "", image)
      if (workload != "") printf "%s=%s\n", workload, image
    }
    /^---/ { in_deployment = 0 }
  ' | paste -sd, -
}

# Helm revision of the deployed release, or "unknown" when unavailable.
live_revision() {
  local release="$1" namespace="$2" raw
  command -v helm >/dev/null 2>&1 || { printf 'unknown'; return 0; }
  if raw="$(helm get metadata "${release}" --namespace "${namespace}" -o json 2>/dev/null)"; then
    printf '%s' "${raw}" \
      | python3 -c 'import json,sys; print(json.load(sys.stdin).get("revision", "unknown"))' 2>/dev/null \
      || printf 'unknown'
    return 0
  fi
  printf 'unknown'
}
