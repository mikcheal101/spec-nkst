# Quickstart: Validate the Web UI Polish Remediation

**Feature**: `017-web-ui-polish-remediation` | **Scope**: `src/web/` only (visual/IA, no API/RBAC changes)

## Prerequisites

- Node.js 26 LTS active (`node -v` → 26.x; repo pins `26.14.0`).
- Install and typecheck from `src/web/`:
  - `npm ci`
  - `npm run build` (tsc + vite; must pass)
  - `npm run lint` (ESLint, zero warnings)
- E2E auth prep: `npm run prepare:e2e`.

## Validate (fast → full)

1. **Unit/component (touched surfaces)**:
   - `npm test -- src/pages/Profile*.test.tsx src/pages/Members*.test.tsx src/pages/Admins.test.tsx src/pages/ChurchDetail*.test.tsx src/shared/components/ConfirmDialog.test.tsx`
   - Expect: pass; touched-surface coverage ≥95% lines/statements.
2. **Button contrast spot check** (any page with a primary button, e.g. login, members, announcements dialog):
   - Confirm white label/icons on solid fill in default, hover, keyboard-focus, and disabled states; disabled stays legible (reduced opacity + not-allowed cursor).
3. **Profile check** (`/profile`, all bundled locales):
   - No raw keys (`profile.account.*`, `onboarding.fields.*`) visible; password tab shows the four fields in a 2-per-row grid ≥768px and 1-per-row below; resize 1920 → 768 → 375, no overflow.
4. **Church detail check** (`/churches/:id` with and without parent, empty and populated tables):
   - Parent name/code separated; tables full width; empty/loading states in-frame.
5. **Members/Admins check** (`/members`, `/admins`):
   - Calm rows, structured toolbar, matching rhythm; cards on <768px, table above; admin CTA opens the dedicated modal with subtitle + safe cancel.
6. **Full audit + release gate**:
   - `npm run test:e2e:ci` (CI browser gate: Chromium, Firefox, WebKit, Edge) — must exit 0.
   - Route walk (contracts [`screen-layout.md`](./contracts/screen-layout.md), [`verification.md`](./contracts/verification.md)): zero key leaks, zero contrast failures, zero concatenated pairs, zero overflow pages.
   - Data model reference: [`data-model.md`](./data-model.md); research rationale: [`research.md`](./research.md).

## Expected outcomes

- All six user stories' acceptance scenarios hold; SC-001–SC-007 satisfied.
- Playwright HTML + JUnit reports retained; failures block merge.
- Routes, workflows, API behavior, RBAC, and `data-testid` hooks unchanged (existing suites green).
