# Data Model: Web-API Hygiene Cleanup

**Feature**: `015-web-api-hygiene-cleanup` | **Date**: 2026-12-06 | **Phase**: 1

This feature adds no product data or migrations. The entities below are audit-record shapes used to produce, consolidate, and verify the cleanup. Field schemas live in `contracts/`; this document defines meaning, validation, and lifecycle.

## Entities

### 1. Hygiene Finding

A single audit observation. One finding covers one location and one category.

| Field | Meaning | Validation |
|---|---|---|
| `id` | Stable finding identifier (`HYG-<module>-<nnn>`) | Unique within the consolidation record; immutable once assigned |
| `surface` | `web`, `mobile`, or `backend` plus module/service path | MUST name a real path in `src/web/`, `src/mobile/`, or `src/api/` |
| `category` | `icon`, `emblem`, `duplicate-header`, `landmark`, `heading`, `magic-style`, `background-pattern`, `selector`, `legacy-hook`, `dead-code`, `duplication`, `convention-drift`, `magic-value`, `log-leak`, `response-leak` | MUST be exactly one value from this set |
| `severity` | `blocker`, `major`, `minor` | Blocker = behavior/accessibility/security impact; minor = pure tidiness |
| `description` | What is wrong, in ASD-STE100 | One observable fact per finding; no fix prescription beyond the category rule |
| `remediation` | Required end state | MUST cite the governing FR (e.g., FR-002); MUST NOT change behavior (FR-010) |
| `owner` | Owning reviewer (squad role) | Exactly one owner; shared-component findings carry cross-references, not co-owners |
| `acceptanceCriterion` | Pass/fail check | Measurable; references the verification step that proves it |
| `verification` | `targeted` checks + `gate` evidence required | Both levels named; gate evidence named per R-11 |
| `status` | `open` → `remediated` → `verified` | Forward only; `verified` requires gate evidence, not targeted checks alone |

**State transitions**: `open` → `remediated` (fix applied, targeted checks pass) → `verified` (release-gate evidence recorded in the consolidation record). A failed gate check returns the finding to `open` with the failure reason appended; findings are never deleted, only remediated or (with sole-owner approval) risk-accepted into the exception ledger.

### 2. Icon Catalog Entry

A single approved named icon.

| Field | Meaning | Validation |
|---|---|---|
| `name` | Canonical component name | Unique per client module; descriptive of meaning, not appearance |
| `meaning` | What the icon communicates | Required when meaningful; omitted only when `decorative: true` |
| `decorative` | Boolean | Decorative icons MUST be hidden from assistive technology; meaningful icons MUST expose label/role |
| `accessibleLabel` | Label or role rule | Required when `decorative: false` |
| `approvedSites` | Usage sites | Every pre-existing raw/emblem usage maps to exactly one entry before removal |
| `approval` | Specification-owner approval for new additions | Required for any entry that did not exist at inventory time (clarification-locked) |

### 3. Convention Record

The single documented DTO/validation/error convention per backend service.

| Field | Meaning | Validation |
|---|---|---|
| `service` | Service path under `src/api/` | One record per service; all services covered (full scope) |
| `dtoStyle` | Request/response shape rules | MUST describe naming, nesting, nullability, and unknown-field handling |
| `validationStyle` | Validation placement and failure shape | MUST describe where validation runs and the exact error code/shape |
| `errorStyle` | Error envelope and status mapping | MUST describe envelope fields and status-code mapping; MUST match observed behavior (FR-010) |
| `intentionalDifferences` | Similar-but-distinct shapes kept as-is | Each entry records why unification is forbidden (semantic difference) |

### 4. Consolidation Record

The single merged conflict-free output of all parallel reviewers.

| Field | Meaning | Validation |
|---|---|---|
| `findings` | All Hygiene Findings | Zero overlapping file ownership; zero unresolved conflicts (SC-006) |
| `iconCatalogs` | Web + mobile catalogs | Every icon/emblem finding traces to an entry |
| `conventions` | Per-service Convention Records | Every convention-drift finding traces to a record |
| `traceability` | Finding → owner → criterion → result | Each finding maps to exactly one owner, one acceptance criterion, one verification result |
| `gateEvidence` | Release-gate artifact index | Coverage reports, scan outputs, comparison logs, snapshot reports, threat-model notes |

## Relationships

- One Consolidation Record contains many Hygiene Findings, two Icon Catalogs (web, mobile), and one Convention Record per backend service.
- Each icon/emblem-category finding references exactly one Icon Catalog Entry.
- Each convention-drift finding references exactly one Convention Record.
- Each secret/leak finding references at least one negative test asserting exact status and zero side effects.
