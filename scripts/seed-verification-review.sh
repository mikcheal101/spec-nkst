#!/usr/bin/env bash
# Seed review queue for spec 026.
# Uses short sentences only.
set -euo pipefail

# Repo root is the parent of this script directory.
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT_FILE="$ROOT/seed-output/verification-review-seed.json"

AUTH_URL="${E2E_AUTH_API_URL:-http://127.0.0.1:81}"
API_URL="${E2E_API_URL:-http://127.0.0.1:82}"
SEED_USER="${SEED_ADMIN_USERNAME:-super-admin}"

CHURCH_A_NAME="${VERIFY_CHURCH_A_NAME:-VERIFY-REVIEW CHURCH A}"
CHURCH_B_NAME="${VERIFY_CHURCH_B_NAME:-VERIFY-REVIEW CHURCH B}"
CLERK_A_TEL="${VERIFY_CLERK_A_TEL:-093000000101}"
ADMIN_A_TEL="${VERIFY_ADMIN_A_TEL:-093000000102}"
MEMBER_A_TEL="${VERIFY_MEMBER_A_TEL:-093000000103}"
MEMBER_A2_TEL="${VERIFY_MEMBER_A2_TEL:-093000000105}"
MEMBER_B_TEL="${VERIFY_MEMBER_B_TEL:-093000000104}"

# Clerk A must not be Member A or Member A2. All test phones stay distinct.
if [ "$CLERK_A_TEL" = "$MEMBER_A_TEL" ] || [ "$CLERK_A_TEL" = "$MEMBER_A2_TEL" ]; then
  echo "error: clerk tel equals member tel; use distinct values." >&2
  exit 1
fi
if [ "$MEMBER_A_TEL" = "$MEMBER_A2_TEL" ]; then
  echo "error: member A tels collide; use distinct values." >&2
  exit 1
fi

# Fail fast when tools are missing.
for tool in curl jq openssl docker; do
  command -v "$tool" >/dev/null 2>&1 || { echo "error: need $tool." >&2; exit 1; }
done

# Read secret from env or from the local seed file. Never use a fixed value.
SEED_PASSWORD="${SEED_ADMIN_PASSWORD:-}"
if [ -z "$SEED_PASSWORD" ] && [ -f "$ROOT/seed-output/super-admin-temporary-password.txt" ]; then
  SEED_PASSWORD="$(tr -d ' \t\r\n' < "$ROOT/seed-output/super-admin-temporary-password.txt")"
fi
if [ -z "$SEED_PASSWORD" ]; then
  echo "error: set SEED_ADMIN_PASSWORD first." >&2
  exit 1
fi

# Read DB password from env or from the local .env file. Never print it.
DB_PASSWORD="${DB_PASSWORD:-}"
if [ -z "$DB_PASSWORD" ] && [ -f "$ROOT/.env" ]; then
  DB_PASSWORD="$(grep -E '^DB_PASSWORD=' "$ROOT/.env" | tail -n 1 | cut -d= -f2- | sed -e "s/^['\"]//" -e "s/['\"]$//" | tr -d '\r')"
fi
if [ -z "$DB_PASSWORD" ]; then
  echo "error: set DB_PASSWORD first." >&2
  exit 1
fi

api() {
  curl -fsS -m 20 "$@" || return 1
}

SUPER_TOKEN="$(api -X POST "$AUTH_URL/api/v1/auth/sign-in" \
  -H 'content-type: application/json' \
  -d "$(jq -n --arg u "$SEED_USER" --arg p "$SEED_PASSWORD" '{username:$u,password:$p}')" \
  | jq -r '.accessToken // .token // .data.accessToken // .data.token')"
if [ -z "$SUPER_TOKEN" ] || [ "$SUPER_TOKEN" = "null" ]; then
  echo "error: super-admin sign-in gave no token." >&2
  exit 1
fi

# Find a church by name, or make it. Same run twice gives same church.
ensure_church() {
  local name="$1" found
  found="$(api -G "$API_URL/api/v1/churches" \
    --data-urlencode "page=0" --data-urlencode "size=100" \
    -H "authorization: Bearer $SUPER_TOKEN" \
    | jq -r --arg n "$name" '(.data // .) | (.content // .) | .[]? | select(.name==$n) | .id' | head -n 1)"
  if [ -n "$found" ] && [ "$found" != "null" ]; then
    echo "$found"
    return 0
  fi
  api -X POST "$API_URL/api/v1/churches" \
    -H 'content-type: application/json' -H "authorization: Bearer $SUPER_TOKEN" \
    -d "$(jq -n --arg n "$name" '{name:$n,address:"1 Review Way",parentChurchId:null,status:"ACTIVE"}')" \
    | jq -r '(.data // .) | .id'
}

CHURCH_A_ID="$(ensure_church "$CHURCH_A_NAME")"
CHURCH_B_ID="$(ensure_church "$CHURCH_B_NAME")"

# Find a member by phone, or make it. Same run twice gives same member.
# Baptised members carry the full baptism record the API requires
# (BaptismRecordValidator: serialNumber, dateOfBaptism, worshipCenter,
# bibleVerse, baptisedBy, address). Serials stay fixed per seed row.
ensure_member() {
  local tel="$1" first="$2" last="$3" email="$4" church="$5" baptised="$6" admin="$7" serial="$8" found
  found="$(api -G "$API_URL/api/v1/members" \
    --data-urlencode "page=0" --data-urlencode "size=100" \
    -H "authorization: Bearer $SUPER_TOKEN" \
    | jq -r --arg t "$tel" '(.data // .) | (.content // .) | .[]? | select(.tel==$t) | .id' | head -n 1)"
  if [ -n "$found" ] && [ "$found" != "null" ]; then
    echo "$found"
    return 0
  fi
  api -X POST "$API_URL/api/v1/members" \
    -H 'content-type: application/json' -H "authorization: Bearer $SUPER_TOKEN" \
    -d "$(jq -n --arg t "$tel" --arg f "$first" --arg l "$last" --arg e "$email" \
      --argjson c "$church" --argjson b "$baptised" --argjson a "$admin" --argjson s "$serial" \
      '{tel:$t,firstName:$f,middleName:"",lastName:$l,gender:"MALE",emailAddress:$e,churchId:$c,
        address:"1 Review Way",isBaptised:$b,isAdmin:$a,
        serialNumber:$s,dateOfBaptism:"2020-06-15",worshipCenter:"Review Chapel",
        bibleVerse:"John 3:16",baptisedBy:"Review Pastor",remark:"seed 026"}')" \
    | jq -r '(.data // .) | .id'
}

CLERK_A_ID="$(ensure_member "$CLERK_A_TEL" "Review" "Clerk A" "verify-clerk-a@example.test" "$CHURCH_A_ID" true false 910101)"
ADMIN_A_ID="$(ensure_member "$ADMIN_A_TEL" "Review" "Admin A" "verify-admin-a@example.test" "$CHURCH_A_ID" true true 910102)"
MEMBER_A_ID="$(ensure_member "$MEMBER_A_TEL" "Review" "Member A" "verify-member-a@example.test" "$CHURCH_A_ID" true false 910103)"
MEMBER_A2_ID="$(ensure_member "$MEMBER_A2_TEL" "Review" "Member A2" "verify-member-a2@example.test" "$CHURCH_A_ID" true false 910104)"
MEMBER_B_ID="$(ensure_member "$MEMBER_B_TEL" "Review" "Member B" "verify-member-b@example.test" "$CHURCH_B_ID" true false 910105)"

# IDs below are interpolated into SQL and jq --argjson (both assume numbers).
# Fail closed when an API-derived ID is empty, "null", or non-numeric.
require_id() {
  local label="$1" value="$2"
  if ! [[ "$value" =~ ^[0-9]+$ ]]; then
    echo "error: $label is not a numeric id: [$value]." >&2
    exit 1
  fi
}

require_id "CHURCH_A_ID" "$CHURCH_A_ID"
require_id "CHURCH_B_ID" "$CHURCH_B_ID"
require_id "CLERK_A_ID" "$CLERK_A_ID"
require_id "ADMIN_A_ID" "$ADMIN_A_ID"
require_id "MEMBER_A_ID" "$MEMBER_A_ID"
require_id "MEMBER_A2_ID" "$MEMBER_A2_ID"
require_id "MEMBER_B_ID" "$MEMBER_B_ID"

# Wait for the linked auth user. Member rows link async via events.
member_user_id() {
  api -H "authorization: Bearer $SUPER_TOKEN" "$API_URL/api/v1/members/$1" \
    | jq -r '(.data // .) | .userId // empty'
}
wait_user_id() {
  local id="$1" uid="" i
  for i in $(seq 1 60); do
    uid="$(member_user_id "$id" || true)"
    if [ -n "$uid" ]; then echo "$uid"; return 0; fi
    sleep 2
  done
  echo "error: member $id has no linked user; check the event bus." >&2
  return 1
}

CLERK_A_USER="$(wait_user_id "$CLERK_A_ID")"
ADMIN_A_USER="$(wait_user_id "$ADMIN_A_ID")"
MEMBER_A_USER="$(wait_user_id "$MEMBER_A_ID")"
MEMBER_A2_USER="$(wait_user_id "$MEMBER_A2_ID")"
MEMBER_B_USER="$(wait_user_id "$MEMBER_B_ID")"

# Clerk A reviews Church A only. Scope first, then role, both idempotent.
# Role must sit in MemberVerificationGuards ADMIN_AUTHORITIES. ERole has no
# CLERK value, so CHURCH_ADMIN is the least role the guards accept.
api -X POST "$API_URL/api/v1/users/$CLERK_A_USER/church-scopes" \
  -H 'content-type: application/json' -H "authorization: Bearer $SUPER_TOKEN" \
  -d "$(jq -n --argjson c "$CHURCH_A_ID" '{churchId:$c}')" >/dev/null
api -X POST "$AUTH_URL/api/v1/users/$CLERK_A_USER/roles/CHURCH_ADMIN" \
  -H 'content-type: application/json' -H "authorization: Bearer $SUPER_TOKEN" \
  -d '{}' >/dev/null

# Make a strong random password. No fixed default is ever used.
gen_password() {
  printf 'Aa1!%s' "$(openssl rand -base64 21 | tr -d '/+=\n' | cut -c1-24)"
}

# Give a user a fresh usable password and return it.
provision_password() {
  local username="$1" user_id="$2" next temp step token
  step="$(api -X POST "$AUTH_URL/api/v1/auth/step-up" \
    -H 'content-type: application/json' -H "authorization: Bearer $SUPER_TOKEN" \
    -d "$(jq -n --arg p "$SEED_PASSWORD" '{password:$p}')" \
    | jq -r '.stepUpToken // .data.stepUpToken')"
  temp="$(api -X POST "$AUTH_URL/api/v1/users/$user_id/credential/reset" \
    -H 'content-type: application/json' -H "authorization: Bearer $SUPER_TOKEN" \
    -d "$(jq -n --arg s "$step" '{stepUpToken:$s}')" \
    | jq -r '.temporaryPassword // .data.temporaryPassword // .credential.temporaryPassword')"
  token="$(api -X POST "$AUTH_URL/api/v1/auth/sign-in" \
    -H 'content-type: application/json' \
    -d "$(jq -n --arg u "$username" --arg p "$temp" '{username:$u,password:$p}')" \
    | jq -r '.accessToken // .token // .data.accessToken // .data.token')"
  next="$(gen_password)"
  api -X POST "$AUTH_URL/api/v1/auth/first-login/change-password" \
    -H 'content-type: application/json' -H "authorization: Bearer $token" \
    -d "$(jq -n --arg c "$temp" --arg n "$next" '{currentPassword:$c,newPassword:$n,confirmPassword:$n}')" >/dev/null
  echo "$next"
}

CLERK_A_PW="$(provision_password "$CLERK_A_TEL" "$CLERK_A_USER")"
ADMIN_A_PW="$(provision_password "$ADMIN_A_TEL" "$ADMIN_A_USER")"
MEMBER_A_PW="$(provision_password "$MEMBER_A_TEL" "$MEMBER_A_USER")"
MEMBER_A2_PW="$(provision_password "$MEMBER_A2_TEL" "$MEMBER_A2_USER")"
MEMBER_B_PW="$(provision_password "$MEMBER_B_TEL" "$MEMBER_B_USER")"

# Mark the three test members as pending. US2 needs two serial Church-A rows.
# Touch only these three rows.
sql() {
  docker exec -e MYSQL_PWD="$DB_PASSWORD" -i identity-api-db \
    mysql -usa -D church_api_db -N -e "$1"
}
sql "INSERT INTO member_verification_status (member_id, status, effective_at, version) VALUES \
  ($MEMBER_A_ID, 'pending_verification', UTC_TIMESTAMP(), 1), \
  ($MEMBER_A2_ID, 'pending_verification', UTC_TIMESTAMP(), 1), \
  ($MEMBER_B_ID, 'pending_verification', UTC_TIMESTAMP(), 1) \
  ON DUPLICATE KEY UPDATE status='pending_verification', rejection_reasons=NULL, \
  correction_steps=NULL, effective_at=UTC_TIMESTAMP();"

STATUS_A="$(sql "SELECT status FROM member_verification_status WHERE member_id=$MEMBER_A_ID;")"
STATUS_A2="$(sql "SELECT status FROM member_verification_status WHERE member_id=$MEMBER_A2_ID;")"
STATUS_B="$(sql "SELECT status FROM member_verification_status WHERE member_id=$MEMBER_B_ID;")"
if [ "$STATUS_A" != "pending_verification" ] || [ "$STATUS_A2" != "pending_verification" ] || [ "$STATUS_B" != "pending_verification" ]; then
  echo "error: pending state not set ($STATUS_A / $STATUS_A2 / $STATUS_B)." >&2
  exit 1
fi

mkdir -p "$(dirname "$OUT_FILE")"
jq -n \
  --arg ca "$CHURCH_A_ID" --arg cb "$CHURCH_B_ID" \
  --arg clk "$CLERK_A_ID" --arg adm "$ADMIN_A_ID" --arg ma "$MEMBER_A_ID" --arg ma2 "$MEMBER_A2_ID" --arg mb "$MEMBER_B_ID" \
  --arg ct "$CLERK_A_TEL" --arg at "$ADMIN_A_TEL" --arg mt "$MEMBER_A_TEL" --arg mt2 "$MEMBER_A2_TEL" --arg bt "$MEMBER_B_TEL" \
  --arg cp "$CLERK_A_PW" --arg ap "$ADMIN_A_PW" --arg mp "$MEMBER_A_PW" --arg mp2 "$MEMBER_A2_PW" --arg bp "$MEMBER_B_PW" \
  '{churchA:{id:$ca}, churchB:{id:$cb},
    clerkA:{memberId:$clk,username:$ct,password:$cp},
    adminA:{memberId:$adm,username:$at,password:$ap},
    memberA:{memberId:$ma,username:$mt,password:$mp},
    memberA2:{memberId:$ma2,username:$mt2,password:$mp2},
    memberB:{memberId:$mb,username:$bt,password:$bp}}' > "$OUT_FILE"
chmod 600 "$OUT_FILE"

echo "seed ok: church A $CHURCH_A_ID, church B $CHURCH_B_ID."
echo "seed ok: clerk A $CLERK_A_ID, admin A $ADMIN_A_ID, member A $MEMBER_A_ID ($STATUS_A), member A2 $MEMBER_A2_ID ($STATUS_A2), member B $MEMBER_B_ID ($STATUS_B)."
echo "seed ok: clerk A holds CHURCH_ADMIN plus Church-A scope only."
echo "ids and passwords are in $OUT_FILE (mode 600, do not commit)."
echo "next: sign in as clerk A, then call GET /api/v1/churches/$CHURCH_A_ID/verifications?state=pending_verification."
