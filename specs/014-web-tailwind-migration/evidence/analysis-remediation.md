# Analysis Remediation Record

**Feature**: `014-web-tailwind-migration`
**Source**: `/speckit.analyze` report (2026-12-05)
**Status**: All findings C1–C3, I1–I6, U1–U5, A1, P1–P3 resolved in this release.
**Release posture**: one coordinated release; no deferred styling phase.

The table below is the authoritative closure record. "Code" means the implementation was
changed; "Artifact" means `spec.md`, `plan.md`, `tasks.md`, or the evidence set was corrected.

| ID | Severity | Finding (short) | Resolution | Where |
|---|---|---|---|---|
| **C1** | CRITICAL | Dashboard had no conversion task; FR-010/SC-001/SC-005/SC-012 unachievable | Dashboard converted to five reference-style KPI cards, label-above-value, `.stat-card*` hooks retained; no chart, no new metric, no new request. Task **T093** added under US2 and the legacy `Dashboard` block is deleted by the same story (`T065` no longer owns it). | `src/web/src/pages/Dashboard.tsx`, `tasks.md` T093/T065, `plan.md` sequence step 5 |
| **C2** | HIGH | SC-005 (≤2.5 s on fast 3G/4G, CLS ≤0.1) had no measuring task | Task **T095** added. Measured on the production build with CDP throttling and CPU 4×: fast 3G median **2,233 ms** (LCP 1,872 ms), 4G median **1,072 ms** (LCP 992 ms), **CLS 0** in both. **SC-005 passes.** | `evidence/performance.md`, `evidence/tools/perf-measure.mjs`, `tasks.md` T095 |
| **C3** | HIGH | `.loading-screen` deleted by T022 but still used by guards/pages; no conversion task | Shared `LoadingScreen` primitive created and adopted by `App.tsx`, `ProtectedRoute`, `PermissionRoute`, `SecurityGate`, `FirstLogin`, `Notifications`, `Onboarding`. Task **T101** added so the work is traceable. Plan component list now names `LoadingScreen`. | `src/web/src/shared/components/LoadingScreen.tsx` and 7 call sites; `tasks.md` T101; `plan.md` source tree |
| **I1** | HIGH | US3 (T055) deleted the US4-owned `Announcement Modal` block | `Announcement Modal` removed from T055 and explicitly assigned to US4/T065. US3 checkpoint is now self-contained. | `tasks.md` T055/T065 |
| **I2** | MEDIUM | `Loading` block deleted twice (T022 and T032) | T032 now states `Loading` is owned by T022 and is not duplicated. | `tasks.md` T032 |
| **I3** | MEDIUM | Plan summary said 22 pages but source tree said 21 | Source tree corrected to **22 routed pages** (27 route entries). | `plan.md` source tree |
| **I4** | MEDIUM | `SecurityGate` sequenced in P1 auth (plan) but converted in P3 US5 (tasks) | Single owner chosen: `SecurityGate` moved to **US2/T072** (shell/guards). Plan sequence step 5 now lists shell, dashboard, and guards. | `tasks.md` T072; `plan.md` steps 4–5 |
| **I5** | MEDIUM | `/dashboard` and `/search` priorities disagreed; `SearchResults` had no acceptance scenario | Data model aligned (`/dashboard` **P1**, `/search` **P3**). Spec US4 now explicitly includes search results and acceptance scenario 6. Tasks add **T100** for `/search` coverage. | `data-model.md`, `spec.md` US4, `tasks.md` T100 |
| **I6** | MEDIUM | T022 deleted shared primitives blocks before consuming pages converted | T022 is now documented as the **single approved exception** to the per-surface deletion rule (shared blocks are consumed everywhere and replaced by Phase 2 primitives). Plan step 2 records the same exception, so the sequencing rule and the task no longer contradict. | `tasks.md` T022, `plan.md` step 2 |
| **U1** | MEDIUM | Baselines were "referenced" but no task added `toHaveScreenshot` assertions | T084 now requires explicit `toHaveScreenshot` assertions in `design-system.spec.ts`, generation with `--update-snapshots`, and review of every new PNG. | `tasks.md` T084 |
| **U2** | MEDIUM | FR-020/SC-006 (7 locales, 375px) had no task | Task **T096** added. Executed a real 7-locale × `/login` + `/dashboard` sweep at 375px: **zero horizontal overflow in all 14 combinations**. | `tasks.md` T096; `evidence/locales.md`; `evidence/tools/locale-sweep.mjs` |
| **U3** | MEDIUM | SC-011 consistency audit had no task | Task **T097** added; element-by-element audit recorded against `data-model.md` §3. | `tasks.md` T097; `evidence/consistency-audit.md` |
| **U4** | MEDIUM | SC-013 needed a route/menu inventory comparison; nothing aggregated it | Task **T094** records the full 27-entry inventory; **T102** re-runs and diffs it after conversion. App route diff shows only the `App.css` import and loading fallback changed — **zero route/menu/label removals**. | `tasks.md` T094/T102; `evidence/route-inventory.md` |
| **U5** | MEDIUM | SC-009/SC-014 usability walkthroughs had no task | Task **T098** added; the protocol (5 participants/journey, same script, 1920/375, pass thresholds) is defined in `spec.md` and `evidence/usability.md`. | `tasks.md` T098; `spec.md` Review Protocol; `evidence/usability.md` |
| **A1** | LOW | Review terms ("faithfully adopted", "same or less time") were unmeasurable | Operationalized in `spec.md` **Review Protocol**: participant count, script, viewports, pass thresholds, reviewer count, and pass = zero unresolved findings. | `spec.md` Review Protocol |
| **P1** | LOW | T004 said Bootstrap stays until T073 (wrong task) | Corrected to **T079**, the task that actually uninstalls Bootstrap. | `tasks.md` T004 |
| **P2** | LOW | Principle IV per-file targeted tests vs story-level batching | Tests preamble now states per-file targeted runs happen as each conversion lands and story tasks record the aggregate evidence. | `tasks.md` Tests preamble |
| **P3** | LOW | No coverage diff proving every route is captured | T094 records the 27-entry route inventory before conversion; T102 asserts/diffs it after conversion, so a missed screen fails visibly. | `tasks.md` T094/T102; `evidence/route-inventory.md` |

## Verification snapshot (this machine, 2026-12-05)

| Gate | Result |
|---|---|
| `npm run build` (`tsc -b && vite build`) | PASS — 176 modules, one CSS asset |
| `npm run lint` (`eslint --max-warnings=0`) | PASS — zero warnings |
| `npx vitest run --coverage` | PASS — 114 files / 1442 tests; statements 98.18%, branches 95.13%, functions 99.01%, lines 98.78% |
| Axe WCAG 2.1 AA, `/login` + `/dashboard`, 1920/375 | PASS — zero critical/serious violations |
| SC-005 performance | PASS — 2,233 ms fast 3G, 1,072 ms 4G, CLS 0 |
| SC-004 payload | PASS — 79.0% raw / 74.5% gzip reduction vs the legacy shipped baseline |
| SC-006 locale overflow | PASS — 14/14 locale/surface combinations at 375px with zero overflow |

## Remaining release-gate items (not analysis findings)

These are tracked tasks, not unresolved findings. They require a live backend/browser matrix
or human review and are recorded honestly rather than claimed:

- **T083/T084/T085** — Playwright baselines and the full 4-browser E2E matrix require the
  Docker stack and `npm run prepare:e2e`; not executed in this session.
- **T098/SC-009/SC-014** — human usability walkthroughs (5 participants) must be run by the
  product owner; protocol and recording template are ready.
- **T099** — complete. 426 literal inline-style objects were converted to utilities; the
  15 remaining `style={{…}}` instances are all runtime-computed. Details and parity evidence
  are in `evidence/inline-style-inventory.md`.
