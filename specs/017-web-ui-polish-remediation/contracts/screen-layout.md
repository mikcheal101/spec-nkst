# UI Contract 2: Screen Layout & Information Architecture

**Applies to**: `/profile` (+password tab), `/churches/:id`, `/members`, `/admins`, and every remaining routed page (audit unit)

## Guarantees

1. **Profile**: no raw i18n keys visible in any bundled locale; account section contains profile-appropriate content only (no onboarding-only fields); password group contains exactly Current Password, New Password, Confirm New Password, Step-up confirmation with aligned lock/shield icons; grid is 2-per-row at ≥768px and 1-per-row below 768px with even gutters; validation errors do not collapse the grid.
2. **Church detail**: parent/identity metadata renders as distinct label-value units with flex/grid gap separation (name and code never concatenate); tables span full container width with balanced columns, aligned headers/cells, and same-frame empty/loading states.
3. **Members**: generous row padding; primary name typographically distinct from secondary metadata; structured filter/action toolbar; table on ≥768px, stacked cards below 768px; accessible touch targets.
4. **Admins**: members-standard spacing/hierarchy/toolbar/responsive behavior; CTA opens a dedicated modal dialog (title + subtitle + body stating what is created and who receives access + explicit cancel, focus-trapped, ESC/backdrop cancel safe).
5. **All pages**: separated label-value pairs; full-width tables where specified; breathable lists; zero horizontal overflow and zero clipped controls at 1920/768/375px and 200% zoom; semantic landmarks, heading hierarchy, and ARIA preserved.

## Acceptance checks (per screen × viewport × locale)

- [ ] No visible text matches raw-key pattern (dotted `section.key` strings) in any bundled locale.
- [ ] Label-value pairs have measurable gap separation (no concatenation) at all widths.
- [ ] Tables use full container width with aligned headers/cells; empty/loading states render in-frame.
- [ ] Zero horizontal page overflow; zero clipped controls; touch targets meet accessible sizes on mobile.
- [ ] Routes, workflows, API calls, RBAC behavior, and `data-testid` hooks unchanged.

## Non-goals

- No password rules, provisioning logic, search ranking, or pagination semantics change.

## Measurability Note

Qualitative terms above ("generous" padding, "balanced" columns, "breathable" lists, "calm" rows) are measured against the approved Playwright visual-snapshot baselines for the five remediated screens (see verification.md); any pixel-level deviation from an approved baseline fails the check until the baseline is explicitly re-approved.
