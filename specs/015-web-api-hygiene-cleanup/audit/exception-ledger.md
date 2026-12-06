# Exception Ledger — US3 Auth and Scoping Surfaces (T038)

**Feature**: `015-web-api-hygiene-cleanup` | **Task**: T038 | **Date**: 2026-12-06
**Style**: ASD-STE100. Active voice. One term names one thing.
**Rule**: Each entry is valid only with owner, approver, rationale, risk assessment, ISO expiry date, and remediation plan. Open-ended waivers are prohibited. The sole repository owner approves every entry.
**Scope**: Touched auth and scoping surfaces only. No file under `src/` changed in this task. Runtime pins are cited from CE-015-01 and are not duplicated here.

## Active entries

### EX-015-T038-01 — CONV-009 singular authority check, keep-and-document

- **ID**: EX-015-T038-01
- **Principle**: III (explicit least-privilege authorization), XI (threat-model evidence).
- **Scope**: `RoleController.deleteRole` singular `can_delete_role` check against plural grants (`ROLES:DELETE`, `CAN_DELETE_ROLES`). Finding HYG-CONV-009.
- **Owner**: Hirekaan Micheal Hemen (sole repository owner). Technical owner: Defensive-Security Reviewer.
- **Approver**: Hirekaan Micheal Hemen (sole repository owner). Basis: owner ruling recorded 2026-12-06 (Option A, keep-and-document).
- **Rationale**: The check fails closed today (live probe returns `403 AUTHZ_FORBIDDEN`). Any spelling change alters authorization behavior and belongs in the dedicated auth and security follow-up specification, not in a hygiene feature. FR-010 forbids the silent change.
- **Risk assessment**: Low immediate risk. Deny-by-default holds, so no privilege widens. Residual risk is availability (legitimate role deletion is denied) plus alias drift confusing a future grant. Threat note TM-01 in `audit/threat-model.md` records the attacker view.
- **Expiry**: 2027-03-06
- **Remediation plan**: The follow-up auth and security specification rules defect-or-intended, applies the approved fix or documents intent, adds negative tests (authorized delete, unauthorized delete, cross-church denial with exact codes and zero side effects), and closes this entry.
- **Status**: **Active**

### EX-015-T038-02 — Invalid-enum 500 preservation on governance writes

- **ID**: EX-015-T038-02
- **Principle**: II (contract-first behavior), XI (exact error evidence).
- **Scope**: Governance write routes 22 and 26. Invalid enum values map explicitly to the current `500 INTERNAL_ERROR` shape. Finding HYG-CONV-010 follow-up, verification defect D4.
- **Owner**: Hirekaan Micheal Hemen (sole repository owner). Technical owner: Defensive-Security Reviewer.
- **Approver**: Hirekaan Micheal Hemen (sole repository owner). Basis: approved preservation decision recorded in T031 per FR-010 (no `500` to `400` change without a contract decision).
- **Rationale**: T031 typed all eight governance bodies and pinned the current `500` mapping so invalid values never surface as an unmapped exception. Normalizing to `400` changes the observable contract and needs an owner-approved contract decision with migration notes.
- **Risk assessment**: Low. The fixed `500` shape discloses no internals. The `500`-versus-`400` distinction is a minor oracle only. No state changes on the rejected path. Threat note TM-02 in `audit/threat-model.md` records the attacker view.
- **Expiry**: 2027-03-06
- **Remediation plan**: Owner approves the `500` to `400` normalization as a contract decision (routes 22, 26), T-implementation applies fixed `400` business shapes, contract and integration suites plus before/after comparison prove the delta, and this entry closes.
- **Status**: **Active**

## Owner rulings 2026-12-06 — D4-A, D5-A, D6-preserve-all

- **D4-A**: Owner rules KEEP current `500 INTERNAL_ERROR` shape on routes 22/26. Zero contract change in this feature. Closed under EX-015-T038-02 (expiry 2027-03-06). Invalid-enum `400` normalization queued for the dedicated API hardening follow-up specification.
- **D5-A**: Owner rules KEEP current framework-IAE echo as intentional vocabulary. Zero contract change in this feature. Boundary-validation hardening queued for the API hardening follow-up specification. Control stays TM-03.
- **D6-preserve-all**: Owner rules PRESERVE all five anomalies (A1, A2, Q1, A3, A4) byte-identical. Zero status-code or payload change in this feature. Status-code normalization (403/404/405) queued for the API hardening follow-up specification. Threat-model notes TM-04 through TM-08 record each ruling.

## Explicitly not exceptioned (with reason)

- **Framework-IAE boundary revert (D5)**: Not exceptioned. The revert preserves behavior per FR-010 and waives no gate. Threat note TM-03 is the control.
- **Preserved 500 anomalies A1, A2, Q1, A3, A4 (D6)**: Not exceptioned. Each path is byte-identical before and after with a fixed message. Preservation waives no gate. Normalization is a future contract decision with owner ruling, not a waived control. Threat notes TM-04 through TM-08 record each path.
- **S2 echo residual (LEAK-005)**: Not exceptioned. Error bodies use only the documented contract vocabulary, pinned by contract tests. No secret or personal data remains. Threat note TM-09 records the residual.
- **Log redaction (LEAK-001, LEAK-002, LEAK-003, LEAK-006, LEAK-007, LEAK-008, LEAK-009)**: Not exceptioned. All are remediated with green negative tests. No entry is needed.
- **Seeder and report-path handling (MAG-022)**: Not exceptioned. The destination is externalized, the file mode is owner-only, and secret scans are clean. Threat note TM-10 records the file-handling residual.
- **Runtime pins V-01–V-08**: Not exceptioned here. CE-015-01 in the constitution already records the deferral (expiry 2026-12-20). No duplicate entry is created. Threat note TM-11 cites it.
- **Build breakages D1, D2, D3**: Not exceptioned here. They are test and worktree-state defects outside the auth and scoping surfaces of this task. They belong to their owning follow-ups.
