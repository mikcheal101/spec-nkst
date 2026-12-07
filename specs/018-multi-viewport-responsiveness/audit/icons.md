# Icon Catalog Baseline (T003)

Branch: `018-multi-viewport-responsiveness`.
Source directory: `src/web/src/components/icons/`.
Date: 2026-12-07.

## Catalog rules

Rules come from `src/web/src/components/icons/README.md`.
Each icon uses one name.
Each icon maps to one catalog entry.
Authors copy vector data verbatim.
Authors do not redraw vectors.
Decorative icons use `aria-hidden`.
Decorative icons need no label.
Meaningful icons set `decorative={false}` plus a label.
The type system rejects a meaningful icon without a label.
Additions need owner approval.

## Icon modules

The directory holds seven files.
Five files hold icon components.
One file holds the shared shell.
One file holds the export list.
One file holds the rules.

Module list:

- `IconBase.tsx`: shared SVG shell and `IconProps` type.
- `NavIcons.tsx`: 14 navigation icons.
- `FeatureIcons.tsx`: 6 feature-grid icons.
- `UiIcons.tsx`: 2 control icons.
- `PageIcons.tsx`: 18 page action and contact icons.
- `EmblemIcons.tsx`: 6 emblem-replacement icons plus `toastGlyphSvg` helper.
- `index.ts`: export list for all icons.
- `README.md`: rules and source lists.

## Icon inventory

`NavIcons.tsx` (14):

- `DashboardIcon`, `ChurchIcon`, `CrossIcon`, `UserIcon`.
- `HandshakeIcon`, `UsersIcon`, `ShieldIcon`, `ClipboardIcon`.
- `BanknoteIcon`, `MegaphoneIcon`, `BellIcon`, `SettingsIcon`.
- `LogoutIcon`, `SearchIcon`.

`FeatureIcons.tsx` (6):

- `FeatureMembersIcon`, `FeatureChurchesIcon`.
- `FeatureContributionsIcon`, `FeatureProjectsIcon`.
- `FeatureAnnouncementsIcon`, `FeatureAdminsIcon`.

`UiIcons.tsx` (2):

- `GlobeIcon`, `ChevronDownIcon`.

`PageIcons.tsx` (18):

- `PlusIcon`, `XIcon`, `CheckIcon`, `EyeIcon`.
- `EditIcon`, `TrashIcon`, `ArrowLeftIcon`, `ChevronRightIcon`.
- `UserPlusIcon`, `MailIcon`, `PhoneIcon`, `MapPinIcon`.
- `StarIcon`, `FacebookBrandIcon`, `DocumentIcon`, `LockIcon`.
- `DownloadIcon`, `SettingsIconVariant`.

`EmblemIcons.tsx` (6 components plus 1 helper):

- `BrandCrossIcon`, `ClearIcon`.
- `PagingFirstIcon`, `PagingPrevIcon`, `PagingNextIcon`, `PagingLastIcon`.
- `toastGlyphSvg` renders `check` and `clear` glyphs for non-React hosts.

Total: 46 icon components plus the shell and one string helper.
All components default to decorative.
Meaningful use requires a label.

## Raw Unicode emoji in `src/web/src`

Result: raw emoji exist.
The tree does not meet zero-emoji.
Production source holds 10 raw emoji props.
All 10 props sit in `src/web/src/pages/Profile.tsx`.
The local `InputWrap` helper takes `icon: string`.
It renders the string as visible text.
Sites:

- `👤` appears 3 times for name fields.
- `✉️` appears 1 time for email.
- `📞` appears 1 time for phone.
- `🔑` appears 1 time for username.
- `🔒` appears 3 times for password fields.
- `🛡️` appears 1 time for step-up password.

Test files also hold emoji text.
`Announcements.test.tsx` asserts `📅 Events` stays absent.
`Profile.password-grid.test.tsx` counts `🔒` and `🛡️`.
Tests do not ship to production.
Tests still show the emoji dependency.

## Raw SVG outside the icon modules

Result: production code holds zero raw SVG literals outside `components/icons/`.
`swal.ts` holds no raw vector data.
`swal.ts` calls `toastGlyphSvg` from `EmblemIcons.tsx`.
No page holds `<svg>`, `<path>`, `<circle>`, `<rect>`, `<polyline>`, or `iconPaths`.
No page holds raw `d` path strings.
One test stub holds raw SVG.
`src/web/src/shared/ui/primitives.test.tsx` defines a local `PrimaryButton`.
The stub holds one `<svg>` with one `<path d="M12 5v14">`.
The stub supports style tests only.
The stub does not ship to production.

## Raw emblem characters

Result: production code holds zero emblem icon characters.
No production file uses `✝`, `×`, `«`, `‹`, `›`, `»`, `✓`, or `✗` as an icon.
`fr.json` uses `«` and `»` as French quote marks.
The marks are punctuation, not icons.
`SecurityGate.tsx` uses `→` in a code comment.
The arrow is prose, not an icon.
`README.md` lists old emblem sites for history only.

## Verdict

The typed catalog holds 46 icons across 5 modules.
The shell and export list follow the rules.
Raw SVG risk is contained to the icon modules.
Raw emoji risk remains in `Profile.tsx`.
T047 needs a clean scan before merge.
`Profile.tsx` must replace 10 emoji props with typed icons.

## T047 Gate Result

Date: 2026-12-07.
Branch: `018-multi-viewport-responsiveness`.
Depends on: T049 (replaced 10 raw emoji `InputWrap` props in `Profile.tsx`).

### Emoji scan (production source)

Command (from repo root):

```bash
rg --pcre2 -n '[\x{1F300}-\x{1FAFF}\x{2600}-\x{26FF}\x{2700}-\x{27BF}\x{2B00}-\x{2BFF}]' src/web/src --glob '!src/web/src/components/icons/**' --glob '!**/*.test.*' --glob '!**/__snapshots__/**' --glob '!**/*.snap'
```

Result: zero matches.
Production source meets zero raw Unicode emoji.
A broader scan including arrows (`U+2190-U+21FF`) matches only two prose
comment arrows (`SecurityGate.tsx:8`, `AuthLayout.tsx:29`), not icons.

### Emoji scan (including tests)

Same pattern without the `!**/*.test.*` exclusion returns one match:

- `src/web/src/pages/Announcements.test.tsx:84`: `expect(screen.queryByText('📅 Events')).not.toBeInTheDocument()` — asserts the string stays absent; does not ship to production.
- `src/web/src/pages/Profile.password-grid.test.tsx` holds zero emoji (baseline `🔒`/`🛡️` counts are gone).

### `Profile.tsx` catalog use

- Imports `UserIcon, MailIcon, PhoneIcon, LockIcon, ShieldIcon` from `../components/icons` (line 13).
- `InputWrap` takes `icon: ReactNode` (line 18), no longer `icon: string`.
- 10 `InputWrap` sites use catalog icons: `UserIcon` x3, `MailIcon` x1, `PhoneIcon` x1, `LockIcon` x4, `ShieldIcon` x1.
- Zero raw emoji strings in `Profile.tsx`.

### Final checks (`src/web`)

- `npx tsc -b`: exit 0, pass.
- Local `node_modules/.bin/eslint src/pages/Profile.tsx src/pages/Profile.password-grid.test.tsx --max-warnings=0` (v9.39.5): exit 0, pass.
- Note: bare `npx eslint` from the repo root resolves ESLint 10.16.0 and crashes loading `react/display-name` (`contextOrFilename.getFilename is not a function`); pre-existing tool-version mismatch, not a `Profile.tsx` code issue.

### Verdict

PASS. T003 baseline is preserved above. Production `src/web/src` holds zero raw emoji and `Profile.tsx` uses only catalog icons.
