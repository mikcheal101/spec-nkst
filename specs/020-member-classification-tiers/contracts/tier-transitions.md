# Contract: Tier Transitions

This contract defines tier transition operations. The backend owns this contract. Web and mobile call this contract. No client bypasses this contract.

## Operations

The system permits these operations:

- `UPGRADE_TO_STANDARD` moves `Guest` to `Standard Member`.
- `APPROVE_TO_VERIFIED` moves `Standard Member` to `Verified Communicant`.
- `SUSPEND` limits the member to Guest-level access.
- `DOWNGRADE` lowers the tier by one or more tiers.
- `REVOKE` removes all access.
- `REINSTATE` restores the tier held before suspension or revocation.

Only a church admin or a clerk of the same church triggers an operation. The actor never equals the target member. The system rejects self-approval fail-closed.

## Request shape

Each request sends this JSON body:

```json
{
  "targetMemberId": "m-1001",
  "churchId": "c-42",
  "operation": "UPGRADE_TO_STANDARD",
  "expectedVersion": 3,
  "reason": "Onboarding complete",
  "evidence": {
    "onboardingComplete": true
  }
}
```

Field rules:

- `targetMemberId` identifies the target member. The field is required.
- `churchId` identifies the church. The field is required.
- `operation` names one permitted operation. The field is required.
- `expectedVersion` carries the version number the caller last read. The field is required. The system uses the field for optimistic locking.
- `reason` states the business reason. The field is required for `SUSPEND`, `DOWNGRADE`, and `REVOKE`. The field is optional for forward upgrades.
- `evidence` carries prerequisite proof. `UPGRADE_TO_STANDARD` requires `onboardingComplete: true`. `APPROVE_TO_VERIFIED` requires approved baptism details and approved communicant details.

## Prerequisite checks

The system validates prerequisites in this order:

1. The system authenticates the actor. Missing or invalid credentials deny the request.
2. The system derives church scope only from verified server-side principal claims. The system never trusts client-supplied scope.
3. The system validates `churchId` and `targetMemberId` against the authorized scope of the actor. Cross-church requests receive denial.
4. The system confirms the target member belongs to exactly one church. The system confirms the church equals the request `churchId`.
5. The system re-checks the current tier from authoritative server-side data. The system never honors a stale token tier.
6. The system checks the expected version against the stored version. A mismatch rejects the update.
7. The system checks operation-specific prerequisites:
   - `UPGRADE_TO_STANDARD` requires complete member onboarding validation.
   - `APPROVE_TO_VERIFIED` requires approval of baptism and communicant details by a church admin or a clerk of the same church.
   - `SUSPEND` requires an active non-suspended tier and a reason. Suspension limits the member to Guest-level access.
   - `DOWNGRADE` requires a higher current tier and a reason.
   - `REVOKE` requires a reason.
   - `REINSTATE` requires a prior suspended or revoked state.
8. The system writes one audit event. Audit failure rolls back the mutation.

## Success response

Success returns status `200 OK` with this body:

```json
{
  "memberId": "m-1001",
  "churchId": "c-42",
  "beforeTier": "GUEST",
  "afterTier": "STANDARD_MEMBER",
  "version": 4,
  "correlationId": "9f3a2c1e-0000-4000-8000-000000000001"
}
```

The system echoes the correlation ID in the `X-Correlation-ID` response header.

## Failure responses

- Missing or invalid credentials return `401 Unauthorized`.
- Failed actor authority, failed scope check, failed prerequisite check, or self-approval returns `403 Forbidden`. The body follows the denial contract in `guard-errors.md`.
- Failed request validation returns `400 Bad Request` with code `VALIDATION_ERROR`.
- A version mismatch returns `409 Conflict`. The body uses the shared `ErrorResponse` shape with code `TIER_VERSION_CONFLICT`. The ledger records no audit event for the rejected write. The caller re-reads the current tier and version, then retries.
- A failed audit write rolls back the mutation. The system returns `500 Internal Server Error` with code `INTERNAL_ERROR`. The tier stays unchanged.
