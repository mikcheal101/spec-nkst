# Data Model: Web Portal Access Hardening

**Feature**: `specs/024-web-portal-access-hardening/spec.md`
**Date**: 2026-12-13

## User

- **Fields**: id, display name, assigned roles (list), leadership titles (list with authority flag), baptism state, session reference.
- **Validation**: Identity comes from verified sign-in. Roles and titles come from server records only.
- **Relationships**: One user holds zero or more roles. One user holds zero or more leadership titles. One user holds one session at a time per device.
- **State transitions**: Signed out → signed in → role-checked (authorized or plain member) → rotation-required (first login) → active or denied (web portal).

## Authorized role

- **Values**: `ELDER`, `ADMIN`, `SUPER_ADMIN`, `PASTOR`, `DEACON`, `CHURCH_ADMIN`, plus explicitly assigned leadership titles with the authority flag set. `CHURCH_ADMIN` is a first-class portal role. The list matches `ERole` and `AuthorityRoles`.
- **Validation**: The server checks the role list on each protected request. An unknown value never grants access.
- **Rule**: A user with at least one authorized role is authorized. A user with none is a plain member. The web portal admits authorized roles only. The mobile application denies authorized roles for self-service.

## Plain member

- **Fields**: member record, baptism state (baptised or non-baptised), no authorized role.
- **Validation**: Baptism state never grants web portal access by itself.
- **Rule**: The web portal denies this user with the inline page. The mobile application on iOS and Android serves this user for self-service.

## Session

- **Fields**: access token, refresh token, rotation flag (`mustChangePassword`), expiry time.
- **Validation**: Missing, malformed, expired, or unverifiable claims deny the request with a standard error.
- **State transitions**: Active → cleared on sign-out (tokens removed from client storage, server revocation called where supported) → `/login` redirect. A race with expiry still clears local state and still redirects.

## Announcement

- **Fields**: id, title (required, non-blank), content (required, non-blank), priority (`LOW`, `MEDIUM`, `HIGH`, `URGENT`), expiry time (`expiresAt`, optional), visible roles (`rolesAllowed`, list of known roles), creator id, scope (church/sub-church from server claims), audit record.
- **Validation**: Title and content are required. Priority must be one of the four values. `expiresAt` follows the D5 timestamp rule. Each entry in `rolesAllowed` must be a known role. Any violation returns `400` or `422` with field errors and zero state change.
- **Idempotency**: An idempotency key (client-generated request id or content hash) maps a retry to the first record. A retry with the same key returns the same id with success. No duplicate row is created. Simultaneous identical submissions without a shared key create one record only. The losing submission receives `409 Conflict`.
- **State transitions**: Draft (client) → submitted → validated → persisted + audited (one record) → returned (`201` or `200`). Invalid input stops at validated-failed with no persistence and no audit row for a create that never happened. A race loser stops with `409 Conflict` and no second row.

## Baptism state

- **Fields**: baptised (yes/no) on the add-member form.
- **Validation**: The control reports one deterministic boolean. Rapid repeated input resolves to the last settled state.
- **Rule**: Exactly one toggle switch captures the value. Display value always matches stored value.

## Audit record (announcement create)

- **Fields**: event id, announcement id, actor id, actor roles, action (`ANNOUNCEMENT_CREATE`), outcome (success or validation-failure), reason code, correlation id, timestamp.
- **Validation**: Serialization uses a proper JSON serializer. Exact counts are asserted in tests (one success row per logical create).
- **Sink**: A local transactional database row in the announcement service. Forwarding to `audit-ledger-service` uses a post-commit transactional outbox per Constitution Principle IX only.
