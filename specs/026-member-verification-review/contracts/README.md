# Verification Review Contracts

This guide maps each endpoint to its requirements. It uses simple prose only.

## Scope rule

- All endpoints use one church scope: `{churchId}`.
- The system checks scope before paging.
- The system fails closed on all errors.
- Mutating calls need `Idempotency-Key` and `version`.

## Endpoint map

| Method and path | Action | Main FR IDs |
|---|---|---|
| `GET /api/v1/churches/{churchId}/verifications` | List queue, filter by `state`, `from`, `to`, page with `page`, `size` (max 100). Totals reflect scoped set only. | FR-001, FR-002, FR-003, FR-004, FR-005, FR-012, FR-014 |
| `GET /api/v1/churches/{churchId}/verifications/{submissionId}` | Read one submission. Block cross-church reads. | FR-002, FR-012, FR-014 |
| `POST /api/v1/churches/{churchId}/verifications/{submissionId}/approve` | Approve one pending submission. Body holds `version`. Save reviewer, time, outcome. | FR-006, FR-008, FR-009, FR-010, FR-012, FR-013, FR-014, FR-015 |
| `POST /api/v1/churches/{churchId}/verifications/{submissionId}/reject` | Reject one pending submission. Body holds `version` and `reasons[]`. Each reason holds 10 to 500 chars after trim. | FR-006, FR-007, FR-008, FR-009, FR-010, FR-012, FR-014, FR-015 |
| `POST /api/v1/churches/{churchId}/verifications/{submissionId}/resubmit` | Member sends new details. Body holds new `payload`. System opens a new pending version. History stays intact. | FR-011, FR-017 |
| `POST /api/v1/churches/{churchId}/verifications/{submissionId}/revoke` | Admin only. Body holds `version` and `reason`. System returns member to pending. Clerks must not call this path. | FR-015A |

## Audit and gating notes

- Each queue view, approval, rejection, conflict, and gating change writes one audit event (FR-018, FR-019, FR-020).
- Server enforces gating state on each restricted call (FR-015, FR-016, FR-017).
- Interface meets access rules for small screens (FR-021).

## Error table

| Code | Meaning | When it occurs |
|---|---|---|
| 400 | Bad input | Bad filter, bad page size, missing `version`, bad payload. State stays unchanged. |
| 401 | No valid login | No token or bad token. Server sends no data. |
| 403 | Forbidden | Cross-church call, no authority, self-approval, or clerk calls revoke. No state change occurs. |
| 404 | Not found | No church or no submission in this scope. |
| 409 | Conflict | Stale `version` or superseded review. Read again and retry with new `version`. |
| 422 | Reason rule failed | Reason is empty, blank, too short, or too long. State stays pending. |

No endpoint throttling exists in this feature. The contract promises no 429.

## Schemas

- `Submission`: submission record with state and `version`.
- `Decision`: outcome with reviewer, time, reasons, and audit ref.
- `AuditEventRef`: event link with correlation ID.
- `Error`: error code with message.
