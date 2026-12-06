# US5 — Settings, profile, and governance — Test Evidence

**Date**: 2026-12-05
**Commands**:

```bash
npx vitest run src/pages/Settings src/pages/Profile src/components/CredentialReveal.test.tsx src/components/SecurityGate.test.tsx
npx playwright test e2e/super-admin-governance.spec.ts e2e/profile-hydration-persistence.spec.ts --project=chromium
```

**Unit/component result**: **14 files / 145 tests passed**, 0 failed, 0 skipped.
**Playwright result**: `super-admin-governance` **3/3**, `profile-hydration-persistence` **1/1**.

**Surfaces covered**: settings tabs (roles, users, config, audit), role permission toggle, user
governance actions, profile personal/security tabs, credential reveal, security gate.

## Phase 7 fixes recorded by this evidence

- Settings tab state was concatenating `settings-tab` and `is-active` with no space, and the
  active surface depended on the deleted `App.css`. Tabs now use a shared `tabClass` helper
  with a visible cyan-tinted active state while keeping the hook classes.
- Permission toggles depended on the deleted `.perm-cell-toggle[data-checked]` rules; the
  checked state now renders with utilities (track translation + action colour) and the native
  checkbox is `sr-only` with an accessible name.
- User status and audit outcome badges depended on deleted `is-active`/`badge-*` rules; they
  now render semantic Tailwind colours while keeping their hook classes.
- Settings/Profile form fields gained `htmlFor`/`id` associations (axe label rule) and
  Settings selects gained accessible names.
- Profile's two module-level static inline style objects were converted to utilities.
- `CredentialReveal` state tests now explicitly cover concealed-by-default, dismissal
  persistence when the parent keeps it open, and fresh-offer reveal only.
- `profile-hydration-persistence` was updated to a security-state-bearing token and now mocks
  the layout's counters request so the global 401 path cannot unmount the form.

## Visual capture (T077)

`evidence/after/us5/` contains `/settings` and `/profile` at 1920/768/375 (6 PNGs) captured from
the production Docker build. The settings screenshot shows the styled active tab and the
explicit no-permission state for the seeded `SUPER_ADMIN` role; no new visual correction was
required beyond the state fixes above.
