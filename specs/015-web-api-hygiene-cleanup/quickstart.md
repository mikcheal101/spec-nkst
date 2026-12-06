# Quickstart: Web-API Hygiene Cleanup

**Feature**: `015-web-api-hygiene-cleanup` | **Date**: 2026-12-06 | **Phase**: 1

Validation guide that proves the cleanup works end to end. Details live in [data-model.md](data-model.md) and [contracts/](contracts/README.md); this guide is not duplicated there and contains no implementation bodies.

## Prerequisites

- Repository checked out on branch `015-web-api-hygiene-cleanup` with `src/web/`, `src/mobile/`, and `src/api/` present.
- Active Node.js LTS on PATH (26 primary; 24 only where a verified dependency requires it); Java 25 LTS for backend services.
- Install commands completed (`npm ci` per client; backend build resolves); no production deploy needed for validation.

## Scenario 1 — Inventory exists and validates

1. Produce the web/mobile layout/page/screen inventory (FR-001) and the per-service Convention Records.
2. Validate every record against `contracts/`.
3. **Expected**: all records validate; every backend service has exactly one Convention Record; shared components carry single ownership with cross-references.

## Scenario 2 — Web/mobile structure scans pass

1. Run the raw-path/emblem search with the icon-module allowlist.
2. Run the landmark/heading scan (one `header`, one `main`, ordered headings per page).
3. Open touched pages at desktop and 375px widths, including expanded multi-locale text.
4. **Expected**: zero raw path strings and zero ad-hoc emblems outside the icon modules; exactly one header per viewport; zero horizontal overflow; zero clipped controls (SC-001–SC-003).

## Scenario 3 — Icons and selectors verified

1. Audit each icon usage for decorative hiding vs. label/role.
2. Run unit/component suites and the selector-based checks.
3. **Expected**: decorative icons hidden from assistive technology; meaningful icons labeled; checks locate elements by stable identifiers; zero legacy hook classes as test hooks.

## Scenario 4 — Backend behavior unchanged

1. Capture before/after status codes and response shapes for every touched route (valid, invalid, and authorization-denied cases).
2. Run unit, integration, and contract suites per touched service with coverage evidence.
3. **Expected**: identical codes and shapes before and after; error shapes follow the service Convention Record; >=95% per-layer coverage evidence or an approved time-bound exception (SC-004).

## Scenario 5 — Leaks and security posture

1. Run secret scans across properties/yaml/compose/scripts plus log/response review on touched surfaces.
2. Run negative security tests for touched auth/scoping surfaces (exact denial status, zero side effects).
3. **Expected**: zero secrets/tokens/credentials in logs or responses; Semgrep/SAST and SCA gates pass; threat-model notes recorded (SC-005).

## Scenario 6 — Consolidation is conflict-free

1. Merge parallel reviewer outputs into the Consolidation Record and validate against `contracts/consolidation-record.schema.json`.
2. **Expected**: `unresolvedConflicts` is 0; every finding traces to one owner, one criterion, one result (SC-006).

## Sign-off Gate

Feature is done when Scenarios 1–6 all pass with artifacts indexed as `gateEvidence`, reviewers confirm reviewer-approved visual parity on critical journeys, and any residual waiver is sole-owner approved with owner/rationale/risk/expiry/remediation recorded.
