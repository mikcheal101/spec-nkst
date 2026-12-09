# Data Model: Member Classification Tiers

**Branch**: `020-member-classification-tiers` | **Date**: 2026-12-08
**Spec**: `specs/020-member-classification-tiers/spec.md` | **Plan**: `specs/020-member-classification-tiers/plan.md`

**Language rule**: This document uses ASD-STE100. Each sentence is short. Each sentence uses active voice. Each sentence uses one term for one concept. The term for scope is `church`. The term for rank is `tier`. The term for the record is `audit event`.

## 1. Reuse Decision

- The model reuses `Member` for identity and church assignment.
- The model reuses `MemberProfile` for onboarding evidence and communicant evidence.
- The model maps `CommunicantStatus` to the tier. The model adds no second communicant flag.
- The model reuses `Announcement.churchId` for scope. The model adds an audience field.
- The model reuses `AuditLog` for the audit event sink. The model adds no second ledger.
- No sermon model exists in `src/api`. No contribution model exists in `src/api`. The model defines both as new logical entities with church scope and eligibility flag.

## 2. Member Tier

One member belongs to exactly one church. One member holds exactly one tier at one time. The tier lives on the member record. The version column guards concurrent writes. The suspension marker records active suspension without deleting the underlying tier.

| Field | Type | Constraints |
|---|---|---|
| `memberId` | Long, FK to `Member.id` | Required, unique, one row per member |
| `churchId` | Long, FK to `Church.id` | Required, immutable, matches `Member.church_id` |
| `tier` | Enum (`GUEST`, `STANDARD_MEMBER`, `VERIFIED_COMMUNICANT`) | Required, stored as string |
| `version` | Long | Required, starts at 0, increments on each transition |
| `suspended` | Boolean | Required, default false |
| `suspendedAt` | Instant, nullable | Set only when `suspended` is true |
| `suspendedBy` | Long (actor ID), nullable | Set only when `suspended` is true |

Validation rules:

- The system rejects a null tier.
- The system rejects a null church ID.
- The system rejects a church ID change after creation.
- The system rejects a self-assigned tier change.
- The system derives `CommunicantStatus.COMMUNICANT` from tier `VERIFIED_COMMUNICANT`. The system permits no conflicting pair.
- The system treats a suspended member as Guest-level access. The system keeps the stored tier value during suspension.

## 3. Church Scope

The church bounds every tier, every content item, and every administration action. One church equals one tenant.

| Field | Type | Constraints |
|---|---|---|
| `churchId` | Long, PK | Required, immutable |
| `name` | String | Required |
| `status` | Enum (`ACTIVE`, `INACTIVE`) | Required, default `ACTIVE` |

Validation rules:

- The system binds each member to exactly one church.
- The system derives scope only from verified server-side principal claims.
- The system validates each client-supplied church ID against the principal scope before lookup.
- The system denies cross-church reads and writes with `403 Forbidden`.

## 4. Announcement

The announcement carries an audience. The audience decides tier visibility inside the assigned church.

| Field | Type | Constraints |
|---|---|---|
| `announcementId` | Long, PK | Required |
| `churchId` | Long | Required, immutable, indexed |
| `audience` | Enum (`ALL`, `TARGETED`, `COMMUNICANT_ONLY`) | Required, default `ALL` |
| `content` | Text | Required |
| `status` | Enum (`DRAFT`, `PUBLISHED`, `ARCHIVED`) | Required |

Reuse note: `Announcement` already holds `churchId`. This feature adds only the `audience` field. The existing `rolesAllowed` list remains for role checks. The audience field controls tier checks.

Validation rules:

- The system shows audience `ALL` items to every tier in the assigned church.
- The system shows audience `TARGETED` items only to eligible Standard Members and Verified Communicants.
- The system shows audience `COMMUNICANT_ONLY` items only to Verified Communicants.
- The system filters by church ID and audience in the database query before pagination.

## 5. Sermon

No sermon model exists in `src/api` today. Web calls the media service. The data model defines the sermon contract here. Each sermon carries its own eligibility flag. Church staff sets the flag.

| Field | Type | Constraints |
|---|---|---|
| `sermonId` | String or Long | Required |
| `churchId` | Long | Required, immutable, indexed |
| `eligibleStandard` | Boolean | Required, default false, staff-set only |
| `status` | Enum (`DRAFT`, `PUBLISHED`, `ARCHIVED`) | Required |

Validation rules:

- The system denies all Guest access to sermons.
- The system permits Standard Member access only when `eligibleStandard` is true or tier is Verified Communicant.
- The system permits Verified Communicant access when the item is published in the assigned church.
- Only church staff of the same church sets `eligibleStandard`.
- The system re-checks tier and flag server-side on each request.

## 6. Contribution

No contribution model exists in `src/api` today. Web calls the contribution service. The data model defines the contribution contract here. Each contribution carries its own eligibility flag. Church staff sets the flag.

| Field | Type | Constraints |
|---|---|---|
| `contributionId` | String or Long | Required |
| `churchId` | Long | Required, immutable, indexed |
| `memberId` | Long, nullable | Owner of the giving record |
| `eligibleStandard` | Boolean | Required, default false, staff-set only |
| `status` | Enum (`PENDING`, `RECORDED`, `ARCHIVED`) | Required |

Validation rules:

- The system denies all Guest access to contributions.
- The system permits Standard Member access only when `eligibleStandard` is true.
- The system permits Verified Communicant access when the item is eligible in the assigned church.
- Only church staff of the same church sets `eligibleStandard`.
- The system re-checks tier and flag server-side on each request.

## 7. Tier Transition

The transition records one validated tier change. The writer supplies the expected version. A version mismatch rejects the write.

| Field | Type | Constraints |
|---|---|---|
| `transitionId` | Long or UUID | Required |
| `targetMemberId` | Long | Required |
| `churchId` | Long | Required, must match member church |
| `beforeTier` | Enum tier | Required |
| `afterTier` | Enum tier | Required, must differ from `beforeTier` |
| `actorId` | Long | Required, must differ from target on upgrade |
| `prerequisiteEvidence` | Reference (onboarding record, approval record) | Required on forward upgrades |
| `expectedVersion` | Long | Required |
| `outcome` | Enum (`SUCCESS`, `DENIED`, `CONFLICT`, `ROLLED_BACK`) | Required |

Validation rules:

- The system validates prerequisites before commit.
- The system validates actor authority and church scope before commit.
- The system validates the version number before commit.
- Failed validation prevents mutation.
- Failed audit write rolls back the mutation.
- Side effects publish only after commit.

## 8. Audit Event (Reuse `AuditLog`)

The model reuses `AuditLog` in `auth`. Each Guest creation, tier change, and blocked attempt writes exactly one audit event. The payload uses the approved JSON serializer. The payload holds no secret.

| AuditLog field | Tier use |
|---|---|
| `actorUserId` | Actor ID |
| `actorUsername` | Actor display name (no secret) |
| `action` | Event type (`GUEST_CREATED`, `TIER_UPGRADED`, `TIER_APPROVED`, `TIER_SUSPENDED`, `TIER_DOWNGRADED`, `TIER_REVOKED`, `TIER_REINSTATED`, `ESCALATION_BLOCKED`) |
| `resourceType` | Fixed value `MEMBER_TIER` |
| `resourceId` | Target member ID |
| `outcome` | `SUCCESS`, `DENIED`, `CONFLICT`, `ROLLED_BACK` |
| `reasonCode` | Denial or conflict reason |
| `correlationId` | Request correlation ID, required |
| `beforeJson` | Before-tier plus church ID plus actor role and scope |
| `afterJson` | After-tier plus church ID plus prerequisite evidence reference |

Validation rules:

- The system writes the audit event in the same transaction as the mutation.
- Audit failure rolls back the mutation.
- The system writes one audit event per completed transition.
- The system writes one audit event per blocked escalation attempt.
- The system serializes payloads with Jackson. The system never builds JSON by string concatenation.

## 9. Transition State Machine

States: `GUEST`, `STANDARD_MEMBER`, `VERIFIED_COMMUNICANT`, `SUSPENDED` (overlay), `REVOKED` (no access).

Edges and guards:

1. `GUEST` → `STANDARD_MEMBER` (upgrade). Guard: complete onboarding validation passes. Guard: actor is admin or clerk of the same church. Guard: version matches. Guard: actor differs from target.
2. `STANDARD_MEMBER` → `VERIFIED_COMMUNICANT` (upgrade). Guard: baptism details pass approval. Guard: communicant details pass approval. Guard: approver is clerk or admin of the same church. Guard: version matches. Guard: approver differs from target.
3. Any tier → `SUSPENDED` (suspension). Guard: actor is admin or clerk of the same church. Guard: version matches. Effect: member keeps Guest-level access only.
4. `SUSPENDED` → prior tier (lift). Guard: actor is admin or clerk of the same church. Guard: version matches. Effect: system clears the suspension marker.
5. `VERIFIED_COMMUNICANT` → `STANDARD_MEMBER` (downgrade). Guard: actor is admin or clerk of the same church. Guard: version matches.
6. `STANDARD_MEMBER` → `GUEST` (downgrade). Guard: actor is admin or clerk of the same church. Guard: version matches.
7. `VERIFIED_COMMUNICANT` → `GUEST` (multi-tier downgrade). Guard: actor is admin or clerk of the same church. Guard: version matches.
8. Any tier → `REVOKED` (revocation). Guard: actor is admin or clerk of the same church. Guard: version matches. Effect: member loses all access including audience `ALL`.
9. `REVOKED` → `GUEST` (re-invite). Guard: actor is admin or clerk of the same church. Guard: version matches.

No other edge exists. The system rejects self-approval on edges 1 and 2. The system rejects cross-church actors on every edge. The system rejects stale versions with a deterministic conflict response. The system records exactly one audit event per completed edge.

## 10. Migration Notes

- Migrations are additive only. Migrations add columns. Migrations add no destructive change.
- Migrations are reversible. Each migration ships a deterministic down path.
- Existing members map to tiers without widening access. Members with verified communicant evidence map to `VERIFIED_COMMUNICANT`. Members with complete onboarding map to `STANDARD_MEMBER`. All other members map to `GUEST`.
- New columns use safe defaults: `tier` defaults to `GUEST`, `version` defaults to 0, `suspended` defaults to false, `audience` defaults to `ALL`, eligibility flags default to false.
- The backfill runs in one deterministic pass. The backfill writes no audit event per row. The backfill logs counts only.
- Indexes arrive with the migration: index on `(church_id, tier)`, index on `(church_id, audience)`, index on `(church_id, eligible_standard)`.
