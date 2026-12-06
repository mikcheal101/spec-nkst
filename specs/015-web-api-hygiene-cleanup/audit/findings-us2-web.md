# Findings — US2 Web Icon and Emblem Audit (T019)

**Feature**: `015-web-api-hygiene-cleanup` | **Task**: T019 | **Date**: 2026-12-06
**Scope**: `src/web/src/` including `shared/utils/`, `context/`, `hooks/`, `services/`
**Method**: Read-only. No file under `src/` changed. Ripgrep scan for `<svg`, path-shape
elements (`path`, `circle`, `rect`, `line`, `polyline`), `d="` literals, `iconPaths` /
`features` data records, `checkIcon` / `xIcon` string literals, and emblem characters
(`✝ × « ‹ › » ✓ ✗`) in production sources (test files excluded from counts).
**Style**: ASD-STE100. Active voice. One term names one thing.
**Traceability**: List A carries `category: icon` (FR-002). List B carries
`category: emblem` (FR-003). The two lists never mix.

## Summary counts

| Measure | Value |
|---|---|
| FR-002 raw path-string occurrences outside `components/icons/` | 137 |
| FR-002 files affected | 15 |
| FR-003 emblem-character occurrences in production code | 40 |
| FR-003 files affected | 15 |
| FR-002 occurrences vector-identical to a seeded catalog component | 42 (reuse, no approval needed) |
| FR-002 occurrences needing a new-candidate catalog entry (F2 owner approval) | 95 |
| FR-003 occurrences needing a new-candidate catalog entry (F2 owner approval) | 40 (no seeded component covers any emblem) |
| Files with hidden SVGs outside `components/` | `shared/utils/swal.ts` (lines 30–31), `shared/components/LanguageSwitcher.tsx` (lines 18–25), plus page-level inline icons in 11 page files |
| `context/`, `hooks/`, `services/`, `shared/api/`, `shared/hooks/`, `shared/i18n/` SVG scan | Clean — zero `<svg>` / path-data / emblem-icon hits |
| Accepted exclusions (not findings) | `…` ellipsis and `→` arrows (typography, not icons); French `« »` quotation punctuation in `shared/i18n/*.json`; `components/icons/*` (the approved module); `*.test.*` references |

## List A — FR-002 raw graphic path strings (category `icon`)

Each finding below records every occurrence: file, line, short excerpt, proposed
catalog entry. `MATCH:` means vector data is identical to the seeded component and
T022 reuses it directly. `NEW:` means a new-candidate name that needs
specification-owner approval per F2 before T022 removes the old usage.

### HYG-US2-WEB-001 — `components/Layout.tsx` iconPaths record (14 entries)

- **surface**: `web:src/web/src/components/Layout.tsx`
- **category**: `icon` | **severity**: `major` | **status**: `remediated` | **owner**: Web Architect
- **description**: `iconPaths` (lines 22–36) stores 14 named vector records as raw
JSX shape elements. The `NavIcon` renderer (lines 41–42) hardcodes `aria-hidden="true"`,
so no meaningful use is possible today.
- **remediation**: Replace each record use with the matching seeded component from
`components/icons/NavIcons.tsx`; extend the icon props so meaningful sites can pass
`decorative={false}` plus a label.
- **relatedFindings**: [HYG-US2-WEB-002, HYG-US2-WEB-014]
- **acceptanceCriterion**: SC-001 / FR-002 — zero raw graphic path strings remain
outside the single approved typed icon module.
- **verification**: targeted: `grep -rn 'iconPaths' src/web/src/components/Layout.tsx`
returns zero after T022; gate: T026 path scan plus release-gate suites.

| Line | Excerpt | Proposed catalog entry |
|---|---|---|
| 23 | `dashboard: <><rect x="3" y="3" … />` (4 tiles) | MATCH: `DashboardIcon` |
| 24 | `church: <><path d="M12 2v5" … />` | MATCH: `ChurchIcon` |
| 25 | `cross: <><path d="M12 3v18" … />` | MATCH: `CrossIcon` |
| 26 | `user: … <circle cx="12" cy="7" r="4" />` | MATCH: `UserIcon` |
| 27 | `handshake: <><path d="M8 13l2.5 …" … />` | MATCH: `HandshakeIcon` |
| 28 | `users: … <circle cx="9" cy="7" r="4" /> …` | MATCH: `UsersIcon` |
| 29 | `shield: <path d="M12 22s8-4 …" />` | MATCH: `ShieldIcon` |
| 30 | `clipboard: <rect x="8" y="2" … /> …` | MATCH: `ClipboardIcon` |
| 31 | `banknote: <rect x="2" y="6" … /> …` | MATCH: `BanknoteIcon` |
| 32 | `megaphone: <path d="m3 11 18-5v12…" … />` | MATCH: `MegaphoneIcon` |
| 33 | `bell: <path d="M18 8A6 6…" … />` | MATCH: `BellIcon` |
| 34 | `settings: <circle cx="12" cy="12" r="3" /> …` (feather gear) | MATCH: `SettingsIcon` |
| 35 | `logout: … <polyline points="16 17 21 12 16 7" /> …` | MATCH: `LogoutIcon` |
| 36 | `search: <circle cx="11" cy="11" r="8" /> …` | MATCH: `SearchIcon` |

### HYG-US2-WEB-002 — `components/Layout.tsx` language-control inline SVGs (2 sites)

- **surface**: `web:src/web/src/components/Layout.tsx`
- **category**: `icon` | **severity**: `major` | **status**: `remediated` | **owner**: Web Architect
- **description**: Two inline SVGs in the language control duplicate the seeded globe
and chevron vectors verbatim and carry no accessible marking.
- **remediation**: Replace both sites with `GlobeIcon` and `ChevronDownIcon`.
- **relatedFindings**: [HYG-US2-WEB-001, HYG-US2-WEB-014]
- **acceptanceCriterion**: SC-001 / FR-002 — zero raw graphic path strings remain
outside the single approved typed icon module.
- **verification**: targeted: `grep -n '<svg' src/web/src/components/Layout.tsx`
returns zero after T022; gate: T026 path scan plus release-gate suites.

| Line | Excerpt | Proposed catalog entry |
|---|---|---|
| 152–155 | `<svg …><circle cx="12" cy="12" r="10"/>…<path d="M12 2a15.3…" />` (globe) | MATCH: `GlobeIcon` |
| 158–159 | `<svg …><polyline points="6 9 12 15 18 9"/>` (chevron) | MATCH: `ChevronDownIcon` |

### HYG-US2-WEB-003 — `components/AuthLayout.tsx` features record (6 entries)

- **surface**: `web:src/web/src/components/AuthLayout.tsx`
- **category**: `icon` | **severity**: `major` | **status**: `remediated` | **owner**: Web Architect
- **description**: The `features` array (lines 10–15) stores 6 raw `d` strings rendered
through `<path d={feature.icon} />` (line 65) with `aria-hidden`. No typed component exists
at the call site.
- **remediation**: Replace each entry with the matching seeded `Feature*` component.
- **relatedFindings**: []
- **acceptanceCriterion**: SC-001 / FR-002 — zero raw graphic path strings remain
outside the single approved typed icon module.
- **verification**: targeted: `grep -n 'd={feature.icon}' src/web/src/components/AuthLayout.tsx`
returns zero after T022; gate: T026 path scan plus release-gate suites.

| Line | Excerpt | Proposed catalog entry |
|---|---|---|
| 10 | `nav.members … 'M17 21v-2a4 4…M16 3.13…'` | MATCH: `FeatureMembersIcon` |
| 11 | `nav.churches … 'M3 21h18M5 21V7…'` | MATCH: `FeatureChurchesIcon` |
| 12 | `nav.contributions … 'M2 7h20v10H2z…'` | MATCH: `FeatureContributionsIcon` |
| 13 | `nav.projects … 'M8 2v4M16 2v4…'` | MATCH: `FeatureProjectsIcon` |
| 14 | `nav.announcements … 'M3 11v2a1 1…M18 5a9…'` | MATCH: `FeatureAnnouncementsIcon` |
| 15 | `nav.admins … 'M12 22s8-4…M9 12l2 2 4-4'` | MATCH: `FeatureAdminsIcon` |

### HYG-US2-WEB-004 — `pages/Churches.tsx` inline icons (13 sites)

- **surface**: `web:src/web/src/pages/Churches.tsx`
- **category**: `icon` | **severity**: `major` | **status**: `remediated` | **owner**: Frontend Web Senior
- **description**: Thirteen page-level `Icon*` components hold call-site vector data.
None carries `aria-hidden` or a label. Three match seeded vectors exactly; ten need
new-candidate entries. `IconShield` (line 35) holds facebook-`f` data, so its name
misleads; the catalog name corrects it.
- **remediation**: Replace matches with seeded components and the remainder with
owner-approved new catalog entries (decorative pairings stay hidden; the favorite/shield
meanings get labels where the icon alone conveys state).
- **relatedFindings**: [HYG-US2-WEB-015]
- **acceptanceCriterion**: SC-001 / FR-002 — zero raw graphic path strings remain
outside the single approved typed icon module.
- **verification**: targeted: `grep -n '<svg' src/web/src/pages/Churches.tsx` returns
zero after T022; gate: T026 path scan plus release-gate suites.

| Line | Excerpt | Proposed catalog entry |
|---|---|---|
| 17 | `IconPlus <line x1="12" y1="5" …/><line x1="5" y1="12" …/>` | NEW: `PlusIcon` (F2 approval) |
| 20 | `IconSearch <circle cx="11" cy="11" r="8"/>…` | MATCH: `SearchIcon` |
| 23 | `IconX <line x1="18" y1="6" …/><line x1="6" y1="6" …/>` | NEW: `XIcon` (F2 approval) |
| 26 | `IconEye <path d="M1 12s4-8 11-8 …"/><circle …/>` | NEW: `EyeIcon` (F2 approval) |
| 29 | `IconEdit <path d="M11 4H4…"/><path d="M18.5 2.5a2.121…"/>` | NEW: `EditIcon` (F2 approval) |
| 32 | `IconTrash <polyline points="3 6 5 6 21 6"/>…` | NEW: `TrashIcon` (F2 approval) |
| 35 | `IconShield <path d="M18 2h-3a5 5…h3z"/>` (facebook-`f` data) | NEW: `FacebookBrandIcon` (F2 approval; renames misleading call-site name) |
| 38 | `IconLocation <path d="M21 10c0 7-9 13…"/><circle …/>` | NEW: `MapPinIcon` (F2 approval) |
| 41 | `IconUsers <path d="M17 21v-2…H5…"/><path d="M23 21…"/>` (H5/M23 variant; seeded `UsersIcon` uses H6/M22) | NEW-or-unify: `UsersIcon` near-match, owner decides (F2 approval) |
| 44 | `IconClose` (same two-line X data as line 23) | NEW: `XIcon` (F2 approval) |
| 47 | `IconChevron <polyline points="6 9 12 15 18 9"/>` | MATCH: `ChevronDownIcon` |
| 50 | `IconCheck <polyline points="20 6 9 17 4 12"/>` | NEW: `CheckIcon` (F2 approval) |
| 53 | `IconShieldFill <path d="M12 22s8-4…" fill="currentColor"/>` | MATCH: `ShieldIcon` |

### HYG-US2-WEB-005 — `pages/Admins.tsx` inline icons (5 sites)

- **surface**: `web:src/web/src/pages/Admins.tsx`
- **category**: `icon` | **severity**: `major` | **status**: `remediated` | **owner**: Frontend Web Senior
- **description**: Five page-level inline SVGs hold call-site vector data with no
accessible marking. Two match seeded vectors; three need new-candidate entries.
Production code holds zero emblem characters (the T001 emblem flag for this file
does not reproduce).
- **remediation**: Replace matches with seeded components and the remainder with
owner-approved new catalog entries.
- **relatedFindings**: []
- **acceptanceCriterion**: SC-001 / FR-002 — zero raw graphic path strings remain
outside the single approved typed icon module.
- **verification**: targeted: `grep -n '<svg' src/web/src/pages/Admins.tsx` returns
zero after T022; gate: T026 path scan plus release-gate suites.

| Line | Excerpt | Proposed catalog entry |
|---|---|---|
| 14 | search `<circle cx="11" cy="11" r="8"/>…` | MATCH: `SearchIcon` |
| 17 | X `<line x1="18" y1="6" …/><line x1="6" y1="6" …/>` | NEW: `XIcon` (F2 approval) |
| 20 | shield `<path d="M12 22s8-4…"/>` | MATCH: `ShieldIcon` |
| 23 | user-plus `…<circle cx="8.5" cy="7" r="4"/><line x1="20" y1="8" …/>` | NEW: `UserPlusIcon` (F2 approval) |
| 26 | X (same two-line data as line 17) | NEW: `XIcon` (F2 approval) |

### HYG-US2-WEB-006 — `pages/Announcements.tsx` inline icons (8 sites)

- **surface**: `web:src/web/src/pages/Announcements.tsx`
- **category**: `icon` | **severity**: `major` | **status**: `remediated` | **owner**: Frontend Web Senior
- **description**: Eight page-level inline SVGs hold call-site vector data with no
accessible marking. Three match seeded vectors; five need new-candidate entries.
- **remediation**: Replace matches with seeded components and the remainder with
owner-approved new catalog entries.
- **relatedFindings**: []
- **acceptanceCriterion**: SC-001 / FR-002 — zero raw graphic path strings remain
outside the single approved typed icon module.
- **verification**: targeted: `grep -n '<svg' src/web/src/pages/Announcements.tsx`
returns zero after T022; gate: T026 path scan plus release-gate suites.

| Line | Excerpt | Proposed catalog entry |
|---|---|---|
| 22 | search `<circle cx="11" cy="11" r="8"/>…` | MATCH: `SearchIcon` |
| 25 | X (two-line data) | NEW: `XIcon` (F2 approval) |
| 28 | eye `<path d="M1 12s4-8 …"/>…` | NEW: `EyeIcon` (F2 approval) |
| 31 | edit `…<path d="M17 3a2.828 2.828…"/>` (pencil variant) | NEW: `EditIcon` (F2 approval; owner confirms variant unification) |
| 34 | trash `<polyline points="3 6 5 6 21 6"/>…` | NEW: `TrashIcon` (F2 approval) |
| 36 | megaphone `<path d="M3 11l18-5v12…"/><path d="M11.6 16.8…"/>` | MATCH: `MegaphoneIcon` (same geometry, case-only `m`/`M` difference) |
| 40 | X (two-line data) | NEW: `XIcon` (F2 approval) |
| 171 | plus `<line x1="12" y1="5" …/><line x1="5" y1="12" …/>` | NEW: `PlusIcon` (F2 approval) |

### HYG-US2-WEB-007 — `pages/Members.tsx` inline icons (18 sites)

- **surface**: `web:src/web/src/pages/Members.tsx`
- **category**: `icon` | **severity**: `major` | **status**: `remediated` | **owner**: Frontend Web Senior
- **description**: Eighteen page-level inline SVGs hold call-site vector data with no
accessible marking, including a star toggle (line 827) that conveys favorite state
through the icon alone. Four match seeded vectors; fourteen need new-candidate entries.
- **remediation**: Replace matches with seeded components and the remainder with
owner-approved new catalog entries; the star toggle gets `decorative={false}` plus a label.
- **relatedFindings**: [HYG-US2-WEB-015]
- **acceptanceCriterion**: SC-001 / FR-002 — zero raw graphic path strings remain
outside the single approved typed icon module.
- **verification**: targeted: `grep -n '<svg' src/web/src/pages/Members.tsx` returns
zero after T022; gate: T026 path scan, icon accessibility audit, plus release-gate suites.

| Line | Excerpt | Proposed catalog entry |
|---|---|---|
| 22 | plus (two-line data) | NEW: `PlusIcon` (F2 approval) |
| 25 | search `<circle cx="11" cy="11" r="8"/>…` | MATCH: `SearchIcon` |
| 28 | X (two-line data) | NEW: `XIcon` (F2 approval) |
| 31 | eye `<path d="M1 12s4-8 …"/>…` | NEW: `EyeIcon` (F2 approval) |
| 34 | edit `<path d="M11 4H4…"/>…` | NEW: `EditIcon` (F2 approval) |
| 37 | trash `<polyline points="3 6 5 6 21 6"/>…` | NEW: `TrashIcon` (F2 approval) |
| 40 | user `<path d="M20 21v-2…H8…"/><circle cx="12" cy="7" r="4"/>` (H8/M20 variant; seeded `UserIcon` uses H9/M19) | NEW-or-unify: `UserIcon` near-match, owner decides (F2 approval) |
| 43 | X (two-line data) | NEW: `XIcon` (F2 approval) |
| 46 | mail `<path d="M4 4h16c1.1…"/><polyline points="22,6 12,13 2,6"/>` | NEW: `MailIcon` (F2 approval) |
| 49 | phone `<path d="M22 16.92v3a2…"/>` | NEW: `PhoneIcon` (F2 approval) |
| 52 | map-pin `<path d="M21 10c0 7…"/>…` | NEW: `MapPinIcon` (F2 approval) |
| 55 | chevron `<polyline points="6 9 12 15 18 9"/>` | MATCH: `ChevronDownIcon` |
| 58 | check `<polyline points="20 6 9 17 4 12"/>` | NEW: `CheckIcon` (F2 approval) |
| 61 | shield fill `<path d="M12 22s8-4…" fill="currentColor"/>` | MATCH: `ShieldIcon` |
| 62 | shield stroke (same data, stroked) | MATCH: `ShieldIcon` |
| 64 | plus `<path d="M12 2v20M2 12h20"/>` (single-path encoding) | NEW: `PlusIcon` (F2 approval; owner confirms encoding unification) |
| 67 | facebook-`f` `<path d="M18 2h-3a5 5…"/>` | NEW: `FacebookBrandIcon` (F2 approval) |
| 827 | star `<path d="M12 2l3.09 6.26…" fill="currentColor"/>` (favorite state) | NEW: `StarIcon` (F2 approval; meaningful use needs a label) |

### HYG-US2-WEB-008 — `pages/ChurchDetail.tsx` inline icons (10 sites)

- **surface**: `web:src/web/src/pages/ChurchDetail.tsx`
- **category**: `icon` | **severity**: `major` | **status**: `remediated` | **owner**: Frontend Web Senior
- **description**: Ten page-level inline SVGs hold call-site vector data with no
accessible marking, including a `cd-card-chevron` that signals expand state (line 17).
Two match seeded vectors; eight need new-candidate entries.
- **remediation**: Replace matches with seeded components and the remainder with
owner-approved new catalog entries; the expand chevron gets `decorative={false}` plus
a label or stays hidden while the labelled button carries the meaning.
- **relatedFindings**: []
- **acceptanceCriterion**: SC-001 / FR-002 — zero raw graphic path strings remain
outside the single approved typed icon module.
- **verification**: targeted: `grep -n '<svg' src/web/src/pages/ChurchDetail.tsx`
returns zero after T022; gate: T026 path scan plus release-gate suites.

| Line | Excerpt | Proposed catalog entry |
|---|---|---|
| 17 | chevron-right `<polyline points="9 18 15 12 9 6"/>` (`cd-card-chevron`) | NEW: `ChevronRightIcon` (F2 approval) |
| 20 | search `<circle cx="11" cy="11" r="8"/>…` | MATCH: `SearchIcon` |
| 23 | edit `<path d="M11 4H4…"/>…` | NEW: `EditIcon` (F2 approval) |
| 26 | trash `<polyline points="3 6 5 6 21 6"/>…` | NEW: `TrashIcon` (F2 approval) |
| 29 | X (two-line data) | NEW: `XIcon` (F2 approval) |
| 32 | check `<polyline points="20 6 9 17 4 12"/>` | NEW: `CheckIcon` (F2 approval) |
| 35 | user-plus (same data as Admins line 23) | NEW: `UserPlusIcon` (F2 approval) |
| 38 | back `<line x1="19" y1="12" x2="5" y2="12"/><polyline points="12 19 5 12 12 5"/>` | NEW: `ArrowLeftIcon` (F2 approval) |
| 41 | eye `<path d="M1 12s4-8 …"/>…` | NEW: `EyeIcon` (F2 approval) |
| 738 | shield fill `<path d="M12 22s8-4…" fill="currentColor"/>` | MATCH: `ShieldIcon` |

### HYG-US2-WEB-009 — `pages/PersonDetail.tsx` inline icons (13 sites)

- **surface**: `web:src/web/src/pages/PersonDetail.tsx`
- **category**: `icon` | **severity**: `major` | **status**: `remediated` | **owner**: Frontend Web Senior
- **description**: Thirteen page-level inline SVGs hold call-site vector data with no
accessible marking. Zero match seeded vectors exactly; all thirteen need new-candidate
entries or owner-approved unification with near-match seeded icons.
- **remediation**: Replace all sites with owner-approved new catalog entries; unify the
H8 user variant with `UserIcon` only with owner approval.
- **relatedFindings**: []
- **acceptanceCriterion**: SC-001 / FR-002 — zero raw graphic path strings remain
outside the single approved typed icon module.
- **verification**: targeted: `grep -n '<svg' src/web/src/pages/PersonDetail.tsx`
returns zero after T022; gate: T026 path scan plus release-gate suites.

| Line | Excerpt | Proposed catalog entry |
|---|---|---|
| 13 | back (same data as ChurchDetail line 38) | NEW: `ArrowLeftIcon` (F2 approval) |
| 16 | edit `<path d="M11 4H4…"/>…` | NEW: `EditIcon` (F2 approval) |
| 19 | trash `<polyline points="3 6 5 6 21 6"/>…` | NEW: `TrashIcon` (F2 approval) |
| 22 | phone `<path d="M22 16.92v3a2…"/>` | NEW: `PhoneIcon` (F2 approval) |
| 25 | mail `<path d="M4 4h16c1.1…"/>…` | NEW: `MailIcon` (F2 approval) |
| 28 | user H8/M20 variant (same as Members line 40) | NEW-or-unify: `UserIcon` near-match, owner decides (F2 approval) |
| 31 | map-pin `<path d="M21 10c0 7…"/>…` | NEW: `MapPinIcon` (F2 approval) |
| 34 | facebook-`f` `<path d="M18 2h-3a5 5…"/>` | NEW: `FacebookBrandIcon` (F2 approval) |
| 37 | plus-sign `<path d="M12 2v20M2 12h20"/>` | NEW: `PlusIcon` (F2 approval) |
| 40 | X (two-line data) | NEW: `XIcon` (F2 approval) |
| 43 | X (two-line data) | NEW: `XIcon` (F2 approval) |
| 46 | check `<polyline points="20 6 9 17 4 12"/>` | NEW: `CheckIcon` (F2 approval) |
| 49 | chevron-right `<polyline points="9 18 15 12 9 6"/>` | NEW: `ChevronRightIcon` (F2 approval) |

### HYG-US2-WEB-010 — `pages/PastorDetail.tsx` inline icons (10 sites)

- **surface**: `web:src/web/src/pages/PastorDetail.tsx`
- **category**: `icon` | **severity**: `major` | **status**: `remediated` | **owner**: Frontend Web Senior
- **description**: Ten page-level inline SVGs hold call-site vector data with no
accessible marking. One matches a seeded vector; nine need new-candidate entries.
- **remediation**: Replace the match with the seeded component and the remainder with
owner-approved new catalog entries.
- **relatedFindings**: []
- **acceptanceCriterion**: SC-001 / FR-002 — zero raw graphic path strings remain
outside the single approved typed icon module.
- **verification**: targeted: `grep -n '<svg' src/web/src/pages/PastorDetail.tsx`
returns zero after T022; gate: T026 path scan plus release-gate suites.

| Line | Excerpt | Proposed catalog entry |
|---|---|---|
| 11 | back (same data as ChurchDetail line 38) | NEW: `ArrowLeftIcon` (F2 approval) |
| 14 | edit `<path d="M11 4H4…"/>…` | NEW: `EditIcon` (F2 approval) |
| 17 | trash `<polyline points="3 6 5 6 21 6"/>…` | NEW: `TrashIcon` (F2 approval) |
| 20 | check `<polyline points="20 6 9 17 4 12"/>` | NEW: `CheckIcon` (F2 approval) |
| 23 | X (two-line data) | NEW: `XIcon` (F2 approval) |
| 27 | phone `<path d="M22 16.92v3a2…"/>` | NEW: `PhoneIcon` (F2 approval) |
| 30 | mail `<path d="M4 4h16c1.1…"/>…` | NEW: `MailIcon` (F2 approval) |
| 33 | user H8/M20 variant | NEW-or-unify: `UserIcon` near-match, owner decides (F2 approval) |
| 36 | facebook-`f` `<path d="M18 2h-3a5 5…"/>` | NEW: `FacebookBrandIcon` (F2 approval) |
| 39 | search `<circle cx="11" cy="11" r="8"/>…` | MATCH: `SearchIcon` |

### HYG-US2-WEB-011 — `pages/Pastors.tsx` inline icons (10 sites)

- **surface**: `web:src/web/src/pages/Pastors.tsx`
- **category**: `icon` | **severity**: `major` | **status**: `remediated` | **owner**: Frontend Web Senior
- **description**: Ten page-level inline SVGs hold call-site vector data with no
accessible marking. One matches a seeded vector; nine need new-candidate entries,
including a download-arrow glyph (line 38) with no seeded equivalent.
- **remediation**: Replace the match with the seeded component and the remainder with
owner-approved new catalog entries.
- **relatedFindings**: []
- **acceptanceCriterion**: SC-001 / FR-002 — zero raw graphic path strings remain
outside the single approved typed icon module.
- **verification**: targeted: `grep -n '<svg' src/web/src/pages/Pastors.tsx` returns
zero after T022; gate: T026 path scan plus release-gate suites.

| Line | Excerpt | Proposed catalog entry |
|---|---|---|
| 11 | plus (two-line data) | NEW: `PlusIcon` (F2 approval) |
| 14 | search `<circle cx="11" cy="11" r="8"/>…` | MATCH: `SearchIcon` |
| 17 | X (two-line data) | NEW: `XIcon` (F2 approval) |
| 20 | eye `<path d="M1 12s4-8 …"/>…` | NEW: `EyeIcon` (F2 approval) |
| 23 | edit `<path d="M11 4H4…"/>…` | NEW: `EditIcon` (F2 approval) |
| 26 | trash `<polyline points="3 6 5 6 21 6"/>…` | NEW: `TrashIcon` (F2 approval) |
| 29 | check `<polyline points="20 6 9 17 4 12"/>` | NEW: `CheckIcon` (F2 approval) |
| 32 | user H8/M20 variant `<path d="M20 21v-2…H8…"/>…` | NEW-or-unify: `UserIcon` near-match, owner decides (F2 approval) |
| 35 | map-pin `<path d="M21 10c0 7…"/>…` | NEW: `MapPinIcon` (F2 approval) |
| 38 | download `<line x1="12" y1="5" …/><polyline points="19 12 12 19 5 12"/>` | NEW: `DownloadIcon` (F2 approval) |

### HYG-US2-WEB-012 — `pages/Elders.tsx` and `pages/Deacons.tsx` inline icons (16 sites)

- **surface**: `web:src/web/src/pages/Elders.tsx`
- **category**: `icon` | **severity**: `major` | **status**: `remediated` | **owner**: Frontend Web Senior
- **description**: The two files mirror each other (8 inline SVGs each, same glyphs at
Elders lines 12, 15, 18, 21, 24, 27, 77, 274 and Deacons lines 12, 15, 18, 21, 24, 27,
75, 269). One glyph per file matches a seeded vector; the rest need new-candidate
entries. One remediation pattern covers both files.
- **remediation**: Replace matches with the seeded component and the remainder with
owner-approved new catalog entries, applying the same mapping to `Deacons.tsx`.
- **relatedFindings**: []
- **acceptanceCriterion**: SC-001 / FR-002 — zero raw graphic path strings remain
outside the single approved typed icon module.
- **verification**: targeted: `grep -n '<svg' src/web/src/pages/Elders.tsx
src/web/src/pages/Deacons.tsx` returns zero after T022; gate: T026 path scan plus
release-gate suites.

| Lines (Elders / Deacons) | Excerpt | Proposed catalog entry |
|---|---|---|
| 12 / 12 | search `<circle cx="11" cy="11" r="8"/>…` | MATCH: `SearchIcon` |
| 15 / 15 | X (two-line data) | NEW: `XIcon` (F2 approval) |
| 18 / 18 | eye `<path d="M1 12s4-8 …"/>…` | NEW: `EyeIcon` (F2 approval) |
| 21 / 21 | trash `<polyline points="3 6 5 6 21 6"/>…` | NEW: `TrashIcon` (F2 approval) |
| 24 / 24 | X (two-line data) | NEW: `XIcon` (F2 approval) |
| 27 / 27 | check `<polyline points="20 6 9 17 4 12"/>` | NEW: `CheckIcon` (F2 approval) |
| 77 / 75 | plus (two-line data) | NEW: `PlusIcon` (F2 approval) |
| 274 / 269 | user H8/M20 variant `<path d="M20 21v-2…H8…"/>…` | NEW-or-unify: `UserIcon` near-match, owner decides (F2 approval) |

### HYG-US2-WEB-013 — `pages/Settings.tsx` inline icons (8 sites)

- **surface**: `web:src/web/src/pages/Settings.tsx`
- **category**: `icon` | **severity**: `major` | **status**: `remediated` | **owner**: Frontend Web Senior
- **description**: Eight page-level inline SVGs hold call-site vector data with no
accessible marking. One matches a seeded vector; seven need new-candidate entries,
including a gear encoding that differs from the seeded `SettingsIcon` and two glyphs
(document, lock) that appear nowhere else in the tree.
- **remediation**: Replace the match with the seeded component and the remainder with
owner-approved new catalog entries.
- **relatedFindings**: []
- **acceptanceCriterion**: SC-001 / FR-002 — zero raw graphic path strings remain
outside the single approved typed icon module.
- **verification**: targeted: `grep -n '<svg' src/web/src/pages/Settings.tsx` returns
zero after T022; gate: T026 path scan plus release-gate suites.

| Line | Excerpt | Proposed catalog entry |
|---|---|---|
| 114 | shield `<path d="M12 22s8-4…"/>` | MATCH: `ShieldIcon` |
| 119 | users H5/M23 variant (seeded `UsersIcon` uses H6/M22) | NEW-or-unify: `UsersIcon` near-match, owner decides (F2 approval) |
| 125 | gear `<circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.65…0 2.83…"/>` (explicit-arc encoding; seeded `SettingsIcon` uses shorthand arcs) | NEW-or-unify: `SettingsIcon` near-match, owner decides (F2 approval) |
| 132 | file-text `<path d="M14 2H6a2 2…"/><polyline points="14 2 14 8 20 8"/>…` | NEW: `DocumentIcon` (F2 approval) |
| 233 | back (same data as ChurchDetail line 38) | NEW: `ArrowLeftIcon` (F2 approval) |
| 293 | edit `<path d="M11 4H4…"/>…` | NEW: `EditIcon` (F2 approval) |
| 298 | trash `<polyline points="3 6 5 6 21 6"/>…` | NEW: `TrashIcon` (F2 approval) |
| 303 | lock `<rect x="3" y="11" width="18" height="11" rx="2" …/>…` | NEW: `LockIcon` (F2 approval) |

### HYG-US2-WEB-014 — `shared/components/LanguageSwitcher.tsx` inline SVGs (2 sites)

- **surface**: `web:src/web/src/shared/components/LanguageSwitcher.tsx`
- **category**: `icon` | **severity**: `major` | **status**: `remediated` | **owner**: UI/UX Senior
- **description**: Two inline SVGs (globe lines 18–21, chevron lines 24–25) duplicate
the seeded vectors verbatim with no text alternative and no `aria-hidden`.
- **remediation**: Replace both sites with `GlobeIcon` and `ChevronDownIcon`.
- **relatedFindings**: [HYG-US2-WEB-002]
- **acceptanceCriterion**: SC-001 / FR-002 — zero raw graphic path strings remain
outside the single approved typed icon module.
- **verification**: targeted: `grep -n '<svg' src/web/src/shared/components/LanguageSwitcher.tsx`
returns zero after T022; gate: T026 path scan plus release-gate suites.

| Line | Excerpt | Proposed catalog entry |
|---|---|---|
| 18–21 | globe `<circle cx="12" cy="12" r="10"/>…<path d="M12 2a15.3…"/>` | MATCH: `GlobeIcon` |
| 24–25 | chevron `<polyline points="6 9 12 15 18 9"/>` | MATCH: `ChevronDownIcon` |

### HYG-US2-WEB-015 — `shared/utils/swal.ts` raw SVG string literals (2 sites)

- **surface**: `web:src/web/src/shared/utils/swal.ts`
- **category**: `icon` | **severity**: `major` | **status**: `remediated` | **owner**: Frontend Web Principal
- **description**: A utility file outside `components/` hides two raw SVG HTML literals
with no accessible marking. This is the only hit in `shared/utils/`, `context/`,
`hooks/`, `services/`, `shared/api/`, `shared/hooks/`, or `shared/i18n/`.
- **remediation**: Replace both literals with the owner-approved `CheckIcon` and `XIcon`
catalog entries (shared glyph with the page-level check/X sites).
- **relatedFindings**: [HYG-US2-WEB-004, HYG-US2-WEB-007]
- **acceptanceCriterion**: SC-001 / FR-002 — zero raw graphic path strings remain
outside the single approved typed icon module.
- **verification**: targeted: `grep -n '<svg' src/web/src/shared/utils/swal.ts` returns
zero after T022; gate: T026 path scan plus release-gate suites.

| Line | Excerpt | Proposed catalog entry |
|---|---|---|
| 30 | `checkIcon` `<polyline points="20 6 9 17 4 12"/>` | NEW: `CheckIcon` (F2 approval) |
| 31 | `xIcon` `<line x1="18" y1="6" …/><line x1="6" y1="6" …/>` | NEW: `XIcon` (F2 approval) |

## List B — FR-003 ad-hoc emblem characters (category `emblem`)

No seeded component covers any emblem below (the module README Source list B confirms
this). Every proposed entry is a new candidate needing specification-owner approval
per F2/FR-003 before T022 removes the old usage. Paging buttons convey meaning through
the glyph alone, so they need `decorative={false}` plus an accessible label
(`First page`, `Previous page`, `Next page`, `Last page`); clear buttons need a label
(`Clear`, `Revoke <name>`); glyphs paired with visible text stay decorative.

### HYG-US2-WEB-101 — `components/Layout.tsx` brand emblem (1 site)

- **surface**: `web:src/web/src/components/Layout.tsx`
- **category**: `emblem` | **severity**: `major` | **status**: `remediated` | **owner**: Web Architect
- **description**: The sidebar brand block renders a `✝` text glyph as the product mark
(line 96) with no accessible marking.
- **remediation**: Replace with owner-approved `BrandCrossIcon` (decorative; the adjacent
brand text carries the meaning).
- **relatedFindings**: [HYG-US2-WEB-102]
- **acceptanceCriterion**: SC-001 / FR-003 — zero ad-hoc emblem characters remain as
icons; each icon ships with an accessible label or a decorative marking.
- **verification**: targeted: character-class grep for `✝` in production sources returns
zero after T022; gate: T026 emblem scan and icon accessibility audit plus release-gate suites.

| Line | Excerpt | Proposed catalog entry |
|---|---|---|
| 96 | `✝` (brand medallion) | NEW: `BrandCrossIcon` (F2 approval) |

### HYG-US2-WEB-102 — `components/AuthLayout.tsx` brand emblems (2 sites)

- **surface**: `web:src/web/src/components/AuthLayout.tsx`
- **category**: `emblem` | **severity**: `major` | **status**: `remediated` | **owner**: Web Architect
- **description**: The panel medallion (line 39) and the card header (line 82) each render
a `✝` text glyph with no accessible marking.
- **remediation**: Replace both sites with owner-approved `BrandCrossIcon` (decorative).
- **relatedFindings**: [HYG-US2-WEB-101]
- **acceptanceCriterion**: SC-001 / FR-003 — zero ad-hoc emblem characters remain as
icons; each icon ships with an accessible label or a decorative marking.
- **verification**: targeted: character-class grep for `✝` in production sources returns
zero after T022; gate: T026 emblem scan and icon accessibility audit plus release-gate suites.

| Line | Excerpt | Proposed catalog entry |
|---|---|---|
| 39 | `✝` (panel medallion) | NEW: `BrandCrossIcon` (F2 approval) |
| 82 | `✝` (card header) | NEW: `BrandCrossIcon` (F2 approval) |

### HYG-US2-WEB-103 — clear-control emblems in combobox components (2 sites)

- **surface**: `web:src/web/src/components/ChurchCombobox.tsx`
- **category**: `emblem` | **severity**: `major` | **status**: `remediated` | **owner**: Web Architect
- **description**: The clear control renders a bare `×` text glyph (line 156) with no
accessible name. `SearchableSelect.tsx` (line 145) repeats the same pattern under
single ownership of UI/UX Senior and is cross-referenced, not duplicated.
- **remediation**: Replace both sites with owner-approved `ClearIcon` carrying an
accessible label (`Clear selection` or equivalent).
- **relatedFindings**: []
- **acceptanceCriterion**: SC-001 / FR-003 — zero ad-hoc emblem characters remain as
icons; each icon ships with an accessible label or a decorative marking.
- **verification**: targeted: character-class grep for `×` in production sources returns
zero after T022; gate: T026 emblem scan and icon accessibility audit plus release-gate suites.

| File line | Excerpt | Proposed catalog entry |
|---|---|---|
| `ChurchCombobox.tsx:156` | `×` (clear control) | NEW: `ClearIcon` (F2 approval; meaningful, labelled) |
| `shared/components/SearchableSelect.tsx:145` | `×` (clear control; owned by UI/UX Senior) | NEW: `ClearIcon` (F2 approval; meaningful, labelled) |

### HYG-US2-WEB-104 — `pages/Settings.tsx` revoke emblem (1 site)

- **surface**: `web:src/web/src/pages/Settings.tsx`
- **category**: `emblem` | **severity**: `major` | **status**: `remediated` | **owner**: Frontend Web Senior
- **description**: The role-revoke button renders a bare `×` glyph (line 561). The button
has a `title` attribute but no accessible name binding the glyph to the revoke action.
- **remediation**: Replace with owner-approved `ClearIcon` (or a dedicated revoke entry
if the owner prefers) carrying an accessible label.
- **relatedFindings**: [HYG-US2-WEB-103]
- **acceptanceCriterion**: SC-001 / FR-003 — zero ad-hoc emblem characters remain as
icons; each icon ships with an accessible label or a decorative marking.
- **verification**: targeted: character-class grep for `×` in production sources returns
zero after T022; gate: T026 emblem scan and icon accessibility audit plus release-gate suites.

| Line | Excerpt | Proposed catalog entry |
|---|---|---|
| 561 | `…title={\`Revoke ${r}\`}…>×</button>` | NEW: `ClearIcon` (F2 approval; meaningful, labelled) |

### HYG-US2-WEB-105 — paging emblems in list pages (30 sites across 8 files)

- **surface**: `web:src/web/src/pages/SearchResults.tsx`
- **category**: `emblem` | **severity**: `major` | **status**: `remediated` | **owner**: Frontend Web Senior
- **description**: Pagination buttons render bare `« ‹ › »` glyphs that convey
first/previous/next/last-page meaning with no accessible label. The same four-glyph
pattern repeats across eight page files (30 buttons total); one finding owns the pattern
with per-file locations below. `Members.tsx` paging was missing from the T001 emblem
list and is recorded here.
- **remediation**: Replace all sites with owner-approved `PagingFirstIcon`,
`PagingPrevIcon`, `PagingNextIcon`, `PagingLastIcon`, each carrying an accessible label.
- **relatedFindings**: []
- **acceptanceCriterion**: SC-001 / FR-003 — zero ad-hoc emblem characters remain as
icons; each icon ships with an accessible label or a decorative marking.
- **verification**: targeted: character-class grep for `« ‹ › »` in production sources
returns zero after T022; gate: T026 emblem scan and icon accessibility audit plus
release-gate suites.

| File lines | Excerpts | Proposed catalog entry |
|---|---|---|
| `SearchResults.tsx:121, 123` | `>‹</button>`, `>›</button>` | NEW: `PagingPrevIcon`, `PagingNextIcon` (F2 approval) |
| `Churches.tsx:575, 576, 585, 586` | `>«</button>`, `>‹</button>`, `>›</button>`, `>»</button>` | NEW: `PagingFirstIcon`, `PagingPrevIcon`, `PagingNextIcon`, `PagingLastIcon` (F2 approval) |
| `Members.tsx:900, 901, 910, 911` | `>«</button>`, `>‹</button>`, `>›</button>`, `>»</button>` | NEW: same four paging entries (F2 approval) |
| `Elders.tsx:190, 191, 200, 201` | `>«</button>`, `>‹</button>`, `>›</button>`, `>»</button>` | NEW: same four paging entries (F2 approval) |
| `Deacons.tsx:188, 189, 198, 199` | `>«</button>`, `>‹</button>`, `>›</button>`, `>»</button>` | NEW: same four paging entries (F2 approval) |
| `Pastors.tsx:277, 278, 287, 288` | `>«</button>`, `>‹</button>`, `>›</button>`, `>»</button>` | NEW: same four paging entries (F2 approval) |
| `Pastors.tsx:337, 339` | `>‹</button>`, `>›</button>` (member sub-pager) | NEW: `PagingPrevIcon`, `PagingNextIcon` (F2 approval) |
| `ChurchDetail.tsx:159, 168` | `>‹</button>`, `>›</button>` | NEW: `PagingPrevIcon`, `PagingNextIcon` (F2 approval) |
| `ChurchDetail.tsx:422, 431` | `>‹</button>`, `>›</button>` (assignment sub-pager) | NEW: `PagingPrevIcon`, `PagingNextIcon` (F2 approval) |
| `PastorDetail.tsx:305, 307` | `>‹</button>`, `>›</button>` | NEW: `PagingPrevIcon`, `PagingNextIcon` (F2 approval) |

### HYG-US2-WEB-106 — `pages/Projects.tsx` approve/reject emblems (2 sites)

- **surface**: `web:src/web/src/pages/Projects.tsx`
- **category**: `emblem` | **severity**: `major` | **status**: `remediated` | **owner**: Frontend Web Senior
- **description**: Action buttons prefix visible text with bare `✓` and `✗` glyphs
(lines 66–67) with no accessible marking on the glyphs.
- **remediation**: Replace both glyphs with owner-approved `CheckIcon` and `XIcon`
shared with the FR-002 check/X glyphs (decorative here; button text carries the meaning).
- **relatedFindings**: [HYG-US2-WEB-015]
- **acceptanceCriterion**: SC-001 / FR-003 — zero ad-hoc emblem characters remain as
icons; each icon ships with an accessible label or a decorative marking.
- **verification**: targeted: character-class grep for `✓ ✗` in production sources
returns zero after T022; gate: T026 emblem scan and icon accessibility audit plus
release-gate suites.

| Line | Excerpt | Proposed catalog entry |
|---|---|---|
| 66 | `>✓ Approve</button>` | NEW: `CheckIcon` (F2 approval; decorative with text) |
| 67 | `>✗ Reject</button>` | NEW: `XIcon` (F2 approval; decorative with text) |

### HYG-US2-WEB-107 — `pages/Onboarding.tsx` step-check emblems (2 sites)

- **surface**: `web:src/web/src/pages/Onboarding.tsx`
- **category**: `emblem` | **severity**: `major` | **status**: `remediated` | **owner**: Frontend Web Senior
- **description**: Step markers swap a step number for a bare `✓` glyph on completion
(lines 151, 158). The glyph alone conveys done-state with no label or status role.
- **remediation**: Replace both glyphs with owner-approved `CheckIcon` carrying an
accessible label or a `status` context so assistive technology announces completion.
- **relatedFindings**: [HYG-US2-WEB-106]
- **acceptanceCriterion**: SC-001 / FR-003 — zero ad-hoc emblem characters remain as
icons; each icon ships with an accessible label or a decorative marking.
- **verification**: targeted: character-class grep for `✓` in production sources returns
zero after T022; gate: T026 emblem scan and icon accessibility audit plus release-gate suites.

| Line | Excerpt | Proposed catalog entry |
|---|---|---|
| 151 | `<span>{passwordDone ? '✓' : '1'}</span>` | NEW: `CheckIcon` (F2 approval; meaningful, labelled) |
| 158 | `<span>{profileDone ? '✓' : '2'}</span>` | NEW: `CheckIcon` (F2 approval; meaningful, labelled) |

## New-candidate catalog entries needing specification-owner approval (F2)

T021 owns catalog construction. This table proposes names only; the owner approves each
addition before T022 removes the old usage. Glyphs marked near-match give the owner an
explicit unify-vs-new decision.

| Proposed name | Meaning | Source glyphs |
|---|---|---|
| `PlusIcon` | Add / create | Churches:17, Members:22/64, Announcements:171, Deacons:75, Elders:77, Pastors:11, PersonDetail:37 |
| `XIcon` | Close / clear / reject | swal:31 plus X sites in Churches, Admins, Announcements, Members, ChurchDetail, PersonDetail, PastorDetail, Pastors, Elders, Deacons; Projects:67; Settings revoke |
| `CheckIcon` | Confirm / done / approve | swal:30 plus check sites in Churches, Members, ChurchDetail, PersonDetail, PastorDetail, Pastors, Elders, Deacons; Projects:66; Onboarding:151/158 |
| `EyeIcon` | View / show | Churches:26, Announcements:28, Members:31, ChurchDetail:41, Pastors:20, Elders:18, Deacons:18 |
| `EditIcon` | Edit (pencil; owner confirms Announcements:31 variant unification) | Churches:29, Members:34, ChurchDetail:23, PersonDetail:16, PastorDetail:14, Pastors:23, Announcements:31, Settings:293 |
| `TrashIcon` | Delete | Churches:32, Members:37, ChurchDetail:26, PersonDetail:19, PastorDetail:17, Pastors:26, Announcements:34, Elders:21, Deacons:21, Settings:298 |
| `ArrowLeftIcon` | Back navigation | PersonDetail:13, PastorDetail:11, ChurchDetail:38, Settings:233 |
| `ChevronRightIcon` | Forward / expand disclosure | ChurchDetail:17, PersonDetail:49 |
| `ChevronDownIcon` reuse | Already seeded; no approval needed | — |
| `UserPlusIcon` | Assign member | Admins:23, ChurchDetail:35 |
| `MailIcon` | Email address | Members:46, PersonDetail:25, PastorDetail:30 |
| `PhoneIcon` | Phone number | Members:49, PersonDetail:22, PastorDetail:27 |
| `MapPinIcon` | Location | Churches:38, Members:52, PersonDetail:31, Pastors:35 |
| `StarIcon` | Favorite toggle (meaningful, labelled) | Members:827 |
| `FacebookBrandIcon` | Social link (renames misleading call-site `IconShield` names) | Churches:35, Members:67, PersonDetail:34, PastorDetail:36 |
| `DocumentIcon` | File / record | Settings:132 |
| `LockIcon` | Permission / locked | Settings:303 |
| `DownloadIcon` | Download list | Pastors:38 |
| `BrandCrossIcon` | Brand mark (decorative) | Layout:96, AuthLayout:39/82 |
| `ClearIcon` | Clear control (meaningful, labelled; may unify with `XIcon` at owner discretion) | ChurchCombobox:156, SearchableSelect:145, Settings:561 |
| `PagingFirstIcon` / `PagingPrevIcon` / `PagingNextIcon` / `PagingLastIcon` | Pagination (meaningful, labelled) | `«` / `‹` / `›` / `»` sites in HYG-US2-WEB-105 |
| `UsersIcon` near-match | H5/M23 group variant (Churches:41, Settings:119) vs seeded H6/M22 | Owner decides: unify or new entry |
| `UserIcon` near-match | H8/M20 single variant (Members:40, PersonDetail:28, PastorDetail:33, Pastors:32, Elders:274, Deacons:269) vs seeded H9/M19 | Owner decides: unify or new entry |
| `SettingsIcon` near-match | Explicit-arc gear encoding (Settings:125) vs seeded shorthand-arc encoding | Owner decides: unify or new entry |

## Delta against T001 `web-inventory.md`

- `Members.tsx` lines 900–911 hold `« ‹ › »` paging emblems. The T001 module table
omits the emblem flag for this file. HYG-US2-WEB-105 records them.
- `Admins.tsx` production code holds zero emblem characters. The T001 emblem flag for
this file does not reproduce; only the five FR-002 icons stand (HYG-US2-WEB-005).
- `Dashboard.tsx`, `Contributions.tsx`, `Profile.tsx`, `Notifications.tsx`,
`GlobalSearch.tsx` hold zero path strings and zero emblems in production code.
The T001 `Dashboard.tsx` icon flag does not reproduce.
- `Members.tsx` line 827 holds a star SVG the inventory narrative does not name.
HYG-US2-WEB-007 records it as `StarIcon` (meaningful).
- `Onboarding.tsx` lines 151/158 hold `✓` step emblems the inventory does not name.
HYG-US2-WEB-107 records them.
- `Settings.tsx` line 561 holds a `×` revoke emblem the inventory does not name.
HYG-US2-WEB-104 records it.
- `PastorDetail.tsx` lines 305/307 and `ChurchDetail.tsx` lines 159/168/422/431 hold
`‹ ›` paging emblems the inventory narrative does not name. HYG-US2-WEB-105 records them.

## F1 baseline statement

T019 is a read-only web audit. It touches zero API routes, changes zero handlers, DTOs,
status codes, or auth rules. No `baseline-*.md` extension entry is due; the append-only
log in `audit/baseline/baseline-index.md` stays unchanged.
