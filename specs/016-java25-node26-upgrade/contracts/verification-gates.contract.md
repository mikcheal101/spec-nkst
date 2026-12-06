# Gate Contract: Phase Verification Gates

**Date**: 2026-12-06
**Feature**: `016-java25-node26-upgrade`

Each phase gate MUST pass before the next phase starts. A failed gate triggers the rollback plan for that phase.

## Gate G-A (Phase A: backend)

- Backend builds pass on Java 25 with zero test failures.
- Coverage per required layer is >= 95%.
- Checkstyle, SpotBugs, Semgrep, SCA, and secret scans pass.
- Diff-run report shows zero mismatches per service.
- Perf comparison shows no more than 5% regression on any key operation (larger deltas need owner-recorded approval).
- Wiz container scan on new backend images shows zero deprecated runtime findings.

## Gate G-B (Phase B: web plus mobile)

- Web clean install plus production build pass on Node.js 26.14.0.
- Web unit tests pass. 4-browser Playwright plus axe-core checks against WCAG 2.1 AA pass (contrast >= AA, visible focus indicators).
- Mobile clean install passes with zero dependency errors.
- Mobile type check, lint, unit, and iOS plus Android checks pass.
- ESLint, Semgrep, SCA, and secret scans pass for web and mobile.
- Wiz scans on web image and IaC show zero deprecated runtime findings.
- No visual or behavioral difference from baseline in any critical journey.

## Gate G-C (Phase C: CI workflows)

- Full pipeline runs green on the feature branch.
- Each job log shows the exact pinned runtime from the pin contract.
- Repository search for forbidden references returns zero matches.
- Wiz container plus IaC scans report zero deprecated runtime findings.

## Gate G-F (final closure)

- All phase gates have pass evidence.
- Exception-ledger items V-01 through V-08 are marked closed with linked evidence before 2026-12-20.
- Owner approval is recorded.
