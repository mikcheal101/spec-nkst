# Phase 1 Data Model: Member Onboarding & First-Login Credential Hardening

**Feature**: `011-member-onboarding-hardening` | **Date**: 2026-12-02

**Input**: [spec.md](./spec.md), [plan.md](./plan.md), [research.md](./research.md)

All changes are additive. MySQL remains the system of record, `auth` owns identity and credential
state, and `api-service` owns member and church data. No new datastore is required. New tables are the
small resumable-cursor table for the rollout backfill and a member event outbox mirroring the existing
`church_admin_outbox_events` pattern.

---

## 1. Entity overview

```text
Member (api-service) 1 ─── 0..1 Sign-in Account (auth) 1 ─── 0..1 Super-Admin Profile
        │                          │
        │                          ├── roles / permissions (existing)
        │                          ├── refresh tokens (existing)
        │                          └── credential lifecycle (new columns)
        │
        └── Church (required)
```

- The link from member to account is the existing `members.user_id`, populated by
  `UserUpdatedEvent` after provisioning.
- The super-admin profile is stored on `users`; it does not require a member or church.
- `member_outbox_events` (`api-service`) is an internal delivery table for `member-created`, not a
  domain entity; it mirrors the existing `church_admin_outbox_events` pattern.
- Credential lifecycle state is per account and is derived from the columns below.

---

## 2. `users` — additive columns

Migration: `src/api/auth/src/main/resources/db/changelog/v2/015-alter-users-credential-onboarding-fields.xml`.

| Column | Type | Null | Default | Purpose |
|--------|------|------|---------|---------|
| `full_name` | `VARCHAR(255)` | yes | — | Required super-admin profile value (FR-047) |
| `email` | `VARCHAR(320)` | yes | — | Required super-admin profile value; unique when present |
| `phone_number` | `VARCHAR(32)` | yes | — | Required super-admin profile value; canonical form; unique when present |
| `must_change_password` | `BOOLEAN` | no | `false` | Authoritative rotation gate (FR-030, FR-031) |
| `temporary_password_expires_at` | `TIMESTAMP` | yes | — | 30-day temporary-credential expiry (FR-030) |
| `password_issued_at` | `TIMESTAMP` | yes | — | When the active credential was issued |
| `password_issued_by` | `BIGINT` | yes | — | Account id of the issuing operator, or `NULL` for system/self |
| `temporary_credential_consumed_at` | `TIMESTAMP` | yes | — | When rotation invalidated the temporary credential |
| `profile_completed_at` | `TIMESTAMP` | yes | — | When the required profile first became complete |
| `profile_required` | `BOOLEAN` | no | `false` | Opt-in profile gate; only the seeded root super-admin is set to `true` (FR-044, FR-053) |
| `credential_state_version` | `BIGINT` | no | `0` | Monotonic version backing the `cred_epoch` claim |

### Constraints and indexes

| Name | Definition | Rationale |
|------|------------|-----------|
| `ux_users_email` | unique (`email`) | FR-047 conflict detection; MySQL permits multiple `NULL`s |
| `ux_users_phone_number` | unique (`phone_number`) | FR-047 conflict detection |
| `ix_users_must_change_password` | (`must_change_password`) | Gate filters and operational reporting |
| `ix_users_temporary_password_expires_at` | (`temporary_password_expires_at`) | Expiry sweep and metrics |

`username` already has a unique constraint from `v1/001-create-users-table.xml`. No existing column,
index, or constraint is dropped or renamed.

### Column semantics

- `must_change_password = true` means the account may only sign in and rotate; all protected access
  is denied regardless of role (FR-031, FR-041).
- `temporary_password_expires_at` is always `password_issued_at + 30 days` at issuance and is never
  extended. The clock starts at `password_issued_at`, which is recorded when the credential is
  generated (member creation, admin provisioning, reset, or rollout backfill) — never at first
  sign-in and never reset by signing in. It is cleared when a compliant password is set (or retained
  for audit if preferred; the gate treats `must_change_password = false` as authoritative).
- `temporary_credential_consumed_at` records rotation/reset invalidation. It does not store the
  credential.
- `profile_completed_at` is a record of the first completion; completeness is re-derived on every
  check so clearing a required field re-arms the gate (FR-053).
- `profile_required` scopes the profile gate to accounts that must onboard. It is
  `BOOLEAN NOT NULL DEFAULT false`, so the additive migration and the rollout backfill never gate an
  existing account: members and non-super-admin identities stay `false` for their whole lifetime.
  Only the seeded root super-admin is created with `profile_required = true`. The flag clears when a
  complete profile is saved and is set back to `true` when a required field is later cleared, so the
  gate re-arms without inferring intent from a global "any blank field" rule (FR-044, FR-053).
- `credential_state_version` increments on issuance, rotation, reset, expiry handling, and profile
  completion. It backs `cred_epoch` so a stale token can be rejected.

### Derived state

```text
rotationRequired     = must_change_password = true
credentialExpired    = must_change_password = true
                       AND temporary_password_expires_at is not null
                       AND temporary_password_expires_at < now()
profileIncomplete    = profile_required = true
                       AND (full_name is blank OR email is blank OR phone_number is blank)
onboardingRequired   = rotationRequired OR profileIncomplete
```

`cred_state` is `EXPIRED` when `credentialExpired`, `TEMPORARY` when `rotationRequired`, otherwise
`ACTIVE`. Disabled/suspended accounts are denied before any state-specific handling.

---

## 3. Credential and onboarding state machine

```text
                    ┌──────────────────────────────┐
                    │      NO ACCOUNT / NEW        │
                    └──────────────┬───────────────┘
                                   │ provision / seed / reset
                                   ▼
                    ┌──────────────────────────────┐
        ┌──────────▶│      ROTATION_REQUIRED       │◀──────────┐
        │           │ must_change_password = true  │           │
        │           │ temp expiry = issued + 30d   │           │
        │           └───────┬──────────────┬───────┘           │
        │                   │              │                   │
        │      rotate OK    │              │ temp expired      │
        │                   ▼              ▼                   │
        │           ┌──────────────┐  ┌──────────────┐          │
        │           │    ACTIVE    │  │   EXPIRED    │          │
        │           │ rotation off │  │ reset only   │          │
        │           └──────┬───────┘  └──────┬───────┘          │
        │                  │                 │                  │
        │   admin reset    │                 │ authorized reset │
        └──────────────────┴─────────────────┘──────────────────┘

Profile gate (orthogonal, profile_required = true only, currently the seeded root super-admin):
  PROFILE_INCOMPLETE ──(valid full name + email + phone)──▶ PROFILE_COMPLETE
  PROFILE_COMPLETE   ──(explicit empty value)──────────────▶ PROFILE_INCOMPLETE
  Accounts with profile_required = false never enter this gate.

Administrative access = ACTIVE AND (profile_required = false OR PROFILE_COMPLETE)
```

### Transition table

| From | Event | To | Side effects |
|------|-------|----|--------------|
| none | member created / admin provisioned / seed | ROTATION_REQUIRED | hash stored; temp expiry set; audit `CREDENTIAL_ISSUED` |
| none | seeded root super-admin first sign-in | ROTATION_REQUIRED + PROFILE_INCOMPLETE | seeded with `profile_required = true`; same, plus profile gate |
| ROTATION_REQUIRED | valid new password | ACTIVE (or PROFILE_INCOMPLETE) | temp invalidated; `must_change_password=false`; other sessions revoked; `cred_epoch++`; audit `CREDENTIAL_ROTATED` |
| ROTATION_REQUIRED | invalid new password | unchanged | no writes; audit `CREDENTIAL_ROTATION_DENIED` with reason code |
| ROTATION_REQUIRED | 30 days elapsed | EXPIRED | sign-in denied; audit `CREDENTIAL_EXPIRED_DENIED`; reset required |
| EXPIRED | authorized reset | ROTATION_REQUIRED | new one-time credential; new 30-day expiry; audit `CREDENTIAL_RESET` |
| ACTIVE | authorized reset | ROTATION_REQUIRED | same |
| ACTIVE | self-service change with step-up | ACTIVE | password changed; sessions revoked; audit `PROFILE_PASSWORD_CHANGE` |
| PROFILE_INCOMPLETE | valid profile save | PROFILE_COMPLETE | `profile_completed_at` set; `profile_required = false`; audit `ONBOARDING_PROFILE_COMPLETED` |
| PROFILE_COMPLETE | explicit empty value for a required field | PROFILE_INCOMPLETE | field cleared; `profile_completed_at` retained as history; `profile_required = true`; gate re-arms; audit `ONBOARDING_PROFILE_INCOMPLETE` |
| PROFILE_INCOMPLETE | explicit empty value for a required field | unchanged (`400`) | rejected with `PROFILE_CLEAR_NOT_ALLOWED`; no writes |
| any | account with `profile_required = false` | unchanged | no profile gate is evaluated; members and non-super-admins are never profile-gated |
| any | account disabled/suspended/deleted | denied | sign-in and rotation denied; no state change to credential |

### Invariants

1. A temporary password is never stored in plaintext, logged, or returned after its single display
   (FR-029, SC-007).
2. `must_change_password = true` always denies every route except sign-in, first-login rotation,
   own onboarding status/profile, and sign-out (FR-041, FR-049).
3. `onboarding_required` is true whenever `rotation_required` is true, so the same gate covers both.
4. At least one active root super-admin must remain; onboarding cannot be bypassed by role changes
   (FR-052).
5. Credential and profile state changes are audited without secret material (FR-043, FR-051).
6. A gate denial writes no business data (FR-048, FR-056).
7. A required profile field is cleared only by an explicit empty value on a profile update, and only
   while the profile is complete. An empty clear is rejected with `PROFILE_CLEAR_NOT_ALLOWED` when
   the profile is already incomplete, leaving state unchanged (FR-053).

---

## 4. Validation rules

### Password (`PasswordPolicyService`)

| Rule | Code | Notes |
|------|------|-------|
| length >= 12 | `TOO_SHORT` | counted in Unicode code points |
| at least one upper-case | `MISSING_UPPER` | |
| at least one lower-case | `MISSING_LOWER` | |
| at least one digit | `MISSING_NUMBER` | |
| at least one symbol | `MISSING_SYMBOL` | explicit symbol set, documented in the message |
| not in common denylist | `COMMON_PASSWORD` | case-insensitive |
| differs from current/temporary | `SAME_AS_CURRENT` | |
| not derived from identity | `CONTAINS_IDENTITY` | username, phone, email local part, name tokens |
| matches confirmation | `MISMATCH` | first-login and reset flows |

Generated temporary passwords are produced to satisfy every rule and contain no identity substring.

### Phone (`PhoneNumberNormalizer`)

```text
input.trim()
     .replace(/[ \t\u00A0\-\.\(\)\[\]]/g, "")
     .replace(/^\+/, "")
```

Then require at least one digit. The leading zero and all remaining dialled digits are preserved.
Applied before storage, uniqueness checks, username derivation, and sign-in lookup, and reused by
the backfill (FR-042).

### Profile (`OnboardingProfileRequest`)

| Field | Rule | Error |
|-------|------|-------|
| `fullName` | non-blank after trim, <= 255 | `VALIDATION_ERROR` with field `fullName` |
| `email` | syntactically valid, <= 320, canonical lower-case | field `email` |
| `phoneNumber` | normalizes to a non-empty digit string, <= 32 | field `phoneNumber` |
| uniqueness | no other account holds the email or phone | `EMAIL_ALREADY_EXISTS` / `PHONE_ALREADY_EXISTS` without disclosing the other account |

---

## 5. DTOs (additive)

### `auth`

```java
// SignInResponse / RefreshTokenResponse additions
private SecurityState securityState;
private Boolean mustChangePassword;      // legacy-friendly mirror

public record SecurityState(
    boolean mustChangePassword,
    boolean onboardingRequired,
    List<String> onboardingMissing,      // PASSWORD, PROFILE
    String credentialState,              // TEMPORARY, ACTIVE, EXPIRED
    long credentialEpoch
) {}
```

**Two distinct concepts**: `credentialStatus` (`ISSUED`/`PENDING`/`FAILED`) is the `api-service`-owned
provisioning outcome for a member record; `credentialState` (`TEMPORARY`/`ACTIVE`/`EXPIRED`) is the
`auth`-owned credential-lifecycle state. They are not interchangeable and must not be renamed into
each other.

**One secret, three field names**: the initial credential is the same value whether it travels as
spec's "temporary initial password", `temporaryPassword` on the internal/member responses, or
`oneTimePassword` on the admin provisioning response. These names are surface-specific contract
fields, not aliases to rename across layers, and none may be re-displayed after its single permitted
response.

#### Canonical security-state names (F5)

The same concept must not be renamed ad hoc per layer. Use exactly this mapping; JWT claims are
snake_case, DB columns are snake_case, and Java/JSON/TypeScript are camelCase.

| Concept | DB column | Java field | JWT claim | JSON field | TypeScript field |
|---------|-----------|------------|-----------|------------|------------------|
| Rotation required | `must_change_password` | `mustChangePassword` | `must_change_password` | `mustChangePassword` | `mustChangePassword` |
| Onboarding required | derived | `onboardingRequired` | `onboarding_required` | `onboardingRequired` | `onboardingRequired` |
| Onboarding missing | derived | `onboardingMissing` | `onboarding_missing` | `onboardingMissing` | `onboardingMissing` |
| Credential state | derived | `credentialState` | `cred_state` | `credentialState` | `credentialState` |
| Credential epoch | `credential_state_version` | `credentialStateVersion` | `cred_epoch` | `credentialEpoch` | `credentialEpoch` |
| Security-state schema version | constant | `SECURITY_STATE_VERSION` | `sec_state_v` | not exposed | `securityStateVersion` (parser only) |
| Profile gate | `profile_required` | `profileRequired` | not a claim; reflected in `onboarding_*` | `profileRequired` (onboarding status) | `profileRequired` |

Do not introduce aliases such as `credEpoch` as a claim or `cred_epoch` as a JSON field. `T021`,
`T051`, `T057`, `T063`, and `T069` must use this table.

```java
public record FirstLoginChangePasswordRequest(
    @NotBlank String currentPassword,
    @NotBlank String newPassword,
    @NotBlank String confirmPassword
) {}

public record OnboardingProfileRequest(
    String fullName,     // "" = explicit clear; non-blank = set (max 255)
    String email,        // "" = explicit clear; non-blank must be a valid email
    String phoneNumber   // "" = explicit clear; non-blank canonicalized
) {}

// All three properties are sent on every update. An empty string is the explicit-clear
// sentinel and is accepted only while the profile is complete; it is rejected with
// PROFILE_CLEAR_NOT_ALLOWED when the profile is already incomplete. A non-empty value is
// validated, and a save that makes all three valid clears profile_required.

public record OnboardingStatusResponse(
    boolean onboardingRequired,
    boolean passwordChangeRequired,
    boolean profileRequired,
    List<String> missing,
    String fullName,
    String email,
    String phoneNumber
) {}

public record InternalProvisionRequest(
    @NotNull Long memberId,             // audit correlation only; not the idempotency key
    @NotBlank String username,
    @NotEmpty List<String> roles
) {}

public record InternalProvisionResponse(
    Long userId,
    String username,
    String temporaryPassword,           // returned once; never persisted
    Instant expiresAt,
    String credentialStatus             // ISSUED
) {}

// UserGovernanceService.ManagedUserResponse additions
private String oneTimePassword;        // populated only on creation
private String credentialStatus;      // ISSUED, PENDING, FAILED
```

#### Credential provisioning idempotency (C3)

**Source of truth**: `auth.users` is authoritative for account existence, canonical `username`,
credential hash/state, rotation flags, expiry, and `credential_state_version`. The
`api-service.members.user_id` link is a projection written by `UserUpdatedEvent`; it is never used to
decide whether a provisioning call is a repeat and is never authoritative for credential state.

**Discriminator**: the unique canonical `username`. `memberId` is a correlation key recorded in the
audit event, not a second durable identity. A repeat is any internal provisioning request whose
canonical `username` already exists, regardless of the supplied `memberId`.

- First call: create the account and credential; `replayed = false`, `temporaryPassword` present
  exactly once.
- Existing account with no active credential (for example, an interrupted provisioning attempt or an
  older account row without a credential): issue the credential and return `replayed = false` with
  plaintext exactly once; this is not a replay.
- Repeat call: return the existing `userId` and `username`, the same stored `credentialStatus`
  (`ISSUED`), and the same `expiresAt`; `temporaryPassword` is null/omitted and `replayed = true`.
  No new credential, no `CREDENTIAL_ISSUED` audit row, and no session or epoch change.
- Existing username with a different intended member: `409 IDENTITY_CONFLICT`, no writes. The member
  uniqueness rules should have prevented this before provisioning.
- Existing username whose credential was rotated or expired: report the current credential status
  without plaintext; recovery is the authorized reset path, never a replay.

**Account-creation and link ownership**: only `InternalCredentialController` creates an account and its
credential. `auth` is the single publisher of `user-updated`: both the `member-created` consumer
(`MemberCreatedStrategy`) and the internal relink operation (`POST /internal/v1/credentials/relink`,
used by credential retry and reconciliation) resolve the canonical `username` and publish the link for
an existing account. The consumer never creates an account, sets a password, or issues a credential. If
the account is not present yet, it defers/retries within the bounded consumer policy; it does not fall
back to creating one.

#### Security-state claim validation and unknown states (B1)

Every protected route applies this table before authorization. Unknown state never means "allow".
"Current token" means a token minted after this feature; `sec_state_v` identifies the claim schema.

| Condition | Status | Stable error code |
|-----------|--------|-------------------|
| No bearer token / no authenticated principal | `401` | `AUTH_UNAUTHORIZED` |
| Token signature invalid, expired, or revoked | `401` | `AUTH_TOKEN_REVOKED` |
| `cred_epoch` older than authoritative `credential_state_version` | `401` | `AUTH_TOKEN_STALE` |
| `sec_state_v` missing on a current token, or unsupported version | `401` | `AUTH_TOKEN_STALE` |
| Any required security claim missing or malformed (`must_change_password`, `onboarding_required`, `onboarding_missing`, `cred_state`, `cred_epoch`) | `401` | `AUTH_TOKEN_STALE` |
| `cred_state` not one of `TEMPORARY`, `ACTIVE`, `EXPIRED` | `401` | `AUTH_TOKEN_STALE` |
| Claims valid but authoritative DB state is gated (`must_change_password = true` or onboarding required) on a non-allow-listed route | `403` | `AUTH_SECURITY_STATE_REQUIRED` |
| Claims valid but authoritative DB credential state cannot be determined (null/inconsistent flags) | `403` | `AUTH_SECURITY_STATE_REQUIRED` |
| Account disabled, suspended, or deleted | `401` | `AUTH_ACCOUNT_NOT_ELIGIBLE` |
| Expired temporary credential at sign-in | `401` | `AUTH_TEMPORARY_CREDENTIAL_EXPIRED` |
| Gated account calls an allow-listed first-login, onboarding status/profile, refresh, or sign-out route | `2xx` | — |

The web parser must never treat a missing or unsupported `sec_state_v` as active: it routes to the
gated/sign-in state so the UI cannot get ahead of the server, and every protected server call applies
this table. `api-service` trusts signed claims but denies on any gate or unknown state exactly as above.

### `api-service`

```java
public class MemberCreateResponse {     // wraps MemberResponse fields
    private Long id;
    private Long userId;
    private String tel;
    // ... existing member fields, unchanged ...
    private String credentialStatus;    // ISSUED | PENDING | FAILED
    private OneTimeCredential credential;
}

public record OneTimeCredential(
    String username,
    String temporaryPassword,
    Instant expiresAt
) {}
```

`MemberCreateResponse` serializes the same existing member fields so old consumers continue to work
(Decision 9). `credential` is `null` unless `credentialStatus = ISSUED`.

#### Member creation commit ordering (F2)

`MemberServiceImpl.saveMember` must never hold the member transaction open while calling `auth`.
The implementation uses `TransactionTemplate` (or an equivalent explicit programmatic boundary):

1. Validate and canonicalize the phone before the write.
2. Execute the member insert and the `member_outbox_events` insert in the same `transactionTemplate.execute(...)` boundary and return the committed member id. The transaction commits **before** any provisioning call.
3. The outbox row (`event_id` = a UUID generated at insert time, `event_type = member-created`, `member_id`, payload serialized with the shared Jackson `ObjectMapper`, `status = PENDING`, `attempts = 0`) is written atomically with the member; a rollback leaves no outbox row. The `event_id` is immutable across retries and republishes, appears unchanged in the published payload, and is the exact value the consumer inserts as the `member_processed_events` primary key.
4. After commit, the scheduled outbox dispatcher publishes `member-created` with broker-ack checks, bounded retries, and event-id deduplication; a publish failure leaves the row `PENDING` for retry instead of rolling back the committed member. An event exhausted to `FAILED` is eligible for bounded reconciliation/replay.
5. After commit, call `POST /internal/v1/credentials/provision` with the canonical `username` as the
   repeat discriminator and `memberId` as audit correlation only.
6. Map the outcome to `credentialStatus`: success `ISSUED`; timeout/transport `PENDING`; rejection
   `FAILED`. A provisioning failure never rolls back the member and never creates a second member;
   the response still carries the persisted member id.
7. Retry (`POST /api/v1/members/{id}/credentials/retry`) re-sends the same canonical username; the
   repeat discriminator is the canonical username (`memberId` is audit correlation only), it moves
   `PENDING`/`FAILED` to `ISSUED` at most once, never re-displays plaintext, and on success calls
   `POST /internal/v1/credentials/relink` with the member id and canonical username so `auth` publishes
   `user-updated` and the member is attached to its account.
8. The auth consumer records the `event_id` in `member_processed_events` in its own local transaction
   only after the link operation succeeds; the dedup insert never shares a transaction with the
   cross-service call. The link is idempotent per `(memberId, userId)`, so a redelivery between a
   successful link and the dedup insert produces one effective link. A delivery before the account
   exists is retried with backoff; an exhausted event goes to a DLQ for replay, and a duplicate
   delivery of a linked event is ignored.
9. A scheduled reconciliation job in `api-service` finds committed members with `members.user_id IS NULL`
   older than a threshold and calls the same idempotent `POST /internal/v1/credentials/relink` with
   bounded attempts; it never creates accounts or credentials and is a no-op for linked members.
10. If the member transaction rolls back, there is no provisioning call, no account, and no outbox row;
   the no-orphan test asserts zero identities for the failed attempt.

---

## 6. Liquibase migration

File: `src/api/auth/src/main/resources/db/changelog/v2/015-alter-users-credential-onboarding-fields.xml`.
Included after `v2/014-create-church-admin-processed-events.xml` in `db.changelog-master.xml`.
The consumer dedup table is a separate migration, `src/api/auth/src/main/resources/db/changelog/v2/016-create-member-processed-events.xml`, registered immediately after `015` so the column migration never carries unrelated tables. The backfill cursor table is likewise its own migration, `src/api/auth/src/main/resources/db/changelog/v2/017-create-credential-backfill-state.xml`, registered immediately after `016`.

**Member event outbox (`api-service`)**: `src/api/api-service/src/main/resources/db/changelog/v2/016-member-event-outbox.xml` creates `member_outbox_events` (`id`, `event_id VARCHAR(128) NOT NULL`, `event_type`, `member_id`, `payload`, `status` default `PENDING`, `attempts`, `claimed_at`, `claimed_by`, `created_at`, `sent_at`, `last_error`, unique `ux_member_outbox_event_id (event_id)`, and index `idx_member_outbox_status_claim (status, claimed_at)`) with `tableExists`/`indexExists` preconditions (index checks use `COUNT(DISTINCT index_name)`) and a rollback, mirroring `v2/013-church-admin-event-outbox.xml` and `v2/014-church-admin-outbox-claim-state.xml`; register it in the `api-service` `db.changelog-master.xml`. The dispatcher claims rows with a short `claimed_at`/`claimed_by` lease so concurrent dispatchers cannot double-publish, and retries bounded attempts into `FAILED`. `event_id` is a UUID generated inside the member transaction and immutable across retries/republishes. Consumers dedupe by `event_id` using the processed-events pattern (`member_processed_events(event_id VARCHAR(128) PRIMARY KEY, processed_at TIMESTAMP NOT NULL)` in the dedicated auth `016` file), inserting the row only after the link succeeds. The change is additive and forward-compatible.

```xml
<?xml version="1.0" encoding="UTF-8"?>
<databaseChangeLog xmlns="http://www.liquibase.org/xml/ns/dbchangelog"
                   xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                   xsi:schemaLocation="http://www.liquibase.org/xml/ns/dbchangelog
                   http://www.liquibase.org/xml/ns/dbchangelog/dbchangelog-4.30.xsd">

    <!-- One changeSet per column so a partially-applied/manual schema cannot make
         the migration skip the remaining columns. -->

    <changeSet id="015-users-add-full-name" author="opencode-eng">
        <preConditions onFail="MARK_RAN">
            <tableExists tableName="users"/>
            <not><columnExists tableName="users" columnName="full_name"/></not>
        </preConditions>
        <addColumn tableName="users">
            <column name="full_name" type="VARCHAR(255)"/>
        </addColumn>
        <rollback><dropColumn tableName="users" columnName="full_name"/></rollback>
    </changeSet>

    <changeSet id="015-users-add-email" author="opencode-eng">
        <preConditions onFail="MARK_RAN">
            <tableExists tableName="users"/>
            <not><columnExists tableName="users" columnName="email"/></not>
        </preConditions>
        <addColumn tableName="users">
            <column name="email" type="VARCHAR(320)"/>
        </addColumn>
        <rollback><dropColumn tableName="users" columnName="email"/></rollback>
    </changeSet>

    <changeSet id="015-users-add-phone-number" author="opencode-eng">
        <preConditions onFail="MARK_RAN">
            <tableExists tableName="users"/>
            <not><columnExists tableName="users" columnName="phone_number"/></not>
        </preConditions>
        <addColumn tableName="users">
            <column name="phone_number" type="VARCHAR(32)"/>
        </addColumn>
        <rollback><dropColumn tableName="users" columnName="phone_number"/></rollback>
    </changeSet>

    <changeSet id="015-users-add-must-change-password" author="opencode-eng">
        <preConditions onFail="MARK_RAN">
            <tableExists tableName="users"/>
            <not><columnExists tableName="users" columnName="must_change_password"/></not>
        </preConditions>
        <addColumn tableName="users">
            <column name="must_change_password" type="BOOLEAN" defaultValueBoolean="false">
                <constraints nullable="false"/>
            </column>
        </addColumn>
        <rollback><dropColumn tableName="users" columnName="must_change_password"/></rollback>
    </changeSet>

    <changeSet id="015-users-add-temp-expiry" author="opencode-eng">
        <preConditions onFail="MARK_RAN">
            <tableExists tableName="users"/>
            <not><columnExists tableName="users" columnName="temporary_password_expires_at"/></not>
        </preConditions>
        <addColumn tableName="users">
            <column name="temporary_password_expires_at" type="TIMESTAMP"/>
        </addColumn>
        <rollback><dropColumn tableName="users" columnName="temporary_password_expires_at"/></rollback>
    </changeSet>

    <changeSet id="015-users-add-password-issued-at" author="opencode-eng">
        <preConditions onFail="MARK_RAN">
            <tableExists tableName="users"/>
            <not><columnExists tableName="users" columnName="password_issued_at"/></not>
        </preConditions>
        <addColumn tableName="users">
            <column name="password_issued_at" type="TIMESTAMP"/>
        </addColumn>
        <rollback><dropColumn tableName="users" columnName="password_issued_at"/></rollback>
    </changeSet>

    <changeSet id="015-users-add-password-issued-by" author="opencode-eng">
        <preConditions onFail="MARK_RAN">
            <tableExists tableName="users"/>
            <not><columnExists tableName="users" columnName="password_issued_by"/></not>
        </preConditions>
        <addColumn tableName="users">
            <column name="password_issued_by" type="BIGINT"/>
        </addColumn>
        <rollback><dropColumn tableName="users" columnName="password_issued_by"/></rollback>
    </changeSet>

    <changeSet id="015-users-add-temp-consumed" author="opencode-eng">
        <preConditions onFail="MARK_RAN">
            <tableExists tableName="users"/>
            <not><columnExists tableName="users" columnName="temporary_credential_consumed_at"/></not>
        </preConditions>
        <addColumn tableName="users">
            <column name="temporary_credential_consumed_at" type="TIMESTAMP"/>
        </addColumn>
        <rollback><dropColumn tableName="users" columnName="temporary_credential_consumed_at"/></rollback>
    </changeSet>

    <changeSet id="015-users-add-profile-completed-at" author="opencode-eng">
        <preConditions onFail="MARK_RAN">
            <tableExists tableName="users"/>
            <not><columnExists tableName="users" columnName="profile_completed_at"/></not>
        </preConditions>
        <addColumn tableName="users">
            <column name="profile_completed_at" type="TIMESTAMP"/>
        </addColumn>
        <rollback><dropColumn tableName="users" columnName="profile_completed_at"/></rollback>
    </changeSet>

    <changeSet id="015-users-add-profile-required" author="opencode-eng">
        <preConditions onFail="MARK_RAN">
            <tableExists tableName="users"/>
            <not><columnExists tableName="users" columnName="profile_required"/></not>
        </preConditions>
        <addColumn tableName="users">
            <column name="profile_required" type="BOOLEAN" defaultValueBoolean="false">
                <constraints nullable="false"/>
            </column>
        </addColumn>
        <rollback><dropColumn tableName="users" columnName="profile_required"/></rollback>
    </changeSet>

    <changeSet id="015-users-add-credential-state-version" author="opencode-eng">
        <preConditions onFail="MARK_RAN">
            <tableExists tableName="users"/>
            <not><columnExists tableName="users" columnName="credential_state_version"/></not>
        </preConditions>
        <addColumn tableName="users">
            <column name="credential_state_version" type="BIGINT" defaultValueNumeric="0">
                <constraints nullable="false"/>
            </column>
        </addColumn>
        <rollback><dropColumn tableName="users" columnName="credential_state_version"/></rollback>
    </changeSet>

    <changeSet id="015-users-index-must-change" author="opencode-eng">
        <preConditions onFail="MARK_RAN">
            <tableExists tableName="users"/>
            <not><indexExists tableName="users" indexName="ix_users_must_change_password"/></not>
        </preConditions>
        <createIndex tableName="users" indexName="ix_users_must_change_password">
            <column name="must_change_password"/>
        </createIndex>
        <rollback><dropIndex tableName="users" indexName="ix_users_must_change_password"/></rollback>
    </changeSet>

    <changeSet id="015-users-index-temp-expiry" author="opencode-eng">
        <preConditions onFail="MARK_RAN">
            <tableExists tableName="users"/>
            <not><indexExists tableName="users" indexName="ix_users_temporary_password_expires_at"/></not>
        </preConditions>
        <createIndex tableName="users" indexName="ix_users_temporary_password_expires_at">
            <column name="temporary_password_expires_at"/>
        </createIndex>
        <rollback><dropIndex tableName="users" indexName="ix_users_temporary_password_expires_at"/></rollback>
    </changeSet>

    <changeSet id="015-users-unique-email" author="opencode-eng">
        <preConditions onFail="MARK_RAN">
            <tableExists tableName="users"/>
            <not><indexExists tableName="users" indexName="ux_users_email"/></not>
        </preConditions>
        <addUniqueConstraint tableName="users" columnNames="email" constraintName="ux_users_email"/>
        <rollback><dropUniqueConstraint tableName="users" constraintName="ux_users_email"/></rollback>
    </changeSet>

    <changeSet id="015-users-unique-phone" author="opencode-eng">
        <preConditions onFail="MARK_RAN">
            <tableExists tableName="users"/>
            <not><indexExists tableName="users" indexName="ux_users_phone_number"/></not>
        </preConditions>
        <addUniqueConstraint tableName="users" columnNames="phone_number"
                             constraintName="ux_users_phone_number"/>
        <rollback><dropUniqueConstraint tableName="users" constraintName="ux_users_phone_number"/></rollback>
    </changeSet>

</databaseChangeLog>
```

**`017-create-credential-backfill-state.xml` (auth)** — the backfill cursor is a separate file so the users-column migration stays single-purpose. File: `src/api/auth/src/main/resources/db/changelog/v2/017-create-credential-backfill-state.xml`; registered immediately after `016`.

```xml
<?xml version="1.0" encoding="UTF-8"?>
<databaseChangeLog xmlns="http://www.liquibase.org/xml/ns/dbchangelog"
                   xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                   xsi:schemaLocation="http://www.liquibase.org/xml/ns/dbchangelog
                   http://www.liquibase.org/xml/ns/dbchangelog/dbchangelog-4.30.xsd">

    <changeSet id="017-create-credential-backfill-state" author="opencode-eng">
        <preConditions onFail="MARK_RAN">
            <not><tableExists tableName="credential_backfill_state"/></not>
        </preConditions>
        <createTable tableName="credential_backfill_state">
            <column name="job_name" type="VARCHAR(64)">
                <constraints primaryKey="true" nullable="false"/>
            </column>
            <column name="last_processed_user_id" type="BIGINT"/>
            <column name="scanned_count" type="BIGINT" defaultValueNumeric="0">
                <constraints nullable="false"/>
            </column>
            <column name="matched_count" type="BIGINT" defaultValueNumeric="0">
                <constraints nullable="false"/>
            </column>
            <column name="completed_at" type="TIMESTAMP"/>
            <column name="updated_at" type="TIMESTAMP">
                <constraints nullable="false"/>
            </column>
        </createTable>
        <rollback>
            <dropTable tableName="credential_backfill_state"/>
        </rollback>
    </changeSet>

</databaseChangeLog>
```

**Deployment notes**

- Column defaults make the migration safe for the current rows; existing rows get
  `must_change_password = false` until the backfill evaluates them. The `profile_required` default is
  explicitly `false`, so no existing account is profile-gated by the migration; only the seeded root
  super-admin is inserted with `profile_required = true`.
- Per-column existence guards mean a manually-created column is skipped without blocking the
  remaining additive changes. The application still fails fast if a pre-existing column has an
  incompatible type, so operators must reconcile it before enabling the backfill.
- The unique constraints are added only when absent; if existing duplicate emails/phones block the
  constraint, the migration fails loudly rather than silently dropping data. Clean the duplicates
  administratively first.
- Rollback drops only the additive objects; it never touches existing data.

---

## 7. JPA mapping

```java
@Column(name = "full_name")
private String fullName;

@Column(name = "email")
private String email;

@Column(name = "phone_number")
private String phoneNumber;

@Builder.Default
@Column(name = "must_change_password", nullable = false)
private boolean mustChangePassword = false;

@Column(name = "temporary_password_expires_at")
private Instant temporaryPasswordExpiresAt;

@Column(name = "password_issued_at")
private Instant passwordIssuedAt;

@Column(name = "password_issued_by")
private Long passwordIssuedBy;

@Column(name = "temporary_credential_consumed_at")
private Instant temporaryCredentialConsumedAt;

@Column(name = "profile_completed_at")
private Instant profileCompletedAt;

@Builder.Default
@Column(name = "profile_required", nullable = false)
private boolean profileRequired = false;

@Builder.Default
@Column(name = "credential_state_version", nullable = false)
private long credentialStateVersion = 0L;
```

`User` keeps `@Data`/`@SuperBuilder`; `toString()` must exclude `password` and any one-time value.
The one-time password is not a field on `User`.

---

## 8. Audit events

| Event | Actor | Target | Outcome | Metadata (no secrets) |
|-------|-------|--------|---------|------------------------|
| `CREDENTIAL_ISSUED` | creating/provisioning operator or `SYSTEM` | user id | `SUCCESS` | source (`MEMBER_CREATE`, `ADMIN_PROVISION`, `SEED`), expiry |
| `CREDENTIAL_ISSUE_FAILED` | operator | member/user id | `FAILED` | reason code |
| `CREDENTIAL_ROTATED` | account holder | user id | `SUCCESS` | `cred_epoch` |
| `CREDENTIAL_ROTATION_DENIED` | account holder | user id | `DENIED` | violation codes |
| `CREDENTIAL_RESET` | authorized operator | user id | `SUCCESS` | new expiry |
| `CREDENTIAL_EXPIRED_DENIED` | account holder | user id | `DENIED` | — |
| `ONBOARDING_PROFILE_COMPLETED` | super-admin | user id | `SUCCESS` | changed field names |
| `ONBOARDING_PROFILE_INCOMPLETE` | super-admin | user id | `SUCCESS` | cleared field names |
| `CREDENTIAL_BACKFILL_SUMMARY` | `SYSTEM` | — | `SUCCESS` | scanned/matched/skipped |
| `SECURITY_STATE_DENIED` | account holder | user id | `DENIED` | route class, missing requirements |

Audit writes never include the temporary password, its hash, or the new password.

---

## 9. Backfill data access

```java
@Query("""
    SELECT u FROM User u
    WHERE u.id > :cursor
    ORDER BY u.id ASC
    """)
List<User> findPageAfter(@Param("cursor") long cursor, Pageable pageable);
```

The runner:

1. Reads or creates `credential_backfill_state('existing-predictable-credentials')`.
2. Pages with a bounded size and processes each page in its own transaction.
3. For each active account, computes the expected predictable value:
   - member/member-linked account: canonical `username` (the phone);
   - root super-admin: the **legacy** configured seeded default that predates this feature (a newly generated seed credential is never a backfill match).
4. Skips accounts with `must_change_password = true` or an already-rotated hash.
5. On a BCrypt match, sets `must_change_password = true`, `password_issued_at = now`,
   `temporary_password_expires_at = password_issued_at + 30 days`, and
   `credential_state_version++`, then writes an audit event. The expiry clock starts at the backfill
   issuance time, not at first sign-in.
6. Persists the cursor and counters after each page; marks `completed_at` at the end.
7. Emits a summary metric and audit record.

The job is idempotent, resumable, and safe to run on every boot when enabled.

---

## 10. Web state model

`AuthContext` parses the additive claims from the access token (or the sign-in response) into:

```ts
type SecurityState = {
  mustChangePassword: boolean
  onboardingRequired: boolean
  onboardingMissing: Array<'PASSWORD' | 'PROFILE'>
  credentialState: 'TEMPORARY' | 'ACTIVE' | 'EXPIRED'
  credentialEpoch: number
}
```

Routing rules:

- unauthenticated → `/login`
- authenticated + `mustChangePassword` → `/first-login` (all other routes redirect)
- authenticated + `onboardingMissing` includes `PROFILE` → `/onboarding`
- otherwise → requested route

The route guard is a convenience; every protected API call is still denied server-side when gated.
