# Quickstart & Validation Scenarios

**Feature**: `011-member-onboarding-hardening` | **Date**: 2026-12-02

This guide proves the feature end to end using the real stack: MySQL, Redis, Kafka,
`auth`, `api-service`, and the web app. Each scenario states what to do and what must be true.
Run them after implementation; they are also the source for the Playwright spec.

**Environment scope**: the Docker Compose stack is a development/test environment using synthetic
credentials only. It is not a deployment target. TLS/HTTPS for the public API and TLS/mTLS for the
internal credential hop are required in the Kubernetes deployment and are verified by the reserved
follow-up spec **`TBD-K8S-DEPLOY`**.

---

## 1. Prerequisites

```bash
# From the repository root.
cp .env.example .env          # if absent; then set the required values
```

Required environment values (already used by compose):

```dotenv
DB_PASSWORD=change-me
JWT_SECRET=<at least 32 characters>
# New for this feature: shared secret for the private provisioning call.
INTERNAL_AUTH_TOKEN=<random 32+ characters>
```

Compose wiring to add (see `docker-compose.yaml`):

```yaml
auth:
  environment:
    INTERNAL_AUTH_TOKEN: ${INTERNAL_AUTH_TOKEN:?set INTERNAL_AUTH_TOKEN}
    AUTH_BACKFILL_CREDENTIALS_ENABLED: "true"

api-service:
  environment:
    INTERNAL_AUTH_TOKEN: ${INTERNAL_AUTH_TOKEN:?set INTERNAL_AUTH_TOKEN}
    AUTH_SERVICE_URL: http://auth:81
```

`/internal/**` is not routed by nginx, so the provisioning endpoint is reachable only on the
private `church-network`.

### Start the stack

```bash
docker compose up -d --build
docker compose ps
```

Expected: `identity-auth-service`, `identity-api-service`, `church-web`, `identity-auth-db`,
`identity-api-db`, `identity-redis`, `identity-kafka`, `identity-elasticsearch` healthy.

```bash
curl -fsS http://localhost:81/actuator/health | jq .
curl -fsS http://localhost:82/actuator/health | jq .
curl -fsSI http://localhost:3000 | head -1
```

### Clean-room reset (destroys local data)

Only for a disposable environment:

```bash
docker compose down -v
docker compose up -d --build
```

### Local app development

```bash
cd src/api && ./mvnw -q -pl auth,api-service -am spring-boot:run   # or run each module
cd src/web && npm install && npm run dev                            # http://localhost:3000
```

---

## 2. Baseline checks

```bash
# Seeded super-admin exists and is gated.
# The seeder generates the temporary password and writes it once to the gitignored seed output
# file; only the path is logged, never the value. Read it for this walkthrough:
SEED_ADMIN_PASSWORD=$(docker exec identity-auth-service cat /app/seed-output/super-admin-temporary-password.txt)
curl -s -X POST http://localhost:81/api/v1/auth/sign-in \
  -H 'content-type: application/json' \
  -d "{\"username\":\"super-admin\",\"password\":\"$SEED_ADMIN_PASSWORD\"}" | jq '.securityState'
```

Expected (fresh database):

```json
{
  "mustChangePassword": true,
  "onboardingRequired": true,
  "onboardingMissing": ["PASSWORD", "PROFILE"],
  "credentialState": "TEMPORARY",
  "credentialEpoch": 0
}
```

```bash
# Migration applied.
docker exec identity-auth-db mysql -usa -p"$DB_PASSWORD" church_auth_db \
  -e "SHOW COLUMNS FROM users LIKE '%password%'; SHOW COLUMNS FROM users LIKE 'profile_completed_at'; SHOW COLUMNS FROM users LIKE 'profile_required';"
```

Expected: the additive columns from `data-model.md` are present.

---

## 3. Scenario A — Find any authorized church (US1)

### Seed volume

Load the deterministic **25-church** fixture from `T141`
(`src/api/api-service/src/test/resources/fixtures/churches-25.sql`) into the compose database.
The idempotent loader also exists for E2E:

```bash
cd src/web
npm run seed:churches:25
```

This exceeds the old 200-item lookup and is the declared SC-001/SC-002 corpus. The fixture includes
deep pages (last page at offset 4,980) and churches reachable only by paging past the first batch.

### Steps

1. Open **Members → Add Member**.
2. Open the church selector. Confirm the first batch loads with a search input.
3. Type the name of a church created near the end of the list.
4. Page/scroll to further matches; keep typing; confirm the query and selection persist.
5. Search by address and by parent-church name.
6. Sign in as a scoped non-super-admin and repeat.

### Must be true

- [ ] The previously unreachable church is selectable (SC-001).
- [ ] Results show name, address, and parent context (FR-006).
- [ ] `totalElements` reflects only authorized churches (FR-004).
- [ ] Advancing results keeps the query and selection (FR-002, FR-005).
- [ ] Zero results show the explicit empty state and keep the query (FR-007).
- [ ] Selecting, then editing the query, keeps the selected church named (FR-005).
- [ ] A search failure shows retry and loses nothing (FR-008).
- [ ] Keyboard-only and screen-reader operation works (FR-009).
- [ ] Selecting a church among 25 takes < 10 s and <= 3 interactions after typing (SC-002).
- [ ] Server-side church-search p95 is < 500 ms over the T141 corpus, and the last-page church at
      offset 20 is reachable without a cap (SC-001, SC-002).

### API spot-check

```bash
curl -s "http://localhost:82/api/v1/churches?search=Load%20Church%20249&page=0&size=20" \
  -H "authorization: Bearer $TOKEN" | jq '{totalElements, last, names: [.content[].name]}'
```

---

## 4. Scenario B — Church is required (FR-011, US1 #12)

1. Open **Add Member**, fill every field except church.
2. Submit.

Must be true:

- [ ] No request is sent (or the server returns `400 MEMBER_CHURCH_REQUIRED` if forced).
- [ ] The church field is marked required with field-level guidance.
- [ ] Focus moves to the selector.
- [ ] All other entered values are preserved.
- [ ] No member row is created:
  ```bash
  docker exec identity-api-db mysql -usa -p"$DB_PASSWORD" church_api_db \
    -e "SELECT COUNT(*) FROM members WHERE tel='<entered phone>';"
  ```

---

## 5. Scenario C — The form works at every size (US5)

1. Open the add-member form with baptism enabled.
2. At 375px, 768px, and 1920px:
   - scroll to every field and the baptism section;
   - reach both primary and cancel actions;
   - trigger validation messages to grow the form;
   - focus a lower field with a simulated on-screen keyboard.
3. Try closing with unsaved data via X, outside click, and Escape.

Must be true:

- [ ] Zero horizontal scrolling and zero clipped controls (SC-003).
- [ ] The title and actions stay available while the body scrolls (FR-013).
- [ ] The page behind does not scroll; scrolling is restored on close (FR-015).
- [ ] Focus enters, stays trapped, and returns to the invoking control (FR-016).
- [ ] Discard confirmation appears; declining preserves data (FR-017).
- [ ] Reduced motion suppresses non-essential animation (FR-018).

Playwright runs this at all three widths in the new spec.

---

## 6. Scenario D — One truthful creation outcome (US4)

### Success

1. Create a valid member with a church.
2. Observe the confirmation.

Must be true:

- [ ] Exactly one success notification names the member (FR-019, FR-027).
- [ ] The notification becomes visible within 2 s of the client receiving the final
      `POST /api/v1/members` response; the T143 helper records the interval and the suite asserts
      p95 <= 2 s across the outcome matrix (SC-004).
- [ ] It states that credentials were issued and shows the temporary password once (FR-028, FR-029).
- [ ] It is announced to assistive technology and remains readable/dismissible (FR-020).
- [ ] The new member appears without a manual refresh; if hidden by the active filter/page, the UI
      explains and offers to reveal them (FR-025).
- [ ] Reopening/dismissing the notification does not make the plaintext retrievable again.

### Validation failure

Submit an invalid email or a blank required field.

- [ ] Summary plus field-level messages, focus on the first invalid field (FR-022).
- [ ] No success notification; values preserved.

### Conflict

Create a second member with the same phone number.

- [ ] `409` with an actionable, non-disclosing message (FR-042).
- [ ] No duplicate member or identity; successful attempt's credential still works.

### Lost response / retry

1. Stop `api-service` mid-request (or use a proxy timeout) after the member is committed.
2. Restart and retry.

Must be true:

- [ ] At most one member and one identity exist (FR-023, SC-005).
- [ ] The UI reports `PENDING`/`FAILED`, offers retry, and never claims sign-in readiness (FR-026).
- [ ] The retry endpoint reports the current state without re-displaying the plaintext.

### Request inspection

```bash
# Response must include credentialStatus and, only on first issuance, credential.
curl -s -X POST http://localhost:82/api/v1/members \
  -H "authorization: Bearer $TOKEN" -H 'content-type: application/json' \
  -d '{"tel":"024 000 0001","firstName":"Ama","lastName":"Mensah","gender":"FEMALE",
       "emailAddress":"ama@example.test","churchId":1}' | jq '{id,userId,credentialStatus,credential}'
```

- [ ] The plaintext appears in no log:
  ```bash
  docker compose logs auth api-service | grep -F '<temporary password>' || echo "clean"
  ```

---

## 7. Scenario E — Mandatory first-login rotation (US2)

Use the credential returned in Scenario D.

```bash
# 1. Sign in with the temporary credential.
curl -s -X POST http://localhost:81/api/v1/auth/sign-in \
  -H 'content-type: application/json' \
  -d '{"username":"0240000001","password":"<temporary>"}' | jq '.securityState'
```

- [ ] `mustChangePassword: true`, `credentialState: "TEMPORARY"`.

```bash
# 2. Protected access is denied even with a valid token.
curl -s -o /dev/null -w '%{http_code}\n' http://localhost:82/api/v1/members \
  -H "authorization: Bearer <member access token>"
# expect 403

# 3. Rotation does not require step-up.
curl -s -X POST http://localhost:81/api/v1/auth/first-login/change-password \
  -H "authorization: Bearer <member access token>" -H 'content-type: application/json' \
  -d '{"currentPassword":"<temporary>","newPassword":"<new>","confirmPassword":"<new>"}' | jq .
```

Must be true:

- [ ] A weak/short/identity-derived/mismatched password is rejected with specific codes and changes
      nothing (FR-033, FR-035).
- [ ] A valid password succeeds; the temporary credential no longer works (FR-034).
- [ ] Other sessions are revoked; the current session receives a usable state (FR-034).
- [ ] The audit table has one `CREDENTIAL_ROTATED` row with no secret (FR-043).
- [ ] After rotation, protected access works according to role (FR-034).
- [ ] Refreshing/abandoning before rotation keeps the gate (FR-037).

### Expiry (FR-030, US2 #12)

```bash
docker exec identity-auth-db mysql -usa -p"$DB_PASSWORD" church_auth_db \
  -e "UPDATE users SET temporary_password_expires_at = NOW() - INTERVAL 1 DAY
      WHERE username='0240000001';"
```

- [ ] Sign-in returns `401 AUTH_TEMPORARY_CREDENTIAL_EXPIRED` with non-disclosing guidance.
- [ ] No rotation or protected access is possible.
- [ ] An authorized reset issues a new credential with a fresh 30-day expiry.

### Disabled account (FR-040)

```bash
docker exec identity-auth-db mysql -usa -p"$DB_PASSWORD" church_auth_db \
  -e "UPDATE users SET account_status='SUSPENDED' WHERE username='0240000001';"
```

- [ ] Sign-in and rotation are both denied; no gate escape.

---

## 8. Scenario F — Super-admin onboarding (US3)

On a fresh database:

1. Sign in as `super-admin` with the generated seed credential from `/app/seed-output/super-admin-temporary-password.txt` (read via `docker exec identity-auth-service cat …`); there is no fixed default password.
2. Navigate to any administrative page, then directly to `/settings`, then call the API directly.

Must be true:

- [ ] Every attempt is denied; the UI routes to `/onboarding` (FR-048).
- [ ] The status endpoint shows both `PASSWORD` and `PROFILE` missing.
- [ ] Completing only the password leaves the gate (FR-045).
- [ ] Completing only the profile leaves the gate (FR-045).
- [ ] Invalid email/phone/blank name is rejected with field-level guidance and does not complete
      onboarding (FR-047).
- [ ] Partial values are prefilled after a refresh (FR-046).
- [ ] Onboarding with no member record or church succeeds (FR-050).
- [ ] Completing both grants access, shows a confirmation, and writes an audit event (FR-051).
- [ ] Clearing a required profile field later with an explicit empty value re-arms the gate; the
      same empty clear while already incomplete is rejected with `PROFILE_CLEAR_NOT_ALLOWED`
      (FR-053).
- [ ] A member or other non-super-admin account with blank profile fields is never profile-gated
      (`profile_required = false`).
- [ ] At least one active root super-admin still exists (FR-052).
- [ ] Completion takes < 2 min including one validation recovery (SC-010), measured from the gated
      sign-in response to the first successful administrative route render by the T143 helper.

```bash
curl -s http://localhost:81/api/v1/auth/onboarding/status \
  -H "authorization: Bearer <super-admin token>" | jq .
```

---

## 9. Scenario G — Rollout backfill (FR-039)

Simulate a legacy account whose password still equals its phone:

```bash
# Create a member normally, then reset its credential back to the phone hash
# (test-only) to emulate a pre-feature row.
docker exec identity-auth-db mysql -usa -p"$DB_PASSWORD" church_auth_db \
  -e "UPDATE users SET password='<bcrypt of phone>', must_change_password=false
      WHERE username='0240000001';"
```

Restart `auth` with the backfill enabled:

```bash
docker compose restart auth
docker compose logs auth | grep -i backfill
```

Must be true:

- [ ] The account is flagged (`must_change_password = true`) without a password reset.
- [ ] The backfill sets `password_issued_at` and `temporary_password_expires_at = password_issued_at + 30 days` (FR-030).
- [ ] The next successful sign-in is gated (FR-039).
- [ ] An account whose password was already changed is not flagged again.
- [ ] Re-running is idempotent; counters and cursor are persisted.
- [ ] A summary audit event and metric are emitted.

```bash
docker exec identity-auth-db mysql -usa -p"$DB_PASSWORD" church_auth_db \
  -e "SELECT username, must_change_password, password_issued_at, temporary_password_expires_at FROM users WHERE username='0240000001';
      SELECT * FROM credential_backfill_state;"
```

---

## 10. Scenario H — Negative security checks (FR-048, FR-054, SC-006/SC-007)

- [ ] A gated member's token is rejected by `api-service` (not only hidden in the UI).
- [ ] `auth` denies `/api/v1/me/permissions`, `/api/v1/users`, and governance mutations while gated.
- [ ] A direct `/internal/v1/credentials/provision` call without the service token returns `401`;
      with a wrong token returns `401`; from outside the compose network it is unreachable.
- [ ] `/internal/**` is not reachable through nginx (`curl http://localhost/internal/...` → 404).
- [ ] A stale access token minted before rotation is rejected after `cred_epoch` changes.
- [ ] A token with `sec_state_v` or another security claim missing/malformed returns `401
      AUTH_TOKEN_STALE`; a known gate returns `403 AUTH_SECURITY_STATE_REQUIRED`; undeterminable DB
      state returns `403 AUTH_SECURITY_STATE_REQUIRED`; no token returns `401 AUTH_UNAUTHORIZED`.
- [ ] A repeat internal provisioning call for the same canonical username returns the same
      `credentialStatus`/`expiresAt` with `replayed = true` and no `temporaryPassword`; a different
      member colliding on the username gets `409 IDENTITY_CONFLICT`.
- [ ] Retrying member credentials for an already-provisioned member reports the same status, returns
      no plaintext, and creates no second member/identity.
- [ ] A refresh after rotation returns clean claims; a refresh while gated keeps the gate.
- [ ] Changing a phone or email to another account's value conflicts without disclosing it.
- [ ] No response, error body, URL, or log contains the temporary password (SC-007).

---

## 11. Automated tests

### Backend

```bash
cd src/api

# Focused while implementing.
./mvnw -q -pl auth -Dtest='PasswordPolicyServiceTest,PhoneNumberNormalizerTest,CredentialLifecycleServiceTest,SecurityStateFilterTest,FirstLoginControllerTest,ExistingCredentialBackfillTest' test
./mvnw -q -pl api-service -Dtest='PhoneNumberNormalizerTest,CredentialProvisioningClientTest,MemberServiceImplTest,MemberControllerTest,JwtAuthFilterTest,ChurchSelectorScaleTest' test

# Module gates.
./mvnw -q -pl auth verify
./mvnw -q -pl api-service verify
```

JaCoCo must report >= 95% line coverage for the in-scope packages, per the constitution.

### Web

```bash
cd src/web
npm run lint
npm run test        # Vitest + RTL: ChurchCombobox, dialog scroll, notifications, gates
npm run build
```

### Cross-stack E2E

```bash
cd src/web
npm run prepare:e2e     # bootstraps onboarding and rotates fixture credentials
npm run seed:churches:25
npx playwright test e2e/church-selector-performance.spec.ts e2e/member-onboarding-hardening.spec.ts
```

The specs cover: scoped search and paging at 25 churches, required church, dialog scrolling at
375/768/1920, single outcome + credential reveal, member first-login rotation, expired credential,
super-admin onboarding (including direct navigation/API denial), backfill behaviour, negative
security, and the timing assertions written to `src/web/test-results/timing.json` and
`src/web/test-results/church-selector-timing.json`.

### Evidence

Retain: JUnit/Vitest/Playwright reports, coverage summaries, the audit rows for the scenarios above,
and the log scan showing no credential leakage. Store under `specs/011-member-onboarding-hardening/`
or the CI artifact location.

---

## 12. Deployment configuration, migration, rollback, and recovery

**Scope reminder.** Docker Compose is a non-deployment development/test stack using synthetic
credentials only. TLS/HTTPS for the public API and TLS/mTLS for the internal credential hop are
required for the Kubernetes deployment and are verified by the reserved follow-up spec
**`TBD-K8S-DEPLOY`**; their absence in local Compose is not a feature defect.

### Required configuration

| Variable | Service | Meaning |
|----------|---------|---------|
| `INTERNAL_AUTH_TOKEN` | `auth`, `api-service` | Shared ≥32-character service token for `/internal/**`. Blank fails closed. Same value in both services; rotate by recreating both together. |
| `AUTH_SERVICE_URL` | `api-service` | Base URL of `auth` inside the private network (Compose: `http://auth:81`; Kubernetes: the service DNS name). |
| `AUTH_BACKFILL_CREDENTIALS_ENABLED` | `auth` | Enables the idempotent rollout backfill. Leave `false` until the operator starts the rollout. |
| `AUTH_BACKFILL_CREDENTIALS_PAGE_SIZE` | `auth` | Bounded page size for the resumable scan (default `500`). |
| `AUTH_BACKFILL_LEGACY_ROOT_PASSWORD` | `auth` | Legacy seeded root default used **only** for a BCrypt equality comparison so the backfill can force rotation. Never accepted for authentication and never logged. |
| `AUTH_RATELIMIT_*` | `auth` | First-login rotation and credential-reset rate limits. Every `429` returns `Retry-After`. |

### Ordered migration

The `auth` Liquibase master changelog must apply, in order, after `v2/014`:

1. `v2/015-alter-users-credential-onboarding-fields.xml` — additive user columns/indexes; every
   changeSet has `columnExists`/`indexExists`/`tableExists` preconditions and a rollback.
2. `v2/016-create-member-processed-events.xml` — consumer dedup table.
3. `v2/017-create-credential-backfill-state.xml` — backfill cursor/counters.

`api-service` has no schema change for this feature. Never fold these changes into an earlier
migration; deploy `auth` (migration + new code) before enabling the backfill, and before rolling
`api-service` forward.

### Rollback

1. Disable the backfill (`AUTH_BACKFILL_CREDENTIALS_ENABLED=false`) and stop traffic to the new
   onboarding routes.
2. Roll back `auth` code, then `api-service` code. The additive schema is backward compatible, so a
   code rollback does not require dropping columns.
3. If a schema rollback is unavoidable, run the Liquibase rollback for `017`, `016`, then `015` in
   reverse order. Dropping `credential_backfill_state` only loses the cursor; dropping the columns
   loses rotation flags and the audit trail, so capture `audit_log` first.
4. Rotate `INTERNAL_AUTH_TOKEN` if the rollback was triggered by suspected compromise.

### One-time-display / lost-response recovery

The temporary password is shown exactly once. If the create/reset response is lost (timeout,
closed tab, proxy error), do **not** retry member creation with a new phone/username — that creates a
conflict or a second identity.

1. Confirm the member exists and is linked (`GET /api/v1/members/{id}` reports `userId`).
2. As a super-admin, call `POST /api/v1/users/{userId}/credential/reset` (step-up required for a
   privileged target). The new plaintext is returned exactly once.
3. The member signs in with the new temporary password and completes `/first-login`, then
   `/onboarding` if the profile gate is armed.
4. If the reset response is also lost, repeat step 2; only the most recent credential is valid and
   older ones are invalidated by the reset.
5. Never read the password from logs, the database, or the seed file for an existing account; the
   database stores only the BCrypt hash.

### Credential-bearing transport

- Public API: HTTPS with HSTS is required in the deployed environment.
- `api-service → auth` internal hop: TLS/mTLS with a dedicated service identity is required.
- These are explicit prerequisites of **`TBD-K8S-DEPLOY`**; local Compose uses plaintext on the
  private Docker network with synthetic data only.

---

## 13. Troubleshooting

| Symptom | Likely cause | Resolution |
|---------|--------------|------------|
| `401` on every internal provisioning call | `INTERNAL_AUTH_TOKEN` missing or different between services | Set the same value for `auth` and `api-service`, recreate both |
| Member saved but `credentialStatus: PENDING` | `auth` unreachable or provisioning timed out | Check `docker compose logs auth`, network, then retry from the UI |
| Sign-in succeeds but every route is `403` | Expected for a gated account | Complete rotation (`/first-login`) and onboarding (`/onboarding`) |
| Selector shows only part of the directory | Client paging stopped at a fixed size | Page while `last === false`; do not cap results |
| Backfill flags an already-rotated account | Comparing the wrong expected value | Confirm canonical username and that the hash differs; inspect the summary audit |
| `409` on member creation | Canonical phone already identifies an account | Use the existing member or resolve the conflict administratively |
