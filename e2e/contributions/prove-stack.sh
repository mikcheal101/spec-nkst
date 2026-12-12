#!/usr/bin/env bash
# Proves the contributions E2E stack end to end over HTTP (E2E-only):
#   stub capabilities -> seed category -> member discovery -> pending
#   checkout -> bad-signature 401 (still pending) -> HMAC-signed
#   charge.success webhook -> settled receipt -> webhook replay (still
#   settled, one row) -> conflicting Idempotency-Key reuse 409 ->
#   cross-church read 403 with zero rows.
#
# Prerequisites (runbook: specs/022-contributions-service/e2e-runbook.md):
#   docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml up -d --build
#   set -a; . e2e/contributions/.env.e2e; set +a
#
# The contributions service's E2E identity seam is the documented test bearer
# token (CallerBinding), scoped to church 1 / member 1. No real auth token is
# needed for this direct-service proof. Test tokens work ONLY against the
# E2E compose override (which sets CONTRIB_AUTH_TEST_TOKENS_ENABLED=true and
# CONTRIB_MTLS_TRUST_HEADERS=true); never point this script at a real host.
#
# Amount/currency coupling: the WireMock verify stub answers GET
# /transaction/verify/{reference}, which carries no body, so the request
# contributes only its reference (templated into the stub reply). The stub
# returns the fixed E2E amount/currency below; the "stub verify echoes
# submit" leg asserts the stub and this script agree. Change AMOUNT/CURRENCY
# here and the stub mapping together, never one side alone.
set -euo pipefail

# Required secrets: fail fast with the exact sourcing fix.
: "${PAYSTACK_WEBHOOK_SECRET:?PAYSTACK_WEBHOOK_SECRET is not set. Run: set -a; . e2e/contributions/.env.e2e; set +a}"
: "${DB_PASSWORD:?DB_PASSWORD is not set. Source the repo root .env first: set -a; . .env; set +a (or export DB_PASSWORD).}"
command -v docker >/dev/null 2>&1 || { printf 'FAIL: docker is required for the row-count legs\n' >&2; exit 1; }

# The E2E stack mounts the service under /api/v1 (SERVER_SERVLET_CONTEXT_PATH).
BASE="${CONTRIB_BASE_URL:-http://localhost:85}"
BASE="${BASE%/}/api/v1"
MEMBER_TOKEN=${CONTRIB_MEMBER_TOKEN:-test-member-token}
ADMIN_TOKEN=${CONTRIB_ADMIN_TOKEN:-test-admin-token}
SUPER_TOKEN=${CONTRIB_SUPER_ADMIN_TOKEN:-test-super-admin-token}
STUB_ADMIN=${PAYSTACK_STUB_ADMIN_URL:-http://localhost:8085}
STUB_KEY=${PAYSTACK_SECRET_KEY:-sk_test_e2e_stub}
AMOUNT=500000
CURRENCY=NGN
# Unique per run (pid + randomness + time): reruns never collide with
# idempotency keys, category names, or webhook dedupe ids.
RUN="$$-$RANDOM-$(date +%s)"
KEY="e2e-$RUN"
CATEGORY_NAME="E2E Tithe $RUN"
EVENT_ID="e2e-$RUN"
FLAKY_REF="e2e-flaky-$RUN"
UNKNOWN_REF="unknown-$RUN"
FAILED_REF="$RUN-unverified"
MTLS=(-H "X-Ssl-Client-Verified: SUCCESS" -H "X-Ssl-Client-CN: e2e-runner")
CURL_OPTS=(--max-time 15 -sS)

TMPD=$(mktemp -d)
trap 'rm -rf "$TMPD"' EXIT

say() { printf '\n== %s ==\n' "$*"; }
fail() { printf 'FAIL: %s\n' "$*" >&2; exit 1; }
expect_code() { # expect_code <want> <got> <leg>
  [ "$2" = "$1" ] || fail "$3: expected HTTP $1, got HTTP $2"
}

# GET one receipt body for assertions.
get_receipt() { # <id> <outfile>
  curl "${CURL_OPTS[@]}" -o "$2" -w '%{http_code}' \
    "$BASE/contributions/$1" "${MTLS[@]}" \
    -H "Authorization: Bearer $MEMBER_TOKEN"
}

# --- stub capabilities -------------------------------------------------------
say "wait for Paystack stub on $STUB_ADMIN"
for _ in $(seq 1 60); do
  if [ "$(curl "${CURL_OPTS[@]}" -o /dev/null -w '%{http_code}' "$STUB_ADMIN/__admin/health")" = "200" ]; then break; fi
  sleep 1
done
expect_code 200 "$(curl "${CURL_OPTS[@]}" -o /dev/null -w '%{http_code}' "$STUB_ADMIN/__admin/health")" "paystack stub health"

say "reset WireMock scenarios (rerun determinism for the retry mapping)"
expect_code 200 "$(curl "${CURL_OPTS[@]}" -o /dev/null -w '%{http_code}' -X POST "$STUB_ADMIN/__admin/scenarios/reset")" "scenario reset"

say "stub: initialize without Authorization -> 401"
CODE=$(curl "${CURL_OPTS[@]}" -o "$TMPD/noauth-init.json" -w '%{http_code}' -X POST \
  "$STUB_ADMIN/transaction/initialize" -H 'Content-Type: application/json' --data '{}')
expect_code 401 "$CODE" "initialize without auth"
jq -e '.status == false' "$TMPD/noauth-init.json" >/dev/null \
  || fail "initialize without auth: expected status:false"

say "stub: verify without Authorization -> 401"
CODE=$(curl "${CURL_OPTS[@]}" -o "$TMPD/noauth-verify.json" -w '%{http_code}' \
  "$STUB_ADMIN/transaction/verify/$UNKNOWN_REF")
expect_code 401 "$CODE" "verify without auth"

say "stub: unknown reference -> 404"
CODE=$(curl "${CURL_OPTS[@]}" -o "$TMPD/unknown.json" -w '%{http_code}' \
  "$STUB_ADMIN/transaction/verify/$UNKNOWN_REF" -H "Authorization: Bearer $STUB_KEY")
expect_code 404 "$CODE" "unknown reference"
jq -e '.status == false' "$TMPD/unknown.json" >/dev/null \
  || fail "unknown reference: expected status:false"

say "stub: failed payment reference -> 200 with success:false"
CODE=$(curl "${CURL_OPTS[@]}" -o "$TMPD/failed.json" -w '%{http_code}' \
  "$STUB_ADMIN/transaction/verify/$FAILED_REF" -H "Authorization: Bearer $STUB_KEY")
expect_code 200 "$CODE" "failed payment"
jq -e '.status == false and .data.status == "failed"' "$TMPD/failed.json" >/dev/null \
  || fail "failed payment: expected success:false body"

say "stub: flaky reference fails once, then recovers (backend retry path)"
CODE=$(curl "${CURL_OPTS[@]}" -o "$TMPD/flaky1.json" -w '%{http_code}' \
  "$STUB_ADMIN/transaction/verify/$FLAKY_REF" -H "Authorization: Bearer $STUB_KEY")
expect_code 500 "$CODE" "flaky first attempt"
CODE=$(curl "${CURL_OPTS[@]}" -o "$TMPD/flaky2.json" -w '%{http_code}' \
  "$STUB_ADMIN/transaction/verify/$FLAKY_REF" -H "Authorization: Bearer $STUB_KEY")
expect_code 200 "$CODE" "flaky recovered"
jq -e --arg ref "$FLAKY_REF" '.status == true and .data.reference == $ref' "$TMPD/flaky2.json" >/dev/null \
  || fail "flaky recovered: expected success for $FLAKY_REF"

# --- happy path --------------------------------------------------------------
say "seed one active category as test-admin-token"
CATEGORY_BODY=$(jq -nc --arg name "$CATEGORY_NAME" \
  '{name:$name, type:"tithe", currency:"NGN", active:true}')
printf '$ curl -X POST %s/admin/categories -H "Authorization: Bearer %s" -d %s\n' \
  "$BASE" "$ADMIN_TOKEN" "$CATEGORY_BODY"
CODE=$(curl "${CURL_OPTS[@]}" -o "$TMPD/category.json" -w '%{http_code}' -X POST "$BASE/admin/categories" \
  -H 'Content-Type: application/json' "${MTLS[@]}" \
  -H "Authorization: Bearer $ADMIN_TOKEN" --data "$CATEGORY_BODY")
printf '%s\n' "$(cat "$TMPD/category.json")"
expect_code 201 "$CODE" "category create"
CATEGORY_ID=$(jq -r '.id' "$TMPD/category.json")
[ "$CATEGORY_ID" != "null" ] && [ -n "$CATEGORY_ID" ] || fail "category create returned no id"

say "GET /contributions/categories as test-member-token"
CODE=$(curl "${CURL_OPTS[@]}" -o "$TMPD/categories.json" -w '%{http_code}' \
  "$BASE/contributions/categories" "${MTLS[@]}" \
  -H "Authorization: Bearer $MEMBER_TOKEN")
expect_code 200 "$CODE" "category discovery"
jq . "$TMPD/categories.json"
jq -e --arg id "$CATEGORY_ID" 'map(.id) | index($id) != null' "$TMPD/categories.json" >/dev/null \
  || fail "seeded category $CATEGORY_ID not in member discovery"

say "POST /contributions (pending checkout)"
SUBMIT_BODY=$(jq -nc --arg cid "$CATEGORY_ID" \
  --argjson amount "$AMOUNT" --arg cur "$CURRENCY" \
  '{category_id:$cid, amountMinor:$amount, currency:$cur}')
printf '$ curl -X POST %s/contributions -H "Idempotency-Key: %s" -d %s\n' \
  "$BASE" "$KEY" "$SUBMIT_BODY"
CODE=$(curl "${CURL_OPTS[@]}" -o "$TMPD/submit.json" -w '%{http_code}' -X POST "$BASE/contributions" \
  -H 'Content-Type: application/json' "${MTLS[@]}" \
  -H "Authorization: Bearer $MEMBER_TOKEN" \
  -H "Idempotency-Key: $KEY" --data "$SUBMIT_BODY")
expect_code 201 "$CODE" "pending checkout"
jq . "$TMPD/submit.json"
CONTRIB_ID=$(jq -r '.id' "$TMPD/submit.json")
REFERENCE=$(jq -r '.gateway_reference' "$TMPD/submit.json")
STATUS=$(jq -r '.status' "$TMPD/submit.json")
[ "$STATUS" = "pending" ] || fail "expected pending checkout, got $STATUS"
[[ "$REFERENCE" =~ ^[A-Za-z0-9_.-]+$ ]] || fail "unexpected gateway reference shape"

say "stub: verify echoes this run's reference, amount and currency"
CODE=$(curl "${CURL_OPTS[@]}" -o "$TMPD/echo.json" -w '%{http_code}' \
  "$STUB_ADMIN/transaction/verify/$REFERENCE" -H "Authorization: Bearer $STUB_KEY")
expect_code 200 "$CODE" "stub verify echoes submit"
jq -e --arg ref "$REFERENCE" --argjson amount "$AMOUNT" --arg cur "$CURRENCY" \
  '.status == true and .data.reference == $ref and .data.amount == $amount and .data.currency == $cur' \
  "$TMPD/echo.json" >/dev/null \
  || fail "stub verify does not echo reference/amount/currency"

# --- negative: bad signature -------------------------------------------------
say "NEGATIVE: webhook with a bad signature -> 401, contribution still pending"
BAD_BODY=$(jq -nc --arg ref "$REFERENCE" --arg cur "$CURRENCY" \
  --argjson amount "$AMOUNT" \
  '{event:"charge.success", data:{id:"bad-'"$RUN"'", reference:$ref, amount:$amount, currency:$cur, status:"success"}}')
CODE=$(curl "${CURL_OPTS[@]}" -o "$TMPD/badhook.json" -w '%{http_code}' -X POST \
  "$BASE/internal/webhooks/paystack" \
  -H 'Content-Type: application/json' \
  -H "X-Paystack-Signature: $(printf '0%.0s' {1..128})" \
  -H 'X-Ssl-Client-Verified: SUCCESS' -H 'X-Ssl-Client-CN: paystack-e2e' \
  --data-binary "$BAD_BODY")
expect_code 401 "$CODE" "bad signature webhook"
jq -e '.code == "NO_IDENTITY"' "$TMPD/badhook.json" >/dev/null \
  || fail "bad signature: expected NO_IDENTITY body"
CODE=$(get_receipt "$CONTRIB_ID" "$TMPD/after-bad.json")
expect_code 200 "$CODE" "receipt after bad webhook"
[ "$(jq -r '.status' "$TMPD/after-bad.json")" = "pending" ] \
  || fail "bad signature webhook changed status (expected still pending)"

# --- settle ------------------------------------------------------------------
say "POST /internal/webhooks/paystack (HMAC-SHA512 charge.success)"
WEBHOOK_BODY=$(jq -nc --arg ref "$REFERENCE" --arg cur "$CURRENCY" \
  --argjson amount "$AMOUNT" --arg eid "$EVENT_ID" \
  '{event:"charge.success", data:{id:$eid, reference:$ref, amount:$amount, currency:$cur, status:"success"}}')
SIGNATURE=$(printf '%s' "$WEBHOOK_BODY" | openssl dgst -sha512 -hmac "$PAYSTACK_WEBHOOK_SECRET" -hex | awk '{print $NF}')
printf 'body: %s\nsignature: %s\n' "$WEBHOOK_BODY" "$SIGNATURE"
CODE=$(curl "${CURL_OPTS[@]}" -o "$TMPD/webhook.json" -w '%{http_code}' -X POST \
  "$BASE/internal/webhooks/paystack" \
  -H 'Content-Type: application/json' \
  -H "X-Paystack-Signature: $SIGNATURE" \
  -H 'X-Ssl-Client-Verified: SUCCESS' -H 'X-Ssl-Client-CN: paystack-e2e' \
  --data-binary "$WEBHOOK_BODY")
printf 'HTTP %s\n' "$CODE"
expect_code 200 "$CODE" "charge.success webhook"

say "GET /contributions/$CONTRIB_ID until settled"
for _ in $(seq 1 30); do
  CODE=$(get_receipt "$CONTRIB_ID" "$TMPD/receipt.json")
  expect_code 200 "$CODE" "receipt poll"
  STATUS=$(jq -r '.status' "$TMPD/receipt.json")
  [ "$STATUS" = "settled" ] && break
  sleep 1
done
printf '$ curl %s/contributions/%s -H "Authorization: Bearer %s"\n' \
  "$BASE" "$CONTRIB_ID" "$MEMBER_TOKEN"
jq . "$TMPD/receipt.json"
[ "$STATUS" = "settled" ] || fail "receipt stayed $STATUS (expected settled)"

# --- negative: replayed webhook ----------------------------------------------
say "NEGATIVE: replay the same webhook -> 200, still settled, exactly one row"
CODE=$(curl "${CURL_OPTS[@]}" -o "$TMPD/replay.json" -w '%{http_code}' -X POST \
  "$BASE/internal/webhooks/paystack" \
  -H 'Content-Type: application/json' \
  -H "X-Paystack-Signature: $SIGNATURE" \
  -H 'X-Ssl-Client-Verified: SUCCESS' -H 'X-Ssl-Client-CN: paystack-e2e' \
  --data-binary "$WEBHOOK_BODY")
expect_code 200 "$CODE" "webhook replay"
sleep 2
CODE=$(get_receipt "$CONTRIB_ID" "$TMPD/after-replay.json")
expect_code 200 "$CODE" "receipt after replay"
[ "$(jq -r '.status' "$TMPD/after-replay.json")" = "settled" ] \
  || fail "webhook replay unsettled the receipt"
[ "$(jq -r '.id' "$TMPD/after-replay.json")" = "$CONTRIB_ID" ] \
  || fail "webhook replay forked a second contribution row (id changed)"
CONTRIB_ROWS=$(MYSQL_PWD="$DB_PASSWORD" docker exec -i -e MYSQL_PWD identity-contributions-db \
  mysql -u sa -N -B church_contributions_db \
  -e "SELECT COUNT(*) FROM contribution WHERE gateway_reference = '$REFERENCE';")
RECON_ROWS=$(MYSQL_PWD="$DB_PASSWORD" docker exec -i -e MYSQL_PWD identity-contributions-db \
  mysql -u sa -N -B church_contributions_db \
  -e "SELECT COUNT(*) FROM payment_reconciliation WHERE gateway_reference = '$REFERENCE';")
[ "$CONTRIB_ROWS" = "1" ] || fail "expected exactly 1 contribution row, got $CONTRIB_ROWS"
[ "$RECON_ROWS" = "1" ] || fail "expected exactly 1 reconciliation row, got $RECON_ROWS"

# --- negative: conflicting idempotency-key reuse ------------------------------
say "NEGATIVE: reuse Idempotency-Key with a new amount -> 409, no new row"
CLASH_BODY=$(jq -nc --arg cid "$CATEGORY_ID" \
  --argjson amount "$((AMOUNT + 1))" --arg cur "$CURRENCY" \
  '{category_id:$cid, amountMinor:$amount, currency:$cur}')
CODE=$(curl "${CURL_OPTS[@]}" -o "$TMPD/clash.json" -w '%{http_code}' -X POST "$BASE/contributions" \
  -H 'Content-Type: application/json' "${MTLS[@]}" \
  -H "Authorization: Bearer $MEMBER_TOKEN" \
  -H "Idempotency-Key: $KEY" --data "$CLASH_BODY")
expect_code 409 "$CODE" "conflicting idempotency-key reuse"
jq -e '.code == "REFERENCE_CONFLICT"' "$TMPD/clash.json" >/dev/null \
  || fail "key clash: expected REFERENCE_CONFLICT body"

# --- negative: cross-church read ------------------------------------------------
say "NEGATIVE: out-of-scope (cross-church) read -> 403 with zero rows"
CODE=$(curl "${CURL_OPTS[@]}" -o "$TMPD/xchurch.json" -w '%{http_code}' \
  "$BASE/contributions/$CONTRIB_ID" "${MTLS[@]}" \
  -H "Authorization: Bearer $SUPER_TOKEN")
expect_code 403 "$CODE" "cross-church receipt read"
grep -q "$REFERENCE" "$TMPD/xchurch.json" \
  && fail "cross-church read disclosed the gateway reference"
CODE=$(curl "${CURL_OPTS[@]}" -o "$TMPD/xchurch-list.json" -w '%{http_code}' \
  "$BASE/contributions/categories" "${MTLS[@]}" \
  -H "Authorization: Bearer $SUPER_TOKEN")
expect_code 403 "$CODE" "cross-church category list"
grep -q "$CATEGORY_NAME" "$TMPD/xchurch-list.json" \
  && fail "cross-church list disclosed category rows"

say "PASS: pending -> settled for contribution $CONTRIB_ID ($REFERENCE); negatives held (401/200-once/409/403)"
