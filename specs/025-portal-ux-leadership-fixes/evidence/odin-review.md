# Odin Review: PR 23, 025-portal-ux-leadership-fixes

**Target**: PR 23 (`025-portal-ux-leadership-fixes` into `staging`, base 4592f68). **Date**: 2026-12-14.
**Style**: plain English. Short sentences. Active verbs.

## Verdict

**BLOCKED on owner decisions, code findings fixed.** Three review slices found zero CRITICAL in app code. One CRITICAL config issue (mandatory hook) is fixed and green. All HIGH code findings are fixed with tests. The merge still waits on Hirekaan Micheal Hemen for three non-code approvals: the size-ceiling exception draft, the Dependency-Check risk acceptance draft, and the cross-church product question.

## What Changed

- Backend: member contact validation (phone required, blank email to null), leadership assign guards, email-null migration 005, auth CORS PATCH line, pastor null-guard reorder.
- Web: profile access isolation, phone-first member forms, session-safe temp password, leadership pages, Manage Users fixes, layout polish, dead-code removal.
- Config: one line in `.specify/extensions.yml` made `before_specify` mandatory (the CI breaker).
- Tests and evidence: contract, unit, and e2e suites plus story and gate evidence files.

## Findings (Ordered by Severity)

### CRITICAL

**C1 — Mandatory extension hook broke CI. Fixed.**
- Where: `.specify/extensions.yml:21`.
- What Can Go Wrong: A mandatory hook breaks Constitution X (automation stays opt-in). CI job 151900118984 failed on `GitAutomationSafetyTest` ("no extension hook may be mandatory").
- How to Fix It: Set `optional: true` again. Done, uncommitted.
- Test to Add: `GitAutomationSafetyTest`, 4/4 pass. Done locally.

### HIGH

**H1 backend — Pastor write accepted a missing church. Fixed.**
- Where: `PastorServiceImpl.createPastor:70`, `updatePastor:106`.
- What Can Go Wrong: `findChurchById` returns null for a bad ID. The save stored a title with no church. Reads and audits lost track of it.
- How to Fix It: Throw `ResourceNotFoundException` on null church, member, or role before any save, in both paths. Done.
- Test to Add: `PastorAssignmentContractTest`, 5 new cases (throw plus `never().save()`). Done, 11/11 pass.

**H1 web — Manage Users gate widened from ALL to ANY. Fixed.**
- Where: `Settings.tsx` UsersPanel `canManageUsers`.
- What Can Go Wrong: A user with only `SETTINGS:UPDATE` reached role assign, Disable, and Reset Credential. That hands account powers to settings-only editors.
- How to Fix It: Gate role actions on `ROLES:UPDATE` and status/credential actions on `USERS:UPDATE`. Done. Panel stays visible for restricted viewers with actions disabled.
- Test to Add: `Settings.test.tsx` least-privilege block, 3 tests. Done, 96/96 pass.

**H2 web — Edit path skipped the new contact rules. Fixed.**
- Where: `memberEditFlow.ts submitMemberEdit`.
- What Can Go Wrong: Edit accepted a bad phone, sent it untrimmed, and sent cleared email as `""` instead of null. Empty-string email can collide on the unique index.
- How to Fix It: Route edit through `contactPhoneError` and `buildContactPayload` (trim plus email-null). Done, no copied logic.
- Test to Add: `Members.edit-contact.test.tsx`, 3 tests. Done, member suites 461/461 pass.

**H3 config — Contract named the wrong method. Fixed.**
- Where: `contracts/manage-users.openapi.yaml`.
- What Can Go Wrong: The contract said PUT. The app sends PATCH for status and POST for roles. Readers built from the contract call dead endpoints.
- How to Fix It: Write the real routes: `PATCH /api/v1/users/{id}/status`, `POST /api/v1/users/{id}/roles/{role}`, `POST /api/v1/users/{id}/credential/reset`. Done, verified against `UserGovernanceController`.
- Test to Add: `ManageUsersContractTest` guards the documented shapes. Pass.

### MEDIUM

- **Phone backstop only in the controller. Fixed.** `MemberServiceImpl.saveMember` now validates first. Test: direct save with blank phone throws. Done, 42/42 pass.
- **Cross-church assignment unchecked. Deferred.** No code compared the member church to the title church. Fixing it invents a product rule FR-022 never states. This needs your product call before any code change.
- **Migration 005 fails blind on dirty duplicates. Fixed.** New precheck changeset counts duplicate emails and halts with the count before the constraint step. Done, Liquibase validate clean.
- **Revoke had no confirm. Fixed.** `handleRevoke` uses the same confirm pattern as Disable/Reset. Done, tested.
- **Legacy routes bounced through login. Fixed.** Explicit `/admins` and `/invite-admin` routes go straight to `/dashboard`. Done, 12/12 route tests pass.
- **Evidence overstated PASS verdicts. Fixed.** Browser matrix, red suites, and SCA verdicts now point at their limits and later proof. Done in `quickstart-results.md`, `coverage.md`, `convergence-f3f4.md`.
- **Size gates still fail on five files. Drafted.** Pastors, Elders, Deacons, Settings, and Churches stay over ceiling. Four other files were split to green. Exception draft with expiry 2026-12-28 waits in `size-remediation.md` for your approval.
- **Dependency-Check never ran locally. Drafted.** Exact blocker and CI command recorded. Risk acceptance draft waits for your approval.

### LOW

Fixed: silent member-move now refused; guest create reuses the phone rule; service phone errors map to the same 422 shape; CORS line carries a review comment; migration has a rollback tag; story-4 points at its later browser proof; dead `setDirectPermissions` client removed; phone trimmed before lookup; search clear is keyboard reachable. Deferred: moving new strings into `en.json` (follow-up).

## Verification Checklist

| Check | Status | Note |
|-------|--------|------|
| CI failing test (`GitAutomationSafetyTest`) | Passed | 4/4 locally after revert |
| Backend suites (pastor, member) | Passed | 974 tests, 0 failures |
| Backend Checkstyle/SpotBugs | Passed | Both modules green |
| Web tsc/ESLint | Passed | Clean on all touched files |
| Web Vitest affected suites | Passed | Settings 96, member 461, routes 12, auth/api 28 |
| Playwright full matrix | Not Run | Chromium 25/25; Firefox/WebKit/Edge 20/20 each on mocked specs; manage-users Chromium-only |
| Dependency-Check | Not Run | No key locally; CI SCA job passed on the PR |
| Native Safari, 768px walk | Not Run | Recorded as open limits |

## Blind Spots and Risks

- Reviewers read diffs and ran named suites only. No reviewer ran the app end to end.
- `CorsProperties.allowedOrigins` values were out of scope. Confirm no wildcard plus credentials before merge.
- The five over-ceiling files and the two draft acceptances need your explicit approval. Nothing here approves them for you.

---

## Round 2: Re-review of the 4 Fix Commits (30affa3..HEAD)

Three fresh slices re-read every fix against surrounding callers. Backend slice: **CLEARED**. Web slice: **BLOCKED** on one new HIGH, now fixed. Config slice: **BLOCKED** on wording accuracy, now fixed.

### New HIGH found and fixed: Add-User dialog bypassed the split gates

- Where: `Settings.tsx` Add button (`canManageUsers` OR) and `handleAddUser` (create plus auto-assign, no check).
- What Could Go Wrong: A settings-only user got a working Add button that creates accounts and grants roles. Row gates became decoration.
- How to Fix It: Add button needs `USERS:UPDATE`. Role picker disabled without `ROLES:UPDATE`. `handleAddUser` skips auto-assign without `ROLES:UPDATE` and says so. Handlers re-check their gate, including inside the step-up confirm. Done.
- Test to Add: 7 per-action gate tests. Done, Settings 103/103.

Also fixed in this round: audit panel ALL-vs-ANY gate mismatch, contract guard rewritten to real shapes (comment hack deleted, DELETE revoke route added), evidence arithmetic reconciled (F4 60-run, coverage delta, five leadership runs), F3 left honestly open, hook comment corrected, security summary aligned with its addendum, migration precheck rollback added, null-branch comment scoped truthfully.

### Deliberately not changed

- Pastor cross-church refusal: needs your product call first.
- Pastor scope-check injection: implementable (precedent exists) but needs test-file surgery outside the fix scope. Follow-up work.
- Guest 422 unification and canonical pre-check: LOW, current behavior tested and safe. Follow-up.
- Phase 11 ledger labels `(partial)/(missing)/(contradicts)`: kept as-is. That wording is the converge-command mandated gap-type format, not a status claim. Closure is proven by Phase 12 and the fix commits.
- Web i18n string move: follow-up.

## Final Gate

**CLEARED on code, BLOCKED on owner decisions.** No CRITICAL or HIGH code finding remains open. The merge still waits on Hirekaan Micheal Hemen for: the size-ceiling exception draft, the Dependency-Check risk acceptance draft, and the cross-church product question.
