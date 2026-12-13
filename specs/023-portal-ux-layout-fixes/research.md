# Research: Portal UX and Layout Fixes

**Feature**: `023-portal-ux-layout-fixes`
**Date**: 2026-12-13
**Language rule**: ASD-STE100. Short sentences. One instruction in each sentence.

## R-001: Post-password banner button

- **Decision**: Build a small banner action component. The button clears stale session tokens first. The button then navigates to `/login`. The button handles empty token state safely. Double activation causes no error. The contract test for this behavior lives in `src/web/e2e/`.
- **Rationale**: An explicit user action avoids silent redirect loops. Token clearing before navigation removes stale credentials. Safe empty-state handling covers edge cases.
- **Alternatives considered**: Auto-redirect without a button. Rejected. The user needs time to read the message. Screen reader users need a clear action. Silent redirects hide security events.

## R-002: Onboarding stepper component

- **Decision**: Build a new `OnboardingStepper` presentational component. The component takes a steps array (id, label, state). The component renders a horizontal bar plus step indicators. States are completed, active, and pending. The component uses `aria-current="step"` and announces step count. Icons use approved primitives only. The steps array supports future steps without component change.
- **Rationale**: A data-driven array meets the two-steps-now plus extensible rule. Native ARIA covers screen reader needs. No new dependency enters the supply chain.
- **Alternatives considered**: Third-party stepper library. Rejected. New dependencies add SCA review cost. Custom needs are small.

## R-003: Dashboard fallback copy and card style

- **Decision**: Add one shared fallback copy constant ("Unable to load" plus guidance). Add one small fallback widget component. Widgets use the shared component in failed state. Full diagnostics go to structured telemetry only. Card style uses existing `cardBase`, `shadow-card`, and badge tokens. New badge contrast passes WCAG 2.1 AA.
- **Rationale**: One constant keeps copy exact for contract tests. One component keeps style uniform. Telemetry keeps engineers informed without user confusion.
- **Alternatives considered**: Per-widget fallback strings. Rejected. Copy drifts across widgets. Tests cannot assert one exact string.

## R-004: Profile and tier alignment

- **Decision**: Both sides verify per test evidence first. The backend aligns route and authorization checks. The frontend aligns profile and tier hooks. Client changes stay in `memberTierApi.ts` and tier hooks. `api.ts` stays read-only without proving test evidence. True denial renders a dedicated "Access denied" panel. The panel has no Retry button and no data. Fail-closed codes stay exact.
- **Rationale**: Evidence decides the fix location. Backend wiring checks cover controller-to-service integration. The panel ends retry loops. Exact codes keep security regression tests stable.
- **Alternatives considered**: Auto-refetch on denial. Rejected. Refetch repeats the reported defect. Loops hide authorization events.

## R-005: Sidebar glow treatment

- **Decision**: Add one glow token to `theme.css` (accent-based text glow). Add one scoped rule in `base.css` for sidebar links only. Hover and active states use the glow plus luminance shift. No underline appears on hover. Global link rules stay unchanged.
- **Rationale**: Recon shows no glow token exists today. Elevation uses `shadow-*` tokens. A scoped rule avoids side effects on body links. Sidebar links already opt out of underlines in most states.
- **Alternatives considered**: Box-shadow glow on links. Rejected. The spec asks for text glow or luminance shift. Shadow boxes look heavy at nav density.

## R-006: Church detail border and table width

- **Decision**: Remove the thick container border rule from the workspace container. Keep `:focus-visible` outlines on controls only. Widen the "Sub-Church Administrators" card to the summary card content width. Wrap the table in a responsive scroll container for 375 px.
- **Rationale**: The border is decoration on a container, not a control. Focus indicators belong on controls per accessibility rules. Full-width table gives headers and pagination room. Scroll wrapper keeps small screens usable.
- **Alternatives considered**: Keep border but restyle it. Rejected. The spec requires removal, not restyle.

## R-007: File splits for Article VIII ceilings

- **Decision**: Split all over-ceiling files that this feature modifies before task completion. Recon confirms `ChurchDetail.tsx` (902 lines), `Layout.tsx` (294 lines), `Profile.tsx`, `Onboarding.tsx`, `AuthContext.tsx`, and `FirstLogin.tsx` breach ceilings. `Churches.tsx` (690 lines) also breaches the ceiling but stays a read-only reference. No worker modifies it. No split is planned for it. Splits follow layer separation: types and constants, pure logic and hooks, services, presentational components, styles. Each new file owns one responsibility. Update `vite.config.ts` per-file coverage gates when file names change.
- **Rationale**: Ceilings are non-negotiable. Splits isolate rendering, logic, and style faults. Coverage gates reference file names, so gates must follow renames.
- **Alternatives considered**: Formal ceiling exception by Hirekaan Micheal Hemen. Not recommended. Splits are feasible. Exceptions weaken the gate without need.

## Open items waiting on recon

- Workstream A file list: RECEIVED. FirstLogin.tsx, Onboarding.tsx, AuthContext.tsx, AuthLayout.tsx, useSecurityState.ts, FirstLogin tests. Plan structure updated.
- Workstream B file list: RECEIVED. Dashboard.tsx, Profile.tsx, tier hooks, memberTierApi, MemberTierController, MemberTierTransitionService, ProfileController, SecurityUtils. Plan structure updated.
- Exact border rule location for R-006: found during implementation.
