#!/usr/bin/env bash
# Static guard for the web gateway nginx trust boundary.
#
# nginx inherits proxy_set_header from the server level only when a location
# declares none of its own. A location that proxies and re-declares headers can
# therefore silently drop the server-level X-Ssl-Client-* clears and forward
# client-supplied identity headers to the mTLS backends (audit-ledger trusts
# them when no certificate chain is present; contributions-service trusts them
# when trust-headers is enabled). This script renders the chart (or reads an
# existing render) and fails on that pattern.
#
# It also rejects forwarding a client-supplied X-Forwarded-Proto.
#
# Usage: check-web-nginx-trust-boundary.sh [RENDERED_YAML] [--values FILE]
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"
CHART_DIR="${REPO_ROOT}/deploy/helm/church-platform"
RELEASE="${RELEASE:-church-platform}"

RENDER_FILE=""
VALUES_ARGS=()

usage() {
  cat <<'EOF'
Usage: check-web-nginx-trust-boundary.sh [RENDERED_YAML] [--values FILE]

  RENDERED_YAML  optional helm template output to inspect. When omitted the
                 chart is rendered with helm (plus any --values files).
  --values FILE  extra values file passed to helm template
EOF
}

log()  { printf '[web-nginx-trust] %s\n' "$*"; }
fail() { printf '[web-nginx-trust] ERROR: %s\n' "$*" >&2; exit 1; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --values) VALUES_ARGS+=(--values "$2"); shift 2 ;;
    -h|--help) usage; exit 0 ;;
    -*) fail "unknown argument: $1" ;;
    *)
      [[ -z "${RENDER_FILE}" ]] || fail "only one rendered manifest may be given"
      RENDER_FILE="$1"
      shift
      ;;
  esac
done

WORK_DIR="$(mktemp -d "${TMPDIR:-/tmp}/web-nginx-trust.XXXXXX")"
trap 'rm -rf "${WORK_DIR}"' EXIT

if [[ -z "${RENDER_FILE}" ]]; then
  command -v helm >/dev/null 2>&1 || fail "helm is required when no render is supplied"
  RENDER_FILE="${WORK_DIR}/render.yaml"
  helm template "${RELEASE}" "${CHART_DIR}" \
    ${VALUES_ARGS[@]+"${VALUES_ARGS[@]}"} >"${RENDER_FILE}"
fi
[[ -f "${RENDER_FILE}" ]] || fail "render not found: ${RENDER_FILE}"

NGINX_CONF="${WORK_DIR}/default.conf"
awk '
  function indent_of(s,   m) { match(s, /^ */); return RLENGTH }
  /default\.conf:[[:space:]]*\|/ { inblock = 1; base = indent_of($0) + 2; next }
  inblock {
    if ($0 ~ /^[[:space:]]*$/) { print ""; next }
    if (indent_of($0) < base) exit
    print substr($0, base + 1)
  }
' "${RENDER_FILE}" >"${NGINX_CONF}"

[[ -s "${NGINX_CONF}" ]] || fail "could not extract default.conf from the render"
grep -q 'proxy_pass' "${NGINX_CONF}" || fail "no proxy_pass found; the nginx extraction looks wrong"

# A client-supplied X-Forwarded-Proto must never be trusted at this hop.
if grep -n 'http_x_forwarded_proto' "${NGINX_CONF}"; then
  fail "the web gateway forwards a client-supplied X-Forwarded-Proto; derive it from \$scheme"
fi

log "checking $(grep -c 'proxy_pass' "${NGINX_CONF}") proxying locations in ${RENDER_FILE}"

awk '
  function strip_quotes(s,   out, i, c, q) {
    out = ""; q = ""
    for (i = 1; i <= length(s); i++) {
      c = substr(s, i, 1)
      if (q != "") { if (c == q) q = ""; continue }
      if (c == "\"" || c == "\047") { q = c; continue }
      out = out c
    }
    return out
  }
  function brace_delta(s,   i, c, d) {
    d = 0
    for (i = 1; i <= length(s); i++) {
      c = substr(s, i, 1)
      if (c == "{") d++
      else if (c == "}") d--
    }
    return d
  }
  BEGIN {
    depth = 0; in_loc = 0; errors = 0; saw_location = 0
    server_clear_verified = 0; server_clear_cn = 0
    # An empty header value, written as "" or pair of single quotes. Built as a
    # string because a literal single quote cannot appear in a shell-quoted awk
    # program.
    empty_value = "(\"\"|" "\047\047" ")"
    verified_clear = "^[[:space:]]*proxy_set_header[[:space:]]+X-Ssl-Client-Verified[[:space:]]+" empty_value "[[:space:]]*;"
    cn_clear = "^[[:space:]]*proxy_set_header[[:space:]]+X-Ssl-Client-CN[[:space:]]+" empty_value "[[:space:]]*;"
  }
  {
    raw = $0
    clean = strip_quotes(raw)

    if (!in_loc) {
      if (raw ~ verified_clear) server_clear_verified = 1
      if (raw ~ cn_clear) server_clear_cn = 1
      if (raw ~ /^[[:space:]]*location[[:space:]]/ && clean ~ /\{/) {
        saw_location = 1; in_loc = 1; loc_depth = depth; loc_line = NR
        has_proxy = 0; has_headers = 0; clear_verified = 0; clear_cn = 0
      }
    } else {
      if (raw ~ /^[[:space:]]*proxy_pass[[:space:]]/) has_proxy = 1
      if (raw ~ /^[[:space:]]*proxy_set_header[[:space:]]/) {
        has_headers = 1
        if (raw ~ verified_clear) clear_verified = 1
        if (raw ~ cn_clear) clear_cn = 1
      }
    }

    depth += brace_delta(clean)

    if (in_loc && depth <= loc_depth) {
      if (has_proxy && has_headers && !(clear_verified && clear_cn)) {
        printf "ERROR: %s:%d: location with proxy_pass overrides proxy_set_header without both X-Ssl-Client-Verified and X-Ssl-Client-CN clears\n", FILENAME, loc_line > "/dev/stderr"
        errors++
      }
      in_loc = 0
    }
  }
  END {
    if (in_loc) { print "ERROR: unterminated location block" > "/dev/stderr"; errors++ }
    if (depth != 0) { printf "ERROR: unbalanced braces (depth %d)\n", depth > "/dev/stderr"; errors++ }
    if (!saw_location) { print "ERROR: no location blocks parsed" > "/dev/stderr"; errors++ }
    if (!server_clear_verified || !server_clear_cn) {
      print "ERROR: server-level X-Ssl-Client-Verified/X-Ssl-Client-CN clears are missing; a proxying location without its own proxy_set_header would forward client identity headers" > "/dev/stderr"
      errors++
    }
    exit (errors > 0 ? 1 : 0)
  }
' "${NGINX_CONF}"

log "OK"
