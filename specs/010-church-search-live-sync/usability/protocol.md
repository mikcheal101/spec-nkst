# Usability Protocol — SC-007 Moderated Check

**Feature**: `010-church-search-live-sync` | **Task**: T114 | **Protocol version**: 1.0
**Status**: Not yet executed against a representative cohort — see `results.md` and the time-bound exception in `../security/evidence/security-gates.md`.

## 1. Objective

Prove SC-007: at least 90% of representative users who did not build the feature can,
without coaching, complete **"register a church, then find it through the top-of-page search"**
on the first attempt.

A participant passes only when **both** steps succeed with **no uncertainty-driven retry**:

1. Registration produces a clear confirmation naming the church.
2. The new church is visible in the list and is returned by the top-of-page search on the
   first submitted query.

A retry driven by confusion (the user did not trust the confirmation, doubted the church was
saved, or re-searched because the result looked absent) is a **fail**, even if the second
attempt succeeds.

## 2. Cohort

- Minimum 10 participants who did not design, build, review, or test this feature.
- Representative of the roles that register churches: church administrators, regional
  coordinators, and data-entry staff.
- Mix of keyboard-first and pointer-first users, at least two screen-reader or
  magnification users when available.
- No participant may be a member of the delivery team.

## 3. Environment

- Staging build of the release candidate (`docker compose` stack plus seeded demo data),
  not a developer laptop with in-memory stubs.
- Elasticsearch reachable; dashboard counters returning real values.
- Fresh browser profile per participant; default zoom and locale.
- Recording only with written consent.

## 4. Task script (read verbatim, no coaching)

> "Please register a new church called *Grace Chapel Usability* at *14 Testimony Road,
> Abuja*, then use the search at the top of the page to find it. Think aloud if you are
> comfortable doing so. I will not answer questions about how the product works while you
> work; I will note anything that confuses you."

Facilitator rules:

- Do not point at controls, name features, or describe where the search box is.
- If the participant asks "is it saved?", respond neutrally: "What does the screen tell you?"
- Do not confirm success or failure until the task ends.
- Stop the task after 5 minutes and record it as a fail with the observed blocker.
- Record timestamps for: task start, registration submitted, confirmation observed,
  search submitted, result observed, task end.

## 5. Measures

| Measure | Definition |
| --- | --- |
| Pass/fail per participant | Both registration and first-attempt search succeed without an uncertainty-driven retry |
| Time on task | Start to first correct search result |
| Confirmation comprehension | Participant can state, unprompted, that the church was created |
| Uncertainty events | Any verbal doubt or re-submission caused by unclear feedback |
| Blockers | Missing confirmation, result not visible, search miss, layout/contrast issue |
| Accessibility observations | Keyboard traps, focus loss, unlabeled controls, contrast failures |

## 6. Pass threshold

- Minimum cohort: 9 of 10 participants (90%).
- Larger cohorts: `ceil(0.9 × N)`.
- Report the raw count, the calculated pass rate, and every failure with its blocker.

## 7. Evidence location

- Per-participant outcomes: `specs/010-church-search-live-sync/usability/results.md`
- Consent forms and recordings: access-controlled storage owned by the Product Design lead,
  referenced by participant id only (no names in the repository).
- Aggregate result referenced from `../security/evidence/security-gates.md` and
  `../ux-qa-coverage.md`.

## 8. If the threshold is missed

1. Record every observed blocker in `results.md`.
2. Fix the highest-frequency blockers.
3. Re-run with a **fresh cohort** (never re-use participants who already saw the flow).
4. If a re-run cannot happen before release, request a time-bound exception with owner,
   rationale, expiry date, and remediation plan, and record it in `security-gates.md`.
