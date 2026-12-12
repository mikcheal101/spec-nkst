#!/usr/bin/env bash
# Proves the contributions E2E stack end to end over HTTP:
#   seed category -> member discovery -> pending checkout ->
#   HMAC-signed charge.success webhook -> settled receipt.
#
# Prerequisites (runbook: specs/022-contributions-service/e2e-runbook.md):
#   docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml up -d --build
#   set -a; . e2e/contributions/.env.e2e; set +a
#
# The contributions service's E2E identity seam is the documented test bearer
# token (CallerBinding), scoped to church 1 / member 1. No real auth token is
# needed for this direct-service proof.
set -euo pipefail

# The E2E stack mounts the service under /api/v1 (SERVER_SERVLET_CONTEXT_PATH).
BASE="${CONTRIB_BASE_URL:-http://localhost:85}"
BASE="${BASE%/}/api/v1"
MEMBER_TOKEN=${CONTRIB_MEMBER_TOKEN:-test-member-token}
ADMIN_TOKEN=${CONTRIB_ADMIN_TOKEN:-test-admin-token}
WEBHOOK_SECRET=${PAYSTACK_WEBHOOK_SECRET:-whsec_test_e2e_stub}
STUB_ADMIN=${PAYSTACK_STUB_ADMIN_URL:-http://localhost:8085}
AMOUNT=500000
CURRENCY=NGN
STAMP=$(date +%Y%m%d%H%M%S)
KEY="e2e-$STAMP"
MTLS=(-H "X-Ssl-Client-Verified: SUCCESS" -H "X-Ssl-Client-CN: e2e-runner")

say() { printf '\n== %s ==\n' "$*"; }
fail() { printf 'FAIL: %s\n' "$*" >&2; exit 1; }

# Wait for the Paystack stub first: the webhook consumer verifies asynchronously
# and a missed verify leaves the contribution pending with no retry.
say "wait for Paystack stub on $STUB_ADMIN"
for _ in $(seq 1 60); do
  if curl -fsS "$STUB_ADMIN/__admin/health" >/dev/null 2>&1; then break; fi
  sleep 1
done
curl -fsS "$STUB_ADMIN/__admin/health" >/dev/null || fail "Paystack stub is not reachable"

say "seed one active category as test-admin-token"
CATEGORY_BODY=$(jq -nc --arg name "E2E Tithe $STAMP" \
  '{name:$name, type:"tithe", currency:"NGN", active:true}')
printf '$ curl -X POST %s/admin/categories -H "Authorization: Bearer %s" -d %s\n' \
  "$BASE" "$ADMIN_TOKEN" "$CATEGORY_BODY"
CATEGORY=$(curl -sS -X POST "$BASE/admin/categories" \
  -H 'Content-Type: application/json' "${MTLS[@]}" \
  -H "Authorization: Bearer $ADMIN_TOKEN" --data "$CATEGORY_BODY")
printf '%s\n' "$CATEGORY"
CATEGORY_ID=$(jq -r '.id' <<<"$CATEGORY")
[ "$CATEGORY_ID" != "null" ] || fail "category create returned no id"

say "GET /contributions/categories as test-member-token"
printf '$ curl %s/contributions/categories -H "Authorization: Bearer %s"\n' "$BASE" "$MEMBER_TOKEN"
CATEGORIES=$(curl -sS "$BASE/contributions/categories" "${MTLS[@]}" \
  -H "Authorization: Bearer $MEMBER_TOKEN")
printf '%s\n' "$CATEGORIES" | jq .
jq -e --arg id "$CATEGORY_ID" 'map(.id) | index($id) != null' <<<"$CATEGORIES" >/dev/null \
  || fail "seeded category $CATEGORY_ID not in member discovery"

say "POST /contributions (pending checkout)"
SUBMIT_BODY=$(jq -nc --arg cid "$CATEGORY_ID" \
  '{category_id:$cid, amountMinor:'"$AMOUNT"', currency:"'"$CURRENCY"'"}')
printf '$ curl -X POST %s/contributions -H "Idempotency-Key: %s" -d %s\n' \
  "$BASE" "$KEY" "$SUBMIT_BODY"
SUBMIT=$(curl -sS -X POST "$BASE/contributions" \
  -H 'Content-Type: application/json' "${MTLS[@]}" \
  -H "Authorization: Bearer $MEMBER_TOKEN" \
  -H "Idempotency-Key: $KEY" --data "$SUBMIT_BODY")
printf '%s\n' "$SUBMIT" | jq .
CONTRIB_ID=$(jq -r '.id' <<<"$SUBMIT")
REFERENCE=$(jq -r '.gateway_reference' <<<"$SUBMIT")
STATUS=$(jq -r '.status' <<<"$SUBMIT")
[ "$STATUS" = "pending" ] || fail "expected pending checkout, got $STATUS"

say "POST /internal/webhooks/paystack (HMAC-SHA512 charge.success)"
EVENT_ID=$(date +%s)
WEBHOOK_BODY=$(jq -nc --arg ref "$REFERENCE" --arg cur "$CURRENCY" \
  --argjson amount "$AMOUNT" --argjson id "$EVENT_ID" \
  '{event:"charge.success", data:{id:$id, reference:$ref, amount:$amount, currency:$cur, status:"success"}}')
SIGNATURE=$(printf '%s' "$WEBHOOK_BODY" | openssl dgst -sha512 -hmac "$WEBHOOK_SECRET" -hex | awk '{print $NF}')
printf 'body: %s\nsignature: %s\n' "$WEBHOOK_BODY" "$SIGNATURE"
WEBHOOK_CODE=$(curl -sS -o /dev/null -w '%{http_code}' -X POST \
  "$BASE/internal/webhooks/paystack" \
  -H 'Content-Type: application/json' \
  -H "X-Paystack-Signature: $SIGNATURE" \
  -H 'X-Ssl-Client-Verified: SUCCESS' -H 'X-Ssl-Client-CN: paystack-e2e' \
  --data-binary "$WEBHOOK_BODY")
printf 'HTTP %s\n' "$WEBHOOK_CODE"
[ "$WEBHOOK_CODE" = "200" ] || fail "webhook rejected with HTTP $WEBHOOK_CODE"

say "GET /contributions/$CONTRIB_ID until settled"
for _ in $(seq 1 30); do
  RECEIPT=$(curl -sS "$BASE/contributions/$CONTRIB_ID" "${MTLS[@]}" \
    -H "Authorization: Bearer $MEMBER_TOKEN")
  STATUS=$(jq -r '.status' <<<"$RECEIPT")
  [ "$STATUS" = "settled" ] && break
  sleep 1
done
printf '$ curl %s/contributions/%s -H "Authorization: Bearer %s"\n' \
  "$BASE" "$CONTRIB_ID" "$MEMBER_TOKEN"
printf '%s\n' "$RECEIPT" | jq .
[ "$STATUS" = "settled" ] || fail "receipt stayed $STATUS (expected settled)"

say "PASS: pending -> settled for contribution $CONTRIB_ID ($REFERENCE)"
