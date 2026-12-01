# Usability Results — SC-007 Moderated Check

**Feature**: `010-church-search-live-sync` | **Task**: T114
**Protocol version**: 1.0 (`protocol.md`) | **Report date**: 2026-12-01
**Status**: **Not executed — time-bound exception requested**

## Summary

No representative user cohort was available on this delivery host. Recruiting and running
the moderated protocol requires 10 non-delivery participants, consent capture, a staging
environment, and a facilitator — none of which can be produced by an automated coding
session. Rather than fabricate participant outcomes, this report records the honest state:

| Field | Value |
| --- | --- |
| Participants recruited | 0 |
| Participants run | 0 |
| Protocol version | 1.0 |
| Pass count | — |
| Calculated pass rate | — (undefined, N = 0) |
| SC-007 threshold (≥90%) | **Not demonstrated** |
| Evidence location | This file plus `protocol.md`; recordings would live in access-controlled storage |

## Per-participant outcomes

| Participant | Role | Registration | First-attempt search | Pass | Time on task | Uncertainty events | Blockers |
| --- | --- | --- | --- | --- | --- | --- | --- |
| — | — | — | — | — | — | — | — |

No rows are populated because no sessions ran. This is a not-executed report, not a pass.

## What is already covered by automated evidence

The UX behind SC-007 is exercised at the component and E2E layers, which reduces (but does
not replace) the need for moderated validation:

| Journey step | Automated evidence |
| --- | --- |
| Confirmation names the church and is announced | `src/web/src/pages/Churches.create-visibility.test.tsx`; `src/web/e2e/church-search-live-sync.spec.ts` (US1) |
| Church appears immediately, highlighted, scrolled into view | `Churches.create-visibility.test.tsx`; E2E US1 |
| Top-of-page search returns the new church on first query | `GlobalSearch.test.tsx`; E2E US1/US2 |
| Explicit no-results state, never a silent no-op | `GlobalSearch.test.tsx`; E2E US2 |
| Keyboard and screen-reader semantics | `church-search-live-sync.accessibility.spec.ts`; Vitest combobox/listbox tests |

These prove the mechanics work. They cannot prove that a first-time user *trusts* the
confirmation or *finds* the search unaided — which is exactly what SC-007 measures.

## Time-bound exception

| Field | Value |
| --- | --- |
| Gate | SC-007 moderated usability check (T114) |
| Status | NOT EXECUTED — time-bound acceptance |
| Owner | Product Design Lead |
| Requested expiry | 2027-01-31 |
| Rationale | No representative, non-delivery participant cohort was available in this environment; fabricating outcomes would violate the constitution's evidence rules |
| Risk | A first-time user could still distrust the confirmation or miss the search despite passing automated tests; severity Medium |
| Remediation plan | Recruit ≥10 representative administrators on a staging build, run protocol v1.0 verbatim, publish `results.md` with per-participant outcomes and pass rate before the next release train; if <90%, fix blockers and re-run with a fresh cohort |
| Release condition | Exception expires 2027-01-31 or when `results.md` records a passing cohort, whichever comes first |

The exception is mirrored in `../security/evidence/security-gates.md` so the release gate
cannot silently pass.
