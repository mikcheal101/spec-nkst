# Research: Member Verification Review

## 1. Reuse MemberVerificationService State Machine

- Decision: Reuse the existing state machine.
- Rationale: The service already moves pending to verified.
- Rationale: The service already moves pending to rejected.
- Rationale: The service already moves rejected to pending on resubmit.
- Rationale: The service already blocks invalid moves.
- Rationale: Extension adds the 10 to 500 character reason rule.
- Rationale: Trim applies before length check.
- Alternatives considered: Build a new review service.
- Alternatives considered: Rejected. Duplication adds risk.

## 2. Reuse Append-Only Audit Ledger

- Decision: Reuse the audit ledger from 021.
- Rationale: The ledger accepts appends only.
- Rationale: The ledger records approvals.
- Rationale: The ledger records rejections.
- Rationale: The ledger records conflicts.
- Rationale: The ledger records queue views.
- Rationale: Queue view volume stays controlled by pagination.
- Rationale: Page size has a maximum of 100 rows.
- Alternatives considered: Use a separate review log.
- Alternatives considered: Rejected. Two ledgers break traceability.

## 3. Scope-Before-Pagination In Database Query

- Decision: Apply church scope in the database query.
- Rationale: The query filters by church identifier first.
- Rationale: Pagination applies after scope filter.
- Rationale: Totals reflect the scoped set only.
- Rationale: This follows Principle VIII.
- Rationale: Fail-closed denies cross-church access.
- Alternatives considered: Filter scope in memory after paging.
- Alternatives considered: Rejected. It leaks rows across pages.

## 4. Optimistic Locking Plus Idempotency Key

- Decision: Use a version token for concurrency.
- Rationale: Each submission carries a version token.
- Rationale: Stale writes receive a conflict response.
- Rationale: No silent overwrite occurs.
- Rationale: Client supplies Idempotency-Key header per action.
- Rationale: Repeat with one key gives one outcome.
- Alternatives considered: Use database locks only.
- Alternatives considered: Rejected. Locks hurt throughput.

## 5. Mid-Review Edit Supersedes Open Review

- Decision: Member edit creates a new pending version.
- Rationale: The new version supersedes the open review.
- Rationale: Reviewer sees the newest version only.
- Rationale: History stays intact.
- Rationale: Old version cannot receive a decision.
- Alternatives considered: Lock member edits during review.
- Alternatives considered: Rejected. Lock blocks valid corrections.

## 6. Admin-Only Revocation

- Decision: Only church admin revokes verified status.
- Rationale: Admin can also be a pastor.
- Rationale: Revocation returns member to pending.
- Rationale: Clerks approve or reject only.
- Rationale: Clerks cannot revoke.
- Rationale: Restricted capabilities block at once after revocation.
- Alternatives considered: Allow clerks to revoke.
- Alternatives considered: Rejected. It widens privilege too far.

## 7. Verification Gates Mapping

- Decision: Map gates to existing project checks.
- Rationale: Backend uses JaCoCo and JUnit.
- Rationale: Web uses Vitest and Playwright.
- Rationale: Playwright covers 4 browsers.
- Rationale: Mobile uses Detox.
- Rationale: Lint uses ESLint strict.
- Rationale: Java checks use Checkstyle and SpotBugs.
- Rationale: Security uses Semgrep and SCA.
- Rationale: Secret scans run on every change.
- Rationale: Interface meets WCAG 2.1 AA.
- Rationale: Layout supports 375 px width.
- Alternatives considered: Reduce gate set for speed.
- Alternatives considered: Rejected. Reduction weakens release safety.
