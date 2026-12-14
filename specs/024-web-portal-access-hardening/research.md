# Research: Web Portal Access Hardening

**Feature**: `specs/024-web-portal-access-hardening/spec.md`
**Date**: 2026-12-13
**Method**: Spec clarification session (5 questions, 5 answers) + codebase inspection (`src/web/src`, `src/api/announcement`).

All `NEEDS CLARIFICATION` items are resolved. No open technical unknowns remain.

## D1: Denial UX for plain members on the web portal

- **Decision**: The web portal shows an inline unauthorized-access page for plain members. The page keeps the session active. The page does not auto-redirect. The page offers a safe next action (for example return to home or open the mobile application).
- **Rationale**: One fixed denial path keeps tests exact and keeps users oriented. An active session avoids forced sign-out loops. A next action preserves mobile self-service.
- **Alternatives considered**: Auto-redirect to `/login` (rejected: destroys session context and confuses signed-in users). Redirect to a mobile guidance page (rejected: adds a new route for a denial case).

## D2: Removal shape for admins page and invite-admin flow

- **Decision**: The change deletes the admins page (route, links, components, strings) and the invite-admin controls, client services, and server endpoints/handlers. Old calls to removed endpoints receive a standard not-found response with zero side effects.
- **Rationale**: Full deletion removes dead function and shrinks attack surface. A standard not-found response is deterministic and testable.
- **Alternatives considered**: Disabled routes returning `403`/`410` (rejected by Hirekaan Micheal Hemen direction in clarification Q2). Role-restricted keep (rejected: the feature explicitly removes the flow).

## D3: Idempotent announcement creation with concurrency guard

- **Decision**: Identical repeated submissions with the same idempotency key act as one idempotent create. The first submit creates one record. A retry with the same key returns the same success with the same announcement id. Simultaneous identical submissions without a shared idempotency key create one record only. The losing submission receives `409 Conflict` with zero duplicate rows. The audit sink is a local transactional database row in the announcement service. Forwarding to `audit-ledger-service` uses a post-commit transactional outbox per Principle IX only.
- **Rationale**: Double-clicks and network retries must not create duplicates. A race without a shared key must still keep one record. A `409 Conflict` response marks the loser in a clear way. A local row keeps the write atomic. An outbox keeps forwarding safe after commit.
- **Alternatives considered**: `409 Conflict` on keyed retry (rejected in clarification Q3; a keyed retry returns the same id). Silent duplicate rows (rejected: breaks audit exactness). Direct cross-service write in the request transaction (rejected: violates Principle IX).

## D4: Baptism control shape

- **Decision**: The Baptism section uses exactly one toggle switch with a clear on/off state, clean label alignment, 44px minimum touch target, WCAG 2.1 AA contrast, and zero raw Unicode emojis.
- **Rationale**: One fixed control keeps pointer, touch, keyboard, and screen-reader checks exact across viewports. A switch gives a clear binary state for a yes/no attribute.
- **Alternatives considered**: Native checkbox (rejected in clarification Q4). Layered checkbox-over-switch (rejected: causes the reported overlap defect).

## D5: Timestamp rule for `expiresAt`

- **Decision**: A timestamp without zone offset (for example `2026-12-23T01:31`) means local time in the church operating zone. A full ISO timestamp with offset keeps its exact instant. An unparsable value returns `400` or `422` with a field error and zero state change.
- **Rationale**: Users enter local wall time. One fixed zone rule removes hour-shift bugs. Explicit rejection keeps failures visible.
- **Alternatives considered**: UTC reading (rejected: shifts evening events by hours). Mandatory offset (rejected: breaks the reference payload in the spec).

## D6: Announcement HTTP 500 root-cause fix plan (confirmed by code inspection)

- **Decision**: The backend fix closes every exception escape path on `POST /api/v1/announcements` so valid payloads never return 500 and invalid payloads return `400`/`422`. Confirmed escape paths in `src/api/announcement/`: duplicate-title unique violation (`uk_announcement_church_title` + `title unique=true` throws `DataIntegrityViolationException` on retry → 500, strongest hypothesis); `ChurchGrpcClientImpl.getChurchByToken` failure or missing bearer in `extractBearerToken` (`StatusRuntimeException` / `IllegalStateException` → 500); unknown `priority` enum or wrong JSON types (`HttpMessageNotReadableException` → 500). `GlobalExceptionHandler` (77 lines) currently maps only validation, `ResponseStatusException`, `IllegalArgumentException`, `AccessDeniedException`, and `AuthenticationException`, with a catch-all to 500.
- **Rationale**: A 500 on a valid payload shows an unhandled server path (persistence, gRPC, or mapping failure). Each path needs a typed handler or a guard: idempotency guard for duplicate titles (return same id), safe church-resolution fallback with a typed error, strict body mapping with `400`/`422`, unknown-role rejection with `400` per FR-016, church-zone normalization of `expiresAt` per D5, and an audit write per FR-017 (no audit sink exists today beyond `AuditingEntityListener`).
- **Alternatives considered**: Frontend-only mitigation (rejected: the server must never return 500 for valid input). Broad exception-to-500 passthrough (rejected: violates the fail-safe and exact-code gates).

## D7: Strict mutual client separation

- **Decision**: The web portal admits `ELDER`, `ADMIN`, `SUPER_ADMIN`, `PASTOR`, `DEACON`, `CHURCH_ADMIN`, plus explicitly assigned leadership titles with the authority flag. The web portal denies plain members with the inline page and `403` on APIs. The mobile application on iOS and Android admits plain members for self-service and denies leadership and admin roles with a standard error and zero state change. `CHURCH_ADMIN` is a first-class portal role verified against `ERole` and `AuthorityRoles`. `CHURCH_ADMIN` has no mobile self-service access.
- **Rationale**: One term means one thing on each surface. A fixed two-way gate keeps tests exact and keeps privilege paths closed. A first-class `CHURCH_ADMIN` role avoids title-flag ambiguity.
- **Alternatives considered**: Web-only gating with mobile preservation and no negative mobile check (rejected: leaves leader access on mobile unverified). `CHURCH_ADMIN` as a title (rejected: `ERole` defines it as a role and the portal code already lists it in `PORTAL_ROLES`).

## Best-practice notes applied to all streams

- Server enforces RBAC on every protected API. Client gates stay as UX aids only.
- Scope derives from verified server claims. Client-supplied IDs undergo validation before use.
- Validation failures change no state and return field-level errors.
- Audit writes use a proper JSON serializer with exact outcome counts.
- Splits obey Article VIII ceilings from the start. New files stay small instead of growing then splitting.
