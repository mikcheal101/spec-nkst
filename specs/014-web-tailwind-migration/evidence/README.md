# Evidence Index — `014-web-tailwind-migration`

Start with **`analysis-remediation.md`** — it maps every `/speckit.analyze` finding
(C1–C3, I1–I6, U1–U5, A1, P1–P3) to its resolution and the evidence below.

| Artifact | What it proves |
|---|---|
| `analysis-remediation.md` | Every analysis finding closed, with file/task references |
| `release-gate.md` | Build, lint, full suite/coverage, CSP, payload, perf, axe summary |
| `baseline-tests.md` | Pre-migration (`HEAD`) vs converted test/coverage baseline |
| `baseline-payload.md` | CSS payload before/after and SC-004 derivation |
| `performance.md` | SC-005 dashboard timing/CLS under fast 3G and 4G |
| `route-inventory.md` | 27 routes / 22 pages, before/after diff (SC-013) |
| `appcss-ownership.md` | All 58 legacy CSS sections → owning task, zero unexplained |
| `corrections.md` | Every intentional visual change, incl. the AA contrast correction |
| `consistency-audit.md` | Element-by-element visual-language audit (SC-011) |
| `inline-style-inventory.md` | Remaining inline styles by file (T099 status) |
| `locales.md` | 7-locale key coverage + 375px overflow sweep (SC-006) |
| `usability.md` | A11y/usability checks + human walkthrough protocol (SC-009/014) |
| `design-review-sc012.md` | SC-012 two-reviewer worksheet (executed and signed 2026-12-05) |
| `threat-model.md` | Security surfaces, mitigations, negative evidence |
| `foundational-tests.md`, `us1-tests.md`…`us5-tests.md` | Per-phase targeted test results |
| `tools/` | Reproducible perf, locale, and axe measurement scripts |

## Pending (tracked, not claimed)

- Human usability walkthroughs (T105 / T109) — needs 5 participants per journey; protocol and
  automated pass are ready (see `usability.md`), but the human outcome metric is not executed.

No commit or push has been made. Ask the owner before any git history change.
