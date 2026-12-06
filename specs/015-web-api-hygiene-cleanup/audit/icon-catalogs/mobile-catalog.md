# Mobile Icon Catalog (T021)

**Feature**: `015-web-api-hygiene-cleanup` | **Task**: T021 | **Date**: 2026-12-06
**Source**: `audit/findings-us2-mobile.md` (T020). Zero FR-002 occurrences.
Zero FR-003 occurrences. Five informational reuse sites.
**Style**: ASD-STE100. Active voice. One term names one thing.

## Coverage rule

The T020 audit found no raw path strings and no ad-hoc emblems in `src/mobile/src/`.
The five sites below form an informational adoption map, not findings.
Each site maps to exactly one entry. List A holds FR-002 entries.
List B holds FR-003 entries. The two lists never mix.

## Gate note

T023 MUST NOT consume any entry marked PENDING-SPECIFICATION-OWNER-APPROVAL.
All five entries below are APPROVED reuse of existing scaffold components in
`src/mobile/src/components/icons/`. New-candidate count is zero.
No specification-owner approval is needed for this catalog.
T023 adds vector data without changing names or props.

## Blocked-on-remediation-spec note

All five sites sit inside `RegistrationScreen.tsx`. That file does not compile
(see `findings-us2-mobile.md` bounding notes). T023 performs no call-site work
in that file until the separate remediation spec restores compilation.

## List A — FR-002 raw path replacements

Approved reuse entries (2 entries, 2 sites).

| Name | Meaning | Decorative | Accessible label rule | Approved sites |
|---|---|---|---|---|
| `ChurchIcon` | Identifies a church option in the church list | false | Default label `Church`; default test ID `icon-church` | `RegistrationScreen.tsx:133` (church option) |
| `CheckIcon` | Marks a confirmed or selected state | false | Default label `Confirmed`; default test ID `icon-check` | `RegistrationScreen.tsx:126-130` (selected church state) |

## List B — FR-003 emblem replacements

Approved reuse entries (3 entries, 3 sites).

| Name | Meaning | Decorative | Accessible label rule | Approved sites |
|---|---|---|---|---|
| `UserIcon` | Marks the username field | false | Default label `Username`; default test ID `icon-user` | `RegistrationScreen.tsx:105-111` (username field) |
| `LockIcon` | Adorns the password field | true | No label; the field label carries the meaning; default test ID `icon-lock` | `RegistrationScreen.tsx:112-118` (password field, `secureTextEntry`) |
| `AlertIcon` | Signals an error message | false | Default label `Error`; default test ID `icon-alert` | `RegistrationScreen.tsx:96` (error message) |

## Approval ask

None. This catalog holds zero new-candidate names. The specification owner
approves nothing here.

## Counts

- Approved entries: 5. Sites covered: 5.
- Pending entries: 0.
- Total: 5 entries. Zero occurrences unmapped. Zero new candidates.
- Machine-readable catalog: `mobile-catalog.json`. It validates against `contracts/icon-catalog-entry.schema.json`.
