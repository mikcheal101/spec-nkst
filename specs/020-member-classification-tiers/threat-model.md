# 020 Threat Model — Member Classification Tiers

**Scope:** tier-gated read and transition paths in `api-service` (member domain) and
`announcement` (audience, eligibility, and scope filters), the shared guard and audit
contracts, and the web and mobile tier surfaces. Every threat below names the negative
test that proves the control and the expected status and code. All denials assert no
unauthorized row, tier write, outbox row, success audit, credential, or cross-church
payload. Denial auditing is the only allowed side effect, and it is exactly one row
with the expected reason.

**Denial vocabulary (contract `contracts/guard-errors.md`, `contracts/tier-transitions.md`):**
missing or invalid credentials deny with `401` (`AUTH_UNAUTHORIZED` on announcement
reads, `UNAUTHENTICATED` on member paths, `AUTH_TOKEN_STALE` for a rotated epoch).
Authenticated but unauthorized requests deny with `403` code `AUTHZ_FORBIDDEN` and
message `Access denied`. Denied and nonexistent protected resources share the identical
`403` body (deliberate divergence from the `404` masking used in 013; the 020 contract
requires identical `403`). Request validation failures deny with `400`
`VALIDATION_ERROR`. A lost optimistic-locking race denies with `409` code
`TIER_VERSION_CONFLICT`. A failed audit write rolls the mutation back with `500`
`INTERNAL_ERROR`.

| # | Threat | Control | Negative evidence | Expected result |
|---|--------|---------|-------------------|-----------------|
| 1 | Cross-church IDOR on tier reads and transitions | `TierScopeResolver` derives scope only from verified server-side principal claims; each client-supplied `churchId` and `targetMemberId` is validated against the authorized scope before lookup, mutation, or response | `GuestBoundaryRegressionTest` (cross-church denial), `AnnouncementTierContractTest`, `AnnouncementRepositoryTierTest` (church-plus-audience paged query, scope filter before pagination) | `403 AUTHZ_FORBIDDEN`, no cross-church data, one blocked-attempt audit event |
| 2 | BOLA: direct-object read of a sermon, contribution, targeted or communicant-only item by id or deep link | `TierAccessGuard` plus `TierAudienceFilter` / `CommunicantAudienceGuard` re-check the current tier from authoritative server-side data on every request; denied and nonexistent ids share the identical `403` body | `TierDenialContractTest`, `AnnouncementServiceTierFilterTest`, `TierAudienceFilterTest`, `MemberTierResolverTest`, `CommunicantAudienceGuardTest`, `GlobalExceptionHandlerDenialTest` | Identical `403 AUTHZ_FORBIDDEN`, message always `Access denied`, no existence signal |
| 3 | BFLA: Guest creation or tier operation by an unauthorized actor | `POST /api/v1/members/guests` is admin and clerk only with zero public registration; every transition requires a same-church clerk or admin actor; unauthenticated callers fail closed | `GuestBoundaryRegressionTest` (self-registration bypass), `MemberTierDenialContractTest` | Unauthenticated `401`; authenticated unauthorized `403 AUTHZ_FORBIDDEN`; one `ESCALATION_BLOCKED` audit event per blocked attempt |
| 4 | Self-elevation to Standard Member or Verified Communicant | `MemberTierApprovalService.assertApproverNotTarget` runs before profile load, evidence check, and apply; the approver never equals the target; `CommunicantEvidenceValidator` requires approved baptism and communicant details | `MemberTierNegativeContractTest` (self-approval fails closed, cross-church clerk fails, incomplete evidence keeps `STANDARD_MEMBER`) | `403 AUTHZ_FORBIDDEN`, tier unchanged, blocked-attempt audit row, no approval side effect |
| 5 | Self-approval through the generic transition path | `requireTierActor` plus the approver-not-target guard run before any version check or write; super-admin bypass is explicit and tested | `MemberTierNegativeContractTest`, `MemberTierTransitionContractTest` | `403 AUTHZ_FORBIDDEN`; the rejected write records no transition audit event |
| 6 | Stale tier after upgrade, downgrade, suspension, or revocation | Uncached `MemberTierGuard` re-checks tier from authoritative server-side data on every protected request; a stale token tier is never honored; suspension limits the member to Guest-level access immediately | `StaleTierTokenRegressionTest`, `useTierSession` web tests (`useTierSession.test.tsx`), `TierSession.test.ts` (mobile) | Excess privilege denied with `403 AUTHZ_FORBIDDEN`; web and mobile refresh state; cached restricted mobile data purged (`tierPurge`, `tierPurge.offline.test.ts`) |
| 7 | Stale credentials accepted after rotation | `JwtAuthFilter` epoch check denies rotated sessions before any logic | Filter contract plus `StaleTierTokenRegressionTest` | `401 AUTH_TOKEN_STALE`; no tier logic executes |
| 8 | SQL or JPQL injection through church, tier, audience, or eligibility parameters | Scope and audience filtering use bound parameters in the paged repository query; scope filtering runs in the database query before pagination, never by in-memory filtering | `AnnouncementRepositoryTierTest` (scoped totals, multi-page isolation), Semgrep `p/java` tainted-SQL rules (zero findings in tier scope, see `scans/sast-sca-notes.md`) | No unsanitized concatenation path; totals reflect only the church-scoped set |
| 9 | Audit JSON injection or log leakage of secrets, tokens, or passwords | `TierAuditEventBuilder` and `MemberTierAuditPayload` serialize with Jackson only; string concatenation is prohibited; audit events carry only actor, role, scope, church, target, before-tier, after-tier, and correlation ID | `TierAuditSecretScanTest`, `TierAuditEventContractTest`, gitleaks clean scan (`scans/secret-scan.txt`), Semgrep `p/secrets` (zero findings) | Secret-free ledger rows; `ESCALATION_BLOCKED` rows disclose no protected data |
| 10 | Existence disclosure through distinct error shapes | One denial builder (`TierDenialProblem` → `GlobalExceptionHandler.handleTierDenial`, announcement `GlobalExceptionHandler`) renders every guard denial; responses never name the required tier, the member tier, or the church | `TierDenialContractTest`, `GlobalExceptionHandlerDenialTest` | Byte-identical `403` status, code, message, and absence of data for denied and nonexistent ids |
| 11 | Race: two concurrent upgrades, approvals, or control edges | The writer supplies `expectedVersion`; `MemberTierTransitionSupport.checkVersion` rejects a mismatch; only one writer wins and only the completed transition writes its audit event | `MemberTierTransitionRaceIT`, `TierAuditRaceTest`, `TierTransitionContractTest` (suspend/downgrade/revoke `409` cases), `MemberTierUpgradeContractTest` (`409` cases) | Loser receives `409 TIER_VERSION_CONFLICT`; the ledger records exactly one audit event per completed transition |
| 12 | Audit failure leaves tier state and ledger in disagreement | The audit write sits inside the same transaction as the mutation; side effects publish only after commit through `MemberEventOutbox` plus `dispatchAfterCommit` | `TierAuditRollbackTest`, `TierAuditLedgerIT` (exactly five rows for one fresh member) | `500 INTERNAL_ERROR`, tier unchanged, zero new ledger rows on audit failure |
| 13 | Suspended member retains communicant access | Suspension is evaluated as Guest-level access in every audience filter; downgrade and revocation close restricted screens and purge cached restricted state at once | `AnnouncementTierContractTest` (suspended sees only `all`), `useTierSession.test.tsx`, `tierPurge.offline.test.ts`, downgrade E2E (`member-tier-downgrade.spec.ts`) | Communicant-only requests return `403 AUTHZ_FORBIDDEN` immediately after the transition |
| 14 | Clerk acts outside the assigned church | Actor authority and scope checks precede prerequisite checks, version checks, and writes; the request `churchId` never widens scope | `MemberTierNegativeContractTest` (cross-church clerk fails), `GuestBoundaryRegressionTest` | `403 AUTHZ_FORBIDDEN` with a blocked-attempt audit row; no mutation |
| 15 | Missing claims (absent, malformed, expired, or unverifiable tier or scope claims) | Guards deny fail-closed before any read; the 401 entry point (`TierSecurityEntryPoint`) records one blocked-attempt row without changing the `401` outcome | `TierSecurityEntryPoint` contract tests, `GuestBoundaryRegressionTest` | `401` with no identity or tier data; exactly one denial audit row |
| 16 | Mobile deep-link or cached-screen bypass of tier gates | Every deep-link handler re-invokes the pure `tierGuard` check; tier state refreshes from authoritative data and offline cached communicant content stays blocked after purge rules apply | `AnnouncementsGuest.test.tsx` (deep-link denial), `useTierGuard` tests, `tierPurge.offline.test.ts` | Restricted screens close; guidance renders instead of restricted content |

## Zero-side-effect statement

For every negative case in the table, the test asserts the member save, tier write,
outbox enqueue, event publisher, credential provisioning, session cutoff, and `SUCCESS`
audit are never invoked. Denial auditing is the only allowed side effect, and it is
asserted to be exactly one row with the expected reason code. A rejected
optimistic-locking loser writes no transition audit event.

## Open items (implementer-owned, Phase 8 convergence)

Negative tests for stories 2 through 5 currently fail closed at the wrong layer
(`403` where the contract requires `200` or `409`); see `coverage-summary.md` and
tasks T089–T098 (seeding, distinct principal uids, ledger search by stored numeric
member id, blank-reason rule, re-invite vocabulary). The denial codes above are the
contract; the red tests prove the guards deny, but the positive and `409` paths are
not yet demonstrated. Semgrep reports two blocking warnings in
`TierSecurityEntryPoint.java` (direct response-writer pattern shared with the 013-era
filters); see `scans/sast-sca-notes.md` for the triage note.
