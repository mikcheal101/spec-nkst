# Findings US3 — DTO / Validation / Error Convention Drift (T028)

**Feature**: `015-web-api-hygiene-cleanup` | **Task**: T028 | **Date**: 2026-12-06
**Scope**: `src/api/` read-only audit against `audit/conventions/convention-*.json` (T008 records).
**Method**: No file under `src/` was changed. Each drift record names the location, the violated record, and the disposition: true drift (unify in T031) or semantic difference (propose adding to `intentionalDifferences`, never silently unify).
**Auth rule**: The `/api/v1/auth/**` permitAll filter plus method-level `@PreAuthorize` pattern and the dual `DOMAIN:ACTION` vs `can_verb_domain` authority styles are recorded factually. No finding below normalizes them except HYG-CONV-009, which is escalated, not altered.

## Service S1 — announcement (owner: Backend Senior)

### HYG-CONV-001
- **surface**: `backend:src/api/announcement/src/main/java/com/mikkytrionze/announcement/api/AnnouncementController.java:60`
- **category**: `convention-drift`
- **severity**: `major`
- **description**: `updateAnnouncement` accepts `@RequestBody UpdateAnnouncementRequest` without `@Valid`. `createAnnouncement` on the same controller applies `@Valid`. Invalid update payloads bypass boundary validation.
- **remediation**: Unify in T031 to FR-011 (add `@Valid` on the update body). T031 must record the invalid-path behavior change and prove it with contract and integration suites plus before/after comparison per FR-010.
- **owner**: Backend Senior
- **acceptanceCriterion**: Invalid update payloads fail with code `VALIDATION_ERROR` and the `fieldErrors` shape named in `convention-announcement.json`.
- **verification**: targeted: `AnnouncementController` validation tests; gate: contract and integration suites, before/after comparison.
- **status**: `open`
- **disposition**: True drift. Violates validationStyle (`@Valid` on RequestBody parameters at the controller boundary).

### HYG-CONV-002
- **surface**: `backend:src/api/announcement/src/main/java/com/mikkytrionze/announcement/api/request/UpdateAnnouncementRequest.java:35`
- **category**: `convention-drift`
- **severity**: `minor`
- **description**: `UpdateAnnouncementRequest.expiresAt` uses `@Future`. `CreateAnnouncementRequest.expiresAt` uses `@FutureOrPresent`. The record names `@FutureOrPresent`. The check is latent until HYG-CONV-001 is fixed.
- **remediation**: Unify in T031 to FR-011 (one annotation for both requests). T031 must record the chosen annotation as a contract decision per FR-010.
- **owner**: Backend Senior
- **acceptanceCriterion**: Both announcement requests apply the same temporal constraint to `expiresAt`.
- **verification**: targeted: request validation unit tests; gate: integration suite, before/after comparison.
- **status**: `open`
- **disposition**: True drift. Violates validationStyle (`@FutureOrPresent` on `expiresAt`).

### HYG-CONV-003
- **surface**: `backend:src/api/announcement/src/main/java/com/mikkytrionze/announcement/api/AnnouncementController.java:47,67`
- **category**: `convention-drift`
- **severity**: `minor`
- **description**: `count` returns `Map<String, Long>` and `deleteAnnouncement` returns `Boolean`. The record states response objects use Lombok Data classes (`AnnouncementResponse`).
- **remediation**: Unify in T031 to FR-011 with typed responses that preserve the exact wire shape, or record as intentional with owner approval. No shape change without a contract decision per FR-010.
- **owner**: Backend Senior
- **acceptanceCriterion**: Every announcement response follows the recorded dtoStyle or cites an approved intentional difference.
- **verification**: targeted: controller tests; gate: contract suite, before/after comparison.
- **status**: `open`
- **disposition**: True drift. Violates dtoStyle (typed response objects).

## Service S2 — api-service (owner: Backend Principal)

### HYG-CONV-004
- **surface**: `backend:src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/api/request/MemberRequest.java:11`
- **category**: `convention-drift`
- **severity**: `minor`
- **description**: `MemberRequest` uses `@Getter/@Setter`. All sibling requests (`UpdateMemberRequest`, `ChurchRequest`, `PastorRequest`, `MakeDeaconRequest`, `MakeElderRequest`, `ProfileRequest`) use `@Data`. `SubChurchAdminAssignmentRequest` uses plain `@Builder` while siblings use `@Builder(toBuilder = true)`. The `churchId` message is `MEMBER_CHURCH_REQUIRED` in `MemberRequest` and `Church ID is required!` in `UpdateMemberRequest`.
- **remediation**: Unify in T031 to FR-011 (one Lombok style, one Builder form, one message per field). Wire output is unchanged.
- **owner**: Backend Principal
- **acceptanceCriterion**: All api-service requests share one Lombok and Builder form with consistent messages.
- **verification**: targeted: compilation plus dto unit tests; gate: full unit suite.
- **status**: `remediated`
- **disposition**: True drift. Violates dtoStyle (uniform Lombok request classes with Builder support).

- **t031Evidence**: Lombok/Builder forms unified in T031 (2026-12-06): `MemberRequest` to `@Data`, `SubChurchAdminAssignmentRequest` to `@Builder(toBuilder = true)`. The two `churchId` messages intentionally NOT unified (either change alters the 400 body; owner approval required per FR-010); recorded in `convention-api-service.json` intentionalDifferences. Compilation plus dto/unit suites green; wire output unchanged.

### HYG-CONV-005
- **surface**: `backend:src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/profile/api/request/ProfileRequest.java:28-34`
- **category**: `convention-drift`
- **severity**: `major`
- **description**: Contact format rules differ per request. `ProfileRequest.tel` enforces a format pattern and `emailAddress` enforces `@Email` plus `@Size`. `MemberRequest.tel` and `emailAddress` enforce only `@NotBlank`. `ChurchRequest.emailAddress`, `telNumber`, and `status` carry no constraints.
- **remediation**: Unify in T031 to FR-011 (one format rule per logical field). Stricter rules reject previously accepted payloads, so T031 must treat the choice as a contract decision per FR-010 with before/after evidence.
- **owner**: Backend Principal
- **acceptanceCriterion**: Identical logical fields apply identical format constraints across all api-service requests.
- **verification**: targeted: request validation tests; gate: contract and integration suites, before/after comparison.
- **status**: `open`
- **disposition**: True drift. Violates validationStyle (bean constraints on request fields at the boundary).

- **t031Evidence**: No code change in T031 per the FR-010 semantic-difference rule: aligning format rules would change accept/reject behavior (contract change). Recorded in `convention-api-service.json` intentionalDifferences with rationale. Finding left open for owner ruling.

### HYG-CONV-006
- **surface**: `backend:src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/church/api/UserChurchScopeController.java:25,33`
- **category**: `convention-drift`
- **severity**: `major`
- **description**: `add` accepts a raw `Map<String, Long>` body with no `@Valid`. `list` returns `List<Map<String, Object>>`. A missing `churchId` fails outside the recorded `400 VALIDATION_ERROR` plus `fieldErrors` shape.
- **remediation**: Unify in T031 to FR-011 (typed request with bean constraints, typed response) while preserving exact status codes and shapes per FR-010.
- **owner**: Backend Principal
- **acceptanceCriterion**: Both endpoints use typed DTOs and invalid bodies fail with the service validation shape.
- **verification**: targeted: controller tests; gate: contract and integration suites, before/after comparison.
- **status**: `remediated`
- **disposition**: True drift. Violates dtoStyle and validationStyle.

- **t031Evidence**: Typed in T031 (2026-12-06): new `AddChurchScopeRequest` (`@NotNull churchId`, `@Valid` boundary) and `UserChurchScopeResponse` (identical JSON keys `id,userId,churchId,churchName`). F1 baseline appended to `baseline-api-service.md` §5 plus index log before the change: success/404 paths unchanged; missing-`churchId` now fails `400 VALIDATION_ERROR` instead of `500` (recorded contract decision per FR-011). Controller/contract suites green.

### HYG-CONV-007
- **surface**: `backend:src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/member/api/request/UpdateMemberRequest.java`
- **category**: `convention-drift`
- **severity**: `minor`
- **description**: `UpdateMemberRequest` omits `tel` and `emailAddress`, which `MemberRequest` requires. Contact changes have no member-scoped update path; the profile endpoint owns them.
- **remediation**: Propose adding to `intentionalDifferences` in T031 (contact lifecycle owned by the profile endpoint). Never silently unify. Unification needs owner approval as a contract change per FR-010.
- **owner**: Backend Principal
- **acceptanceCriterion**: The omission is either unified by owner-approved contract change or recorded as intentional with rationale.
- **verification**: targeted: service review; gate: integration suite, before/after comparison.
- **status**: `open`
- **disposition**: Semantic-difference proposal. Do not unify without owner approval.

- **t031Evidence**: No code change in T031. Recorded in `convention-api-service.json` intentionalDifferences (contact lifecycle owned by the profile endpoint). Finding left open for owner ruling.

### HYG-CONV-008
- **surface**: `backend:src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/deacon/api/DeaconController.java:80`
- **category**: `convention-drift`
- **severity**: `minor`
- **description**: `updateDeacon` reuses the member-shaped `UpdateMemberRequest` as the deacon-update body, so deacon updates require member fields.
- **remediation**: Propose adding to `intentionalDifferences` in T031 (deacon update is a member update in this bounded context). Never silently unify. A dedicated shape needs owner approval as a contract change per FR-010.
- **owner**: Backend Principal
- **acceptanceCriterion**: The reuse is either replaced by owner-approved contract change or recorded as intentional with rationale.
- **verification**: targeted: service review; gate: integration suite, before/after comparison.
- **status**: `open`
- **disposition**: Semantic-difference proposal. Do not unify without owner approval.

- **t031Evidence**: No code change in T031. Recorded in `convention-api-service.json` intentionalDifferences (deacon update is a member update in this bounded context). Finding left open for owner ruling.

## Service S3 — auth (owner: Defensive-Security Reviewer)

### HYG-CONV-009
- **surface**: `backend:src/api/auth/src/main/java/com/mikkytrionze/auth/roles/api/RoleController.java:71`
- **category**: `convention-drift`
- **severity**: `blocker`
- **description**: `deleteRole` requires `hasAuthority('can_delete_role')` (singular). Every sibling check and every granted authority uses the plural form (`can_view_roles`, `can_read_roles`, `can_update_roles`; seed key `ROLES:DELETE` with legacy alias `CAN_DELETE_ROLES`). No source in the repository grants the singular string, so the check cannot match the granted authorities and role deletion is denied by default.
- **remediation**: Owner ruling recorded 2026-12-06 (Option A): keep-and-document for the dedicated auth and security follow-up specification. Runtime authorization behavior stays unchanged in this hygiene feature. Role deletion remains fail-closed deny-by-default. The follow-up specification owns the defect-or-intended ruling with threat-model note and exception-ledger entry.
- **owner**: Defensive-Security Reviewer
- **acceptanceCriterion**: The mismatch is documented exactly (singular `can_delete_role` check against `ROLES:DELETE` / `CAN_DELETE_ROLES` grants) and referred to the follow-up specification with no runtime change here.
- **verification**: targeted: findings-ledger review against the follow-up specification intake; gate: consolidation traceability shows this finding referred, not remediated.
- **status**: `open`
- **disposition**: KEEP-AND-DOCUMENT per owner ruling 2026-12-06. No normalization in T031. Referred to the dedicated auth and security follow-up specification.

### HYG-CONV-010
- **surface**: `backend:src/api/auth/src/main/java/com/mikkytrionze/auth/user/api/UserGovernanceController.java:35,50,74,82`
- **category**: `convention-drift`
- **severity**: `major`
- **description**: Six write routes accept raw `Map` bodies with no `@Valid` and no bean constraints, against the recorded boundary-validation style. Invalid enum strings reach `AccountStatus.valueOf` and `ERole.valueOf`; the resulting `IllegalArgumentException` has no handler in the auth `GlobalExceptionHandler` and falls through to `500 INTERNAL_ERROR` instead of a `400` business or validation shape.
- **remediation**: Unified in T031 (2026-12-06) to FR-011: `ProvisionUserRequest`, `StepUpTokenBody`, `SetStatusBody`, `SetDirectPermissionsBody` with `@Valid` on every body; explicit enum parsing maps invalid values to the current `500 INTERNAL_ERROR` shape (no `500`→`400` change per FR-010 — recorded as follow-up below). `String.valueOf` step-up coercion preserved exactly.
- **owner**: Defensive-Security Reviewer
- **acceptanceCriterion**: All eight user-governance routes validate at the boundary and invalid values never surface as an unmapped exception.
- **verification**: targeted: contract + governance integration suites (203 tests green post-T031, incl. `IdentityCredentialsContractTest`, `GatedTokenContractTest`, `AuthGovernanceIntegrationTest`); gate: auth contract and integration suites, before/after comparison in T033.
- **status**: `remediated`
- **followUp**: Invalid-enum `500 INTERNAL_ERROR` → `400` normalization needs an owner-approved contract decision (routes 22, 26). Left open by design.
- **disposition**: True drift. Violates dtoStyle (typed request objects) and validationStyle (boundary `@Valid`).

### HYG-CONV-011
- **surface**: `backend:src/api/auth/src/main/java/com/mikkytrionze/auth/user/api/StepUpController.java:34`
- **category**: `convention-drift`
- **severity**: `minor`
- **description**: `stepUp` accepts a raw `Map<String, String>` body and returns a raw `Map<String, Object>`. `SystemConfigurationController.upsert` accepts a raw `Map<String, String>` body. The record names typed requests and responses. `upsert` partly compensates with an explicit `400 VALIDATION_ERROR` for a missing value; `stepUp` null-guards authentication with `AUTH_UNAUTHORIZED`.
- **remediation**: Unified in T031 (2026-12-06) to FR-011: `StepUpRequest` (nullable `password`, absent still `401 AUTH_STEP_UP_INVALID`), `StepUpResponse` record (identical JSON shape), `SystemConfigUpsertRequest` with description key-presence tracking (explicit-null clears, absent key keeps — matches `getOrDefault` exactly) and the identical `400 VALIDATION_ERROR` for blank value.
- **owner**: Defensive-Security Reviewer
- **acceptanceCriterion**: Both endpoints use typed DTOs with unchanged wire shapes and codes.
- **verification**: targeted: contract suites post-T031 (`IdentityCredentialsContractTest`, `GatedTokenContractTest` green); gate: auth integration suite, before/after comparison in T033.
- **status**: `remediated`
- **disposition**: True drift. Violates dtoStyle.

### HYG-CONV-012
- **surface**: `backend:src/api/auth/src/main/java/com/mikkytrionze/auth/user/api/request/ChangePasswordRequest.java`
- **category**: `convention-drift`
- **severity**: `minor`
- **description**: `ChangePasswordRequest` (authenticated profile change) has no confirmation field, while `FirstLoginChangePasswordRequest` requires `confirmPassword`. The profile flow carries a `stepUpToken` instead.
- **remediation**: Propose adding to `intentionalDifferences` in T031 (unguided mandatory first-login rotation needs confirmation; authenticated self-service uses step-up). Never silently unify. Adding a field is a contract change per FR-010.
- **owner**: Defensive-Security Reviewer
- **t031Note**: Proposal recorded in `convention-auth.json` intentionalDifferences by T031 (2026-12-06). No code change. Left open by design pending owner approval.
- **owner**: Defensive-Security Reviewer
- **acceptanceCriterion**: The asymmetry is either unified by owner-approved contract change or recorded as intentional with rationale.
- **verification**: targeted: service review; gate: auth integration suite, before/after comparison.
- **status**: `open`
- **disposition**: Semantic-difference proposal. Do not unify without owner approval.

### HYG-CONV-013
- **surface**: `backend:src/api/auth/src/main/java/com/mikkytrionze/auth/user/api/MeController.java:24`
- **category**: `convention-drift`
- **severity**: `minor`
- **description**: `permissions` returns a raw `Map<String, Object>` instead of a typed response object named by the record.
- **remediation**: Unified in T031 (2026-12-06) to FR-011: `PermissionsResponse` record (`userId`, `permissionEpoch`, `roles`, `permissions`) with the identical JSON shape.
- **owner**: Defensive-Security Reviewer
- **acceptanceCriterion**: The endpoint follows the recorded dtoStyle.
- **verification**: targeted: contract suites post-T031 (route 15 LIVE cases green); gate: auth contract suite, before/after comparison in T033.
- **status**: `remediated`
- **disposition**: True drift. Violates dtoStyle.

## Recorded-as-factual (no drift, do not unify in T031)

- Dual authority-string styles (`DOMAIN:ACTION` vs `can_verb_domain`) are active runtime aliases. Recorded in `convention-auth.json` intentional differences. T031 owns unification.
- `/api/v1/auth/**` and `/api/v1/roles/**` permitAll at the filter with protection by method-level `@PreAuthorize` (routes 7-13, 16-19). Documented in `backend-inventory.md` section 4.2. No hygiene change may weaken this arrangement.
- `OnboardingProfileRequest` carries no bean constraints and `updateProfile` takes it without `@Valid`. The null-rejected plus empty-string-sentinel semantics are recorded intentional differences. Service-side gate stays.
- `SignInRequest.isMobileAuthentication` builder default, `Internal*Request` records vs public Data classes, step-up `AUTH_STEP_UP_INVALID` vs sign-in `AUTH_INVALID_CREDENTIALS`, and `ApiException` caller-supplied codes are recorded intentional differences.
- Cross-service envelope-type differences (announcement record, api-service `@Data` class, auth `ApiErrorResponse` record) are recorded intentional with equal JSON output. Do not merge handlers.

## F1 baseline note

T028 is read-only. No route, handler, DTO, auth rule, or status code was added, removed, or changed. No F1 baseline append is required. `audit/baseline/baseline-index.md` was re-read before writing this file; the extension log remains untouched.
