# Test-hook restoration after the Tailwind conversion

**Date**: 2026-12-05
**Trigger**: Targeted Playwright runs against the rebuilt production bundle failed because
several frozen selector hooks had been dropped during the conversion. The unit suite did not
catch this because it asserts roles/testids instead of these classes.

Restored as unstyled markers (no CSS rules remain for them; Tailwind utilities still provide
all appearance):

| Hook | Restored on |
|---|---|
| `page` | root container of `Admins`, `Announcements`, `Churches`, `Contributions`, `Deacons`, `Elders`, `Members`, `Notifications`, `PastorDetail`, `Pastors`, `Profile`, `Projects`, `SearchResults` |
| `page-header` | the header row of the 12 list pages (same elements as before) |
| `page-title` | the page `<h2>` of the 12 list pages |
| `global-search` | `GlobalSearch` root |
| `global-search-panel` | `GlobalSearch` suggestion panel |
| `stats-row` | `Dashboard` KPI grid |
| `sidebar`, `sidebar-brand`, `sidebar-brand-name`, `sidebar-nav`, `sidebar-footer`, `sidebar-item` | authenticated shell (`Layout`) |
| `st-grid` | `ChurchDetail` searchable/assignment tables (restored to a real `<table>` element) |
| `mf-field-error` | Create Church name/address validation messages |

Additional accessible-name fixes found by the same runs:

- `Members` row actions are icon-only; they now expose `aria-label` values (`View`, `Edit`,
  `Church admin`/`Make admin`, `Delete`) while keeping their `data-tooltip` hooks.

Accessibility/touch-target fixes:

- The sign-in submit button reaches the ≥40 px mobile touch target (`min-h-11`).
- `e2e/auth-ux.spec.ts` asserted the deleted maroon focus colour; it now asserts the accent
  token (`#0ea5e9`).

All frozen `data-testid` values and element ids were verified present before and after this
change; no selector was renamed.
