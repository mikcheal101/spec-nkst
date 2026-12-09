# Contract: Tier Audit Events

This contract defines the audit event for tier activity. The backend writes each audit event with Jackson serialization. No code builds audit JSON by string concatenation. Each audit event is secret-free. Each audit event enters the append-only audit ledger.

## Event types

The system writes one audit event per completed action. Permitted event types:

- `GUEST_CREATED`
- `TIER_UPGRADED`
- `TIER_APPROVED`
- `TIER_SUSPENDED`
- `TIER_DOWNGRADED`
- `TIER_REVOKED`
- `TIER_REINSTATED`
- `ESCALATION_BLOCKED`

## Event JSON schema

Each audit event uses this Jackson-serialized shape:

```json
{
  "eventId": "e-5001",
  "eventType": "TIER_UPGRADED",
  "actorId": "u-900",
  "actorRole": "CHURCH_ADMIN",
  "actorScope": "c-42",
  "churchId": "c-42",
  "targetMemberId": "m-1001",
  "beforeTier": "GUEST",
  "afterTier": "STANDARD_MEMBER",
  "correlationId": "9f3a2c1e-0000-4000-8000-000000000001",
  "timestamp": "2026-12-08T10:00:00Z"
}
```

Required fields:

- `eventId` uniquely identifies the audit event.
- `eventType` names one permitted event type.
- `actorId` identifies the actor.
- `actorRole` names the actor role (for example `CHURCH_ADMIN` or `CLERK`).
- `actorScope` names the authorized church scope of the actor.
- `churchId` names the church of the transition.
- `targetMemberId` identifies the target member.
- `beforeTier` names the tier before the action. `GUEST_CREATED` uses `NONE`.
- `afterTier` names the tier after the action. `ESCALATION_BLOCKED` repeats the current tier.
- `correlationId` links the audit event to the request and to the response header.
- `timestamp` records the commit time in UTC.

No audit event carries secrets, tokens, passwords, or raw credential data.

## Exactly-once rule

Each Guest creation writes exactly one audit event. Each completed tier transition writes exactly one audit event. Each blocked escalation attempt writes exactly one audit event. A rejected optimistic-locking loser writes no transition audit event. Concurrent writers produce exactly one winner and exactly one audit event for the completed transition.

## Failure rule

The system publishes external side effects only after successful commit. If the audit write fails, the system rolls back the tier mutation. No tier change commits without its audit event. The system never leaves tier state and the ledger in disagreement.
