# Styling Migration Threat Model & Negative Evidence

**Feature**: `014-web-tailwind-migration`
**Scope**: presentation-only change. No server contract, data model, route, guard, or API
behavior changed. This note covers the security-relevant surfaces the migration touches.

## Assets and trust boundaries

| Asset | Boundary | Why it matters here |
|---|---|---|
| Access/refresh tokens in `localStorage` | Browser storage ↔ app | Styling changes must not add code paths that read, log, or exfiltrate tokens |
| Credentials shown by `CredentialReveal` | App state ↔ DOM | Reveal must stay concealed by default and explicit-action only |
| Authorization decisions | `SecurityGate` / `ProtectedRoute` / `PermissionRoute` | Visual conversion must not alter guard order or fail-open behavior |
| CSP / shipped stylesheet | Build ↔ browser | No new runtime style injection or CSP relaxation |
| Overlay stacking | Dialog / toast / mobile nav | A styling z-index bug could hide a confirmation or leak content behind an overlay |

## Threats and mitigations

| Threat | Mitigation | Evidence |
|---|---|---|
| Styling refactor weakens a guard or changes redirect order | Guard components were not re-sequenced; only their loading markup changed. Route diff shows no guard/path change. | `evidence/route-inventory.md`; `git diff HEAD -- src/web/src/App.tsx` |
| Credential stays revealed after the reveal surface closes | `CredentialReveal` keeps concealed-by-default state and explicit `aria-pressed`; state tests cover concealed-by-default, dismissal persistence, and fresh-offer-only reveal. | `src/web/src/components/CredentialReveal.test.tsx` |
| Overlay stacking hides a destructive confirmation | Shared z-index scale; toast/confirm above dialogs and mobile nav; dedicated overlay-stacking task. | `shared/components/ConfirmDialog.tsx`, `tasks.md` T067 |
| Mobile drawer leaves keyboard focus on an obscured control or cannot be dismissed | Menu control exposes `aria-expanded`/`aria-controls`; opening moves focus into the drawer; Escape closes and returns focus to the Menu control; activating a nav link also dismisses the drawer. | `components/Layout.tsx`, `e2e/helpers` usability pass (`evidence/usability.md`) |
| Low-contrast text hides a security warning | Token pairs chosen for AA; axe scan found and we fixed the one contrast failure. | `evidence/release-gate.md` §6 |
| Focus is lost or trapped incorrectly after a dialog/nav change | A 3 px accent focus indicator applies to `:focus-visible` and to programme/pointer focus (the pre-migration always-visible contract); focus trap and Escape/return behavior retained; keyboard tests preserved. | `styles/base.css`, `Layout.test.tsx`, `ConfirmDialog` tests, `tasks.md` T043 |
| CSP is relaxed to allow Tailwind | No CSP change. Build emits one hashed stylesheet; `style-src` is unchanged from `HEAD`. | `dist/index.html`; `evidence/release-gate.md` §3 |
| New runtime styling dependency or remote CSS fetch | Only `tailwindcss` + `@tailwindcss/vite` added; Bootstrap removed; all utilities are compiled at build time. | `package.json`, `evidence/release-gate.md` §3 |
| Token leakage through new inline styles | No token/value is written into a style attribute; inline styles are presentational literals or computed geometry. | `evidence/inline-style-inventory.md` |
| Synthetic tokens fabricated by test tooling reach production | Perf/axe/locale scripts live under `specs/.../evidence/tools/`, never imported by `src/`; they seed a token only in an isolated browser context. | `evidence/tools/*.mjs` |

## Negative evidence

- **Guard fail-closed behavior**: `SecurityGate` still redirects to `/login` when the security
  state is absent/malformed/gated; `ProtectedRoute` still redirects unauthenticated users and
  sends `mustChangePassword` users to `/first-login`.
- **Credential reveal**: concealed by default; reveal requires the explicit control; no
  auto-reveal on mount or navigation. Component tests assert concealed-by-default, persistence
  of dismissal, and that a fresh offer reveals only on explicit action.
- **CSP**: unchanged; no new `style-src` origin. `dist/index.html` links exactly one hashed
  stylesheet and contains no inline `<style>`; application code contains no
  `createElement('style')`, `insertRule`, or `styleSheet` call.
- **Mobile navigation**: opening hides no confirmation; Escape closes the drawer and restores
  focus to the Menu control; the drawer is dismissed on navigation.
- **Dependencies**: zero runtime styling dependencies beyond Tailwind; Bootstrap fingerprint
  is rejected by `styles/legacy-removal.test.ts`.
- **No new network calls**: dashboard keeps the same single counters request; the migration
  adds none.
- **Automated gates**: axe WCAG 2.1 AA across four browsers (28/28), keyboard-only pass,
  focus-indicator sweep over 87 controls, 200% zoom on five routes, and target-size sweep at
  375 px all pass (`evidence/usability.md`, `evidence/release-gate.md`).

## Residual risk

Low. The change is presentation-only and all guard/authorization logic is untouched. The main
residual risk is human visual regression, mitigated by the regenerated 48 baselines, 16
critical-journey baselines, and the four-browser E2E matrix (T083–T085). The human
usability walkthrough (SC-009/SC-014) is the only unexecuted gate and is recorded as an owner
action, not as passing evidence.
