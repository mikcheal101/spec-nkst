# Verification — US4 Traceability (T036)

**Feature**: `015-web-api-hygiene-cleanup` | **Task**: T036 (depends on T035) | **Date**: 2026-12-06
**Scope**: `audit/consolidation-record.json` plus its schema, owners, and the US1–US3 verification records. Read-only except the reciprocal-link fix in section 3. No source file changed. No commit made.
**Normative refs**: `spec.md` FR-015 SC-001/SC-002, `plan.md`, `tasks.md` T034–T036, `audit/owners.md`, `audit/verification-us1.md` (T018), `audit/verification-us2.md` (T026), `audit/verification-us3.md` (T033), `contracts/consolidation-record.schema.json`.
**Style**: ASD-STE100. Active voice. One term names one thing.

## Method

- Counted findings in `audit/consolidation-record.json` (118 expected from T034). Compared finding status values against traceability verification results.
- Checked every finding carries exactly one owner and one acceptance criterion, and every traceability row carries the same owner, the same acceptance criterion, and one verification result.
- Checked related-findings bidirectionality in both directions with an executed script. Added the missing reciprocal links (section 3), then re-validated.
- Re-validated the record against `contracts/consolidation-record.schema.json` with local `$ref` resolution (`hygiene-finding`, `icon-catalog-entry`, `convention-record`). Zero errors before and after the fix.
- Checked `unresolvedConflicts` equals 0, every catalog entry carries approval, every convention intentional difference carries location plus reason, and every gate-evidence pointer names an existing file.

## Gate verdict

Traceability is **complete and structurally PASS**: 118 findings each map to exactly one owner, one acceptance criterion, and one traceability row with a pass or pending result. Zero orphan rows. Zero unresolved conflicts. Schema PASS. Overall feature sign-off stays pending: 78 findings verify as pass and 40 stay pending with the assigned follow-up homes in section 6. Release-gate sign-off belongs to T039, not to this record.

## 1 — Counts (FR-015: every finding maps once)

| Check | Observed | Result |
|---|---|---|
| Findings total | 118 | PASS (matches T034 1:1) |
| Findings with exactly one owner | 118 of 118 | PASS |
| Findings with exactly one acceptance criterion | 118 of 118 | PASS |
| Traceability rows | 118, unique finding IDs, zero duplicates | PASS |
| Findings without a trace row | 0 | PASS |
| Trace rows without a finding (orphans) | 0 | PASS |
| Owner mismatch (finding vs its trace row) | 0 | PASS |
| Acceptance-criterion mismatch (finding vs its trace row) | 0 | PASS |
| Status/result mismatch (remediated vs pass) | 0; 78 remediated/pass, 40 open/pending | PASS |
| `unresolvedConflicts` | 0 | PASS |
| Schema validation (all four schemas) | 0 errors before and after section 3 fix | PASS |

Every owner value is a roster role from `audit/owners.md` (Backend Principal 37, Defensive-Security Reviewer 23, Frontend Web Senior 22, Backend Senior 13, Web Architect 9, Mobile Senior 8, UI/UX Senior 2, Frontend Web Principal 2, Mobile Principal 1, Mobile Developer 1). No person name appears. No finding has two owners.

## 2 — Per-group pass rates

| Group | Findings | Pass (remediated) | Pending (open) | Rate |
|---|---|---|---|---|
| US1 web landmarks and headings (HYG-WEB-001–013) | 13 | 13 | 0 | 100% |
| US1 mobile structure (HYG-M1-001, HYG-M2-001–003, HYG-M3-001) | 5 | 0 | 5 | 0% |
| US2 web icons and emblems (HYG-US2-WEB-001–015, 101–107) | 22 | 22 | 0 | 100% |
| US2 mobile adoption map (HYG-US2-MOB-101–105) | 5 | 0 | 5 | 0% |
| US3 dead code and duplication (HYG-DEAD-001–024) | 24 | 10 | 14 | 41% |
| US3 convention drift (HYG-CONV-001–013) | 13 | 5 | 8 | 38% |
| US3 magic values (HYG-US3-MAG-001–026) | 26 | 20 | 6 | 76% |
| US3 log and response leaks (HYG-US3-LEAK-001–010) | 10 | 8 | 2 | 80% |
| **Total** | **118** | **78** | **40** | **66%** |

## 3 — Related-findings bidirectionality (fixed, re-validated)

The executed check found 18 one-way links. Each link was genuine (shared file, shared defect, or blocking dependency), so the fix adds the reciprocal entry rather than deleting the claim. Fourteen findings gained entries; no finding lost one.

| Finding edited | Reciprocal link added |
|---|---|
| HYG-WEB-004 | HYG-WEB-009 |
| HYG-WEB-005 | HYG-WEB-013 |
| HYG-M2-001 | HYG-M1-001 |
| HYG-US2-WEB-014 | HYG-US2-WEB-001 |
| HYG-US2-WEB-103 | HYG-US2-WEB-104 |
| HYG-M2-003 | HYG-US2-MOB-101, 102, 103, 104, 105 |
| HYG-US2-MOB-103 | HYG-US2-MOB-105 |
| HYG-CONV-001 | HYG-CONV-002 |
| HYG-DEAD-014 | HYG-US3-MAG-018 |
| HYG-DEAD-017 | HYG-US3-MAG-015 |
| HYG-DEAD-019 | HYG-US3-MAG-014 |
| HYG-DEAD-022 | HYG-US3-MAG-016 |
| HYG-DEAD-024 | HYG-US3-MAG-017 |
| HYG-US3-MAG-025 | HYG-US3-MAG-026 |

Post-fix result: 0 asymmetric links. Schema errors: 0. Broken links found: 18 one-way references. Broken links remaining: 0. No other file changed.

## 4 — Catalog approvals

- Web catalog: 48 entries. Mobile catalog: 5 entries (Church, Check, User, Lock, Alert with default labels and test IDs). Every entry carries an explicit `APPROVED` marking. Zero unapproved entries.
- No icon finding references a catalog entry that is missing: the web migration (22 findings) cites seeded plus owner-approved new entries, and the mobile adoption map (5 findings) cites exactly the 5 scaffold entries by name.

## 5 — Convention gating (no silent unification)

- Three convention records (announcement, api-service, auth) carry 3, 9, and 8 intentional differences respectively (20 total). Each entry states a location plus a reason. Each security-relevant entry forbids unification without owner approval as a contract change per FR-010.
- Keep-and-document findings cite their rule: HYG-DEAD-007/011/020/021/022/023/024 and HYG-CONV-005/007/008/012 each name the intentional difference or the owner ruling that blocks unification. HYG-CONV-009 cites the recorded 2026-12-06 owner ruling (Option A).
- Applied unifications cite their approved contract decision: S1 route 5 PUT 500-to-400 (HYG-CONV-001/002), S2 route 76 POST 500-to-400 (HYG-CONV-006), S2 503 fixed-text hardening (HYG-US3-LEAK-004), each recorded in the baseline section 5 extension logs. The reverted S2 IAE-echo hardening (FR-010 revert, HYG-US3-LEAK-005) proves the gate holds: the suite broke, the change was reverted, the revert was recorded.
- Dual authority-string styles (DOMAIN:ACTION vs can_verb_domain) are recorded as active runtime aliases with unification forbidden. Gate: PASS.

## 6 — The 40 pending items and their follow-up homes

### 6.1 Mobile and runtime remediation specification (10 items)

HYG-M1-001, HYG-M2-001, HYG-M2-002, HYG-M2-003, HYG-M3-001, HYG-US2-MOB-101, HYG-US2-MOB-102, HYG-US2-MOB-103, HYG-US2-MOB-104, HYG-US2-MOB-105. All five structure findings plus all five catalog adoption sites. Zero lines change in this cleanup per FR-010. The remediation specification owns the compile breaks, the navigator and role work, and the mobile suite coverage (0 files, 0 tests today).

### 6.2 Auth and security follow-up specification (1 item plus ruling context)

HYG-CONV-009 (singular `can_delete_role` check vs plural grants, blocker). Owner ruling 2026-12-06 Option A stands: keep-and-document, fail-closed deny-by-default preserved, no runtime change here. The follow-up specification owns the defect-or-intended ruling with threat-model note and exception-ledger entry. Verification-us3 threat-model notes already carry the referral.

### 6.3 Owner rulings D4–D6 from verification-us3 section 8 (verification-level, no new findings)

- **D4** (needs owner): S3 invalid-enum governance values surface as 500. HYG-CONV-010 stays remediated with the 500 preserved; the 500-to-400 normalization is a future owner-approved contract decision.
- **D5** (needs owner): S2 residual framework-IAE cases need boundary validation as an owner-approved contract change. HYG-US3-LEAK-005 stays remediated with the documented-vocabulary property pinned.
- **D6** (needs owner): anomalies A1/A2/Q1/A3/A4 (500s) preserved byte-identical on both binaries. Each needs an owner ruling (404/405/403 normalization) with threat-model note if ever changed.

### 6.4 Owner acceptance or coordinated follow-up (29 findings)

| Finding | Home |
|---|---|
| HYG-DEAD-001 (S1 negative result) | Record stands; no action unless a later audit reopens S1 |
| HYG-DEAD-007, 011, 020, 021, 022, 023, 024 | Keep-and-document intentional; owner reopens only as a security contract change |
| HYG-DEAD-014 (member proto) | Backend Principal owner legs: passing-suite leg plus live gRPC round-trip leg |
| HYG-DEAD-015, 016, 017, 018, 019 | Coordinated extraction follow-up, or approved keep-and-document; behavior must not change either way |
| HYG-CONV-001, 002 | Behavior already unified and probe-verified (verification-us3 section 2 AFTER); finding stays open pending owner acceptance of the recorded contract decision |
| HYG-CONV-003 | Owner approval: typed responses with wire-identical shape, or approved intentional difference |
| HYG-CONV-005, 007, 008, 012 | Recorded in convention-api-service/auth intentional differences; unification needs owner approval as a contract change |
| HYG-US3-MAG-015, 016, 017, 018, 025, 026 | Open magic-value unifications (key shapes, header parsing, retry windows, JWT bindings); future cleanup tasks |
| HYG-US3-LEAK-009, 010 | Open leak remediations (announcement title logging; S1 IAE 400 echo); future hardening tasks with negative tests |

### 6.5 Follow-up test and gate migrations (verification-level defects, attached to passing findings)

- **D1** (build-breaking): S1 `AnnouncementHygieneNegativeTest.java:18` unused import fails `mvn verify`. Follow-up: remove the import (one line, test-only). Blocks the S1 gate.
- **D-US1-03** (test-only): `Members.dialog.test.tsx:176` asserts the removed `max-h-[90vh]` class; source uses the `max-h-dialog` token. Follow-up: update the assertion to the token.
- **D-US2-02** (test-only): `Churches` and `Pastors` pagination suites locate buttons by raw-glyph text and pass vacuously. Follow-up: migrate to `getByRole('button', { name })` selectors.
- **D-US1-01, D-US1-02, D-US1-04, D-US2-01, D-US2-03, D-US2-04, D2, D3**: recorded in verification-us1 section 7, verification-us2 section 6, verification-us3 section 6 with named follow-up owners. No statement here changes them.

## 7 — Observations (non-blocking, recorded for T039)

1. HYG-CONV-001/002 show behavior-changed-but-open: T031 applied the unification and T033 verified the new 400 shape on rebuilt images, yet both findings stay open/pending. The pending leg is owner acceptance of the recorded contract decision, not further code work.
2. HYG-CONV-009 shows criterion-documented-but-referred: its acceptance criterion (document exactly, refer, change nothing) is satisfied by this record, yet status stays open/pending. The pending leg is intake by the auth and security follow-up specification.
3. Traceability rows carry the four schema fields and no per-row evidence pointer. Evidence pointers resolve indirectly: finding → acceptance criterion → verification-us1/us2/us3 section → gateEvidence arrays. Every gate-evidence pointer names an existing file (checked, zero missing). The indirection is schema-conformant but requires the reader to follow two hops.

## 8 — Sign-off

US4 traceability verification is **complete**: 118 of 118 findings trace to one owner, one acceptance criterion, and one verification result; 0 unresolved conflicts; 0 asymmetric links after the section 3 fix; schema PASS; catalogs approved; conventions gated. The 40 pending items have assigned homes in section 6. Feature sign-off (full suites, E2E, snapshots, mobile device passes) belongs to T039. No source file changed in this task. No commit made.
