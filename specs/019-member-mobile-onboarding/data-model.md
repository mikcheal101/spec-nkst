# Data Model: Member Mobile Onboarding

## Entities

### Member

The Member identifies one member account. One Member belongs to exactly one ChurchScope.

| Field | Type | Null | Key | Description |
|---|---|---|---|---|
| memberId | Identifier | No | Primary key | Unique member identifier |
| username | Text(≤64) | No | Unique | System-generated sign-in name |
| fullName | Text(≤255) | No | — | Member full name |
| phone | Text(canonical) | No | — | Canonical phone digits; see validation rules |
| email | Text(≤320, canonical) | No | — | Canonical lower-case email; see validation rules |
| churchId | Identifier | No | Foreign key → ChurchScope.churchId | Home church of the member |
| rotationRequired | Boolean | No | — | True means the member must complete rotation before any other action (FR-002, FR-003, FR-004) |
| temporaryPasswordExpiry | Timestamp | No | — | Expiry of the provisioned temporary credential; 7 days after provisioning (FR-001; Assumptions) |
| temporaryCredentialActive | Boolean | No | — | True while the temporary credential remains valid and unused |
| createdAt | Timestamp | No | — | Creation time |
| updatedAt | Timestamp | No | — | Last update time |

Uniqueness rules:

- The system enforces unique phone globally across all churches (FR-117).
- The system enforces unique email globally across all churches (FR-118).

### MemberProfile

The MemberProfile holds onboarding data for one Member. One Member has at most one MemberProfile. A draft may omit required fields. A submit must include all required fields.

| Field | Type | Null | Key | Description |
|---|---|---|---|---|
| profileId | Identifier | No | Primary key | Unique profile identifier |
| memberId | Identifier | No | Foreign key → Member.memberId, unique | Owner member; one profile per member |
| churchId | Identifier | No | Foreign key → ChurchScope.churchId | Copy of the owner church scope for scope checks |
| displayName | Text(≤255) | Yes (draft) / No (submit) | — | Preferred display name |
| street | Text(≤255) | Yes (draft) / No (submit) | — | Street address (FR-102) |
| city | Text(≤128) | Yes (draft) / No (submit) | — | City (FR-102) |
| stateOrRegion | Text(≤128) | Yes (draft) / No (submit) | — | State or region (FR-102) |
| country | Text(≤128) | Yes (draft) / No (submit) | — | Country (FR-102) |
| postalCode | Text(≤32) | Yes (draft; required at submit only when the country uses postal codes) | — | Postal code (FR-102) |
| baptismStatus | Enum(`baptized`, `not_baptized`) | Yes (draft) / No (submit) | — | Baptism status (FR-103) |
| baptismDate | Date | Yes (draft; required at submit when `baptized`) | — | Baptism date (FR-103) |
| baptismPlace | Text(≤255) | Yes (draft; required at submit when `baptized`) | — | Baptism place (FR-103) |
| communicantStatus | Enum(`communicant`, `not_communicant`) | Yes (draft) / No (submit) | — | Communicant status (FR-104) |
| communicantDate | Date | Yes (draft; required at submit when `communicant`) | — | Communicant date (FR-104) |
| communicantPlace | Text(≤255) | Yes (draft; required at submit when `communicant`) | — | Communicant place (FR-104) |
| photoAssetId | Identifier | Yes (draft) / No (submit) | Foreign key → MediaAsset.assetId | Passport photo reference (FR-101) |
| completionFlag | Boolean | No | — | True when the profile holds all required valid values |
| correctionNotes | Text | Yes | — | Guidance for the member after rejection |
| idempotencyKey | Text(≤128) | No | Unique | Client-provided submit key; retries with the same key return one result and create no duplicate (FR-116) |
| createdAt | Timestamp | No | — | Creation time |
| updatedAt | Timestamp | No | — | Last update time |

### VerificationStatus

The VerificationStatus records the current verification state of one Member. Each Member has exactly one current VerificationStatus. History remains in AuditEvent records.

| Field | Type | Null | Key | Description |
|---|---|---|---|---|
| memberId | Identifier | No | Primary key, foreign key → Member.memberId | Owner member |
| status | Enum(`onboarding_incomplete`, `pending_verification`, `verified`, `rejected`) | No | — | Current status; only these four values exist (FR-301, FR-302) |
| effectiveAt | Timestamp | No | — | Time of the last status change |
| actorId | Identifier | Yes | — | Actor of the last change; member or admin identifier |
| rejectionReasons | List of Text | Yes (required when `rejected`) | — | One or more reasons; mandatory for rejection (FR-314) |
| correctionSteps | List of Text | Yes (optional when `rejected`; null/empty renders as `[]` per T148) | — | Correction steps shown to the member; reasons mandatory, steps optional (FR-305, SC-005) |
| auditReference | Identifier | No | Foreign key → AuditEvent.eventId | Reference to the audit record of the last change (FR-315) |

### ChurchScope

The ChurchScope defines the roster boundary for isolation. The system derives scope from server-side principal claims only.

| Field | Type | Null | Key | Description |
|---|---|---|---|---|
| churchId | Identifier | No | Primary key | Unique church identifier |
| churchName | Text(≤255) | No | — | Church name |
| rosterBoundary | Reference | No | — | Set of members that belong to this church |
| contributionBoundary | Reference | No | — | Set of contributions visible only inside this church |
| workflowBoundary | Reference | No | — | Set of workflows visible only inside this church |

Scope rules:

- The system derives church scope from verified principal claims for every request (FR-021).
- The system rejects any request that accesses data outside the member church scope (FR-022).
- The system validates each client-supplied identifier against the authorized subtree before use.
- The system applies the scope predicate in the query before pagination.
- The system never trusts a client-supplied church identifier as scope.

### MediaAsset

The MediaAsset represents one uploaded passport photo. Each asset belongs to exactly one Member and exactly one ChurchScope.

| Field | Type | Null | Key | Description |
|---|---|---|---|---|
| assetId | Identifier | No | Primary key | Unique asset identifier |
| ownerMemberId | Identifier | No | Foreign key → Member.memberId | Owner member |
| churchId | Identifier | No | Foreign key → ChurchScope.churchId | Tenant isolation key; media files stay inside one church (FR-108) |
| assetType | Enum(`passport_photo`) | No | — | Asset type; only passport photos exist in this feature |
| fileType | Enum(`JPG`, `JPEG`, `PNG`, `WEBP`) | No | — | Accepted file types (FR-105) |
| fileSizeBytes | Integer | No | — | Size in bytes; minimum 10 KB, maximum 5 MB (FR-106, FR-107) |
| storageReference | Text | No | — | Opaque reference to tenant-scoped secure storage (FR-108) |
| consentFlag | Boolean | No | — | True means the member consents to church use of the photo (FR-123) |
| uploadState | Enum(`staged`, `attached`) | No | — | `staged` means uploaded but not attached; `attached` means linked to a profile |
| createdAt | Timestamp | No | — | Creation time |

### AuditEvent

The AuditEvent records exactly one outcome per authentication, rotation, submit, or status change. Audit records contain no plaintext passwords, no plaintext tokens, and no secrets (FR-018, FR-019, FR-020).

| Field | Type | Null | Key | Description |
|---|---|---|---|---|
| eventId | Identifier | No | Primary key | Unique event identifier |
| eventAt | Timestamp | No | — | Event time |
| eventType | Enum(`AUTHENTICATION`, `ROTATION`, `SUBMIT`, `STATUS_CHANGE`, `ACCESS_DENIAL`, `RATE_LIMIT`) | No | — | Event category (domain reading of the event; `action` holds the emitter-verb reading of the same event) |
| action | Text | Yes | — | Emitter verb (e.g. `AUTH_SIGN_IN`); transport reading of the same event as `eventType` (domain reading) |
| actorId | Identifier | Yes (null on A3/refresh denial/validation rows per T125 as scoped by T137; No on success; A1-known denials keep the member reference, A2 denials keep the authenticated actor) | — | Actor; member, admin, or system identifier; null means no identified actor on A3/refresh denial/validation rows |
| subjectMemberId | Identifier | Yes (null on A3/refresh denial/validation rows per T125 as scoped by T137; No on success; A1-known denials keep the member reference, A2 denials keep the authenticated actor) | Foreign key → Member.memberId | Subject member; null means no identified subject on A3/refresh denial/validation rows |
| churchId | Identifier | Yes | — | Church scope at event time |
| priorStatus | Enum(`onboarding_incomplete`, `pending_verification`, `verified`, `rejected`, `none`) | Yes | — | Status before the event |
| newStatus | Enum(`onboarding_incomplete`, `pending_verification`, `verified`, `rejected`, `none`) | Yes | — | Status after the event |
| outcome | Enum(`SUCCESS`, `DENIED`, `FAILED`) | No | — | Event outcome |
| reasonText | Text | Yes | — | Reason codes or rejection reasons; never secrets |
| idempotencyKey | Text(≤128) | Yes | — | Submit or retry key when present |

## Relationships

- ChurchScope 1 — * Member: each Member belongs to exactly one ChurchScope. Each ChurchScope holds many Members.
- Member 1 — 0..1 MemberProfile: each Member has at most one MemberProfile. Each MemberProfile belongs to exactly one Member.
- Member 1 — 1 VerificationStatus: each Member has exactly one current VerificationStatus.
- Member 1 — * MediaAsset: each Member owns zero or more MediaAsset records. Each MediaAsset has exactly one owner.
- ChurchScope 1 — * MediaAsset: each MediaAsset belongs to exactly one ChurchScope. A member accesses only files from the member church (FR-108, FR-109, FR-110).
- MemberProfile 1 — 1 MediaAsset (at submit): each submitted profile references exactly one attached passport photo (FR-101).
- Member 1 — * AuditEvent: each status change and each authentication or rotation outcome writes one AuditEvent (FR-016, FR-017, FR-315).
- VerificationStatus 1 — 1 AuditEvent: each status change references the AuditEvent that records the change.

Deliberate differences from `011-member-onboarding-hardening`:

- 011 stores credential lifecycle on a central sign-in account with global unique email and phone. 019 stores member contact values on the Member and enforces GLOBAL uniqueness of phone/email across all churches; the difference from 011 is storage location only, not scope rule.
- 011 uses a 30-day temporary credential expiry. 019 uses a 7-day expiry.
- 011 gates on a rotation flag plus an optional profile flag. 019 gates on rotation plus the four-valued VerificationStatus.
- 011 profiles hold full name, email, and phone. 019 profiles hold residential address, baptism details, communicant details, and one passport photo.

## Validation rules

General rules:

- The client validates all onboarding fields before submit (FR-111).
- The server validates all onboarding fields again on submit (FR-112).
- The server decision is authoritative.
- The server rejects invalid input even when client validation passes (FR-112).
- Omitted optional PATCH fields mean no change. The system never treats an omitted field as a reset.

Phone and email identity rules:

- The system normalizes email before comparison: the system trims surrounding spaces and compares lower-case (FR-117 through FR-121; edge cases).
- The system normalizes phone before comparison: the system removes spaces, dashes, dots, brackets, and parentheses and compares dialled digits (FR-117 through FR-121; edge cases).
- The system enforces unique phone across all churches (FR-117).
- The system enforces unique email across all churches (FR-118).
- The system returns an exact conflict signal on duplicate phone or email (FR-121). The signal identifies the conflicting field. The signal states that the value already exists.

Photo rules:

- The profile requires one passport photo before submit (FR-101).
- The system accepts only JPG, JPEG, PNG, and WEBP files (FR-105).
- The system rejects files larger than 5 MB with a clear reason (FR-106).
- The system rejects files smaller than 10 KB with a clear reason (FR-107).
- A rejected file keeps the prior valid draft unchanged.
- A network drop during upload creates no visible partial media record.
- The system checks ownership on every media read (FR-109).
- The system checks ownership on every media write (FR-110).

Address rules:

- The profile requires street, city, state or region, and country before submit (FR-102).
- The profile requires postal code before submit only when the selected country uses postal codes (FR-102).

Baptism and communicant rules:

- The profile requires baptism status before submit: `baptized` or `not_baptized` (FR-103).
- When status is `baptized`, the profile requires baptism date and baptism place (FR-103).
- The profile requires communicant status before submit: `communicant` or `not_communicant` (FR-104).
- When status is `communicant`, the profile requires communicant date and communicant place (FR-104).

Draft and submit rules:

- The system saves a partial draft automatically and on user action (FR-113).
- A draft may omit required fields (FR-113).
- The system preserves all entered values and the uploaded photo reference in the draft (FR-113).
- The system restores the latest draft on resume with all saved values and the saved photo preview (FR-114).
- The system moves a profile to `pending_verification` only from a complete and valid state (FR-115).
- The system rejects submit when any required field is missing or invalid (FR-115).
- The system lists each missing field on rejection.
- The system changes no verification state on a rejected submit.
- The system keeps the last known good draft after a network drop (FR-116).
- The system permits safe retry after a network drop (FR-116).
- The system makes submit idempotent: a retry with the same idempotency key creates no duplicate profile and no duplicate media object (FR-116).
- A member with `pending_verification` cannot resubmit and cannot edit onboarding fields.

Rotation and auth rules:

- The system forces rotation before any onboarding route (FR-002).
- The system forces rotation before any authenticated route (FR-003).
- The system forces rotation on every backend endpoint for a member that has not completed rotation (FR-004).
- The system denies direct API bypass attempts without completed rotation (FR-005).
- Each denial fails closed and makes no business state change except audit (FR-006).
- The system enforces password complexity on rotation: minimum 12 characters with upper-case, lower-case, digit, and special character (FR-007).
- The system rejects a new password that equals the temporary password (FR-008).
- The system rejects reuse of the temporary password after rotation (FR-009).
- The system rate-limits authentication attempts and rotation attempts (FR-012).
- The system returns standard non-disclosing 429 plus Retry-After on rate limit (FR-013).
- The system makes no state change when it applies a rate limit (FR-014).
- The system discloses no account existence in auth errors or rate-limit responses (FR-015).

Restricted feature rules:

- The system defines restricted features as church-scoped contributions and restricted member directory and workflows (FR-310).
- The app enables restricted features only for `verified` (FR-306).
- The app blocks navigation to restricted features for all other statuses (FR-307).
- The backend denies restricted API requests for all other statuses (FR-308).
- The backend denies access when status is missing or unknown (FR-309).

## State transitions

Status values: `onboarding_incomplete`, `pending_verification`, `verified`, `rejected` (FR-302). The system assigns one verification status to each member (FR-301). No other value exists.

Allowed transitions:

| From | Event | To | Actor | Notes |
|---|---|---|---|---|
| `onboarding_incomplete` | Valid submit with all required fields and one valid photo | `pending_verification` | Member | Deterministic move; server validates all fields (FR-115) |
| `onboarding_incomplete` | Invalid submit | `onboarding_incomplete` | Member | No change; system lists each missing or invalid field |
| `pending_verification` | Admin approval | `verified` | Admin only (FR-312) | System records one audit event (FR-315) |
| `pending_verification` | Admin rejection with at least one reason | `rejected` | Admin only (FR-313, FR-314) | System shows reasons to the member; system records one audit event (FR-315) |
| `pending_verification` | Admin rejection with no reason | `pending_verification` | Admin | Rejected action; system keeps current status |
| `pending_verification` | Member edit or resubmit attempt | `pending_verification` | Member | Denied; no change |
| `rejected` | Member resubmit with complete valid data | `pending_verification` | Member (FR-311) | System records one audit event |
| `rejected` | Member resubmit with missing or invalid data | `rejected` | Member | Rejected transitions keep status on invalid input; system lists defects; no audit status change except denial record |
| `rejected` | Network drop during resubmit | `rejected` | — | System keeps prior status and shows a retry action |
| `verified` | Any move to `pending_verification` | — | — | Invalid; system rejects the change and keeps current status (FR-317) |
| Any status | Invalid admin transition | Current status | — | System validates each admin transition before it applies the change (FR-316); system rejects invalid transitions (FR-317) |

Invariants:

- Only an admin moves a member from `pending_verification` to `verified` (FR-312).
- Only an admin moves a member from `pending_verification` to `rejected` (FR-313).
- Each rejection provides at least one reason (FR-314).
- Each status change writes exactly one audit event with actor, time, prior status, new status, and reason (FR-315).
- A double-tap resubmit creates one pending request and one audit event.
- Audit records contain no secrets.

## Scale notes

- MySQL remains the system of record for Member, MemberProfile, VerificationStatus, ChurchScope, MediaAsset metadata, and AuditEvent rows. MongoDB holds document data only where the domain needs documents.
- Schema changes use versioned migrations.
- The system applies church scope and verification status predicates in the query before pagination. Pages and totals reflect the scoped result set only.
- Uniqueness checks use canonical phone and canonical email across all churches. Canonical values support indexed lookup at scale.
- Submit idempotency uses the stored idempotency key. Retries read the existing result before they write new rows.
- Media bytes live in tenant-scoped secure object storage, isolated by church. The relational record holds only the storage reference, never the bytes.
- Status screens and onboarding screens support 375 px width with no horizontal overflow (FR-122).
