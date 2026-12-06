# Verification — US2 Icons, Emblems, Selectors (T026)

**Feature**: `015-web-api-hygiene-cleanup` | **Task**: T026 | **Date**: 2026-12-06
**Scope**: `src/web/src/`, `src/mobile/src/`, `src/mobile/App.tsx`. Read-only. No source file changed. No backend file touched. No commit made.
**Normative refs**: `spec.md` FR-002/FR-003/FR-006/FR-015 SC-001/SC-003, `plan.md`, `quickstart.md` Scenario 3, `audit/findings-us2-web.md` (T019), `audit/findings-us2-mobile.md` (T020), `audit/icon-catalogs/web-catalog.md`, `audit/icon-catalogs/mobile-catalog.md`, `src/web/src/components/icons/README.md`, `src/mobile/src/components/icons/README.md`.
**Style**: ASD-STE100. Active voice. One term names one thing.

## Method

- Ran path scans from the repository root with ripgrep. The allowlist covers only `components/icons/` (web) and `src/mobile/src/components/icons/` (mobile). Test files stay in the scan; section 2 reports them separately.
  - Web vectors: `rg -g '!**/components/icons/**' -e '<svg' -e '<path' -e '<Path' -e '<circle' -e '<rect' -e '<line' -e '<polyline' -e '<polygon' -e 'react-native-svg' -e 'data:image' -e 'base64' -e 'iconPaths' -e 'checkIcon' -e 'xIcon' src/web/src`; plus a PCRE `d="` scan `rg -P '(?<![A-Za-z-])d="'` to avoid `data-testid`/`id=` noise.
  - Web emblems: `rg -g '!**/components/icons/**' -g '!**/shared/i18n/**' -g '!*.test.*' -e '✝' -e '×' -e '‹' -e '›' -e '«' -e '»' -e '✓' -e '✗' -e '🙏' -e '⏳' -e '📋' -e '💰' -e '⛪' src/web/src`.
  - Web test residuals: same emblem and vector patterns with `-g '*.test.*'`.
  - Mobile: same vector patterns plus `viewBox` over `src/mobile/src` and `src/mobile/App.tsx`, with `-g '!**/components/icons/**'`; emblem patterns with `-g '!*.test.*'`; test-file patterns separately.
- Read `IconBase` (web and mobile), `IconProps`, `CheckIcon` (mobile), `PageIcons` X/Check/Star, `EmblemIcons` plus `toastGlyphSvg`, and the `Layout`/`AuthLayout`/`swal` remediation shapes in context.
- Read each emblem residual in context (`Projects` tabs, `Pastors` empty state and sort control, `Dashboard` cards, `Members` admin badge, `Onboarding` step checks, `SearchableSelect` clear control).
- Ran `npm run test` (`vitest run`) in `src/web/`. Listed mobile scripts and tests; ran `npx tsc --noEmit` in `src/mobile/` as read-only evidence for the inherited compile block.
- Did not run Playwright, device, or snapshot passes. Those belong to the release gate.

## Gate verdict

US2 icon migration is **not signed off**. The FR-002/FR-003 migration verifies as PASS on every catalogued finding: zero raw path strings and zero catalogued emblem characters remain outside the approved icon modules on both clients. D-US2-01 re-verified VERIFIED on 2026-12-06 (delta check: fresh emblem scan, per-site mapping audit, fresh full web suite). D-US2-02 re-verified VERIFIED on 2026-12-06 (both vacuous pager suites migrated to `getByRole('button', { name })`, guards removed, targeted suites pass, `tsc --noEmit` clean). Two left-open defects block sign-off: one catalog-vs-code meaning drift on `StarIcon` (D-US2-03), and one mobile verification block (no mobile suite exists and the adoption sites sit in uncompilable files, D-US2-04). One implementation note (N1) records the `XIcon`/`CheckIcon` default without requiring a change.

## 1 — Raw graphic path scan (FR-002, SC-001)

| Surface | Targeted check | Result |
|---|---|---|
| Web production, all files except `components/icons/` | Zero `<svg`, `<path`, `<Path`, `<circle`, `<rect`, `<line`, `<polyline`, `<polygon`, `react-native-svg`, `data:image`, `base64` hits. The only `checkIcon`/`xIcon` hits are variable names in `shared/utils/swal.ts` (lines 31–32, 49, 60) that call `toastGlyphSvg('check'/'clear')`; the vector strings live inside `EmblemIcons.tsx` (lines 116–122), which is the allowlisted module. | PASS (allowlisted helper) |
| Web `d="` attribute scan | Zero hits outside `components/icons/`. All `d="` hits sit in `FeatureIcons`, `NavIcons`, `PageIcons`, `UiIcons`, `EmblemIcons`. | PASS |
| Web `iconPaths` record | Gone. `Layout.tsx` lines 40–53 hold `navIconMap`, a `Record<string, ComponentType<IconProps>>` of typed components. `NavIcon` (lines 57–60) renders the mapped component. | PASS (HYG-US2-WEB-001) |
| Web `features` record | Remediated. `AuthLayout.tsx` lines 19–25 hold `{ key, icon: ComponentType<IconProps> }` entries (`Feature*Icon`). No `d={feature.icon}` path-data record remains. | PASS (HYG-US2-WEB-003) |
| Web language controls | `Layout.tsx` and `LanguageSwitcher.tsx` hold zero `<svg`. Both render `GlobeIcon` and `ChevronDownIcon`. | PASS (HYG-US2-WEB-002, HYG-US2-WEB-014) |
| Web page inline SVGs | Zero `<svg` in every page file named by the findings (`Churches`, `Admins`, `Announcements`, `Members`, `ChurchDetail`, `PersonDetail`, `PastorDetail`, `Pastors`, `Elders`, `Deacons`, `Settings`). Each page imports typed components (`Paging*Icon`, `SearchIcon`, `XIcon`, `CheckIcon`, `EyeIcon`, `EditIcon`, `TrashIcon`, `ArrowLeftIcon`, `ChevronRightIcon`, `UserPlusIcon`, `MailIcon`, `PhoneIcon`, `MapPinIcon`, `StarIcon`, `FacebookBrandIcon`, `DocumentIcon`, `LockIcon`, `DownloadIcon`). | PASS (HYG-US2-WEB-004 through HYG-US2-WEB-013) |
| Mobile production, all files except `components/icons/` | Zero `<Svg`, `<Path`, `<svg`, `<path`, `react-native-svg`, `viewBox`, `data:image`, `base64` hits. Zero `d="` hits. | PASS |
| Mobile icon module | `README.md` mentions `react-native-svg` once to state the module does **not** depend on it. That mention is documentation, not vector data. Non-ASCII hits in mobile are the README `—` source-list headings only. | PASS (documentation, not a finding) |

## 2 — Ad-hoc emblem scan (FR-003, SC-001)

| Surface | Targeted check | Result |
|---|---|---|
| Catalogued emblems (`✝ × ‹ › « » ✓ ✗`) in web production except icons, i18n, tests | Zero hits in every file named by the findings, including `Layout.tsx`, `AuthLayout.tsx`, `ChurchCombobox.tsx`, `SearchableSelect.tsx`, `Settings.tsx` (revoke), `SearchResults.tsx`, all eight paging pages, `Projects.tsx` approve/reject, `Onboarding.tsx` step checks. | PASS (HYG-US2-WEB-101 through HYG-US2-WEB-107) |
| i18n JSON (`shared/i18n/*.json`) | Non-ASCII hits are locale text (French accents, Hausa/Yoruba/Tiv diacritics, `« »` French quotation punctuation, `…` ellipsis). The T019 accepted exclusion covers these. No icon usage. | PASS (excluded by rule) |
| `…` ellipsis in pagination (`Churches`, `Members`, `Elders`, `Deacons`, `Pastors`, `ChurchDetail`, `SearchResults`) | Typography for skipped page numbers, paired with numbered buttons. The T019 accepted exclusion covers `…`. | PASS (excluded by rule) |
| `—` em dash, `–` en dash (`A–Z` sort control, `—` empty cells) | Punctuation and empty-value markers, not icons. | PASS (typography, not a finding) |
| `───` box-drawing in comments (`ChurchDetail`, `Settings`) | Comment separators, not rendered icons. | PASS (comments, not a finding) |
| Emoji in production (not in findings or catalog) | **VERIFIED (D-US2-01, delta 2026-12-06).** Former sites `Projects.tsx:96` `⏳`, `Projects.tsx:97` `📋`, `Pastors.tsx:194` `🙏`, `Dashboard.tsx:116` `👥`, `Dashboard.tsx:120` `💰`, `Dashboard.tsx:124` `⛪`, `Dashboard.tsx:128` `📋` now render approved typed components (mapping in section 6). Fresh production emblem scan (icons, i18n, tests excluded) returns zero hits (exit 1). | Remediated and re-verified |
| Web test files | **VERIFIED (D-US2-02, delta 2026-12-06).** `Pastors.test.tsx` and `Churches.test.tsx` locate pagination buttons through `screen.getByRole('button', { name: 'First/Previous/Next/Last page' })` with no `›`/`‹`/`«`/`»` lookups and no skip guards; every click executes against the labelled `Paging*Icon` buttons. `rg` for the four glyphs across both files returns zero hits. No other test file holds vector or emblem residuals. | Fixed and re-verified (test-only) |
| Mobile production | Zero `✝ × ‹ › « » ✓ ✗ 🙏 ⏳ 📋 💰 ⛪` hits. Zero non-ASCII characters in component data. | PASS |
| Mobile test files | No `*.test.*` or `*.spec.*` file exists under `src/mobile/`. Zero residuals by vacuity. | PASS (nothing to scan) |

## 3 — Per-finding verification (finding → result)

### Web List A — FR-002 (HYG-US2-WEB-001 through HYG-US2-WEB-015)

| Finding | Targeted check | Result |
|---|---|---|
| HYG-US2-WEB-001 `Layout.tsx` iconPaths | `navIconMap` holds typed components; zero raw shape records | PASS |
| HYG-US2-WEB-002 `Layout.tsx` language SVGs | Zero `<svg`; `GlobeIcon` plus `ChevronDownIcon` render | PASS |
| HYG-US2-WEB-003 `AuthLayout.tsx` features | Typed `features` record; zero `d={feature.icon}` | PASS |
| HYG-US2-WEB-004 `Churches.tsx` 13 inline icons | Zero `<svg`; typed imports render | PASS |
| HYG-US2-WEB-005 `Admins.tsx` 5 inline icons | Zero `<svg`; typed imports render | PASS |
| HYG-US2-WEB-006 `Announcements.tsx` 8 inline icons | Zero `<svg`; typed imports render | PASS |
| HYG-US2-WEB-007 `Members.tsx` 18 inline icons plus star | Zero `<svg`; `StarIcon` renders at line 799 (see D-US2-03 for the meaning drift) | PASS on vectors |
| HYG-US2-WEB-008 `ChurchDetail.tsx` 10 inline icons | Zero `<svg`; typed imports render | PASS |
| HYG-US2-WEB-009 `PersonDetail.tsx` 13 inline icons | Zero `<svg`; typed imports render | PASS |
| HYG-US2-WEB-010 `PastorDetail.tsx` 10 inline icons | Zero `<svg`; typed imports render | PASS |
| HYG-US2-WEB-011 `Pastors.tsx` 10 inline icons plus download | Zero `<svg`; `DownloadIcon` renders at line 186 | PASS |
| HYG-US2-WEB-012 `Elders.tsx` plus `Deacons.tsx` 16 inline icons | Zero `<svg` in both files | PASS |
| HYG-US2-WEB-013 `Settings.tsx` 8 inline icons | Zero `<svg`; typed imports render | PASS |
| HYG-US2-WEB-014 `LanguageSwitcher.tsx` 2 inline SVGs | Zero `<svg`; `GlobeIcon` plus `ChevronDownIcon` render | PASS |
| HYG-US2-WEB-015 `swal.ts` raw SVG literals | Zero `<svg`/path markup in the file; `toastGlyphSvg` helper owns the strings inside `EmblemIcons.tsx` | PASS (allowlisted) |

### Web List B — FR-003 (HYG-US2-WEB-101 through HYG-US2-WEB-107)

| Finding | Targeted check | Result |
|---|---|---|
| HYG-US2-WEB-101 `Layout.tsx` `✝` brand | Zero `✝`; `BrandCrossIcon` renders | PASS |
| HYG-US2-WEB-102 `AuthLayout.tsx` `✝` brand ×2 | Zero `✝`; `BrandCrossIcon` renders twice | PASS |
| HYG-US2-WEB-103 clear controls `×` | Zero `×`; `ChurchCombobox` and `SearchableSelect` render `ClearIcon`; `SearchableSelect.tsx:147` passes `decorative={false} label="Clear selection"` | PASS |
| HYG-US2-WEB-104 `Settings.tsx:561` revoke `×` | Zero `×` in the file | PASS |
| HYG-US2-WEB-105 paging `« ‹ › »` ×30 | Zero hits in all eight files; every pager button carries `aria-label="First/Previous/Next/Last page"` with a `Paging*Icon` child | PASS |
| HYG-US2-WEB-106 `Projects.tsx` `✓`/`✗` approve/reject | Zero hits; lines 70–71 render `CheckIcon`/`XIcon` beside visible `Approve`/`Reject` text (decorative pairing) | PASS |
| HYG-US2-WEB-107 `Onboarding.tsx` `✓` step checks | Zero hits; lines 154/161 render `CheckIcon decorative={false} label="Done"` | PASS |

### Mobile (T020 — zero findings emitted)

| Check | Result |
|---|---|
| List A FR-002: zero raw path strings outside `components/icons/` | PASS, re-verified (section 1) |
| List B FR-003: zero emblem characters in component data | PASS, re-verified (section 2) |
| Adoption map (5 informational sites in `RegistrationScreen.tsx`) | Unchanged and unswappable: `tsc --noEmit` still reports the T020 compile breaks (bad `./featureFlags` and `./hooks/useBaptism` imports; undeclared `username`, `password`, `setUsername`, `setPassword`, `selectedChurchId`, `setSelectedChurchId`; `useBaptism` redeclarations and `export type` form). Zero call-site swaps performed, per the owner directive. See D-US2-04. |

## 4 — Icon accessibility audit (FR-003 label rules, FR-016, quickstart Scenario 3 step 1)

Contract. Web `IconBase.tsx`: `decorative={true}` (default) renders `aria-hidden="true"` with no label; `decorative={false}` renders `role="img"` plus `aria-label={label}`. `IconProps` is a union that requires `label` when `decorative` is `false`. Mobile `IconBase.tsx`/`IconProps.ts`: decorative renders `accessible={false}` with hidden descendants; meaningful renders `accessible={true}`, role `image`, plus the catalog default label and a stable `testID` (`icon-church`, `icon-check`, `icon-user`, `icon-lock`, `icon-alert`).

| Check | Catalog rule | Observed | Result |
|---|---|---|---|
| Decorative icons beside visible text (`Plus`, `Eye`, `Edit`, `Trash`, `Mail`, `Phone`, `MapPin`, `Document`, `Lock`, `Download`, `Globe`, `ChevronDown`, `FacebookBrand`, nav icons, `Feature*`) | `aria-hidden`; no label | Default `decorative ?? true` renders `aria-hidden`; call sites pass no label | PASS |
| Paging icons (30 buttons) | Meaningful, labelled `First/Previous/Next/Last page` | Each button carries the `aria-label`; the SVG child stays decorative so the button name is announced once, without duplication | PASS |
| `ClearIcon` in `SearchableSelect` | Meaningful, `Clear selection` | `decorative={false} label="Clear selection"` | PASS |
| `Onboarding` step checks | Meaningful, labelled or status context | `decorative={false} label="Done"` on both markers | PASS |
| `Projects` approve/reject | Decorative beside button text | `CheckIcon`/`XIcon` with no label beside `Approve`/`Reject` text | PASS |
| `XIcon` close buttons (`Announcements` ×2, `Admins`, `PersonDetail`) | Labelled control | Button carries `aria-label="Close"`; icon decorative | PASS |
| `StarIcon` at `Members.tsx:799` | Catalog says meaningful favorite toggle, label required | Renders decorative (`size={8}`, no label) inside an `Admin` badge where the adjacent text carries the meaning. No favorite-toggle call site exists anymore. Vectors PASS; meaning drift recorded as D-US2-03. | PASS with drift note |
| `XIcon`/`CheckIcon` defaults (`PageIcons` `decorative ?? true`) vs catalog (`label required`) | Catalog marks both meaningful | Implementation defaults to decorative; every meaningful site compensates at the right layer (button `aria-label`, or explicit `decorative={false}` plus label). No site relies on a bare icon to convey meaning alone. Recorded as note N1, not a defect. | PASS with note N1 |
| Mobile scaffold (`Church`, `Check`, `User`, `Lock`, `Alert`) | Defaults per mobile catalog (`Lock` decorative; rest meaningful with default labels and test IDs) | `CheckIcon.tsx`, `IconBase.tsx`, `IconProps.ts` match the catalog defaults exactly. No call site exists yet (blocked, D-US2-04), so no misuse is possible. | PASS (static) |
| Emoji residuals (D-US2-01) | Every icon needs a catalog entry plus decorative marking or label | All seven sites render seeded catalog components, decorative (`aria-hidden`, no label), with adjacent visible text carrying the meaning (verified per site, section 6) | VERIFIED (delta 2026-12-06) |

N1 — `PageIcons` `XIcon`/`CheckIcon` default to decorative while the catalog lists them as label-required. The outcome is correct because meaning always lands on the host control (`aria-label` on the button) or on an explicit `decorative={false}` plus label (`Onboarding`, `SearchableSelect`). A future meaningful use that forgets the prop would render silently decorative. A lint or review check for bare `XIcon`/`CheckIcon` outside labelled controls would remove that risk. No change made here.

## 5 — Executed evidence index (quickstart Scenario 3 step 2)

- `npm run test` in `src/web/` (Node v20.19.5, Vitest v4.1.12): **116 test files passed, 1478 tests passed, 0 failed** (duration ~69s). Selector-based checks locate elements through stable identifiers; no suite references a legacy hook class. Delta re-verification 2026-12-06 ran the suite fresh: **116 passed (116), 1478 passed (1478), 0 failed** (duration 40.28s). Fresh run, not cited evidence.
- `src/mobile/`: **no unit or component suite exists** — `package.json` defines no `test` script, and no `*.test.*`/`*.spec.*` file exists under the package. Executed count: 0 files, 0 tests. See D-US2-04.
- `npx tsc --noEmit` in `src/mobile/` (read-only): reports the inherited T020 compile breaks in `src/hooks/useBaptism.ts` (redeclarations, `export type` form) and `src/screens/RegistrationScreen.tsx` (bad `./featureFlags` and `./hooks/useBaptism` imports; undeclared `username`, `password`, `setUsername`, `setPassword`, `selectedChurchId`, `setSelectedChurchId`). This bounds the mobile icon verification: no call-site work is possible in those files until the separate remediation spec lands.
- No dedicated icon-a11y test file exists in `src/web/` (no `*.test.*` references `aria-hidden`, `decorative`, `Paging`, `BrandCross`, or `StarIcon`). Accessibility evidence is the section 4 code audit, not an executed assertion.

## 6 — Left-open defects (follow-up owners, no source change made)

- **D-US2-01** (major, FR-003, VERIFIED delta 2026-12-06): all seven emoji-as-icon sites render approved typed components, decorative (`aria-hidden`, no label) with the adjacent visible text carrying the meaning; no new catalog entry created. Mapping (each target is a seeded APPROVED List A reuse entry, `decorative: true`, `aria-hidden` with label override allowed; every call site passes no label so `decorative ?? true` applies): `Projects.tsx:98` `⏳` → `BellIcon` size 14 (pending tab; tab text carries meaning), `Projects.tsx:99` `📋` → `ClipboardIcon` size 14 (all-projects tab; catalog "Clipboard with task list"), `Pastors.tsx:194` `🙏` → `UserIcon` size 36 (empty state; `h2` plus paragraph carry the meaning), `Dashboard.tsx:122` `👥` → `UsersIcon` size 16, `Dashboard.tsx:126` `💰` → `BanknoteIcon` size 16, `Dashboard.tsx:130` `⛪` → `ChurchIcon` size 16, `Dashboard.tsx:134` `📋` → `ClipboardIcon` size 16 (card `h2` text carries the meaning in each case). Proof (fresh, this task): production emblem scan `rg -g '!**/components/icons/**' -g '!**/shared/i18n/**' -g '!*.test.*' -e '✝' -e '×' -e '‹' -e '›' -e '«' -e '»' -e '✓' -e '✗' -e '🙏' -e '⏳' -e '📋' -e '💰' -e '⛪' -e '👥' src/web/src` returns zero hits (exit 1); `IconBase.tsx` decorative branch renders `aria-hidden="true"`; full web suite fresh run 116 files / 1478 tests pass, 0 failed. Test updates for obsoleted assertions only: `Projects.test.tsx` emoji-text lookups moved to `getByRole('button', { name })`; `Dashboard.test.tsx` stat-label assertions scoped with `{ selector: '.stat-card-label' }` after the card `h2` text legitimately duplicated the label string. SC-001 sign-off stays with the specification owner.
- **D-US2-02** (minor, test-only, FIXED and VERIFIED 2026-12-06): `Churches.test.tsx` (4 sites: `›`→Next, `»`→Last, `‹`→Previous, `«`→First) and `Pastors.test.tsx` (5 sites: `›`→Next, `‹`→Previous, `«`→First, `»`→Last, second `«`→First) assert pagination through `screen.getByRole('button', { name })` against the production `aria-label`s. The `if (btn && !btn.disabled)` guards are gone, so every click executes. Numeric page-button finds (`'2'`, `/^\d+$/`, `.btn-primary`) stay; numbered buttons still render text. Proof (fresh, this task): glyph `rg` over both files returns zero hits; `npx tsc --noEmit` in `src/web/` exits 0; targeted suites pass — `Churches.test.tsx` 71 passed, `Pastors.test.tsx` 54 passed, 0 failed. No production file changed. No emblem character reintroduced.
- **D-US2-03** (minor, catalog accuracy): `StarIcon` catalog meaning is "favorite toggle, label required" (source: old `Members.tsx:827`), but the only live call site is the decorative `Admin` badge (`Members.tsx:799`). Either restore a labelled favorite-toggle usage or amend the catalog entry to the badge meaning. Vectors and hiding are correct either way.
- **D-US2-04** (major, mobile verification incomplete): `src/mobile/` ships no unit/component suite (0 files, 0 tests), and all five catalog adoption sites sit inside the uncompilable `RegistrationScreen.tsx` (compile errors re-verified above). The zero-violation finding stands on read evidence only. The remediation spec owns the compile breaks; the gate owner owns mobile suite coverage before SC-001/SC-004 sign-off for mobile.
- Mobile HYG records: none emitted by T020, none emitted here. Nothing to trace.

## 7 — Sign-off

US2 verification is **incomplete**. All 22 web findings (15 FR-002, 7 FR-003) verify as remediated against their targeted checks, D-US2-01 re-verifies as VERIFIED (delta 2026-12-06, fresh scan plus fresh suite), D-US2-02 verifies as FIXED/VERIFIED (delta 2026-12-06, targeted suites plus clean `tsc`), and the mobile surface re-verifies at zero violations outside the approved module. D-US2-03/D-US2-04 plus the deferred release-gate passes (Playwright selector checks, axe/device review, critical-journey snapshots) must close before the SC-001 sign-off, which stays with the specification owner. No source file changed in this task. No backend file touched. No commit made.
