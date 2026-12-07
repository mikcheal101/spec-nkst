# UI Contract 1: Primary Button Surface

**Applies to**: every primary/blue CTA (forms, dialogs incl. `ConfirmDialog`, pagination in `Churches`/`Members`/`Pastors`/`Elders`/`Deacons`, `CredentialReveal`, `FirstLogin`, `Login`, `Admins` actions, `ChurchDetail` actions)

## Guarantees

1. Foreground text and icons render white (`#FFFFFF`, `text-on-accent`, icons `currentColor`) on solid brand fill (`bg-accent`) in default, hover (`bg-accent-hover`), and active/focus states.
2. Disabled state keeps the same solid fill + white foreground at reduced opacity with `not-allowed` cursor (never blue-on-blue, never outline-only).
3. Keyboard focus shows a visible focus indicator (`focus-visible:ring-2 ring-accent ring-offset-2` or equivalent) in all color modes including forced-colors.
4. Legacy `.btn-primary` class path resolves to the identical token (no divergent blues).

## Acceptance checks (per screen × state × viewport)

- [ ] Computed foreground/background contrast meets WCAG 2.1 AA for normal text in default, hover, focus, disabled states.
- [ ] Icon `color` computes to the foreground value (inherits, no hard-coded blue).
- [ ] Disabled button is `disabled` (or `aria-disabled`) AND label remains legible.
- [ ] `data-testid` and layout hooks unchanged (diff of hook inventory is empty).

## Non-goals

- No label copy changes, no API/workflow changes, no new variants.
