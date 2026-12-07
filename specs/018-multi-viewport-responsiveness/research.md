# Research: Multi-Viewport Responsiveness

**Feature**: `018-multi-viewport-responsiveness` | **Date**: 2026-12-07

**Governance**: Hirekaan Micheal Hemen is sole human decision-maker. This file uses ASD-STE100.

## Decision Log

### D-01: Breakpoint implementation stays CSS-first with Tailwind v4 defaults plus tier tokens

- **Decision**: Keep Tailwind v4 CSS-first setup. Keep default screens (`sm` 640, `md` 768, `lg` 1024, `xl` 1280, `2xl` 1536). Add tier tokens for spec boundaries 375, 600, 1440, 1920, 2560, and 3840 through `@theme` and `@utility` in `src/web/src/styles/`.
- **Rationale**: The repo has no `tailwind.config.*`. Tokens live in `theme.css` and `utilities.css`. CSS-first is the established pattern. Spec boundaries describe test tiers, not a new breakpoint engine.
- **Alternatives considered**: New config file with custom screens; JS-driven breakpoints for all tiers. Rejected because a new config breaks the v4 pattern and JS listeners already cause split behavior at 768 px.

### D-02: Wide tables use stacked cards below 600 px

- **Decision**: Stacked cards are the default phone pattern. Each row becomes a vertical card. Each label matches its column header. Page keeps zero horizontal overflow.
- **Rationale**: Clarification session chose Option A. Existing code swaps table to cards at 768 px through JS hooks in `Members.tsx` and `Admins.tsx`. The plan moves the trigger to the 600 px phone tier and keeps header-to-label mapping testable.
- **Alternatives considered**: Contained scroll region; column priority. Rejected as defaults. They stay available only where the plan names a named exception.

### D-03: Phones use a bottom bar for primary navigation

- **Decision**: Add a bottom bar below 600 px. The bar shows primary destinations. A compact menu holds the rest. Keep the existing sidebar for `lg` and above. Keep tab order continuity across tiers.
- **Rationale**: Clarification session chose Option B. Current shell uses a fixed sidebar hidden below `lg` plus a hamburger. A bottom bar keeps primary actions in thumb reach on phones.
- **Alternatives considered**: Drawer only; top bar plus drawer. Rejected as phone defaults. The drawer stays for tablets where suitable.

### D-04: Long text wraps first, discloses only on failure

- **Decision**: Containers wrap long strings to multiple lines first. Ellipsis with tooltip or expansion applies only when space still fails. No container uses a fixed height that clips translated text.
- **Rationale**: Clarification session chose Option A. This rule protects 40% text expansion and 200% zoom with the least hidden content.
- **Alternatives considered**: Truncate first; shrink type first. Rejected because they hide critical labels too early.

### D-05: Large and TV content caps at 1280 px with 5% safe-area margin

- **Decision**: Center content with max width 1280 px on large and TV tiers. Keep all critical controls outside a 5% margin on each edge. Scale type for viewing distance with high-contrast focus.
- **Rationale**: Clarification session chose 1280 px cap and 5% margin. The cap keeps line length readable to 4K and ultrawide. The margin covers TV overscan.
- **Alternatives considered**: 1120 px and 1440 px caps; 3% and 48 px margins. Rejected because 1120 wastes space, 1440 stretches lines, and fixed pixels do not scale to 4K.

### D-06: Mobile app scope stays limited to safe-area, keyboard, touch, and tokens

- **Decision**: Mobile work adds SafeArea support, keyboard-safe screens, 44 px touch targets, and token use in `RegistrationScreen.tsx`. No new navigator. No new route. No shared token package in this feature.
- **Rationale**: Audit shows `SafeAreaProvider` installed but unused, no keyboard handling, touch sizes below 44, and token divergence between mobile and web. Navigation itself is absent beyond a placeholder, which is out of scope per spec. Token unification across platforms needs a separate design-token feature.
- **Alternatives considered**: Full mobile navigation build; shared token package now. Rejected because both exceed presentation-only scope and risk API and routing changes.

### D-07: Verification extends the existing viewport matrix and harness

- **Decision**: Extend `e2e/helpers/viewport-matrix.ts` (currently 1920, 768, 375) with 320, 1280 to 1440, and 3840 spot checks. Add overflow, containment, focus, contrast, and keyboard assertions to the Playwright suites. Keep tests in `src/web/e2e` in TypeScript.
- **Rationale**: The harness and matrix already exist. Extension is cheaper and safer than a new harness. It satisfies FR-020 and FR-022 without hook rewrites.
- **Alternatives considered**: New separate responsive suite outside `e2e`. Rejected because it splits evidence and breaks convention.

## Audit Evidence (all four audits complete)

- **Routes and shell**: `src/web/src/App.tsx` holds all routes. `Layout.tsx` holds sidebar, header, and main. `AuthLayout.tsx` holds auth grid. No drawer component exists. Modals use `mf-dialog` and `ConfirmDialog` patterns.
- **Breakpoints today**: Tailwind v4 CSS-first. No config file. Tokens in `theme.css` and `utilities.css`. Defaults `sm/md/lg/xl/2xl` in use. JS hooks at 768 px in `Members.tsx` and `Admins.tsx`. Viewport matrix covers 1920, 768, 375.
- **Tables and dialogs**: `DataTable.tsx` generic plus inline tables per page. `ConfirmDialog.tsx` is canonical modal with focus trap and Escape. `mf-dialog` sizes are `dialog-narrow` 420 px and `dialog-wide` 800 px. Icon catalog is clean with zero raw emoji in `src`.
- **E2E harness**: Canonical `playwright.config.ts` with 6 projects. Helpers cover overflow, clipping, focus, contrast, and locales. CI gate runs `test:e2e:ci` on four browsers. UI polish specs run manually per AGENTS.md.
- **Mobile**: Navigation placeholder only. Safe-area unused. No keyboard handling. Touch sizes below 44. Token divergence from web. Scope stays limited per D-06.
