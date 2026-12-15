# Story 7 Results: Removal of Unrequested Governance and Dead Code (US7)

**Branch**: `025-portal-ux-leadership-fixes` | **Date**: 2026-12-14
**Scope**: FR-025, SC-016, research R-18, quickstart Step 10. Tasks T060-T063.
**Language**: ASD-STE100. Short sentences. Active voice.
**Rule**: Deletions only. No behavior change. Unsure blocks stay, noted below.

## T060: Unrequested governance copy in Settings.tsx

Removed 4 governance labels. Kept US5 helper text, role dropdown, confirm/toast flows, and Direct-Permissions removal intact.

| Location | Before | After |
|----------|--------|-------|
| Users table header | `Governance Actions` | `Actions` |
| Step-up modal copy | `Confirm your password to continue this sensitive governance action.` | `Confirm your password to continue.` |
| Audit panel copy | `Governance and security audit events (append-only).` | `Security audit events.` |
| Roles code comment | `governance cards (and their visual baselines)` | `role cards (and their visual baselines)` |

Search after edit: `rg -i governance src/web/src/pages/Settings.tsx` returns zero matches. No test asserts the removed strings (test files use `governance` only in test names, which stay). Settings suite still passes 91 of 91.

## T061: Dead web code across inventory files

Scanned each touched web file in `evidence/inventory.md`. Result: no deletions needed.

- ESLint on all touched web files: clean, zero errors, zero warnings.
- `rg` for commented-out code (`// return`, `// const`, `{/*`, `TODO`, `FIXME`, `console.log`) in touched files: one hit, a legit empty-catch note (`/* role can be assigned manually */` in `Settings.tsx`). It explains real behavior. It stays.
- Imports: each import in `Settings.tsx`, `useMemberSubmit.ts`, and other touched files resolves to a live use. `useSystemConfigurations` and `SystemConfigurationEntry` still serve `ConfigPanel`. `reportCreateError` still serves `runCreateGuarded`. The trivial `handleCreateError` wrapper removal already landed in US2.
- Routes: `LayoutSidebar.tsx` `REMOVED_ROUTES` filter and the App catch-all redirect for `/admins` and `/invite-admin` are live FR-021 behavior. They stay.
- Direct Permissions removal already landed in US5 (T046). Zero `Direct Permissions` controls show. No residue found.
- `memberContactSubmit.ts`, `leadershipAssignmentCopy.ts`, shared `phoneValidation.ts` and `emailNormalize.ts` are live helpers. They stay.
- Test files (`*.test.tsx`, e2e specs) stay intact per scope rules, even where test names mention governance.

## T062: Dead backend code in touched services

Scanned `MemberController.java`, `MemberServiceImpl.java`, `PastorServiceImpl.java`, plus kept additions (`MemberContactValidator`, migration `005-member-email-null.xml`, auth `WebSecurityConfig` PATCH line). Result: no deletions needed.

- Each import resolves to a live use (`Constants`, `Member`, `PhoneNumberNormalizer` all used).
- No commented blocks, no TODO/FIXME, no `System.out.println`.
- `@Deprecated getChurchMember` endpoint stays: it serves legacy clients and is not dead.
- `if (memberRequest != null)` guard in `saveMember` stays: it is defensive and harmless. Removal would risk behavior change.
- `requireAssignmentTarget` in `PastorServiceImpl` is live US4 authority logic. It stays.
- Kept per brief: `MemberContactValidator`, `005-member-email-null.xml` plus master include, `WebSecurityConfig` PATCH allow line (live CORS fix for status updates).

## T063: Regression runs and SC-016 verdict

### Web (Vitest, from `src/web/`)

| Suite | Tests | Result |
|-------|------:|--------|
| `Settings.test.tsx` (T060 area) | 91 | Pass. Matches story-5 baseline (91 pass). |
| Profile + contact + leadership + layout set (9 files) | 246 | Pass. |
| Churches + combobox + detail + sidebar + members set (47 files) | 425 | Pass. |
| **Web total** | **762** | **Zero fail.** |

### API (Maven, `src/api/api-service`)

Targeted suites, all green (counts match story baselines):

| Suite | Tests | Result |
|-------|------:|--------|
| `MemberContactContractTest` | 11 | Pass. Matches story-2 (11 of 11). |
| `MemberContactValidatorTest` | 14 | Pass. Matches story-2 (14 of 14). |
| `PastorAssignmentContractTest` | 6 | Pass. Matches story-4 (6 of 6). |
| `ManageUsersContractTest` | 4 | Pass. Matches story-5 (4 of 4). |
| `MemberControllerTest` | 15 | Pass. Matches story-2 (15 of 15). |
| `PastorServiceImplTest` | 13 | Pass. Matches story-4 (13 of 13). |
| `MemberServiceImplTest` | 40 | Pass. |
| `CovPushMemberApiBranchTest` | 33 | Pass. |

One failure sits outside scope: `TierAuditLedgerIT.ledger_forFreshMember_holdsExactlyFiveCompleteRows` (expects 200, gets 403). Story-2 evidence records this as a known unrelated baseline failure. US7 touches no tier audit code (zero backend edits). The failure is pre-existing and unchanged.

### Static gates

- `tsc -b`: exit 0.
- ESLint on `Settings.tsx` plus `Settings.test.tsx` with `--max-warnings=0`: exit 0.
- Governance search across all touched non-test web files: zero matches.
- Size: `Settings.tsx` loses lines only (4 copy edits shorten text). No ceiling risk.

## SC-016 verdict

- Zero unrequested governance labels remain in touched screens: PASS.
- Zero dead code in touched modules (verified clean; shared utilities and tests intact): PASS.
- Lint, type check, unit, contract suites pass with zero regressions versus story baselines: PASS.

SC-016 is met.
