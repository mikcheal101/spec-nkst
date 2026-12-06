# Visual-Language Consistency Audit (SC-011 / U3)

**Date**: 2026-12-05
**Method**: element-by-element inspection of the converted source and the production build at
1920/768/375, mapped to `data-model.md` §3.
**Verdict**: **zero unjustified exceptions.** One intentional, recorded correction exists
(`--color-on-accent` is navy, not white, to meet AA contrast on cyan).

| Element | Canonical treatment | Implementation | Surfaces checked | Verdict |
|---|---|---|---|---|
| Navigation surface | Deep navy panel, icon + label, active item with cyan indicator and contrasting text | `bg-nav` (`#0B2545`), `text-nav-text`, active `bg-accent/15 text-white` + cyan bar, 240 px (`w-60`) | `Layout` sidebar desktop + mobile drawer | Consistent |
| Primary action | Solid cyan, contrast-compliant label, medium radius | `buttonVariants.primary` = `bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong`, `rounded-md` | Login, dialogs, page toolbars, settings | Consistent |
| Secondary action | Neutral surface + border, same height/radius | `buttonVariants.secondary` / `outline` with `border-line-strong bg-surface` | Cancel, filters, pagination | Consistent |
| Destructive action | Solid red for confirmation; soft red for badges | `bg-danger-solid` (`#EF4444`) in buttons; `bg-danger-surface text-danger` for badges | `ConfirmDialog`, delete actions | Consistent |
| Card surface | White, 1 px border, `radius-card`, `shadow-card`, consistent padding | `cardBase` = `rounded-card border border-line bg-surface shadow-card`; used in 23 files | Dashboard, lists, detail panels, dialogs, tables | Consistent |
| KPI card | Label above, large numeric value, optional context | `.stat-card` + `stat-card-label` + `stat-card-value`, label-above-value, 5 cards | `/dashboard` at 1920/768/375 | Consistent |
| Status badge | Pill, semantic surface + text, text label always present | `rounded-pill px-2.5 py-0.5 text-xs font-semibold` + one of success/warning/danger/neutral surfaces | Members, persons, churches, admins, projects, settings audit | Consistent (same class string reused) |
| Data table | Muted header, row separators, comfortable height, horizontal containment | `tableWrapper` / `tableBase` / `tableHead` / `tableBodyCell`; wrappers use `overflow-x-auto` | Members, churches, admins, settings, contributions | Consistent |
| Auth split panel | Gradient/pattern brand panel + credential card | `md:grid-cols-[45fr_55fr]`, `from-brand-panel-from to-brand-panel-to`, dot grid, white card | Login, forgot, reset, first-login, onboarding | Consistent |
| Top bar | Context selector, search, icon actions, account | Header uses `bg-surface border-b border-line`, global search, language/account affordances | `/dashboard` and all shell routes | Consistent |
| Field | Label above, visible border, inline error below, required marker | `fieldBase` / `labelBase` / `inputBase`; `aria-invalid` border/ring in `base.css` | All forms | Consistent |
| Focus ring | 3 px accent ring, 2 px offset, always visible | `focus-visible:ring-2 ring-accent ring-offset-2`; global `:focus-visible` in `base.css` | 24 files with interactive controls | Consistent |
| Typography | Inter/Plus Jakarta Sans; tabular numerals for money/counts | `--font-sans`; `tabular-nums` on KPI values and currency cells | Dashboard, contributions, tables | Consistent |
| Status color semantics | Green active/verified, amber pending/warning, sky info, red overdue/error | `success`, `warning`, `info`, `danger` token pairs | Badges, alerts, audit outcomes | Consistent |

## Deliberate correction (not an exception)

`--color-on-accent` is **`#0B2545`** (deep navy), not white. White on `#0EA5E9` is ~2.5:1 and
fails WCAG 2.1 AA for normal text; navy reaches ~7.3:1. This is the only place the implementation
departs from a literal reading of the reference, and it is recorded in `evidence/corrections.md`.

## Cross-surface duplication note

Badge and table treatments are expressed as repeated utility strings rather than a single
React component in a few list pages. The strings are identical, so the visual result is
consistent; the duplication is a maintainability observation, not a visual exception. The
shared `primitives.ts` variants are the canonical source and are used by shared components.
