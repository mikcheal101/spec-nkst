# Web Icon Catalog (T021)

**Feature**: `015-web-api-hygiene-cleanup` | **Task**: T021 | **Date**: 2026-12-06
**Source**: `audit/findings-us2-web.md` (T019). 137 FR-002 occurrences. 40 FR-003 occurrences.
**Style**: ASD-STE100. Active voice. One term names one thing.

## Coverage rule

Every occurrence in `findings-us2-web.md` maps to exactly one entry below.
List A holds FR-002 entries. List B holds FR-003 entries. The two lists never mix.
The shared `CheckIcon` and `XIcon` glyphs serve both lists. Both entries live in List A.
List B cross-references them. No occurrence maps twice.

## Gate note

T022 may consume every entry in this catalog. The specification owner approved
all 26 new-candidate entries on 2026-12-06 (approve-all, per FR-002, FR-003,
and clarification F2). Zero entries remain pending. The previous gate
(T022 MUST NOT consume pending entries) is lifted.

## List A — FR-002 raw graphic path strings

### Approved reuse entries (22 entries, 42 occurrences)

Each entry below reuses a seeded component from `src/web/src/components/icons/`.
Vector data is identical. No approval is needed.

| Name | Meaning | Decorative | Accessible label rule | Approved sites |
|---|---|---|---|---|
| `DashboardIcon` | Dashboard grid of four tiles | true | aria-hidden; `decorative={false}` plus label only where the icon alone conveys meaning | `Layout.tsx:23` |
| `ChurchIcon` | Church building with cross | true | aria-hidden; label override allowed | `Layout.tsx:24` |
| `CrossIcon` | Latin cross | true | aria-hidden; label override allowed | `Layout.tsx:25` |
| `UserIcon` | Single person | true | aria-hidden; label override allowed | `Layout.tsx:26` |
| `HandshakeIcon` | Handshake or partnership | true | aria-hidden; label override allowed | `Layout.tsx:27` |
| `UsersIcon` | Group of people | true | aria-hidden; label override allowed | `Layout.tsx:28` |
| `ShieldIcon` | Protection shield | true | aria-hidden; label override allowed | `Layout.tsx:29`; `Churches.tsx:53`; `Admins.tsx:20`; `Members.tsx:61,62`; `ChurchDetail.tsx:738`; `Settings.tsx:114` |
| `ClipboardIcon` | Clipboard with task list | true | aria-hidden; label override allowed | `Layout.tsx:30` |
| `BanknoteIcon` | Banknote for contributions | true | aria-hidden; label override allowed | `Layout.tsx:31` |
| `MegaphoneIcon` | Megaphone for announcements | true | aria-hidden; label override allowed | `Layout.tsx:32`; `Announcements.tsx:36` (same geometry, case-only `m`/`M` difference) |
| `BellIcon` | Bell for notifications | true | aria-hidden; label override allowed | `Layout.tsx:33` |
| `SettingsIcon` | Gear for settings | true | aria-hidden; label override allowed | `Layout.tsx:34` |
| `LogoutIcon` | Exit door for logout | true | aria-hidden; label override allowed | `Layout.tsx:35` |
| `SearchIcon` | Magnifier for search | true | aria-hidden; label override allowed | `Layout.tsx:36`; `Churches.tsx:20`; `Admins.tsx:14`; `Announcements.tsx:22`; `Members.tsx:25`; `ChurchDetail.tsx:20`; `PastorDetail.tsx:39`; `Pastors.tsx:14`; `Elders.tsx:12`; `Deacons.tsx:12` |
| `FeatureMembersIcon` | Group of people, feature grid variant | true | aria-hidden; label override allowed | `AuthLayout.tsx:10` |
| `FeatureChurchesIcon` | Church building, feature grid variant | true | aria-hidden; label override allowed | `AuthLayout.tsx:11` |
| `FeatureContributionsIcon` | Banknote, feature grid variant | true | aria-hidden; label override allowed | `AuthLayout.tsx:12` |
| `FeatureProjectsIcon` | Calendar, feature grid variant | true | aria-hidden; label override allowed | `AuthLayout.tsx:13` |
| `FeatureAnnouncementsIcon` | Speaker, feature grid variant | true | aria-hidden; label override allowed | `AuthLayout.tsx:14` |
| `FeatureAdminsIcon` | Shield with check, feature grid variant | true | aria-hidden; label override allowed | `AuthLayout.tsx:15` |
| `GlobeIcon` | Globe for language control | true | aria-hidden; label override allowed | `Layout.tsx:152-155`; `LanguageSwitcher.tsx:18-21` |
| `ChevronDownIcon` | Down chevron for language control | true | aria-hidden; label override allowed | `Layout.tsx:158-159`; `Churches.tsx:47`; `Members.tsx:55`; `LanguageSwitcher.tsx:24-25` |

### Approved new-candidate entries (20 entries, 95 occurrences) — APPROVED by specification owner 2026-12-06 (approve-all)

Each entry below is APPROVED. T022 may consume it.

| Name | Meaning | Decorative | Accessible label rule | Approved sites |
|---|---|---|---|---|
| `PlusIcon` | Add or create | true | aria-hidden; label (`Add`) where the button holds no visible text | `Churches.tsx:17`; `Members.tsx:22,64` (line 64 uses single-path encoding; owner confirms unification); `Announcements.tsx:171`; `Pastors.tsx:11`; `PersonDetail.tsx:37`; `Elders.tsx:77`; `Deacons.tsx:75` |
| `XIcon` | Close, clear, or reject | false | Label required (`Close`, `Clear`, `Reject` per site); decorative only beside visible `Reject` text (`Projects.tsx:67`) | `swal.ts:31`; `Churches.tsx:23,44`; `Admins.tsx:17,26`; `Announcements.tsx:25,40`; `Members.tsx:28,43`; `ChurchDetail.tsx:29`; `PersonDetail.tsx:40,43`; `PastorDetail.tsx:23`; `Pastors.tsx:17`; `Elders.tsx:15,24`; `Deacons.tsx:15,24`; `Projects.tsx:67` (FR-003 reject emblem, shared glyph) |
| `CheckIcon` | Confirm, done, or approve | false | Label required (`Confirmed`, `Done`, `Approve` per site); decorative only beside visible `Approve` text (`Projects.tsx:66`); step markers need a label or status context | `swal.ts:30`; `Churches.tsx:50`; `Members.tsx:58`; `ChurchDetail.tsx:32`; `PersonDetail.tsx:46`; `PastorDetail.tsx:20`; `Pastors.tsx:29`; `Elders.tsx:27`; `Deacons.tsx:27`; `Projects.tsx:66` (FR-003 approve emblem, shared glyph); `Onboarding.tsx:151,158` (FR-003 step checks, shared glyph) |
| `EyeIcon` | View or show | true | aria-hidden; label (`View`) where the button holds no visible text | `Churches.tsx:26`; `Announcements.tsx:28`; `Members.tsx:31`; `ChurchDetail.tsx:41`; `Pastors.tsx:20`; `Elders.tsx:18`; `Deacons.tsx:18` |
| `EditIcon` | Edit (pencil; owner confirms `Announcements.tsx:31` variant unification) | true | aria-hidden; label (`Edit`) where the button holds no visible text | `Churches.tsx:29`; `Members.tsx:34`; `ChurchDetail.tsx:23`; `PersonDetail.tsx:16`; `PastorDetail.tsx:14`; `Pastors.tsx:23`; `Announcements.tsx:31`; `Settings.tsx:293` |
| `TrashIcon` | Delete | true | aria-hidden; label (`Delete`) where the button holds no visible text | `Churches.tsx:32`; `Members.tsx:37`; `ChurchDetail.tsx:26`; `PersonDetail.tsx:19`; `PastorDetail.tsx:17`; `Pastors.tsx:26`; `Announcements.tsx:34`; `Elders.tsx:21`; `Deacons.tsx:21`; `Settings.tsx:298` |
| `ArrowLeftIcon` | Back navigation | false | Label `Back` | `ChurchDetail.tsx:38`; `PersonDetail.tsx:13`; `PastorDetail.tsx:11`; `Settings.tsx:233` |
| `ChevronRightIcon` | Forward or expand disclosure | false | Label per site (`Next`, `More`, `Expand`, `Collapse`); decorative only where the labelled button carries the meaning | `ChurchDetail.tsx:17` (expand disclosure); `PersonDetail.tsx:49` |
| `UserPlusIcon` | Assign member | true | aria-hidden; label (`Assign member`) where the button holds no visible text | `Admins.tsx:23`; `ChurchDetail.tsx:35` |
| `MailIcon` | Email address | true | aria-hidden; label (`Email`) where the icon alone conveys meaning | `Members.tsx:46`; `PersonDetail.tsx:25`; `PastorDetail.tsx:30` |
| `PhoneIcon` | Phone number | true | aria-hidden; label (`Phone`) where the icon alone conveys meaning | `Members.tsx:49`; `PersonDetail.tsx:22`; `PastorDetail.tsx:27` |
| `MapPinIcon` | Location | true | aria-hidden; label (`Location`) where the icon alone conveys meaning | `Churches.tsx:38`; `Members.tsx:52`; `PersonDetail.tsx:31`; `Pastors.tsx:35` |
| `StarIcon` | Favorite toggle state | false | Label `Favorite` or `Not favorite`; announce the state change | `Members.tsx:827` (icon alone conveys state) |
| `FacebookBrandIcon` | Social link (renames misleading call-site `IconShield` names) | true | aria-hidden; adjacent link text carries the meaning | `Churches.tsx:35`; `Members.tsx:67`; `PersonDetail.tsx:34`; `PastorDetail.tsx:36` |
| `DocumentIcon` | File or record | true | aria-hidden; label (`Record`) where the icon alone conveys meaning | `Settings.tsx:132` |
| `LockIcon` | Permission or locked | true | aria-hidden; label (`Locked`) where the icon alone conveys meaning | `Settings.tsx:303` |
| `DownloadIcon` | Download list | true | aria-hidden; label (`Download`) where the button holds no visible text | `Pastors.tsx:38` |
| `UsersIconVariant` | Group of people, H5/M23 path variant | true | aria-hidden; unify-or-new decision owned by specification owner (see recommendation R1) | `Churches.tsx:41`; `Settings.tsx:119` |
| `UserIconVariant` | Single person, H8/M20 path variant | true | aria-hidden; unify-or-new decision owned by specification owner (see recommendation R2) | `Members.tsx:40`; `PersonDetail.tsx:28`; `PastorDetail.tsx:33`; `Pastors.tsx:32`; `Elders.tsx:274`; `Deacons.tsx:269` |
| `SettingsIconVariant` | Gear, explicit-arc encoding variant | true | aria-hidden; unify-or-new decision owned by specification owner (see recommendation R3) | `Settings.tsx:125` |

## List B — FR-003 ad-hoc emblem characters

No seeded component covers any emblem. Every entry below is APPROVED by specification owner 2026-12-06 (approve-all).
The `CheckIcon` and `XIcon` rows live in List A. List B maps three more
emblem sites onto them: `Projects.tsx:66` to `CheckIcon`, `Projects.tsx:67`
to `XIcon`, `Onboarding.tsx:151,158` to `CheckIcon`.

### Approved new-candidate entries (6 entries, 36 direct occurrences plus 4 shared) — APPROVED 2026-12-06

| Name | Meaning | Decorative | Accessible label rule | Approved sites |
|---|---|---|---|---|
| `BrandCrossIcon` | Brand mark | true | aria-hidden; adjacent brand text carries the meaning | `Layout.tsx:96`; `AuthLayout.tsx:39,82` |
| `ClearIcon` | Clear control or revoke | false | `Clear selection`; on `Settings.tsx:561` use `Revoke` plus the role name | `ChurchCombobox.tsx:156`; `SearchableSelect.tsx:145`; `Settings.tsx:561` |
| `PagingFirstIcon` | First page of pagination | false | `First page` | `Churches.tsx:575`; `Members.tsx:900`; `Elders.tsx:190`; `Deacons.tsx:188`; `Pastors.tsx:277` |
| `PagingPrevIcon` | Previous page of pagination | false | `Previous page` | `SearchResults.tsx:121`; `Churches.tsx:576`; `Members.tsx:901`; `Elders.tsx:191`; `Deacons.tsx:189`; `Pastors.tsx:278,337`; `ChurchDetail.tsx:159,422`; `PastorDetail.tsx:305` |
| `PagingNextIcon` | Next page of pagination | false | `Next page` | `SearchResults.tsx:123`; `Churches.tsx:585`; `Members.tsx:910`; `Elders.tsx:200`; `Deacons.tsx:198`; `Pastors.tsx:287,339`; `ChurchDetail.tsx:168,431`; `PastorDetail.tsx:307` |
| `PagingLastIcon` | Last page of pagination | false | `Last page` | `Churches.tsx:586`; `Members.tsx:911`; `Elders.tsx:201`; `Deacons.tsx:199`; `Pastors.tsx:288` |

## Near-match unify-vs-new recommendations

- **R1 — `UsersIcon` H5/M23 variant (`Churches.tsx:41`, `Settings.tsx:119`)**: OWNER DECISION 2026-12-06 (approve-all): UNIFY into the seeded `UsersIcon`. The difference is a 1px path shorthand (`H5`/`M23` vs `H6`/`M22`). It carries no user-visible meaning. A separate entry adds catalog weight for zero benefit.
- **R2 — `UserIcon` H8/M20 variant (6 sites)**: OWNER DECISION 2026-12-06 (approve-all): UNIFY into the seeded `UserIcon`. The difference is a 1px path shorthand (`H8`/`M20` vs `H9`/`M19`). The glyph reads as the same single person. A separate entry forks the person metaphor.
- **R3 — `SettingsIcon` explicit-arc gear (`Settings.tsx:125`)**: OWNER DECISION 2026-12-06 (approve-all): UNIFY into the seeded `SettingsIcon` after T022 renders both gears side by side and the owner confirms visual parity. Gear arc encodings can shift rendering. The side-by-side check removes that risk. If parity fails, the owner approves `SettingsIconVariant` as new instead.

Owner decided each case per F2 on 2026-12-06 (approve-all). T022 may proceed.

## Approval record

The specification owner approved all 26 new-candidate names on 2026-12-06
(approve-all), including the 3 unify-vs-new decisions above. T022 is cleared
to consume them. Previous ask list (now all approved):

`PlusIcon`, `XIcon`, `CheckIcon`, `EyeIcon`, `EditIcon`, `TrashIcon`,
`ArrowLeftIcon`, `ChevronRightIcon`, `UserPlusIcon`, `MailIcon`, `PhoneIcon`,
`MapPinIcon`, `StarIcon`, `FacebookBrandIcon`, `DocumentIcon`, `LockIcon`,
`DownloadIcon`, `BrandCrossIcon`, `ClearIcon`, `PagingFirstIcon`,
`PagingPrevIcon`, `PagingNextIcon`, `PagingLastIcon`, `UsersIconVariant`,
`UserIconVariant`, `SettingsIconVariant`.

## Counts

- Approved entries: 48. Occurrences covered: 177 (42 reuse + 95 FR-002 + 40 FR-003).
- Pending entries: 0. Occurrences covered: 0.
- Total: 48 entries. 177 occurrences. Zero occurrences unmapped.
- Machine-readable catalog: `web-catalog.json`. It validates against `contracts/icon-catalog-entry.schema.json`.
