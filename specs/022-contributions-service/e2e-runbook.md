# E2E Runbook: Contributions Stack With Paystack Stub

Task T063 (part 1 of 2: the E2E stack). Part 2 is the Detox giving spec.

The stack is additive. It reuses the running `church-management` compose project
(Kafka, Redis, auth, api-service, announcement) and adds only:

| Service | Container | Host port | Purpose |
|---|---|---|---|
| `contributions-service` | `identity-contributions-service` | `85` | Built from `src/api/contributions-service/Dockerfile` |
| `contributions-db` | `identity-contributions-db` | `127.0.0.1:3310` | MySQL 8, isolated `church_contributions_db` |
| `paystack-stub` | `identity-paystack-stub` | `127.0.0.1:8085` | WireMock 3.13.1 (E2E only) |

Files:

- `docker-compose.yaml` - service, database, `church_contributions_db` volume.
- `docker-compose.e2e.yaml` - Paystack stub, `/api/v1` prefix, stub gateway env.
- `src/api/contributions-service/Dockerfile` - multi-stage Maven/Java 25 build.
- `e2e/contributions/wiremock/mappings/` - Paystack stub behaviour.
- `e2e/contributions/env.e2e.example` - E2E-only values (copy, never commit).
- `e2e/contributions/prove-stack.sh` - the end-to-end proof below.
- `e2e/contributions/mobile-api-bridge.js` - E2E-only mobile API bridge
  (section 8).

## 1. Bring Up

`docker-compose.e2e.yaml` is merged on top of the base file. The base `.env` still
supplies `DB_PASSWORD`, `DB_ROOT_PASSWORD`, `JWT_SECRET`, `INTERNAL_AUTH_TOKEN`.

```bash
cp e2e/contributions/env.e2e.example e2e/contributions/.env.e2e
set -a; . e2e/contributions/.env.e2e; set +a

docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml config >/dev/null   # validated
docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml up -d --build
```

Resulting state:

```text
identity-contributions-db        mysql:8.0                     Up (healthy)   127.0.0.1:3310->3306/tcp
identity-contributions-service   church-management-contributions-service Up (healthy)   0.0.0.0:85->85/tcp
identity-paystack-stub           wiremock/wiremock:3.13.1      Up (healthy)   127.0.0.1:8085->8080/tcp
```

`docker compose config` exits 0 for both the base file and the merged E2E file.

## 2. Identity Model

The contributions service authenticates with `MtlsAuthFilter`. When TLS terminates
upstream, the filter trusts `X-Ssl-Client-Verified: SUCCESS` plus
`X-Ssl-Client-CN: <service>` (otherwise a verified client certificate chain).

Direct E2E calls also use the documented test identities compiled into the service
(never secrets):

| Variable | Bearer token | Caller | Church scope |
|---|---|---|---|
| `TEST_MEMBER_TOKEN` | `test-member-token` | `member-1` | 1 |
| `TEST_ADMIN_TOKEN` | `test-admin-token` | `admin-1` (church-admin) | 1 |
| `TEST_SUPER_ADMIN_TOKEN` | `test-super-admin-token` | `root-1` (super-admin) | any |

```bash
TEST_MEMBER_TOKEN=test-member-token
TEST_ADMIN_TOKEN=test-admin-token
TEST_SUPER_ADMIN_TOKEN=test-super-admin-token
```

These bearer values authenticate only against the E2E compose override. The
override excludes the Spring Boot security auto-configuration and enables the
compiled test identities. Production rejects these values.

Paths: the base compose serves the controller root paths (`/contributions`). The
E2E override sets `SERVER_SERVLET_CONTEXT_PATH=/api/v1`, matching the mobile client
(`src/mobile/src/hooks/contributionSubmitApi.ts`). Mobile and the proof call
`/api/v1/contributions*`.

E2E-only security bridge: `docker-compose.e2e.yaml` excludes the Spring Boot default
servlet web security auto-configuration. Without that, Boot's fallback chain demands
HTTP Basic plus CSRF before `MtlsAuthFilter` ever runs (verified: `401` with
`WWW-Authenticate: Basic`). The mTLS filter still enforces identity headers on every
non-actuator request. This is a test bridge, not a production configuration; see
"Known Gaps".

## 3. Paystack Stub

WireMock 3.13.1, mappings mounted read-only at `/home/wiremock/mappings`:

| Mapping | Behaviour |
|---|---|
| `transaction-initialize.json` | `POST /transaction/initialize` returns `200` with `data.authorization_url` and `data.reference` echoing the submitted reference |
| `transaction-verify.json` | `GET /transaction/verify/{reference}` returns `200` with `data.status=success` |

The service reaches it at `http://paystack-stub:8080` through
`PAYSTACK_BASE_URL`; the stub key and webhook secret are E2E-only values from
`env.e2e.example` (`sk_test_e2e_stub`, `whsec_test_e2e_stub`).

Inspect the stub:

```bash
curl -sS http://localhost:8085/__admin/mappings | jq -r '.mappings[].name'
curl -sS http://localhost:8085/__admin/requests | jq -r '.requests[] | "\(.request.method) \(.request.url)"'
```

Observed journal after the proof:

```text
GET /transaction/verify/c-04ee10794bbf46539b47b66709c6673b
POST /transaction/initialize
```

## 4. Curl Proof: Pending Checkout to Settled Receipt

Command:

```bash
./e2e/contributions/prove-stack.sh
```

Recorded output (2026-12-11, stack left running):

```text
== wait for Paystack stub on http://localhost:8085 ==

== seed one active category as $TEST_ADMIN_TOKEN ==
$ curl -X POST http://localhost:85/api/v1/admin/categories -H "Authorization: Bearer $TEST_ADMIN_TOKEN" -d {"name":"E2E Tithe 20261211121305","type":"tithe","currency":"NGN","active":true}
{"id":1,"name":"E2E Tithe 20261211121305","type":"tithe","currency":"NGN","active":true}

== GET /contributions/categories as $TEST_MEMBER_TOKEN ==
$ curl http://localhost:85/api/v1/contributions/categories -H "Authorization: Bearer $TEST_MEMBER_TOKEN"
[
  {
    "id": "1",
    "name": "E2E Tithe 20261211121305",
    "type": "tithe",
    "currency": "NGN",
    "active": true
  }
]

== POST /contributions (pending checkout) ==
$ curl -X POST http://localhost:85/api/v1/contributions -H "Idempotency-Key: e2e-20261211121305" -d {"category_id":"1","amountMinor":500000,"currency":"NGN"}
{
  "id": "1",
  "church_id": "1",
  "category_id": "1",
  "member_id": "1",
  "amountMinor": 500000,
  "currency": "NGN",
  "status": "pending",
  "gateway_reference": "c-04ee10794bbf46539b47b66709c6673b"
}

== POST /internal/webhooks/paystack (HMAC-SHA512 charge.success) ==
body: {"event":"charge.success","data":{"id":1796987587,"reference":"c-04ee10794bbf46539b47b66709c6673b","amount":500000,"currency":"NGN","status":"success"}}
signature: 6a43a50c18a6d0b9acba87186307e776dfb43dd214907d4e06b572f09d9e8c9e91ced58ddd9f06bde17aace88a85fb2dad7a150590838279064a09ddb6fe1626
HTTP 200

== GET /contributions/1 until settled ==
$ curl http://localhost:85/api/v1/contributions/1 -H "Authorization: Bearer $TEST_MEMBER_TOKEN"
{
  "id": "1",
  "church_id": "1",
  "category_id": "1",
  "member_id": "1",
  "amountMinor": 500000,
  "currency": "NGN",
  "status": "settled",
  "gateway_reference": "c-04ee10794bbf46539b47b66709c6673b"
}

== PASS: pending -> settled for contribution 1 (c-04ee10794bbf46539b47b66709c6673b) ==
```

Notes:

- `POST /contributions` returns `201` on first submit; the receipt keeps the same
  `gateway_reference` from pending through settled.
- The webhook signature is HMAC-SHA512 (hex) over the exact body bytes with
  `PAYSTACK_WEBHOOK_SECRET`, sent as `X-Paystack-Signature`.
- The async settler verifies the reference through the stub before settling, so
  the stub must be up first (the script waits for it).

## 5. Standard Member Fixture

This is the app-side fixture for the later Detox giving spec. It mirrors the
already-proven flow in `src/mobile/e2e/tier-upgrade.e2e.js`; that file is the
executable source of truth.

Environment variables (no secrets committed):

| Variable | Used for |
|---|---|
| `API_BASE_URL` | api-service, default `http://localhost:82` |
| `AUTH_BASE_URL` | auth, default `http://localhost:81` |
| `ADMIN_TOKEN` | church-admin/super-admin bearer for guest create and tier grant |
| `E2E_CHURCH_A_ID` | church the guest joins |
| `E2E_MEMBER_USERNAME`, `E2E_MEMBER_PASSWORD` | the provisioned member the app signs in as |
| `CONTRIB_BASE_URL`, `CONTRIB_ADMIN_TOKEN` | contributions category seed (`$TEST_ADMIN_TOKEN`, church 1) |

Steps:

1. Obtain `ADMIN_TOKEN` (sign in as the seeded super-admin or a church admin).
2. Guest create: `POST $API_BASE_URL/api/v1/members/guests` with the admin bearer and
   `{"churchId": $E2E_CHURCH_A_ID, "tel": "<unique>", "firstName": "...", "lastName": "..."}`.
   The `201` body carries `id`, `tierVersion`, and
   `credential.{username,temporaryPassword}`.
3. First login: `POST $AUTH_BASE_URL/api/v1/auth/first-login`
   with `{"username": ..., "temporaryPassword": ...}`. The `200` returns a LIMITED
   session token.
4. Rotate: `POST $AUTH_BASE_URL/api/v1/auth/first-login/change-password` with that
   limited bearer and `{"currentPassword": ..., "newPassword": ..., "confirmPassword": ...}`
   (12+ chars, upper/lower/digit/symbol, no identity substrings).
5. Sign in: `POST $AUTH_BASE_URL/api/v1/auth/sign-in` with the permanent password;
   keep the member `accessToken` and store the password as `E2E_MEMBER_PASSWORD`.
6. Onboarding evidence (upgrade prerequisite): upload a passport photo
   (`POST $API_BASE_URL/api/v1/members/me/profile/photo`, multipart), then
   `PUT $API_BASE_URL/api/v1/members/me/profile/draft` with a complete draft
   (`completionState` becomes `complete`).
7. Admin tier grant: read `GET $API_BASE_URL/api/v1/members/me/tier` as the member,
   then `POST $API_BASE_URL/api/v1/members/$ID/tier-upgrade` with the admin bearer and
   `{"expectedVersion": <version>}`. Expect `afterTier: STANDARD_MEMBER`.
8. Seed a giving category in the member's church:
   `POST $CONTRIB_BASE_URL/api/v1/admin/categories` with
   `Authorization: Bearer $TEST_ADMIN_TOKEN` (church 1 only) and
   `{"name": "...", "type": "tithe", "currency": "NGN", "active": true}`.
   For another church, insert the row with SQL into `contribution_category`.
9. Run the Detox spec with `E2E_MEMBER_USERNAME` / `E2E_MEMBER_PASSWORD`.

## 6. Known Gaps

- The contributions service has no JWT filter. A real auth-service access token is
  not turned into a caller; only the compiled test identities or an mTLS service
  identity are. The Detox app reaches it only through the E2E bridge in section 8;
  production has no member-JWT path for this service.
- Mobile uses `EXPO_PUBLIC_API_BASE_URL` (`:82`, api-service), which has no
  `/api/v1/contributions` route. The Detox run points it at the E2E bridge
  (section 8) instead of changing the production origin.
- Compose has no mTLS-terminating proxy, so direct callers must send the identity
  headers themselves; the E2E security bridge in `docker-compose.e2e.yaml` is why
  this is possible without a client certificate.
- The stub's verify response is amount-agnostic. The webhook settlement path checks
  only `success` plus the webhook's amount/currency, which the proof covers; an
  admin reconciliation that compares the verify amount would need a richer stub.

## 7. Teardown

The stack is intentionally left running for the Detox worker. Do not remove
volumes or other services. If it must be stopped:

```bash
docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml stop \
  contributions-service paystack-stub contributions-db
```

The `church_contributions_db` volume keeps the data for the next run.

## 8. Detox Giving Spec (part 2)

Drives the mobile giving journey on the iOS simulator: sign in as a Standard
Member, pick a fund pill, enter an amount, submit checkout, send the signed
`charge.success` webhook from the spec process, and assert the settled receipt.

Files:

- `src/mobile/e2e/contributions-giving.e2e.js` - the spec.
- `src/mobile/e2e/support/standardMemberFixture.js` - provisions the Standard
  Member (guest create, first-login rotation, photo + complete draft, tier grant).
- `src/mobile/e2e/support/contributionsBridge.js` - category seed, stub journal
  reads, HMAC-SHA512 webhook.
- `src/mobile/e2e/jest.config.js` - E2E Jest harness. The unit config ignores
  `e2e/`, so Detox needs this config explicitly.

### 8.1 Mobile API bridge

The app speaks to one origin. `mobile-api-bridge`
(`e2e/contributions/mobile-api-bridge.js`, container `identity-mobile-api-bridge`)
is a small Node HTTP proxy in `docker-compose.e2e.yaml`: host port `8088` to
container port `8080`, on `church-network`.

| Incoming path | Upstream | Headers added |
|---|---|---|
| `/api/v1/contributions*` | `contributions-service:85` | `Authorization: Bearer test-member-token` (`$TEST_MEMBER_TOKEN`), `X-Ssl-Client-Verified: SUCCESS`, `X-Ssl-Client-CN: mobile-e2e-bridge` |
| every other path | `api-service:82` | none; the app's real member JWT passes through |

**Limitation**: a give is attributed to the seeded church-1 test member
(`member-1`), not to the member signed in on the device. This is a test seam
only. It never runs outside the E2E compose override, and production auth
semantics are unchanged.

### 8.2 App-side E2E seams

Both are gated by `EXPO_PUBLIC_E2E_VERIFICATION_STATUS=verified` (inlined by
Metro) and are inert when unset, which every production build is:

- `src/mobile/src/hooks/useVerificationStatus.ts`: the Detox shell has no
  verification-status source wired into `App`, so the Contributions tab would
  redirect to the status screen. The env opens the client gate only; server
  gates stay authoritative.
- `src/mobile/src/screens/ContributionsSheetView.tsx`: a press on the amount
  header dismisses the numeric keypad (it has no return key and covers Give
  Now). When unset, the header is non-interactive.

### 8.3 Prerequisites

- Stack from sections 1-4 is up (`contributions-service` :85, Paystack stub
  :8085).
- `ADMIN_TOKEN` for a church admin of `E2E_CHURCH_A_ID`.
- iOS simulator and the debug app binary from `.detoxrc.js` (rebuild with
  `npx expo run:ios --configuration Debug` only when stale).

### 8.4 Run

```bash
docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml up -d mobile-api-bridge
xcrun simctl boot <simulator-udid>

# Terminal 1: Metro with the E2E origins and gate
cd src/mobile
EXPO_PUBLIC_API_BASE_URL=http://localhost:8088 \
EXPO_PUBLIC_AUTH_BASE_URL=http://localhost:81 \
EXPO_PUBLIC_E2E_VERIFICATION_STATUS=verified \
npx expo start --port 8081

# Terminal 2: Detox
cd src/mobile
ADMIN_TOKEN=<church-admin token> E2E_CHURCH_A_ID=<church id> \
npx detox test --configuration ios.sim.debug --config e2e/jest.config.js \
  --reuse e2e/contributions-giving.e2e.js --testNamePattern "contributions giving"
```

The fixture resets church-1 categories (deactivates the active rows) and seeds
one unique category per run, so the fund row holds exactly the spec's pill.

### 8.5 Recorded Result (2026-12-11)

```text
PASS e2e/contributions-giving.e2e.js (101.794 s)
  022 contributions giving (iOS)
    ✓ settles a giving checkout after a signed charge.success webhook (68630 ms)
Tests: 1 passed, 1 total
```

Wiremock journal for the same run:

```text
INIT   c-7245f7d52df14e85af9e2c624bd09178 500000 NGN
VERIFY c-7245f7d52df14e85af9e2c624bd09178
```

Database row and member receipt:

```text
id=3 church_id=1 category_id=13 member_id=1 amount_minor=500000 currency=NGN status=SETTLED gateway_reference=c-7245f7d52df14e85af9e2c624bd09178

GET /api/v1/contributions/3 -> {"id":"3","church_id":"1","category_id":"13",
"member_id":"1","amountMinor":500000,"currency":"NGN","status":"settled",
"gateway_reference":"c-7245f7d52df14e85af9e2c624bd09178"}
```

Artifacts: `src/mobile/artifacts/ios.sim.debug.<timestamp>/`.
