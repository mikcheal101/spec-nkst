# US4 Evidence - Size Gate and Dead-Code Sweeps

Date: 2026-12-16
Scope: T118 (QA principal plus defensive security review). This file is the only file created or changed. No source, test, `tasks.md`, or other evidence file was touched. The full suites were not re-run. Their results are cited as recorded by T115-T117.

## Size Results

Recorded sweep outcomes (cited, not re-derived):
| Item | Action | Count |
| --- | --- | --- |
| T115 web dead sweep | dead files deleted | 11 files, 992 lines |
| T115 web dead sweep | files edited | 43 |
| T116 mobile dead sweep | files deleted | 0 |
| T116 mobile dead sweep | files edited | 50 |
| T117 web split review | further splits needed | none |
| T117 mobile split review | files over ceiling | none |

Note: the working tree holds uncommitted changes for the whole feature. Per-task edited-file counts cannot be re-derived from it. The current tree was checked against the ceilings instead.

Current tree effective counts (measured 2026-12-16 with the gate rule: a line counts when it is not blank and not a comment):
| File | Effective | Ceiling | Result |
| --- | --- | --- | --- |
| web view: MembersPage.tsx | 171 | 180 | pass, tightest view |
| web view: PersonDetailEditDialog.tsx | 166 | 180 | pass |
| web logic: usePersonDetail.ts | 183 | 200 | pass, tightest logic |
| web test: ContributionsGiveDialog.test.tsx | 281 | 300 | pass, tightest test |
| web function: useFocusTrap | 35 | 35 | pass, at ceiling |
| web function complexity: findExistingMemberByPhone | 10 | 10 | pass, at ceiling |
| mobile view: ProfileView.tsx | 180 | 180 | pass, at ceiling |
| mobile view: ContributionsFundPicker.tsx | 175 | 180 | pass |
| mobile logic: contributionSubmitApi.ts | 177 | 200 | pass |
| mobile test: clientRequestBranches.test.ts | 295 | 300 | pass |

Checked items that match their records:
- `Settings.tsx`: 59 effective (recorded 59).
- PersonDetail test: 7 scenario files plus `personDetailHarness.ts`. Effective counts: 79, 91, 239, 146, 214, 69, 169, and 42. All are below 300.
- `Members.create-outcomes-a.test.tsx`: 254 effective (recorded 254).
- No mobile ceiling test file exists. Mobile ceilings are review-enforced. The table above measures them with the same rule.
- No file in the web or mobile gate scope is over its ceiling.

## Dead-Code Results (knip)

Observed now (2026-12-16):
- `src/web` knip: 6 unused files (all `scripts/*.mjs`), 1 unused devDependency (`axe-core`), 1 unused export (`membersData` in `src/features/members/__tests__/membersCreateFixtures.ts`), 6 configuration hints. No unused types and no duplicates.
- `src/mobile` knip: 3 unused dependencies (`@react-native-community/netinfo`, `react-native-reanimated`, `react-native-screens`), 1 unused devDependency (`detox`), 3 unlisted dependencies (`expo-updates`, `expo-system-ui`, `babel-preset-expo`), 7 configuration hints. 0 unused exports and 0 unused exported types.

Mismatch: the T115 record says zero unused exports under `src/web/src`. The current run reports one: `membersData`. The file is untracked and new. Two tests import only `churches` and `defaultListReturn` from it. An owner must remove the export or use it.

## Structural Gate Results

| Gate | Directory | Command | Result |
| --- | --- | --- | --- |
| File ceilings | src/web | `npx vitest run src/test/fileCeilings.test.ts` | 1 file passed, 8 of 8 tests passed |
| Import boundaries | src/mobile | `npx jest src/__tests__/importBoundaries.test.ts` | 1 suite passed, 6 of 6 tests passed |
| Dead code | src/web | `npx knip` | counts above |
| Dead code | src/mobile | `npx knip` | counts above |

Recorded full-suite results (not re-run here):
- Web: T115 250 files / 2346 tests passed. T117 255 files / 2345 tests passed. Lint and tsc exit 0.
- Mobile: T116 and T117 107 suites / 1021 tests passed. Lint and tsc exit 0.

## Raw-Payload and Validation Review

- Recorded T117 mobile review: 16 view files, no raw-payload handling and no complex-validation violation.
- Re-checked now: no mobile feature view matches `JSON.parse`, `response.data`, `axios`, or `fetch(`. No mobile feature view uses `any`.
- Web feature views: only `Contributions.tsx` uses `any` (column renderers at lines 108-110 and a table cast at line 117). No other web feature view uses `any`.

## Threat Notes

- No production auth, scope, or security module was deleted. The deleted files with security names are tests: `Members.permissions.test.tsx`, `Members.scope.test.tsx`, `VerificationReviewGuards.test.tsx`, `memberLookup.scope.test.ts`, `useVerificationQueueAuth.test.ts`.
- Nine security-related production files show a net reduction in the tree (117 removed lines, 41 added lines). The sampled diffs remove dead re-exports and aliases. `canOpenSermons` was renamed to `canOpenContributions` and the mirror wrapper was removed. The behavior is the same. No authority check was removed in the samples. Full diff review belongs to the owning tasks.
- No secret or credential value is in this file. The gate commands print no values.
- No raw payload handling was added to views. The mobile import gate proves that a feature cannot import another feature or the composition layer.
- The dead sweeps remove unused code only. Lint, tsc, and the suites passed as recorded.

## Residual Risks

- Unused React Native dependencies (`@react-native-community/netinfo`, `react-native-reanimated`, `react-native-screens`) need an owner decision in `package.json`.
- `detox` is used only by the ignored e2e tree. Unlisted expo dependencies need a config owner.
- `Contributions.tsx` keeps `any` column renderers. A typed record would remove them.
- The new fixture export `membersData` is unused. Remove it or use it.
- `axe-core` is an unused devDependency. Six `scripts/*.mjs` files are unused and outside this task's ownership.

## Commands

```bash
cd /Users/apple/code/nkst-sys/src/web
npx vitest run src/test/fileCeilings.test.ts   # 1 file, 8 tests passed
npx knip                                      # counts in Dead-Code Results

cd /Users/apple/code/nkst-sys/src/mobile
npx jest src/__tests__/importBoundaries.test.ts  # 1 suite, 6 tests passed
npx knip                                        # counts in Dead-Code Results
```

Effective counts were measured with the same counting rule as `src/web/src/test/fileCeilings.test.ts` (no blank lines, no full-line comments, no block comments).

## Blockers

None. One mismatch is recorded: the unused `membersData` export in the new web fixture file.
