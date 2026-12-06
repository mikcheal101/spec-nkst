# Threat-Model Notes — US3 Auth and Scoping Surfaces (T038)

**Feature**: `015-web-api-hygiene-cleanup` | **Task**: T038 | **Date**: 2026-12-06
**Style**: ASD-STE100. Active voice. One term names one thing.
**Scope**: Touched auth and scoping surfaces only. No file under `src/` changed in this task.
**Normative sources**: `spec.md` FR-010/FR-011/FR-012/FR-013, `plan.md`, `research.md` R-08/R-09, `audit/findings-us3-leaks.md`, `audit/findings-us3-conventions.md` (HYG-CONV-009–013), `audit/verification-us3.md` (D4–D6, A1/A2/Q1/A3/A4), `audit/exception-ledger.md` (owner rulings 2026-12-06: D4-A, D5-A, D6-preserve-all), constitution principles III, VIII, XI and CE-015-01.
**Attacker model**: Unauthenticated caller. Authenticated low-privilege caller. Cross-church caller with a valid token. Operator with log or file access. No attacker holds super-admin grant unless stated.
**Trust boundaries**: Filter permitAll plus method-level `@PreAuthorize`. Service-level scope checks. Redis session and blacklist state. Kafka consumer paths. Log sinks and response bodies. Seed credential file.

## TM-01 — CONV-009 singular authority check (keep-and-document)

- **Fact**: `RoleController.deleteRole` checks `hasAuthority('can_delete_role')` (singular). All granted authorities use plural forms (`can_view_roles`, `can_read_roles`, `can_update_roles`; seed key `ROLES:DELETE` with alias `CAN_DELETE_ROLES`). No source grants the singular string.
- **Effect**: The check never matches. Role deletion fails closed (deny-by-default). Live probe: `DELETE /api/v1/roles/999999` returns `403 AUTHZ_FORBIDDEN` before lookup.
- **Attacker view**: The mismatch grants nothing. An attacker cannot use it to delete a role. The residual risk is availability and confusion: legitimate deletion is denied, and alias drift can mask a future grant mistake.
- **Defense**: No runtime change in this feature per owner ruling 2026-12-06 (Option A). The dedicated auth and security follow-up specification owns the defect-or-intended ruling.
- **Ledger**: Exception entry EX-015-T038-01 in `audit/exception-ledger.md`.

## TM-02 — Invalid-enum 500 preservation (HYG-CONV-010 follow-up, D4)

- **Fact**: Governance write routes (22, 26) map invalid enum values explicitly to the current `500 INTERNAL_ERROR` shape. T031 typed the bodies and pinned the mapping. No `500` to `400` change occurred per FR-010.
- **Attacker view**: An attacker who sends an invalid enum learns only the fixed `500` shape. The `500`-versus-`400` distinction is a minor oracle: it tells the caller that enum parsing failed. The fixed message discloses no broker, storage, or constraint detail. No state changes on the rejected path.
- **Defense**: Boundary `@Valid` typing plus explicit mapping plus contract suites (203 governance and contract tests green post-T031). Normalization to `400` needs an owner-approved contract decision. Owner ruling 2026-12-06 (D4-A): KEEP `500` in this feature; `400` normalization queued for the API hardening follow-up specification.
- **Ledger**: Exception entry EX-015-T038-02 in `audit/exception-ledger.md`.

## TM-03 — Framework-IAE boundary revert (D5)

- **Fact**: S2 `handleIllegalArgumentException` hardening was reverted per FR-010 after it broke `SubChurchAdminAssignmentIntegrationTest`. Every current IAE throw site uses fixed vocabulary. The revert record sits in `baseline-api-service.md` section 5.
- **Attacker view**: Current throw sites disclose only fixed vocabulary. Residual risk is future code: a new IAE throw site with free-form text would echo verbatim into the `400` body.
- **Defense**: Any new boundary validation is an owner-approved contract change. Pre-merge review must grep for new `throw new IllegalArgumentException` sites with non-fixed text. Owner ruling 2026-12-06 (D5-A): KEEP current echo as intentional vocabulary in this feature; hardening queued for the API hardening follow-up specification.
- **Ledger**: Not exceptioned. The revert preserves behavior per FR-010. No gate is waived. The note above is the control.

## TM-04 — A1: `GET /api/v1/roles/999999` returns 500

- **Fact**: Reproduced byte-identical before and after. Fixed message "An unexpected error occurred", code `INTERNAL_ERROR`. No `ResourceNotFound` to `404` mapping exists on this path.
- **Attacker view**: The caller learns only that the lookup failed. The `500`-instead-of-`404` distinction reveals a missing mapping, not data. No state changes.
- **Defense**: Fixed message. Normalization to `404` needs an owner ruling as a contract change.
- **Ledger**: Not exceptioned. Behavior is preserved per FR-010. No gate is waived.

## TM-05 — A2: `GET /api/v1/system-configurations` returns 500

- **Fact**: Reproduced byte-identical before and after. Cause is undetermined. The fixture caller is church-admin level. A super-admin-caller re-probe is still open.
- **Attacker view**: Same disclosure profile as TM-04 (fixed shape, no data). Added uncertainty: the cause is unknown, so no ruling on authorization interaction is possible yet.
- **Defense**: No change without a super-admin re-probe plus an owner ruling.
- **Ledger**: Not exceptioned. Behavior is preserved per FR-010. No gate is waived.

## TM-06 — Q1: `POST /api/v1/roles` returns 500

- **Fact**: Reproduced byte-identical before and after. Generic-handler quirk. Normalization to `405` is a contract change.
- **Attacker view**: The caller learns only the fixed `500` shape. No state changes.
- **Defense**: Fixed message. `405` normalization needs an owner ruling as a contract change.
- **Ledger**: Not exceptioned. Behavior is preserved per FR-010. No gate is waived.

## TM-07 — A3: `POST /api/v1/admin/search/reindex` returns 500 as church-admin

- **Fact**: Reproduced byte-identical before and after. Message is fixed ("…Please try again later."). Super-admin versus unprivileged re-probe is still open.
- **Attacker view**: Privileged-operation error path. Unprivileged callers must still receive exact denial codes. Any normalization must first pin the `403` behavior for callers without grant.
- **Defense**: No change without role-differentiated re-probes plus an owner ruling.
- **Ledger**: Not exceptioned. Behavior is preserved per FR-010. No gate is waived.

## TM-08 — A4: `GET /api/v1/announcements/999999` returns 500

- **Fact**: Reproduced byte-identical before and after. No `ResourceNotFound` to `404` mapping exists on this path. Same shape as TM-04.
- **Attacker view**: The caller learns only that the lookup failed. No state changes.
- **Defense**: Fixed message. Normalization to `404` needs an owner ruling as a contract change.
- **Ledger**: Not exceptioned. Behavior is preserved per FR-010. No gate is waived.

## TM-09 — S2 echo residual (LEAK-005 calibrated per convention pins)

- **Fact**: `handleNotFoundException` and `handleBadException` keep the documented resource vocabulary (resource name plus id from the path). `handleIllegalArgumentException` hardening was reverted (see TM-03). `handleKafkaMessagingException` returns fixed `SERVICE_UNAVAILABLE` text (LEAK-004). Negative test `NotFoundAndBadRequestUseFixedMessagesTest` pins the documented-vocabulary property.
- **Attacker view**: Error bodies disclose resource names and path ids that the caller already supplied. They disclose no broker hosts, topics, partitions, storage constraints, or field internals. Search logs carry normalized query length plus result counts, never raw query text. Promotion logs carry member id plus outcome only. Member creation logs carry church scope plus created member id only.
- **Defense**: Contract tests pin the vocabulary (`MemberScopingContractTest`, `ChurchListSearchContractTest`, baseline routes 35 and 45). Member ids in logs are operational keys, not personal data beyond the linkage already authorized for the caller.
- **Ledger**: Not exceptioned. The vocabulary is the recorded contract. No secret or personal data remains in the bodies or logs.

## TM-10 — Seeder and report-path handling (MAG-022)

- **Fact**: `Seeder.emitSeedCredential` writes the plaintext only to an owner-read and owner-write file and logs only the file path. `writeReport` destination now binds `auth.seed.reconciliation-report-path` (default preserves the exact previous location). Shipped configuration sets the same value.
- **Attacker view**: Logs disclose a file path, not credential material. The file itself holds sensitive material at rest. Risk concentrates on file handling: permissions, retention, and operator access.
- **Defense**: Owner-only file mode. Gitignore coverage for generated credential material. Env-only handling for password material. No committed secrets (verified by secret scans in `verification-us3.md` section 7).
- **Ledger**: Not exceptioned. Handling is remediated and scanned. No gate is waived.

## TM-11 — Runtime pins (CE-015-01, reference only)

- **Fact**: Node 26 LTS and Java 25 LTS pins (violations V-01–V-08 in `audit/toolchain.md`) are deferred to a dedicated migration specification. CE-015-01 is Active with expiry 2026-12-20. This task makes no runtime change.
- **Attacker view**: No new attack surface arises from this deferral. Hygiene gates must still run under the pinned runtimes at release.
- **Ledger**: Not exceptioned here. CE-015-01 already records the deferral. No duplicate entry is created.
