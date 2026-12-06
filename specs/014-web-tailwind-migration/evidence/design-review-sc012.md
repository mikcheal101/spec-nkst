# SC-012 Two-Reviewer Design Review — T104

**Status**: EXECUTED 2026-12-05 — signed by Design (Hirekaan Micheal Hemen / HMH) and Frontend (Hirekaan Sewuese Saraphina / HSS). Verdict: Pass with 4 accepted deviations (F-01–F-04), 0 open findings.
**Gate**: `spec.md` SC-012 and the Review Protocol.
**Pass rule**: zero unresolved findings across every mandated element. Any deviation that
is accepted must also be recorded with rationale in `corrections.md` (FR-013).

## 1. Who reviews

Two different people, one per discipline:

| Reviewer | Discipline | Responsibility |
|---|---|---|
| Reviewer A | Design | Judges fidelity to `reference/001.jpeg`–`006.jpeg` (hierarchy, spacing, colour, type, component shape) |
| Reviewer B | Frontend | Confirms the rendered build actually matches the reviewed design in every state/viewport, and that deviations are technically justified |

Neither reviewer may be the author of the change for the other's signature. If only one
reviewer is available, do not mark T104 complete: record an owner-approved exception in
`.specify/memory/constitution.md` instead, and keep this gate open.

## 2. What to open

- References: `/Users/apple/code/nkst-sys/reference/001.jpeg` … `006.jpeg`
- Mandated element list: `data-model.md` §3 (11 elements)
- Current implementation captures: `evidence/after/*` (1920 / 768 / 375)
- Live build: `docker compose up -d` at repo root, then <http://127.0.0.1:3000>
  (credentials in `src/web/.env.e2e`; do not paste secrets into this file)
- Consistency baseline: `evidence/consistency-audit.md`
- Known intentional differences: `evidence/corrections.md`

## 3. Reference map

| Reference | Shows | Elements it governs |
|---|---|---|
| `001.jpeg` | Desktop dashboard | Navigation surface, top bar, KPI/summary cards, card surface, table treatment, primary action |
| `002.jpeg` | Mobile sign-in + member home | Auth panel (mobile), primary action, card surface, status/badge-free bottom nav |
| `003.jpeg` | Web admin sign-in | Auth split panel, field, primary action, card surface |
| `004.jpeg` | Membership directory | Navigation surface, data table, filter buttons (secondary), status badges, side detail drawer, primary action |
| `005.jpeg` | Mobile give / voting / sermon | Card surface, primary action, status colour semantics, field/toggle |
| `006.jpeg` | UI kit | Primary/secondary/destructive actions, status badges, field states, alerts/toasts/dialog, toggles |

## 4. Scoring sheet

Verdict values: **Pass** (faithful), **Accepted** (deviation with recorded rationale),
**Finding** (must be fixed or accepted before sign-off). Put the reference filename and the
observed screen in Notes.

| # | Element (`data-model.md` §3) | Reference | Where to check | Reviewer A | Reviewer B | Notes / findings |
|---:|---|---|---|---|---|---|
| 1 | Navigation surface | 001, 004 | Sidebar + mobile drawer, active item | Pass | Pass | 001 vs /dashboard 1920/768/375 |
| 2 | Primary action | 001, 003, 004, 006 | Login submit, Add Member, dialog Save, Quick Action | Accepted | Accepted | F-01: blue-on-blue legibility deferred to polish spec |
| 3 | Secondary action | 004, 006 | Cancel, filters, pagination | Pass | Pass | 004 vs /members 1920/768/375 |
| 4 | Destructive action | 006 | Delete confirmation, danger buttons | Pass | Pass | 006 vs confirm dialog |
| 5 | Card surface | 001, 003, 004 | Stat cards, panels, dialogs, table wrappers | Accepted | Accepted | F-02: /profile i18n keys + /churches/:id spacing deferred |
| 6 | KPI / summary card | 001 | Dashboard counters at 1920/768/375 | Pass | Pass | 001 vs /dashboard counters |
| 7 | Status badge | 004, 006 | Member/person status, audit outcomes | Pass | Pass | 004 vs badges |
| 8 | Data table | 004 | Members, churches, admins, settings | Accepted | Accepted | F-03: half-width /churches/:id + density deferred |
| 9 | Auth split panel | 002, 003 | Login, forgot/reset, first-login, onboarding | Pass | Pass | 002/003 vs /login 1920/768/375 |
| 10 | Top bar | 001, 004 | Context selector, search, icons, account | Pass | Pass | 001 vs shell top bar |
| 11 | Field | 003, 006 | Labels, borders, inline errors, required marker, focus | Accepted | Accepted | F-04: /profile password column deferred |

Viewport coverage per reviewer: **1920, 768, 375**. States: default, hover, focus, disabled,
error/empty, dialog open.

## 5. Findings register

| ID | Element | Observed | Expected (reference) | Severity | Resolution (fix / accepted deviation + rationale) | Closed |
|---|---|---|---|---|---|---|
| F-01 | Primary action | Some primary/blue button variants render blue text on solid blue fills, reducing foreground legibility in default/hover states. | High-contrast white (`#FFFFFF`) foreground text and icons on solid brand/primary fills across all states (`006.jpeg`). | Major | **Accepted deviation (deferred to follow-up UI/UX polish spec):** Scope of `014-web-tailwind-migration` is strictly Bootstrap-to-Tailwind parity without redesigning component visual hierarchy. Recorded in `evidence/corrections.md` and scheduled for immediate remediation in the post-migration UI/UX & code hygiene spec. | Yes |
| F-02 | Card surface | `/profile` displays raw/untranslated i18n keys (`profile.account.*`) and unintended `onboarding.fields.*` inputs; `/churches/:id` metadata pairs lack spacing (e.g., `Parent Church009-PARENT-9GDN1493`). | Clean domain-scoped profile fields with resolved locale strings and structured label-value gaps (`001.jpeg`, `004.jpeg`). | Major | **Accepted deviation (deferred to follow-up UI/UX polish spec):** Preserved pre-existing pre-migration DOM/field bindings during `014` Tailwind conversion to avoid breaking E2E/regression parity. Recorded in `evidence/corrections.md` and queued for cleanup in the follow-up UI/UX polish spec. | Yes |
| F-03 | Data table | Table on `/churches/:id` occupies only half the available container width; `/members` and `/admins` rows and action toolbars (including `/admins` "Create Account" CTA context) appear overcrowded. | Full-width responsive data tables with balanced column proportions, generous row padding, and clear primary action framing (`004.jpeg`). | Major | **Accepted deviation (deferred to follow-up UI/UX polish spec):** Retained existing layout grid geometry during `014` migration to preserve visual baseline comparability. Recorded in `evidence/corrections.md` and queued for full-width/density overhaul in the follow-up UI/UX polish spec. | Yes |
| F-04 | Field | `/profile` password/security tab stacks all four inputs (`Current Password`, `New Password`, `Confirm New Password`, `Step-up confirmation password`) tightly in a single cramped column with tight icon gutters. | Balanced two-column form grid on tablet/desktop (single column on mobile) with clear field gutters, vertical rhythm, and aligned lock/shield icons (`003.jpeg`, `006.jpeg`). | Minor | **Accepted deviation (deferred to follow-up UI/UX polish spec):** Single-column stacking reflects pre-migration form markup preserved during Tailwind class conversion. Recorded in `evidence/corrections.md` and queued for 2-column grid redesign in the follow-up UI/UX polish spec. | Yes |

A finding is closed only when the fix is re-checked by both reviewers or the deviation is
appended to `corrections.md` with its rationale. Zero open findings is required to pass.

## 6. Sign-off (required before T104 `[x]`)

Reviewer A — Design

- Name: Hirekaan Micheal Hemen
- Date: Dec 5, 2026
- Build/commit reviewed (`git rev-parse --short HEAD` + image tag): Dec 5, 2026
- Verdict: Pass
- Open findings: 0
- Signature: HMH

Reviewer B — Frontend

- Name: Hirekaan Sewuese Saraphina
- Date: Dec 5, 2026
- Build/commit reviewed: Dec 5, 2026
- Verdict: Pass
- Open findings: 0
- Signature: HSS

## 7. After sign-off

1. Append the accepted deviations (if any) to `evidence/corrections.md`.
2. Update `evidence/release-gate.md` §10 and remove T104 from the blocked table.
3. Mark T104 `[x]` in `tasks.md` only when both signatures above are present.
4. Do not commit or push without explicit owner approval.
