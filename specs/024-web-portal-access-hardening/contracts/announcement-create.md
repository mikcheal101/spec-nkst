# Contract: Announcement Creation

**Endpoint**: `POST /api/v1/announcements`
**Spec refs**: FR-014, FR-015, FR-016, FR-017; SC-005, SC-006.

## Success (valid payload)

- **Status**: `201` or `200`.
- **Body**: the created announcement (id, title, content, priority, `expiresAt`, `rolesAllowed`, creator, scope).
- **Rule**: A valid payload never returns `500`.
- **Reference valid payload**:
  - Title: `Chirstmass carol`.
  - Content: `We are having our carol this week`.
  - Priority: `HIGH`.
  - `expiresAt`: `2026-12-23T01:31` (zoneless means church operating zone local time).
  - `rolesAllowed`: [`SUPER_ADMIN`, `PASTOR`].

## Validation failure (invalid payload)

- **Status**: `400` or `422`.
- **Body**: field-level errors (field name + reason).
- **Rule**: Zero state change. Zero audit row for a create that never happened.
- **Cases**: missing title, missing content, unknown priority, unparsable `expiresAt`, unknown role in `rolesAllowed`.

## Idempotent retry

- **Rule**: An identical retry with the same idempotency key returns the same success with the same announcement id. The server creates one record only.
- **Race rule**: Simultaneous identical submissions without a shared idempotency key create one record only. The server rejects the losing submission with `409 Conflict` and zero duplicate rows.
- **Audit**: One logical create yields exact audit counts in a local transactional database row in the announcement service (asserted in tests). Forwarding to `audit-ledger-service` uses a post-commit transactional outbox per Constitution Principle IX only.

## Authorization

- **Rule**: The server checks the caller role on every call. A plain member receives `403 Forbidden` with a standard error and zero side effects.
