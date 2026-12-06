# Research: Web-API Hygiene Cleanup

**Feature**: `015-web-api-hygiene-cleanup` | **Date**: 2026-12-06 | **Phase**: 0

All `NEEDS CLARIFICATION` items are resolved: the Technical Context in `plan.md` contains zero open markers (stack, storage, testing, platforms, scope, and all five clarification answers are locked). The research below consolidates the audit and remediation approach per workstream so Phase 1 artifacts rest on decided ground.

## R-01: Raw graphic path and emblem discovery (web + mobile)

- **Decision**: Search component data for raw graphic path strings (path `d` attributes and path-data literals) and for ad-hoc emblem/symbol characters used as icons, with an allowlist covering only the single approved typed icon module per client.
- **Rationale**: A closed allowlist (one icon module) makes the scan exact: any path data or emblem character outside it is a finding. This matches the acceptance rule of zero remaining raw strings.
- **Alternatives considered**: Manual reviewer eyeballing (rejected — misses occurrences and is not repeatable); blocking all path data including the icon module (rejected — the module is the approved home for vector data).

## R-02: Typed icon module shape

- **Decision**: One named typed component per icon per client (`src/web` and `src/mobile` each own their module), with props for size and decorative-vs-meaningful marking; meaningful icons require an accessible label or role, decorative icons are hidden from assistive technology; new additions need specification-owner approval.
- **Rationale**: Named components are searchable, type-checked, and testable; the approval gate keeps the catalog consistent and prevents parallel reviewers from forking variants.
- **Alternatives considered**: A shared cross-client icon package (rejected — web SVG and native icon rendering differ; shared package adds coupling for no consumer benefit); untyped icon maps keyed by string (rejected — string keys reintroduce the typo/drift problem).

## R-03: Duplicate responsive header elimination

- **Decision**: Exactly one page `header` landmark per page per viewport; supplementary bars (contextual toolbars, sub-navigation) are classified distinctly and never carry the page-header landmark; verification combines a landmark scan with desktop and 375px visual review.
- **Rationale**: The failure mode is two components each rendering a header at different breakpoints. A landmark-level rule plus per-viewport review catches both the markup duplication and the visual symptom.
- **Alternatives considered**: Purely visual snapshot comparison (rejected — snapshots miss landmark duplication when only one header is visible at a time); CSS-only hiding of the second header (rejected — hides the symptom, leaves duplicate markup and landmarks).

## R-04: Magic style relocation target

- **Decision**: Move magic bracket-hack values and ad-hoc background patterns into theme tokens where the value is a design token (color, spacing, radius, shadow) and into named utility classes where the value is a recurring composition; delete the inline magic value at the call site.
- **Rationale**: Tokens carry meaning and cascade consistently; named utilities capture compositions without inventing one-off values. The split prevents token sprawl (every hack becoming a token) and utility sprawl (every token becoming a class).
- **Alternatives considered**: Single global stylesheet for all relocated styles (rejected — reintroduces unscoped legacy-hook-style coupling); leaving values inline with comments (rejected — preserves the exact violation FR-005 forbids).

## R-05: Selector migration (stable identifiers, legacy hook removal)

- **Decision**: Stable test identifiers on interactive and asserted elements; automated checks locate elements by those identifiers; obsolete legacy CSS hook classes are removed as test hooks (removed entirely where unused, replaced where still styling).
- **Rationale**: Identifier-based selection survives styling changes; removing legacy hooks as hooks (rather than renaming them) proves no check depends on fragile styling internals.
- **Alternatives considered**: Keeping legacy hooks and adding identifiers alongside (rejected — leaves the prohibited hook surface in place and invites backsliding); role/text-only selection everywhere (rejected — insufficient for icon-only controls and ambiguous repeated elements).

## R-06: Backend dead-code proof standard

- **Decision**: Deletion requires all three: reference search showing zero callers (including configuration, reflection, and generated-code references), passing unit/integration/contract suites with the code removed, and runtime evidence (startup plus exercised journeys) showing no reliance; uncertain cases are kept and documented.
- **Rationale**: Each leg covers a different reachability channel (static, test, runtime). The conjunction is the clarification-locked standard and directly prevents silent behavior breaks.
- **Alternatives considered**: Reference search alone (rejected — misses reflection/generated paths, as the spec edge case notes); coverage-deletion (removing uncovered code, rejected — untested live paths would be deleted).

## R-07: Convention unification without behavior change

- **Decision**: Record the single documented DTO/validation/error convention per service first (Convention Record), then align drifted code to it; where two shapes differ semantically, record the difference as intentional instead of unifying; verify with contract/integration suites plus before/after response comparison.
- **Rationale**: Convention-first ordering gives reviewers a fixed target and makes drift mechanical to spot; the intentional-difference escape hatch prevents silent semantic unification, which FR-010 forbids.
- **Alternatives considered**: Unify-first without recording the target (rejected — reviewers cannot distinguish drift from intent); cross-service single convention (rejected — services own their bounded contexts; one global shape would itself be a contract change).

## R-08: Magic value externalization

- **Decision**: Environment-dependent and deployment-dependent values move to externalized configuration; genuinely fixed domain constants become single-definition named constants; each finding states which class applies and why.
- **Rationale**: The two-class rule from the spec edge case makes classification auditable and prevents configuration sprawl (everything externalized) and magic persistence (everything a constant).
- **Alternatives considered**: Externalize everything (rejected — fixed domain facts do not belong in environment config); centralize all constants in one file (rejected — breaks service bounded-context ownership).

## R-09: Log and response leak redaction

- **Decision**: Treat any suspected-sensitive field as sensitive until proven otherwise; redact from logs and responses; back each touched boundary with a negative test asserting exact denial/error status and zero unauthorized side effects.
- **Rationale**: Fail-closed classification plus negative-test evidence satisfies the zero-trust and threat-model gates; exact-status assertions prevent vague redaction claims.
- **Alternatives considered**: Redact only proven-sensitive fields (rejected — inverts the safe default and leaks on uncertainty); redaction without negative tests (rejected — unverifiable and unenforceable at the gate).

## R-10: Parallel execution and consolidation protocol

- **Decision**: Reviewer assignments partition by disjoint modules (at most 5 active at a time, no two reviewers on the same file); shared components get single ownership with cross-references; findings merge into one Consolidation Record where each finding maps to exactly one owner, one acceptance criterion, and one verification result; conflicts resolve by single-ownership reassignment, never by duplicate findings.
- **Rationale**: Disjoint partitioning plus single ownership makes conflicts structurally impossible except at shared seams, which the cross-reference rule covers. The one-to-one-to-one traceability rule makes the merged record mechanically checkable.
- **Alternatives considered**: Free assignment with post-hoc dedup (rejected — guarantees overlapping findings and merge conflicts); per-reviewer separate records (rejected — violates the single-consistent-specification requirement).

## R-11: Verification matrix (fast feedback vs. release gate)

- **Decision**: During work, targeted checks per touched file/flow (unit, integration, contract, Playwright/mobile for the touch); at release gate, full in-scope suites per layer with >=95% coverage evidence, structure scans (paths, landmarks, headings, selectors), secret scans, lint/type checks, SAST/SCA, before/after contract comparison, and critical-journey visual snapshots. Targeted passes never substitute for the gate.
- **Rationale**: Mirrors the constitution's active-development vs. release-gate split: fast feedback while moving, full evidence before sign-off.
- **Alternatives considered**: Full suites after every change (rejected — stalls parallel work and contradicts the constitution's cadence rule); targeted-only verification (rejected — waives the release gate and violates the coverage mandate).
