# Typed Icon Module

This directory holds the single approved typed icon module for `src/web/`.
Each component maps to exactly one future Icon Catalog Entry.
No other file may hold raw vector data after migration completes.

## Rules

- Copy vector data verbatim. Do not redraw icons.
- Give each icon one name. Use the name in the catalog entry.
- Mark decorative icons with `aria-hidden`. Decorative icons need no label.
- Give meaningful icons a label through `decorative={false}` plus `label`.
- The type system rejects meaningful use without a label.
- Additions need approval from the specification owner.

## Props

- `size`: icon width and height in pixels. Default copies the source.
- `className`: optional color or layout class.
- `decorative`: true hides the icon from assistive technology. Default is true.
- `label`: accessible name. Required when `decorative` is false.

## Icon list

All icons below default to decorative. Current seed sites pair each
icon with visible text, so the text carries the meaning. Meaningful
use remains possible through `decorative={false}` plus `label`.

| Component | Meaning | Decorative |
|---|---|---|
| `DashboardIcon` | Dashboard grid of four tiles | true |
| `ChurchIcon` | Church building with cross | true |
| `CrossIcon` | Latin cross | true |
| `UserIcon` | Single person | true |
| `HandshakeIcon` | Handshake or partnership | true |
| `UsersIcon` | Group of people | true |
| `ShieldIcon` | Protection shield | true |
| `ClipboardIcon` | Clipboard with task list | true |
| `BanknoteIcon` | Banknote for contributions | true |
| `MegaphoneIcon` | Megaphone for announcements | true |
| `BellIcon` | Bell for notifications | true |
| `SettingsIcon` | Gear for settings | true |
| `LogoutIcon` | Exit door for logout | true |
| `SearchIcon` | Magnifier for search | true |
| `FeatureMembersIcon` | Group of people, feature grid variant | true |
| `FeatureChurchesIcon` | Church building, feature grid variant | true |
| `FeatureContributionsIcon` | Banknote, feature grid variant | true |
| `FeatureProjectsIcon` | Calendar, feature grid variant | true |
| `FeatureAnnouncementsIcon` | Speaker, feature grid variant | true |
| `FeatureAdminsIcon` | Shield with check, feature grid variant | true |
| `GlobeIcon` | Globe for language control | true |
| `ChevronDownIcon` | Down chevron for language control | true |
| `PlusIcon` | Add or create | true |
| `XIcon` | Close, clear, or reject | false (label required) |
| `CheckIcon` | Confirm, done, or approve | false (label required) |
| `EyeIcon` | View or show | true |
| `EditIcon` | Edit (pencil) | true |
| `TrashIcon` | Delete | true |
| `ArrowLeftIcon` | Back navigation | false (label `Back`) |
| `ChevronRightIcon` | Forward or expand disclosure | false (label per site) |
| `UserPlusIcon` | Assign member | true |
| `MailIcon` | Email address | true |
| `PhoneIcon` | Phone number | true |
| `MapPinIcon` | Location | true |
| `StarIcon` | Favorite toggle state (filled) | false (label required) |
| `FacebookBrandIcon` | Social link (brand glyph) | true |
| `DocumentIcon` | File or record | true |
| `LockIcon` | Permission or locked | true |
| `DownloadIcon` | Download list | true |
| `SettingsIconVariant` | Gear, explicit-arc encoding (R3) | true |
| `BrandCrossIcon` | Brand mark | true |
| `ClearIcon` | Clear control or revoke | false (label required) |
| `PagingFirstIcon` | First page of pagination | false (label `First page`) |
| `PagingPrevIcon` | Previous page of pagination | false (label `Previous page`) |
| `PagingNextIcon` | Next page of pagination | false (label `Next page`) |
| `PagingLastIcon` | Last page of pagination | false (label `Last page`) |

## Source list A — raw path strings (FR-002)

Seed sources. Vector data comes from these centralized records only.

- `src/web/src/components/Layout.tsx`, `iconPaths`: 14 navigation icons
  (`dashboard`, `church`, `cross`, `user`, `handshake`, `users`,
  `shield`, `clipboard`, `banknote`, `megaphone`, `bell`, `settings`,
  `logout`, `search`).
- `src/web/src/components/AuthLayout.tsx`, `features`: 6 feature icons
  (`nav.members`, `nav.churches`, `nav.contributions`, `nav.projects`,
  `nav.announcements`, `nav.admins`).
- `src/web/src/components/Layout.tsx`, language control: 2 inline icons
  (globe, chevron).

## Source list B — emblem characters (FR-003)

Emblem sites. All catalog entries are owner-approved (approve-all, T021).
`PageIcons.tsx` and `EmblemIcons.tsx` seed a component for every entry:
`BrandCrossIcon` (brand marks), `ClearIcon` (clear and revoke controls),
`PagingFirstIcon` / `PagingPrevIcon` / `PagingNextIcon` / `PagingLastIcon`
(pagination), plus shared `CheckIcon` and `XIcon` for the approve, reject,
and step-check glyphs.

- `✝` brand mark in `Layout.tsx` and twice in `AuthLayout.tsx`.
- `×` clear control in `ChurchCombobox.tsx` and `SearchableSelect.tsx`.
- `« ‹ › »` paging controls in `SearchResults.tsx`, `Churches.tsx`,
  `Pastors.tsx`, `Elders.tsx`, and `Deacons.tsx`.
- `✓` and `✗` action text on buttons in `Projects.tsx`.

## Deliberate exclusions

- Page-level inline icons in `Churches.tsx` (13 icons): call-site data,
  not centralized records. A later task migrates them with owner approval.
- Duplicate globe and chevron icons in `LanguageSwitcher.tsx`: call-site
  copies. A later task replaces them with `GlobeIcon` and `ChevronDownIcon`.
- Raw SVG literals in `shared/utils/swal.ts` (`checkIcon`, `xIcon`):
  utility data outside `components/`. A later task migrates them.
- Emblem characters in Source list B: dispersed call-site use. New icons
  for them need specification-owner approval per FR-003.
- Usage replacement: complete in T022. Every call site outside this
  directory now consumes a typed component. No raw vector data remains
  outside this module.
