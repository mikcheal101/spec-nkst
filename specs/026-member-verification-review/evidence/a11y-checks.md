# T052 — WCAG 2.1 AA + 375 px evidence: verification review queue + dialogs

**Scope**: `src/web/src/pages/members/VerificationReviewQueue.tsx`,
`src/web/src/pages/members/VerificationReviewDialogs.tsx`
(styled via `src/web/src/shared/ui/primitives.ts` tokens on
`src/web/src/styles/theme.css`).
**Requirement**: FR-021 (queue interface meets WCAG 2.1 AA, 375 px, no clipped
controls, no horizontal overflow).
**Method**: static inspection of the two surfaces + computed contrast ratios
from theme tokens (relative-luminance formula). No live-browser run in this
check (review stack not seeded here); ratios below are exact, layout findings
are construction-based and marked for Playwright confirmation.
**Date**: 2026-12-15. **Personas**: UI/UX principal + QA senior.
**Decision-maker**: Hirekaan Micheal Hemen (disposition of the two FAIL items).

## 1. Roles / names (WCAG 1.3.1, 4.1.2)

| Surface / element | Role / name | Result |
|---|---|---|
| Queue section | `section aria-label="Verification review queue"`, `h1` heading | PASS |
| Filter bar | `role="toolbar" aria-label="Verification queue filters"`; each control has a wrapping `label` AND `aria-label` (State / From / To) | PASS |
| State filter | native `select`, `aria-label="State"`, `data-testid="queue-state-filter"` | PASS |
| Date filters | native `input type="date"`, `aria-label="From"` / `"To"` | PASS |
| Result list | `ul aria-label="Verification submissions"` | PASS |
| Totals | `p data-testid="queue-totals"` text ("Showing X of Y") | PASS |
| Pager | `nav aria-label="Verification queue pages"`, native Previous/Next `button`s with disabled states | PASS |
| Loading | `p role="status"` ("Loading review queue…") | PASS |
| Error | `div role="alert"` + Retry `button` | PASS |
| Empty | `p data-testid="queue-empty"` plain text | PASS |
| Approve / Reject dialogs | `role="dialog" aria-modal="true" aria-labelledby=<title>`; title is `h2` ("Approve {name}" / "Reject {name}") | PASS |
| Reason field | `label htmlFor="reject-reason"` + `textarea#reject-reason`; `aria-invalid` only when an error exists; `aria-describedby="<count> <error>"`; error is `p role="alert"`; character count `p` ("n / 500") | PASS |
| Server errors | `p role="alert"` (approve + reject) | PASS |
| Decision meta | `dl` with Version / Idempotency-key terms; New-key `button` | PASS |
| Dialog actions | native Cancel / Approve / Reject `button`s, `disabled={pending}`, pending labels ("Approving…", "Rejecting…") | PASS |

No `placeholder`-only labelling; every input has a real label. No custom
widget without a role.

## 2. Focus + keyboard (WCAG 2.1.1, 2.4.3, 2.4.7)

- All interactive elements are native (`button`, `select`, `input`, `textarea`):
  keyboard operable by construction. PASS.
- Dialog open moves focus to `[data-autofocus]` (reject reason field; approve
  Cancel). `Escape` closes; overlay click closes with inner `stopPropagation`.
  PASS for basic keyboard dismissal.
- Visible focus: global `buttonBase` carries
  `focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2`;
  inputs carry `focus:border-accent focus:ring-2`. PASS (2.4.7).
- Touch/target bonus (WCAG 2.2 §2.5.8, not required for 2.1): dialog buttons
  use `min-h-[44px] min-w-[44px]`. PASS.
- **GAP F1 — no focus trap**: `ReviewDialogShell` does not trap Tab inside the
  open modal; keyboard focus can leave the dialog to the background page while
  `aria-modal="true"` claims modality (expectation gap under 2.4.3 / dialog
  APG practice). FAIL (minor, needs trap or documented exception).
- **GAP F2 — no return-focus**: no restore of focus to the invoking control on
  close. FAIL (minor, one-line `useEffect` cleanup follow-up).

## 3. Contrast (WCAG 1.4.3, normal text ≥ 4.5; large/UI ≥ 3.0)

Computed from `theme.css` tokens (white surface `#ffffff` unless noted).
Buttons are `text-sm font-medium` (14 px) → normal-text bar 4.5 applies.

| Pair (fg on bg) | Where used | Ratio | Bar | Result |
|---|---|---|---|---|
| `ink` #0f172a on `surface` #ffffff | headings, body, labels | **17.85** | 4.5 | PASS |
| `ink-secondary` #475569 on `surface` | dialog description, secondary buttons, meta | **7.58** | 4.5 | PASS |
| `ink-muted` #64748b on `surface` | reason character count (12 px) | **4.76** | 4.5 | PASS |
| `ink-inverse` #ffffff on `accent` #0284c7 | primary Approve confirm, focus ring | **4.10** | 4.5 | **FAIL** — passes 3.0 large/UI only |
| `ink-inverse` on `accent-strong` #0369a1 (active) | primary active state | **5.93** | 4.5 | PASS |
| `ink-inverse` on `danger-solid` #ef4444 | Reject confirm (`buttonVariants.danger`) | **3.76** | 4.5 | **FAIL** — passes 3.0 large/UI only |
| `danger` #991b1b on `danger-surface` #fee2e2 | error alerts | **6.80** | 4.5 | PASS |
| `ink-secondary` on `surface-muted` #f1f5f9 | secondary button hover bg | **6.92** | 4.5 | PASS |
| status text on status surfaces (success/warning/info) | alert variants | 6.37–6.59 | 4.5 | PASS |

**Disposition needed (Hirekaan)**: C1 primary fill (4.10) and C2 danger fill
(3.76) sit below the 4.5 normal-text bar. Options: darken fills
(`accent-strong` already passes at 5.93), bold/large button text, or a recorded
exception. No code changed in this check; tokens are quoted verbatim above so
the fix is one token edit each.

## 4. Reflow / wrap / 375 px (WCAG 1.4.4, 1.4.10; FR-021 "no clipped controls, no horizontal overflow")

- Dialogs: outer `fixed inset-0 … overflow-y-auto p-4`, card
  `w-full max-w-[min(32rem,calc(100vw-2rem))] … p-6`. At 375 px the card caps at
  343 px, centred, with vertical scroll for tall content. Actions
  `flex flex-wrap justify-end gap-2`; meta rows `flex flex-wrap`; title/body/
  buttons carry `labelWrap`/`buttonWrap` (`whitespace-normal break-words`,
  `min-w-0 max-w-full`); idempotency key uses `break-all`. No fixed heights on
  text (padding + `min-h` only). **No clipped controls expected; no page-level
  horizontal overflow by construction.** PASS (pending live confirm).
- Queue: rows are plain `ul`/`li`/`span` (natural wrap, no fixed widths).
  Filter bar is a plain `div[role=toolbar]` of inline `label`s — inline content
  line-wraps, so no page overflow, but it has **no explicit `flex flex-wrap`**
  class, and native date inputs keep a large intrinsic minimum width, so at
  375 px the three controls stack awkwardly instead of reflowing cleanly.
  **Conditional PASS — recommend one hardening edit** (`flex flex-wrap gap-*`
  on the toolbar; decision-maker to schedule, not applied here).
- 40 %-expansion safety: wrap-first tokens (`labelWrap`, `buttonWrap`) are used
  on every dialog string; ellipsis token is second-stage only and unused here.
  PASS.
- 375 px confirmation still to run live:
  `page.setViewportSize({width: 375, height: 667})` on `/verification-review`
  + open each dialog → assert `document.documentElement.scrollWidth <= 375` and
  screenshot review. Not executed in this static pass.

## 5. Verdict

| Axis | Result |
|---|---|
| Roles / names / errors | PASS |
| Focus visibility, keyboard reachability | PASS |
| Focus trap + return-focus (F1, F2) | FAIL (minor, follow-up) |
| Contrast body/secondary/muted/alerts | PASS |
| Contrast primary button white-on-accent 4.10 (C1) | FAIL vs 4.5 normal-text bar |
| Contrast danger button white-on-danger-solid 3.76 (C2) | FAIL vs 4.5 normal-text bar |
| 375 px dialogs: fit, wrap, no clipping | PASS by construction, live confirm outstanding |
| 375 px queue incl. filter bar | CONDITIONAL PASS (toolbar wrap hardening recommended) |

**Overall: CONDITIONAL** — queue + dialogs meet WCAG 2.1 AA except C1/C2
contrast deficits and F1/F2 focus-management gaps, all recorded above for
Hirekaan's disposition. No code, task ledger, or commit touched by this check.
