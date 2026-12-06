# Contract: Design Tokens

**Feature**: `014-web-tailwind-migration`
**Status**: Phase 1 design contract
**Consumers**: all components under `src/web/src/`

These are the only sanctioned visual values. Values were extracted from the supplied
references (`reference/001.jpeg`, `003.jpeg`) and rounded to a canonical design set. The
implementation must validate the final rendered result against the references at 1920,
768, and 375 in the design review (SC-012); token values may be refined, but the token
names and semantic roles are stable.

## 1. Colour tokens

| Token | Value | Role | Notes |
|---|---|---|---|
| `--color-nav` | `#072b47` | Navigation surface | Sampled deep navy from `001.jpeg` |
| `--color-nav-hover` | `#0e3a5c` | Nav item hover | Subtle lift on navy |
| `--color-nav-text` | `#c9d6e3` | Nav item label | Must meet 4.5:1 on `--color-nav` |
| `--color-nav-muted` | `#8199b0` | Nav group labels | Decorative/meta only |
| `--color-accent` | `#0fb2d3` | Primary action, active nav | Sampled cyan from `001.jpeg` |
| `--color-accent-hover` | `#0c9cbb` | Primary hover | Darker, same hue |
| `--color-accent-strong` | `#0b8aa6` | Pressed/active | |
| `--color-on-accent` | `#04222e` | Text on cyan | Dark text meets contrast on cyan |
| `--color-page` | `#f3f6fb` | App content background | Sampled from `001.jpeg` |
| `--color-surface` | `#ffffff` | Cards, dialogs, tables | |
| `--color-surface-muted` | `#f7f9fc` | Table header, inert rows | |
| `--color-border` | `#e3e8ef` | Default borders | 1px hairlines |
| `--color-border-strong` | `#cbd5e1` | Inputs, emphasis | |
| `--color-text` | `#1a1f2b` | Primary text | |
| `--color-text-secondary` | `#4a5568` | Supporting copy | |
| `--color-text-muted` | `#6b7a90` | Meta, hints | |
| `--color-text-inverse` | `#ffffff` | Text on dark surfaces | |
| `--color-success` | `#166534` | Success text | |
| `--color-success-surface` | `#e6fcef` | Success badge | Sampled from `001.jpeg` |
| `--color-warning` | `#92400e` | Warning text | |
| `--color-warning-surface` | `#fef3c7` | Pending badge | |
| `--color-danger` | `#991b1b` | Error text | |
| `--color-danger-surface` | `#fee2e2` | Error alert/badge | |
| `--color-info` | `#075985` | Informational text | |
| `--color-info-surface` | `#e0f2fe` | Info badge | |
| `--color-focus-ring` | `var(--color-accent)` | Focus indicator | 3px ring, 2px offset |

**Auth brand panel** (from `003.jpeg`): gradient `#145078` → `#2190bb`. Use the tokens
`--color-brand-panel-from` / `--color-brand-panel-to`.

**Not adopted**: the cream page background seen in `002.jpeg` is a mobile-app composition
detail. The web app uses the cool neutral system from `001.jpeg` and `003.jpeg` so the
shell, tables, and dialogs share one surface system. `002.jpeg` informs the composition of
narrow-viewport layouts, the navy/cyan pairing, and the prominence of primary actions.

## 2. Typography

| Token | Value |
|---|---|
| `--font-sans` | `'Segoe UI', Roboto, Oxygen, Ubuntu, Cantarell, sans-serif` (unchanged) |
| `--text-xs` / `--text-sm` / `--text-base` / `--text-lg` / `--text-xl` / `--text-2xl` / `--text-3xl` | `0.75 / 0.875 / 1 / 1.125 / 1.25 / 1.5 / 1.875rem` |
| `--leading-tight` / `--leading-normal` | `1.25 / 1.5` |
| Weights | `400 / 500 / 600 / 700` |

Rules: page title uses `text-2xl`/semibold; card title `text-base`/semibold; KPI value
`text-3xl`/bold with tabular numerals; body `text-sm` or `text-base`; meta `text-xs`.
No new font files or font origins (CSP unchanged).

## 3. Space, radius, elevation, motion

| Group | Tokens |
|---|---|
| Spacing | 4px base: `space-1..16` (4, 8, 12, 16, 20, 24, 32, 40, 48, 64) |
| Radius | `--radius-sm: 6px`, `--radius-md: 8px`, `--radius-card: 12px`, `--radius-lg: 16px`, `--radius-pill: 9999px` |
| Elevation | `--shadow-card: 0 1px 3px rgba(16,24,40,.08)`, `--shadow-raised: 0 4px 12px rgba(16,24,40,.10)`, `--shadow-overlay: 0 20px 40px rgba(16,24,40,.18)` |
| Motion | `--duration-fast: 120ms`, `--duration-base: 180ms`, `--ease-standard: cubic-bezier(.2,.8,.2,1)`; all transitions disabled under `prefers-reduced-motion: reduce` |

## 4. Usage rules

1. **Semantic only.** Markup uses semantic utilities (`bg-surface`, `text-muted`,
   `border-default`) or the token variables; raw hex values in components are prohibited
   except inside `src/styles/theme.css`.
2. **One primary action per screen.** `--color-accent` is reserved for the primary action
   and the active navigation item. Everything else is neutral or semantic status.
3. **Cards.** `bg-surface` + `border` + `rounded-card` + `shadow-card` + `p-6` (desktop) /
   `p-4` (mobile). No nested card-on-card.
4. **Badges.** Semantic surface + semantic text + text label. Never color alone (FR-018).
5. **Focus.** Base layer sets a visible ring on `:focus-visible` for all interactive
   elements. Components may not suppress it.
6. **Inline style policy.** Allowed only for runtime-computed values (measured width,
   progress percentage, skeleton geometry, dynamic grid template) and third-party props
   (`toastOptions.style`, SweetAlert options). Static declarations are utilities.
7. **Third-party overlays.** SweetAlert2 and react-hot-toast are themed through their
   documented options using these tokens; no global `!important` overrides.
8. **CSP.** No new style origin, no external stylesheet, no runtime-injected `<style>` in
   production. `style-src 'self' 'unsafe-inline'` stays as-is.

## 5. Conformance checks

- `contracts/test-hooks.md` selectors remain intact.
- A review diff must show zero literal colour values outside `src/styles/theme.css`
  (excluding documented third-party props).
- Axe contrast checks must pass on every critical journey.
- Design review compares rendered surfaces against the three references (SC-012).
