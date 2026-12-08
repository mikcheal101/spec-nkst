# Quickstart and Validation Guide

**Feature**: `019-member-mobile-onboarding` | **Date**: 2026-12-07

This guide validates the feature end to end with the real stack. It uses the mobile app, the auth service, and the API service. Each scenario states exact commands and expected outcomes. Run each scenario after implementation.

Read [spec.md](./spec.md) for requirements. Read contracts in `./contracts/` for request and response shapes. Read `./data-model.md` for status values and field rules. This guide duplicates no contract body and no schema body.

Prior art: `specs/011-member-onboarding-hardening/quickstart.md`. This guide keeps the same validation style: exact commands, exact expected outcomes, and checklists.

---

## 1. Prerequisites

You need the full stack:

- MySQL, Redis, Kafka.
- `auth` service on `http://localhost:81`.
- `api-service` on `http://localhost:82`.
- Mobile app built from one shared codebase.
- Test targets: one iOS simulator and one Android emulator.
- Reference device profile for SC-001 timing: one iOS simulator (iPhone) and one Android emulator (Pixel) on a standard network.
- Fixture: two churches (Church A and Church B).
- Fixture: one provisioned member in Church A with a system-generated username and a temporary password.
- Fixture: one admin account with rights to approve and reject.
- Test photo files: one valid JPG, one `.txt` file, one JPG larger than 5 MB, one JPG smaller than 10 KB.

Rules for this validation:

- The temporary password expires 7 days after provisioning.
- The rotation password needs a minimum of 12 characters with upper case, lower case, digit, and special character.
- The photo accepts only JPG, JPEG, PNG, and WEBP. Size limits are 10 KB minimum and 5 MB maximum.
- Status values are only `onboarding_incomplete`, `pending_verification`, `verified`, and `rejected`.
- Restricted features are church-scoped contributions plus restricted member directory and workflows.

---

## 2. Setup commands

Run setup from the repository root.

```bash
cp .env.example .env
docker compose up -d --build
docker compose ps
```

Confirm health:

```bash
curl -fsS http://localhost:81/actuator/health | jq .
curl -fsS http://localhost:82/actuator/health | jq .
```

Provision fixtures through the admin path. Do not insert credentials by hand.

```bash
# Provision Church A, Church B, one member, and one admin.
# Record the member username and the one-time temporary password.
# Record the admin token as ADMIN_TOKEN.
```

Expected:

- Both services report `UP`.
- The member row exists with status `onboarding_incomplete`.
- The temporary password appears only once in the provisioning response.
- No log contains the temporary password.

Clean-room reset (destroys local data):

```bash
docker compose down -v
docker compose up -d --build
```

---

## 3. Scenario 1 — First login lands on forced rotation

Goal: prove the member reaches rotation and nothing else.

```bash
curl -s -X POST http://localhost:81/api/v1/auth/sign-in \
  -H 'content-type: application/json' \
  -d '{"username":"<member-username>","password":"<temporary-password>"}' | jq '.securityState'
```

Expected:

- Sign-in succeeds.
- The app shows the rotation screen.
- The app blocks onboarding routes.
- The app blocks all authenticated routes.
- A direct call to any onboarding contract returns denial and changes no state.

Checklist:

- [ ] Rotation screen appears and no other mobile route opens.
- [ ] Direct API bypass without rotation fails closed.
- [ ] Wrong username or wrong temporary password denies access and discloses no account existence.
- [ ] Expired temporary password denies access and requires admin re-provisioning.

---

## 4. Scenario 2 — Rotation with 12-character complex password unlocks onboarding

Goal: prove only a valid complex password completes rotation.

```bash
# Reject: reuse of the temporary password.
curl -s -X POST http://localhost:81/api/v1/auth/first-login/change-password \
  -H "authorization: Bearer <member-token>" -H 'content-type: application/json' \
  -d '{"currentPassword":"<temporary-password>","newPassword":"<temporary-password>","confirmPassword":"<temporary-password>"}' | jq .

# Reject: weak password.
curl -s -X POST http://localhost:81/api/v1/auth/first-login/change-password \
  -H "authorization: Bearer <member-token>" -H 'content-type: application/json' \
  -d '{"currentPassword":"<temporary-password>","newPassword":"short1!A","confirmPassword":"short1!A"}' | jq .

# Accept: 12-character complex password.
curl -s -X POST http://localhost:81/api/v1/auth/first-login/change-password \
  -H "authorization: Bearer <member-token>" -H 'content-type: application/json' \
  -d '{"currentPassword":"<temporary-password>","newPassword":"NewPassw0rd!x","confirmPassword":"NewPassw0rd!x"}' | jq .
```

Expected:

- Reuse of the temporary password fails and the gate stays active.
- Short or simple passwords fail with a specific complexity reason.
- The valid 12-character password succeeds.
- The old temporary password no longer works.
- The app opens onboarding after rotation.
- One audit event records the rotation outcome with no plaintext password.

Checklist:

- [ ] Rotation gate stays active until one valid rotation succeeds.
- [ ] App restart before rotation shows the rotation screen again.
- [ ] Audit log contains no password and no token.

---

## 5. Scenario 3 — Draft save and resume

Goal: prove partial work survives and restores.

Steps:

1. Sign in with rotated credentials.
2. Open onboarding.
3. Enter address only. Upload no photo.
4. Save the draft.
5. Close the app.
6. Reopen onboarding.

Expected:

- Save succeeds with missing required fields allowed in a draft.
- Reopen restores all saved address values.
- The photo step shows `missing`.
- The status stays `onboarding_incomplete`.

Checklist:

- [ ] All entered values persist after close and reopen.
- [ ] Saved photo reference shows a preview after resume.
- [ ] A member with no draft starts from an empty state.
- [ ] No status change occurs on draft save.

---

## 6. Scenario 4 — Invalid and oversized photo rejection

Goal: prove photo rules hold on client and server.

Steps:

1. Attempt upload of a `.txt` file.
2. Attempt upload of a JPG larger than 5 MB.
3. Attempt upload of a JPG smaller than 10 KB.
4. Upload one valid JPG.

Expected:

- The `.txt` file fails and states accepted types: JPG, JPEG, PNG, WEBP.
- The file larger than 5 MB fails and states the 5 MB limit.
- The file smaller than 10 KB fails and states the 10 KB minimum.
- Each rejection keeps the prior valid draft unchanged.
- The valid JPG uploads and shows a preview.

Checklist:

- [ ] Server rejects each invalid file even when client validation passes.
- [ ] No partial media record becomes visible after a dropped upload.
- [ ] A repeat upload of the same valid file creates no duplicate media object.

---

## 7. Scenario 5 — Submit moves the profile to `pending_verification` and shows the status screen

Goal: prove complete submit triggers verification.

Steps:

1. Complete all required fields: photo, street, city, state, country, baptism status with date and place when `baptized`, communicant status with date and place when `communicant`.
2. Submit the profile.
3. Reopen the app.

```bash
curl -s http://localhost:82/api/v1/members/me/verification-status \
  -H "authorization: Bearer <member-token>" | jq .
```

Expected:

- Submit succeeds once.
- Status becomes `pending_verification`.
- The app shows the status screen with wait guidance.
- A retry after a network drop creates no duplicate profile and no duplicate media object.
- A submit with a missing required field fails, lists each missing field, and changes no status.
- A duplicate phone or duplicate email in any church fails, names the field, and states the value already exists.

Checklist:

- [ ] Status screen is readable and actionable at 375 px width.
- [ ] A `pending_verification` member cannot edit onboarding fields and cannot resubmit.
- [ ] Screens work down to 375 px with no horizontal overflow and no clipped controls.

---

## 8. Scenario 6 — Restricted-feature denial while pending

Goal: prove gating holds in navigation and in backend.

Steps:

1. Keep status at `pending_verification`.
2. Select contributions in app navigation.
3. Select restricted member directory in app navigation.
4. Select a restricted workflow in app navigation.
5. Repeat each access as a direct API call.

```bash
curl -s -X POST http://localhost:82/api/v1/members/me/verification/access \
  -H "authorization: Bearer <member-token>" -H 'content-type: application/json' \
  -d '{"feature":"contributions","churchId":<church-A-id>}' | jq .
# expect 403 STATUS_GATED

curl -s -X POST http://localhost:82/api/v1/members/me/verification/access \
  -H "authorization: Bearer <member-token>" -H 'content-type: application/json' \
  -d '{"feature":"directory_restricted","churchId":<church-A-id>}' | jq .
# expect 403 STATUS_GATED

curl -s -X POST http://localhost:82/api/v1/members/me/verification/access \
  -H "authorization: Bearer <member-token>" -H 'content-type: application/json' \
  -d '{"feature":"workflows_restricted","churchId":<church-A-id>}' | jq .
# expect 403 STATUS_GATED
```

Expected:

- The app blocks each restricted feature and shows the status screen.
- Each direct API call returns `403`.
- No restricted data leaks in any response body.

Checklist:

- [ ] 100% of pending access attempts fail closed in app and in backend.
- [ ] Missing or unknown status also denies restricted access.
- [ ] Each denial records an audit event.

---

## 9. Scenario 7 — Admin approve moves the member to `verified` and grants restricted access

Goal: prove approval unlocks church-scoped features.

```bash
curl -s -X POST http://localhost:82/api/v1/admin/members/<member-id>/approve \
  -H "authorization: Bearer $ADMIN_TOKEN" -H 'content-type: application/json' \
  -d '{}' | jq .

curl -s http://localhost:82/api/v1/members/me/verification-status \
  -H "authorization: Bearer <member-token>" | jq .
```

Then open contributions, restricted directory, and workflows in the app.

Expected:

- Status becomes `verified`.
- One audit event records actor, time, and new status.
- The member opens contributions within Church A scope.
- The member opens restricted directory and workflows within Church A scope.

Checklist:

- [ ] Only an admin can apply the approve transition.
- [ ] An invalid transition such as `verified` to `pending_verification` fails and keeps current status.
- [ ] Verified access works on iOS and Android targets.

---

## 10. Scenario 8 — Admin reject with reason leads to correction and resubmit

Goal: prove rejection guides the member back to pending.

```bash
# Reject without a reason: must fail.
curl -s -X POST http://localhost:82/api/v1/admin/members/<member-id>/reject \
  -H "authorization: Bearer $ADMIN_TOKEN" -H 'content-type: application/json' \
  -d '{"reasons":[]}' | jq .

# Reject with at least one reason: must succeed.
curl -s -X POST http://localhost:82/api/v1/admin/members/<member-id>/reject \
  -H "authorization: Bearer $ADMIN_TOKEN" -H 'content-type: application/json' \
  -d '{"reasons":["Photo is not legible"],"correctionSteps":["Upload a clear JPG passport photo"]}' | jq .
```

Steps:

1. Reopen the app as the rejected member.
2. Correct the stated issue.
3. Resubmit.

Expected:

- Reject without a reason fails and keeps `pending_verification`.
- Reject with a reason sets status to `rejected`.
- The app shows rejection reasons, correction steps, and a resubmit action.
- One audit event records actor, time, and reasons.
- Correction plus resubmit returns status to `pending_verification`.
- A double-tap on resubmit creates one pending request and one audit event.

Checklist:

- [ ] 100% of rejections show at least one reason; correction steps optional (null/empty renders as `[]`) per T148.
- [ ] 100% of resubmits return the member to `pending_verification`.
- [ ] Network loss during resubmit keeps prior status and shows a retry action.

---

## 11. Scenario 9 — Cross-church access denial

Goal: prove church scope isolation.

```bash
curl -s -X POST http://localhost:82/api/v1/members/me/verification/access \
  -H "authorization: Bearer <member-token>" -H 'content-type: application/json' \
  -d '{"feature":"contributions","churchId":<church-B-id>}' | jq .
# expect 403 CROSS_CHURCH_DENIED

curl -s -X POST http://localhost:82/api/v1/members/me/verification/access \
  -H "authorization: Bearer <member-token>" -H 'content-type: application/json' \
  -d '{"feature":"directory_restricted","churchId":<church-B-id>}' | jq .
# expect 403 CROSS_CHURCH_DENIED
```

Expected:

- A Church A member receives `403` for Church B member data.
- A Church A member receives `403` for Church B contributions.
- Each denial records an audit event.
- Zero cross-church data disclosures occur.

Checklist:

- [ ] Scope derives from verified principal claims on every request.
- [ ] A duplicate phone or email in a different church is rejected as a conflict; cross-church read remains denied.

---

## 12. Automated tests

Run tests after implementation. Constitution gates require at least 95% per layer, mobile E2E on iOS and Android targets, cross-stack E2E from client through API, and negative security tests.

```bash
cd src/mobile && npm run lint && npx tsc --noEmit
cd src/api && ./mvnw -q -pl auth,api-service verify
```

Mobile E2E:

```bash
# Run the mobile suite on the iOS target, then on the Android target.
# Cover rotation gate, draft resume, photo rejection, submit, status screens,
# approve path, reject path, resubmit path, and cross-church denial.
```

Cross-stack E2E from client through API:

```bash
# Exercise first login, rotation, onboarding submit, approve, and restricted
# access from the mobile client through auth and api-service.
# Include direct-API bypass attempts and expired-credential attempts.
```

Retain JUnit, Vitest, mobile E2E, and Playwright reports, coverage summaries, audit rows, and the log scan that proves no credential leakage. Store evidence under `specs/019-member-mobile-onboarding/` or the CI artifact location.

---

## 13. Troubleshooting

| Symptom | Likely cause | Resolution |
| ------- | ------------ | ---------- |
| Temporary password never works | Password expired after 7 days or already replaced | Ask an admin to re-provision the credential |
| Rotation screen loops | New password fails complexity or equals the temporary password | Use a 12-character password with upper, lower, digit, and special character |
| Draft does not restore | Draft saved under a different member or store cleared | Sign in as the same member and save again, then resume |
| Photo upload fails | Wrong type or size outside 10 KB to 5 MB | Use JPG, JPEG, PNG, or WEBP inside the size range |
| Submit stays blocked | A required address, baptism, or communicant field is missing | Read the missing-field list and complete each field |
| Restricted feature opens too early | Client-side check only | Enforce `verified` plus church scope in backend on every restricted call |
| Status never changes after admin action | Invalid transition or missing reason | Check the transition rules and supply at least one rejection reason |
