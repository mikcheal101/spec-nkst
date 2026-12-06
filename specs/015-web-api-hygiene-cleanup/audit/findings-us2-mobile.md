# US2 Mobile Icon Audit — Findings (T020)

**Feature**: `015-web-api-hygiene-cleanup` | **Task**: T020 | **Date**: 2026-12-06
**Scope**: `src/mobile/src/` screens, hooks, feature flags, plus `src/mobile/App.tsx`. Read-only audit. No source file changed.
**Style**: ASD-STE100. Active voice. One term names one thing.
**Traceability**: FR-002, FR-003, FR-015, FR-016. Research R-01, R-02. Inventory `audit/mobile-inventory.md` (T002). Owners `audit/owners.md` (T009). Catalog scaffold `src/mobile/src/components/icons/README.md` (T007).

## Method

The reviewer read each in-scope file in full. The reviewer searched for raw graphic path strings (`d=` attributes, `<Path` / `<Svg` elements, `react-native-svg` imports, `viewBox`, path-data literals, data-URI and base64 image payloads, image-file requires). The reviewer searched for ad-hoc emblem and symbol characters (every non-ASCII character in the audited files, plus ASCII characters used as icons). The reviewer checked every `Icon`, `glyph`, `symbol`, and `emblem` reference. The allowlist covers only the single approved typed icon module `src/mobile/src/components/icons/` per R-01. The reviewer scanned `src/mobile/src/theme/` for bleed-through only; the theme tree belongs to T010 and T017.

## Files audited

| File | Owner | Lines scanned | Result |
|---|---|---|---|
| `src/mobile/App.tsx` | Mobile Principal (M1) | 1–28 | Clean |
| `src/mobile/src/screens/RegistrationScreen.tsx` | Mobile Senior (M2) | 1–257 | Clean; file does not compile (see bounding notes) |
| `src/mobile/src/hooks/useMobileRegister.ts` | Mobile Developer (M3) | 1–59 | Clean |
| `src/mobile/src/hooks/useBaptism.ts` | Mobile Developer (M3) | 1–21 | Clean; file does not compile (see bounding notes) |
| `src/mobile/src/featureFlags.ts` | Mobile Developer (M3) | 1–27 | Clean |

Excluded by allowlist or ownership: `src/mobile/src/components/icons/*` (T007 approved module; holds placeholder boxes only, no vector data yet), `src/mobile/src/theme/*` (T010 homes; holds no icon data).

## List A — FR-002 raw graphic path strings

FR-002 requires replacement of every raw graphic path string in component data with a typed icon component from the single approved module.

**Occurrences found: 0.**

Evidence: no `d=` attribute appears in any audited file. No `<Path` or `<Svg` element appears. No file imports `react-native-svg`. No `viewBox`, path-data literal, data-URI, base64 payload, or image-file require appears. No `Icon` reference of any kind appears in the audited files.

**HYG finding records emitted from List A: none.** US2 acceptance scenario 1 holds on the mobile surface: zero raw path strings exist outside the approved module. The approved module itself holds no vector data yet; T023 adds it without changing names or props.

## List B — FR-003 ad-hoc emblem and symbol characters

FR-003 requires replacement of every ad-hoc symbol or emblem character used as an icon with a typed icon component carrying an accessible label or role, or a decorative marking.

**Occurrences found: 0.**

Evidence: zero non-ASCII characters exist in any audited file. All rendered text consists of labels, messages, placeholders, and button titles (`Register`, `Church`, `Submit`, `Coming soon`, `Error loading member data`, field placeholders). No character serves as an icon. `ActivityIndicator` spinners and the `Switch` control are platform components, not ad-hoc emblems.

**HYG finding records emitted from List B: none.** No decorative-vs-meaningful marking is missing because no emblem usage exists.

## Blocked-on-remediation-spec bounding notes (KEEP-AND-DOCUMENT)

The reviewer fixes nothing. A separate remediation spec owns the pre-existing compile breaks below. The breaks bound this audit: the reviewer verified absence of violations by reading, but no reviewer can execute or snapshot these files until the remediation spec lands.

- `src/mobile/src/screens/RegistrationScreen.tsx` lines 5–6 import `./featureFlags` and `./hooks/useBaptism`. Both paths resolve wrong from `screens/`. The correct paths are `../featureFlags` and `../hooks/useBaptism`.
- `src/mobile/src/screens/RegistrationScreen.tsx` lines 80, 88, 107–108, 115, 127–131 use `username`, `password`, `setUsername`, `setPassword`, `selectedChurchId`, and `setSelectedChurchId` without declaring them. The file cannot compile as written.
- `src/mobile/src/hooks/useBaptism.ts` line 7 redeclares `setIsBaptised` over the state setter from `useState`. The file cannot compile as written.
- `src/mobile/src/hooks/useBaptism.ts` line 21 exports the function with `export type`, which is wrong. The remediation spec fixes the export form.

**Icon findings inside uncompilable regions: 0.** No HYG record carries a blocked status because no violation exists. The adoption map below inherits the same block: T023 performs no call-site replacement inside `RegistrationScreen.tsx` until the remediation spec restores compilation.

## Informational adoption map for T021 and T023 (not findings)

These sites hold no icon usage today. They name the typed component T023 uses if a future change adds an icon at the site. Every meaning matches an existing stubbed component. New-candidate names needed: 0. Specification-owner approval needed under F2: none.

| Site | File + line | Excerpt | Proposed catalog entry | FR list | Reuse or new candidate |
|---|---|---|---|---|---|
| Username field | `src/mobile/src/screens/RegistrationScreen.tsx:105–111` | `placeholder="Username (phone/card number)"` | UserIcon (`icon-user`, meaningful, label `Username`) | FR-003 | Reuse |
| Password field | `src/mobile/src/screens/RegistrationScreen.tsx:112–118` | `placeholder="Password"` with `secureTextEntry` | LockIcon (`icon-lock`, decorative; the field label carries the meaning) | FR-003 | Reuse |
| Error message | `src/mobile/src/screens/RegistrationScreen.tsx:96` | `<Text style={styles.error}>Error loading member data</Text>` | AlertIcon (`icon-alert`, meaningful, label `Error`) | FR-003 | Reuse |
| Church option | `src/mobile/src/screens/RegistrationScreen.tsx:133` | `<Text style={styles.churchText}>{item.name}</Text>` | ChurchIcon (`icon-church`, meaningful, label `Church`) | FR-002 | Reuse |
| Selected church state | `src/mobile/src/screens/RegistrationScreen.tsx:126–130` | `selectedChurchId === item.id && styles.churchButtonActive` | CheckIcon (`icon-check`, meaningful, label `Confirmed`) | FR-002 | Reuse |

Reuse total: 5. New-candidate total: 0. All five sites sit inside the uncompilable `RegistrationScreen.tsx`; each is blocked-on-remediation-spec for any future call-site work.

## F1 baseline note

This task touches no API route. The reviewer changed no handler, DTO, status code, or auth rule. The client URL strings observed during reading (`/api/members/current`, `/api/v1/auth/register`, `/api/feature-flags?key=`) are read-only observations, not touched routes. No baseline append is due. The reviewer wrote only this file.

## Verification

- Targeted: full-text read of all five audited files; literal scans for path data, vector markup, image payloads, non-ASCII characters, and icon references, all recorded above.
- Gate (T026): repeat the path and emblem scans (expect zero outside `src/mobile/src/components/icons/`), run the icon accessibility audit against the five scaffold components, and run the mobile unit and component suites.

## T023 execution record (2026-12-06)

T023 re-read all five adoption sites. All five sites remain at the recorded locations. No location shifted. T023 re-scanned `src/mobile/src/` for raw path strings, vector markup, image payloads, and emblem characters. The scan found zero usages outside `src/mobile/src/components/icons/`. The scan found zero non-ASCII emblem characters in component data.

T023 performed zero call-site swaps. All five sites sit inside `src/mobile/src/screens/RegistrationScreen.tsx`. That file does not compile. The owner directive forbids edits inside uncompilable files. T023 verified the compile break with `tsc --noEmit` in `src/mobile/`: the run reports errors only in `RegistrationScreen.tsx` (bad `./featureFlags` and `./hooks/useBaptism` imports at lines 5–6; undeclared `username`, `password`, `setUsername`, `setPassword`, `selectedChurchId`, `setSelectedChurchId` at lines 80, 88, 107–108, 115, 129, 131) and in `src/hooks/useBaptism.ts`. No compilable file holds an adoption site. No swap met the compile-gate condition.

| Site | Verified file + line | Catalog entry | Status |
|---|---|---|---|
| Error message | `src/mobile/src/screens/RegistrationScreen.tsx:96` | AlertIcon (`icon-alert`, meaningful, label `Error`) | Open, blocked-on-remediation-spec |
| Username field | `src/mobile/src/screens/RegistrationScreen.tsx:105–111` | UserIcon (`icon-user`, meaningful, label `Username`) | Open, blocked-on-remediation-spec |
| Password field | `src/mobile/src/screens/RegistrationScreen.tsx:112–118` | LockIcon (`icon-lock`, decorative) | Open, blocked-on-remediation-spec |
| Selected church state | `src/mobile/src/screens/RegistrationScreen.tsx:126–130` | CheckIcon (`icon-check`, meaningful, label `Confirmed`) | Open, blocked-on-remediation-spec |
| Church option | `src/mobile/src/screens/RegistrationScreen.tsx:133` | ChurchIcon (`icon-church`, meaningful, label `Church`) | Open, blocked-on-remediation-spec |

Swaps performed: 0. Remediated with proof: 0. Blocked entries: 5. Pending specification-owner approvals: 0. The remediation spec owns the compile breaks in `RegistrationScreen.tsx` and `useBaptism.ts`. T023 changed no source file.
