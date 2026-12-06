# US1 Mobile Findings — Screen Structure, Landmarks, Heading Order

**Feature**: `015-web-api-hygiene-cleanup` | **Task**: T012 | **Date**: 2026-12-06
**Scope**: `src/mobile/src/` plus the `src/mobile/App.tsx` navigation shell. Read-only audit. No file under `src/` was changed.
**Rules**: FR-004 (one page header landmark), FR-006 (landmarks, one main equivalent), FR-007 (heading hierarchy), FR-015 (acceptance and verification), FR-016 (accessibility checks). Web hygiene rules FR-002 through FR-008 apply to mobile. Magic styles belong to T017. Selectors belong to T025. Icons belong to T020. This file records structure findings only.
**Style**: ASD-STE100. Active voice. One term names one thing.

## Method

The reviewer read every file under `src/mobile/src/`. The reviewer read `src/mobile/App.tsx` as the navigation shell. The reviewer searched for accessibility props (`accessible`, `accessibilityRole`, `accessibilityLabel`, `accessibilityElementsHidden`, `importantForAccessibility`, `testID`), header views, title texts, and heading roles. The reviewer audited around two pre-existing compile breaks without fixing them.

## Per-Screen Record

| File | Header and navigation structure | Landmark and role coverage | Heading order |
|---|---|---|---|
| `src/mobile/App.tsx` (navigation shell, M1) | `NavigationContainer` declares no navigator (no stack, no tab). The shell renders a placeholder view, not `RegistrationScreen`. The screen is unreachable from the entry point. | Zero accessibility props. The container view sets no role. The placeholder text sets no role. | The placeholder text `Church Management System` is the only text. The text carries no heading role. Zero headings are exposed. |
| `src/mobile/src/screens/RegistrationScreen.tsx` (only screen, M2) | Exactly one header view (`styles.header`) with one title text (`Register`). No second header exists. No duplicate responsive header was found. FR-004 passes visually. The header view carries no landmark marking. | Zero accessibility props in the file. The header view sets no role. The title sets no role. Each form group (`inputGroup`, `churchGroup`, `baptismGroup`) sets no group role. `Pressable` controls set no `accessibilityState`. `Switch` sets no label. `ActivityIndicator` loading states set no status role. Error texts set no alert role. | The title `Register` is the only title-level text. The title carries no heading role. Section labels (`Church`, baptism status, `Baptismal number`) are plain texts with no subordinate heading roles. Transient texts (`Loading feature flag...`, `Coming soon`, error texts) carry no status roles. Static reading shows one title level and flat labels. Assistive technology receives zero headings and no hierarchy. |
| `src/mobile/src/hooks/useBaptism.ts` (hook, M3) | Not a screen. The only screen imports this hook. | No finding here. The file is recorded as a keep-and-document entry (HYG-M3-001). | No finding here. |
| Icon and emblem usage on screens | The screen imports no icon. The screen renders no emblem character. No raw graphic path data exists in the file. Icon module accessibility belongs to T020. | — | — |

## Findings

### HYG-M1-001

- **id**: HYG-M1-001
- **surface**: mobile:src/mobile/App.tsx
- **category**: landmark
- **severity**: major
- **description**: The navigation shell declares `NavigationContainer` with no navigator. The shell renders a placeholder view instead of `RegistrationScreen`. The only screen is unreachable from the entry point. Zero accessibility props exist in the file.
- **remediation**: Declare one navigator in the shell. Render `RegistrationScreen` through the navigator per FR-004 and FR-006. Mark navigation landmarks with accessibility roles. Change no route behavior per FR-010.
- **owner**: Mobile Principal
- **relatedFindings**: [HYG-M2-001]
- **acceptanceCriterion**: The shell exposes one navigation landmark. The screen is reachable from the entry point. A role scan reports zero unmarked landmarks.
- **verification**: { targeted: ["Static prop scan of App.tsx for accessibility roles", "Render entry point and traverse the assistive-technology tree"], gate: ["R-11 gate landmark and heading structure scan plus screen-reader pass on iOS and Android, recorded in verification-us1.md"] }
- **status**: open

### HYG-M2-001

- **id**: HYG-M2-001
- **surface**: mobile:src/mobile/src/screens/RegistrationScreen.tsx
- **category**: landmark
- **severity**: major
- **description**: The only screen sets zero accessibility roles. The header view carries no header role. Each form group carries no group role. Each `Pressable` control carries no state. The `Switch` carries no label. Loading indicators carry no status role. Error texts carry no alert role.
- **remediation**: Mark the header view with the header role per FR-006. Mark each form group, control state, switch label, loading status, and error alert with the matching role per FR-016. Add exactly one main equivalent for the screen. Change no behavior per FR-010.
- **owner**: Mobile Senior
- **relatedFindings**: [HYG-M2-002, HYG-M2-003]
- **acceptanceCriterion**: A role scan of the screen reports one header role, one main equivalent, one role per form group, and one state or label per interactive control. Zero controls lack roles.
- **verification**: { targeted: ["Static prop scan of RegistrationScreen.tsx for accessible, accessibilityRole, accessibilityLabel, accessibilityState, and testID props", "Render the screen and traverse the assistive-technology tree"], gate: ["R-11 gate landmark and heading structure scan plus screen-reader pass on iOS and Android, recorded in verification-us1.md"] }
- **status**: open

### HYG-M2-002

- **id**: HYG-M2-002
- **surface**: mobile:src/mobile/src/screens/RegistrationScreen.tsx
- **category**: heading
- **severity**: major
- **description**: The title `Register` carries no heading role. Section labels (`Church`, baptism status, `Baptismal number`) carry no subordinate heading roles. Assistive technology receives zero headings and no hierarchy from the only screen.
- **remediation**: Mark `Register` as the single page-title heading per FR-007. Mark section labels as subordinate headings in logical order with no skipped levels per FR-007 and FR-016. Change no behavior per FR-010.
- **owner**: Mobile Senior
- **relatedFindings**: [HYG-M2-001, HYG-M2-003]
- **acceptanceCriterion**: The assistive-technology tree exposes exactly one page-title heading followed by subordinate section headings in order. No level is skipped. No second page-title heading exists.
- **verification**: { targeted: ["Static scan of RegistrationScreen.tsx title and label texts for heading roles", "Render the screen and read headings in order with a screen reader"], gate: ["R-11 gate landmark and heading structure scan plus screen-reader pass on iOS and Android, recorded in verification-us1.md"] }
- **status**: open

### HYG-M2-003 (keep-and-document)

- **id**: HYG-M2-003
- **surface**: mobile:src/mobile/src/screens/RegistrationScreen.tsx
- **category**: dead-code
- **severity**: blocker
- **description**: The file does not compile as written. The file references `username`, `password`, `setUsername`, `setPassword`, `setSelectedChurchId`, and `selectedChurchId` without declaring them. The file imports `./featureFlags` and `./hooks/useBaptism`. Both paths resolve wrong from `screens/`. The correct paths are `../featureFlags` and `../hooks/useBaptism`. The referenced bindings are unreachable as written. Category `dead-code` records the unreachability finding within the fixed schema enum. The finding keeps and documents the break per the owner directive.
- **remediation**: Keep the file unchanged in this cleanup per FR-010. Refer the compile break to the dedicated mobile and runtime remediation specification. Do not fix here. Do not delete.
- **owner**: Mobile Senior
- **relatedFindings**: [HYG-M2-001, HYG-M2-002, HYG-M3-001]
- **acceptanceCriterion**: The dedicated mobile and runtime remediation specification records this break. This cleanup changes zero lines in the file.
- **verification**: { targeted: ["Static read confirms the finding text matches the file content", "Type check remains the responsibility of the runtime remediation specification, not this cleanup"], gate: ["Consolidation record carries this entry with status open and the keep-and-document disposition"] }
- **status**: open

### HYG-M3-001 (keep-and-document)

- **id**: HYG-M3-001
- **surface**: mobile:src/mobile/src/hooks/useBaptism.ts
- **category**: legacy-hook
- **severity**: blocker
- **description**: The file does not compile as written. The file declares `const setIsBaptised` over the state setter from `useState`. The inner call recurses into itself. The file exports the function with `export type`, which is the wrong form for a value export. The only screen imports this hook. The finding keeps and documents the break per the owner directive.
- **remediation**: Keep the file unchanged in this cleanup per FR-010. Refer the compile break to the dedicated mobile and runtime remediation specification. Do not fix here. Do not delete. The only screen depends on this hook.
- **owner**: Mobile Developer
- **relatedFindings**: [HYG-M2-003]
- **acceptanceCriterion**: The dedicated mobile and runtime remediation specification records this break. This cleanup changes zero lines in the file.
- **verification**: { targeted: ["Static read confirms the finding text matches the file content", "Type check remains the responsibility of the runtime remediation specification, not this cleanup"], gate: ["Consolidation record carries this entry with status open and the keep-and-document disposition"] }
- **status**: open

## Duplicate-Header Result

No duplicate responsive header exists in `src/mobile/src/`. The only screen renders exactly one header view. FR-004 passes at the visual level. The missing landmark marking is recorded in HYG-M2-001.

## Notes for Adjacent Tasks (No Findings Filed Here)

- Magic color and numeric values in the screen and in `App.tsx` belong to T017. No magic-style finding is filed here.
- Missing test identifiers belong to T025. No selector finding is filed here.
- The screen duplicates the register mutation and the double-tap guard from `useMobileRegister`. The hook is unused by the screen. The duplication decision belongs to the dedicated mobile and runtime remediation specification alongside HYG-M2-003. No duplication finding is filed here.
- The screen nests a `FlatList` inside a `ScrollView` and calls `navigation.replace('Dashboard')` with no `Dashboard` screen. Both facts belong to the runtime remediation specification. No finding is filed here.
- The screen calls `/api/members/current`, `/api/v1/auth/register`, and `/api/feature-flags` with relative URLs. No baseline snapshot covers these client calls.

## F1 Baseline-Log Decision

This task touched zero routes. The task added, removed, or changed no handler behavior, auth rule, DTO, or status code. The task was read-only on `src/`. No append to `audit/baseline/baseline-index.md` was required. The extension log is unchanged.

## T015/T017 Remediation Record (2026-12-06)

Source edits were limited to `src/mobile/App.tsx`. `src/mobile/src/theme/tokens.ts`
needed no change: every relocated literal was already mapped in its README table,
and the task forbids inventing new tokens. `RegistrationScreen.tsx` and
`useBaptism.ts` were left at zero changed lines per the owner directive.

App.tsx edits (all inside the compiling shell file):

- The placeholder title text now carries `accessible={true}` and
  `accessibilityRole="header"`. The visible text is unchanged.
- The container background `'#fff'` now reads `colors.surface` (imported from
  `./src/theme/tokens`). The token value is byte-identical (`'#fff'`), so the
  rendered color is unchanged.
- No navigator was added. No screen import was added. No text was changed.

Per-finding disposition after this pass (all five findings stay open):

| Finding | Disposition | Reason |
|---|---|---|
| HYG-M1-001 | open (partially hardened) | Shell now exposes one header role and zero magic color literals, but no navigator exists and `RegistrationScreen` is still unreachable. Full remediation (declare a navigator, render the screen) is blocked: the screen does not compile, importing it would widen the break, and wiring it would change route behavior per FR-010. |
| HYG-M2-001 | open (keep-and-document) | The file does not compile and the owner directive forbids edits inside it. Zero lines changed. |
| HYG-M2-002 | open (keep-and-document) | Same as HYG-M2-001. Heading roles cannot be added without editing the uncompilable file. |
| HYG-M2-003 | open (keep-and-document) | Unchanged per the owner directive. Zero lines changed. |
| HYG-M3-001 | open (keep-and-document) | Unchanged per the owner directive. Zero lines changed. |

Verification for this pass:

- `npx tsc --noEmit` in `src/mobile/` reports 21 errors before and 21 errors
  after. The sets are identical. Zero new errors. Zero errors name `App.tsx`
  or `src/theme/tokens.ts`.
- 375px layout check (reasoning): the token swap is a verbatim
  literal-to-token exchange with an identical value, and accessibility props
  do not affect layout. The shell still renders one centered short text with
  no fixed widths, so no overflow or clipped controls result from these edits.

## Summary

- Total findings: 5.
- Severity: blocker 2, major 3, minor 0.
- Keep-and-document entries: 2 (HYG-M2-003 for `RegistrationScreen.tsx`, HYG-M3-001 for `hooks/useBaptism.ts`). Both entries are open. Both entries forbid fixing and forbid deletion in this cleanup. Both entries refer to the dedicated mobile and runtime remediation specification.
- Structure findings: 3 (HYG-M1-001, HYG-M2-001, HYG-M2-002). All 3 are open.
