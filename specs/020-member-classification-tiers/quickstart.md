# Quickstart and Validation Guide

**Feature**: `020-member-classification-tiers` | **Date**: 2026-12-08

This guide validates the feature end to end with the real stack. It uses the backend, the web portal, and the mobile app. Each scenario states commands, observations, and exact expected outcomes. Run each scenario after implementation.

Read [spec.md](./spec.md) for requirements. Read [data-model.md](./data-model.md) for tier values and field rules. Read [contracts/](./contracts/) for request and response shapes. This guide duplicates no contract body and no schema body.

Prior art: `specs/019-member-mobile-onboarding/quickstart.md` and `specs/013-church-admin-member-scoping/quickstart.md`. This guide keeps the same validation style: exact commands, exact expected outcomes, and checklists.

---

## 1. Prerequisites

You need the full stack:

- Java 25 LTS for backend services.
- Active Node LTS (26 primary, 24 only where a verified build dependency requires it).
- Docker for MySQL, Redis, and Kafka.
- `auth` service on `http://localhost:81`.
- `api-service` on `http://localhost:82`.
- Web portal built from `src/web`.
- Mobile app built from one shared codebase in `src/mobile`.
- Test targets: one iOS simulator and one Android emulator.
- Test browsers: latest Chrome, Firefox, Safari, and Edge.
- Reference device profile for timing: one iOS simulator (iPhone) and one Android emulator (Pixel) on a standard network.
- Fixtures: two churches (church A and church B).
- Fixtures: one church admin for church A, one clerk for church A, one clerk for church B.
- Fixtures: content in church A (announcements with audience `all`, targeted announcements, communicant-only announcements, sermons with eligibility flags, contributions with eligibility flags).
- Fixtures: matching content in church B for scope checks.

Rules for this validation:

- Tier values are only `Guest`, `Standard Member`, and `Verified Communicant`.
- One member belongs to exactly one church.
- Only a church admin or a clerk creates a Guest.
- The system provides no public self-registration.
- Suspension limits the member to Guest-level access.
- Each tier change writes exactly one audit event.
- A failed audit write rolls back the tier change.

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

Seed fixtures through the admin path. Do not insert tiers by hand.

```bash
# Provision church A, church B, one church admin, and two clerks.
# Record the admin token as ADMIN_TOKEN.
# Record the church-A clerk token as CLERK_A_TOKEN.
# Record the church-B clerk token as CLERK_B_TOKEN.
# Seed announcements, sermons, and contributions per section 1.
# Record one audience-all announcement ID, one targeted ID,
# one communicant-only ID, one sermon ID, and one contribution ID.
```

Expected:

- Both services report `UP`.
- Church A and church B exist with distinct IDs.
- Admin and clerk accounts hold verified roles and scopes.
- Seeded content carries the correct audience and eligibility flags.
- No log contains a secret.

Clean-room reset (destroys local data):

```bash
docker compose down -v
docker compose up -d --build
```

---

## 3. Scenario 1 — Guest invite sees only general announcements (US1)

Goal: prove the Guest experience stays fail-closed.

Create the Guest as the church admin. Use the request shape from `contracts/`.

```bash
# Create one Guest in church A. Use the Guest creation contract shape.
curl -s http://localhost:82/api/v1/members/guests \
  -H "authorization: Bearer $ADMIN_TOKEN" \
  -H 'content-type: application/json' \
  -d '{"churchId":<church-A-id>,"displayName":"Guest One"}' | tee /tmp/guest.json | jq .
# Record the Guest ID as GUEST_ID and the Guest token as GUEST_TOKEN.
```

Then validate reads:

```bash
# Announcement list must contain only audience-all rows for church A.
curl -s 'http://localhost:82/api/v1/announcements?churchId=<church-A-id>' \
  -H "authorization: Bearer $GUEST_TOKEN" | jq .

# Each restricted read must return 403 with no data.
curl -s -o /tmp/sermon.json -w '%{http_code}\n' \
  http://localhost:82/api/v1/sermons/<sermon-id> \
  -H "authorization: Bearer $GUEST_TOKEN"
curl -s -o /tmp/contrib.json -w '%{http_code}\n' \
  http://localhost:82/api/v1/contributions/<contribution-id> \
  -H "authorization: Bearer $GUEST_TOKEN" | head -1
curl -s -o /tmp/comm.json -w '%{http_code}\n' \
  http://localhost:82/api/v1/announcements/<communicant-only-id> \
  -H "authorization: Bearer $GUEST_TOKEN" | head -1
```

Observe:

- Open the web portal as the Guest. Open announcements, sermons, contributions, and communicant screens.
- Repeat the same navigation in the mobile app on iOS and on Android.

Expected:

- The announcement list shows only rows with audience `all` for church A.
- The scoped total equals the count of audience-`all` rows for church A.
- Each sermon request returns `403 Forbidden` with no content data.
- Each contribution request returns `403 Forbidden` with no content data.
- Each targeted or communicant-only announcement request returns `403 Forbidden` with no content data.
- Web shows a denial state with upgrade guidance.
- Mobile shows a denial view with upgrade guidance.
- Sign-in plus first announcement list completes in under 2 minutes.

Checklist:

- [ ] Guest creation succeeds only through the admin or clerk path.
- [ ] Guest sees zero sermons, zero contributions, and zero targeted announcements.
- [ ] Nonexistent IDs return the identical `403` shape (no existence disclosure).
- [ ] One audit event records the Guest creation with complete fields.

---

## 4. Scenario 2 — Onboarding upgrade to Standard Member (US2)

Goal: prove the first approved upgrade path works and keeps communicant content closed.

Complete onboarding for the Guest from Scenario 1. Use the onboarding shape from `contracts/`.

```bash
# Submit complete onboarding data for GUEST_ID.
# Then process the Guest to Standard Member upgrade.
curl -s -X POST http://localhost:82/api/v1/members/<guest-id>/tier-upgrade \
  -H "authorization: Bearer $ADMIN_TOKEN" \
  -H 'content-type: application/json' \
  -d '{"expectedVersion":1}' | jq .
```

Negative upgrade first (incomplete data):

```bash
# Submit incomplete onboarding for a second Guest.
# Then attempt the same upgrade call.
# Expect rejection and tier stays Guest.
curl -s -o /tmp/upgrade-reject.json -w '%{http_code}\n' \
  -X POST http://localhost:82/api/v1/members/<second-guest-id>/tier-upgrade \
  -H "authorization: Bearer $ADMIN_TOKEN" \
  -H 'content-type: application/json' \
  -d '{"expectedVersion":1}'
jq . /tmp/upgrade-reject.json
```

Then refresh sessions. Sign out and sign in again on web and on mobile. Or trigger session refresh. Then validate reads:

```bash
curl -s 'http://localhost:82/api/v1/announcements?churchId=<church-A-id>' \
  -H "authorization: Bearer $GUEST_TOKEN" | jq .
curl -s -o /tmp/std-comm.json -w '%{http_code}\n' \
  http://localhost:82/api/v1/announcements/<communicant-only-id> \
  -H "authorization: Bearer $GUEST_TOKEN" | head -1
```

Observe:

- Open general announcements and one eligible contribution on web and on mobile.
- Open one communicant-only announcement on web and on mobile.

Expected:

- Complete onboarding upgrades the tier to `Standard Member` for the same church.
- The new tier appears on web and on mobile after session refresh.
- General announcements open.
- Eligible contributions open.
- Each communicant-only request returns `403 Forbidden` with no data.
- Incomplete onboarding rejects the upgrade.
- The rejected member keeps tier `Guest`.

Checklist:

- [ ] Zero upgrades succeed with incomplete onboarding data.
- [ ] Eligibility flag decides each sermon and each contribution (tier alone does not grant access).
- [ ] One audit event records the completed upgrade.
- [ ] Zero audit events record the rejected upgrade as a transition (a blocked-attempt audit event is permitted per spec).

---

## 5. Scenario 3 — Clerk approves Verified Communicant (US3)

Goal: prove full membership requires human approval and blocks self-elevation.

Submit communicant details as the Standard Member. Approve as the church-A clerk. Use the approval shape from `contracts/`.

```bash
# Submit baptism details and communicant details as the member.
curl -s -X POST http://localhost:82/api/v1/members/<member-id>/communicant-submission \
  -H "authorization: Bearer $GUEST_TOKEN" \
  -H 'content-type: application/json' \
  -d '{"churchId":<church-A-id>}' | jq .

# Approve as the church-A clerk. Supply the current expected version.
curl -s -X POST http://localhost:82/api/v1/members/<member-id>/communicant-approval \
  -H "authorization: Bearer $CLERK_A_TOKEN" \
  -H 'content-type: application/json' \
  -d '{"expectedVersion":2,"approved":true}' | jq .
```

Negative approval attempts:

```bash
# Self-approval attempt by the member: must fail closed.
curl -s -o /tmp/self-approve.json -w '%{http_code}\n' \
  -X POST http://localhost:82/api/v1/members/<member-id>/communicant-approval \
  -H "authorization: Bearer $GUEST_TOKEN" \
  -H 'content-type: application/json' \
  -d '{"expectedVersion":2,"approved":true}'

# Cross-church approval attempt by the church-B clerk: must fail closed.
curl -s -o /tmp/cross-approve.json -w '%{http_code}\n' \
  -X POST http://localhost:82/api/v1/members/<member-id>/communicant-approval \
  -H "authorization: Bearer $CLERK_B_TOKEN" \
  -H 'content-type: application/json' \
  -d '{"expectedVersion":2,"approved":true}'
```

Then refresh sessions on web and on mobile. Open communicant-only content.

Expected:

- Clerk approval moves the tier to `Verified Communicant` for church A.
- Communicant-only announcements open on web and on mobile.
- Communicant-only features open on web and on mobile.
- Self-approval returns denial and keeps tier `Standard Member`.
- Church-B clerk approval returns denial and changes no tier.
- Each denial writes one audit event for the blocked attempt.
- Each denial response discloses no protected data.

Checklist:

- [ ] Zero self-elevations succeed.
- [ ] Zero cross-church approvals succeed.
- [ ] One audit event records the completed approval with actor, scope, target, before-tier, after-tier, and correlation ID.

---

## 6. Scenario 4 — Suspend, downgrade, and revoke with session refresh and mobile purge (US4)

Goal: prove privilege removal applies at once on all surfaces.

Start with the Verified Communicant session active on web and on mobile. Keep one communicant screen open on each surface.

```bash
# Downgrade to Standard Member. Supply the current expected version.
curl -s -X POST http://localhost:82/api/v1/members/<member-id>/tier-downgrade \
  -H "authorization: Bearer $ADMIN_TOKEN" \
  -H 'content-type: application/json' \
  -d '{"expectedVersion":3,"targetTier":"Standard Member"}' | jq .

# Confirm new communicant reads fail with the existing token (no re-login).
curl -s -o /tmp/post-downgrade.json -w '%{http_code}\n' \
  http://localhost:82/api/v1/announcements/<communicant-only-id> \
  -H "authorization: Bearer $GUEST_TOKEN" | head -1
```

Then test suspension:

```bash
# Suspend the member. Suspension limits access to Guest level.
curl -s -X POST http://localhost:82/api/v1/members/<member-id>/tier-suspend \
  -H "authorization: Bearer $ADMIN_TOKEN" \
  -H 'content-type: application/json' \
  -d '{"expectedVersion":4}' | jq .

# A suspended member sees only audience-all announcements.
curl -s 'http://localhost:82/api/v1/announcements?churchId=<church-A-id>' \
  -H "authorization: Bearer $GUEST_TOKEN" | jq .
```

Then test revocation plus mobile purge:

1. Revoke the member through the admin path.
2. Trigger session refresh on web and on mobile (reopen the app, pull to refresh, or revalidate the session).
3. Disconnect the mobile device from the network.
4. Open the previously cached communicant screen.

Observe:

- Watch the open communicant screens on web and on mobile at downgrade time.
- Inspect mobile storage for cached restricted rows after purge.
- Check the tier indicator at 375px width on web and on mobile.

Expected:

- Downgrade applies immediately.
- Active web sessions refresh tier state.
- Active mobile sessions refresh tier state.
- Communicant-only requests return `403 Forbidden` after refresh.
- Zero downgraded sessions retain restricted access after refresh.
- Suspension shows only audience-`all` announcements for church A.
- Revocation removes all access.
- The app purges cached restricted data.
- Offline open of purged communicant content shows tier guidance (not cached content).
- The UI shows current tier status and clear upgrade or verification guidance.
- Tier indicators render at 375px width with approved icon primitives and zero raw Unicode emojis.
- Tier changes appear consistently on web and on mobile within 60 seconds of commit.

Checklist:

- [ ] Restricted screens close or show denial at once on web and on mobile.
- [ ] Cached restricted data is purged on the device.
- [ ] No page shows horizontal overflow at 375px.
- [ ] Each transition writes one audit event.

---

## 7. Scenario 5 — Audit ledger check with exact-count assertions (US5)

Goal: prove the ledger records each action exactly once with complete fields.

Run a fixed sequence against one fresh member:

1. Create one Guest.
2. Upgrade the Guest to Standard Member.
3. Approve the member to Verified Communicant.
4. Downgrade the member to Standard Member.
5. Attempt one unauthorized self-elevation.

```bash
# Read the ledger for the target member. Use the audit query shape from contracts/.
curl -s 'http://localhost:81/api/v1/audit-logs?targetMemberId=<member-id>&page=0&size=20' \
  -H "authorization: Bearer $ADMIN_TOKEN" | jq .
```

Count rows with a script (example):

```bash
curl -s 'http://localhost:81/api/v1/audit-logs?targetMemberId=<member-id>&page=0&size=20' \
  -H "authorization: Bearer $ADMIN_TOKEN" | jq '[.content[] | .eventType] | group_by(.) | map({type: .[0], count: length})'
```

Expected:

- The ledger holds exactly 5 audit events for the sequence (1 creation, 3 completed transitions, 1 blocked attempt).
- Each audit event includes actor ID, actor role and scope, church ID, target member ID, before-tier, after-tier, and correlation ID.
- Each audit event is secret-free (no password, no token, no raw credential).
- The ledger is append-only (no update rewrites a prior row).
- A concurrent race (see section 8) adds exactly one audit event per completed transition (loser writes no transition row).

Checklist:

- [ ] Counts match exactly (no missing row, no duplicate row).
- [ ] Payloads use the approved JSON serializer (no string-built JSON).
- [ ] A failed audit write rolls back its tier change (verify with a forced ledger failure in a test environment).

---

## 8. Negative scenarios

Run each case as a caller who must face denial. Assert status plus code plus zero side effects.

### N1 — Self-registration bypass

```bash
# Unauthenticated Guest creation: must fail closed on the backend.
curl -s -o /tmp/self-reg.json -w '%{http_code}\n' \
  -X POST http://localhost:82/api/v1/members/guests \
  -H 'content-type: application/json' \
  -d '{"churchId":<church-A-id>,"displayName":"Attacker"}'
jq . /tmp/self-reg.json
```

Expected:

- The backend returns denial in under 1 second.
- No Guest row is created.
- The ledger holds one audit event for the attempt.
- Web sign-up shows no public Guest registration.
- Mobile sign-up shows no public Guest registration.

### N2 — Direct deep-link access

Steps:

1. Sign in as Guest on web and on mobile.
2. Open a sermon, a contribution, or a targeted announcement directly by ID or by deep link.

Expected:

- Each direct open returns `403 Forbidden` with no data.
- Nonexistent IDs return the identical `403` shape.
- The app shows a denial state (not an empty loader, not partial content).

### N3 — Stale token after upgrade or downgrade

Steps:

1. Capture the token before a tier change.
2. Apply an upgrade or a downgrade.
3. Reuse the old token for one request that exceeds the current tier.

Expected:

- The backend re-checks the tier from server-side data on every protected request.
- The backend denies access that exceeds the current tier.
- The system never grants stale privilege.
- The client refreshes tier state on next use.

### N4 — Offline mobile cache after purge

Steps:

1. Cache communicant content as Verified Communicant.
2. Downgrade or revoke the member.
3. Allow purge rules to run.
4. Disconnect from the network.
5. Open the cached communicant screen.

Expected:

- The app blocks the cached restricted content.
- The app shows tier guidance instead.
- No restricted data remains readable offline after purge.

### N5 — Cross-church IDOR

```bash
# A church-A member requests a church-B object by ID.
curl -s -o /tmp/idor.json -w '%{http_code}\n' \
  http://localhost:82/api/v1/announcements/<church-B-announcement-id> \
  -H "authorization: Bearer $GUEST_TOKEN"
jq . /tmp/idor.json

# A church-A clerk attempts an action on a church-B member: must fail.
curl -s -o /tmp/idor-clerk.json -w '%{http_code}\n' \
  -X POST http://localhost:82/api/v1/members/<church-B-member-id>/communicant-approval \
  -H "authorization: Bearer $CLERK_A_TOKEN" \
  -H 'content-type: application/json' \
  -d '{"expectedVersion":1,"approved":true}'
```

Expected:

- Each cross-church request returns `403 Forbidden` with no church-B data.
- The ledger holds one audit event per attempt.
- Scope derives only from verified server-side principal claims.

### N6 — Concurrent race on one tier

Steps:

1. Read the current version of one member.
2. Send two tier updates at the same time with the same expected version.

```bash
curl -s -X POST http://localhost:82/api/v1/members/<member-id>/tier-downgrade \
  -H "authorization: Bearer $ADMIN_TOKEN" -H 'content-type: application/json' \
  -d '{"expectedVersion":5,"targetTier":"Standard Member"}' & \
curl -s -X POST http://localhost:82/api/v1/members/<member-id>/tier-suspend \
  -H "authorization: Bearer $ADMIN_TOKEN" -H 'content-type: application/json' \
  -d '{"expectedVersion":5}' & \
wait
```

Expected:

- Only one update wins.
- The loser receives a deterministic conflict response (`409` with a version-conflict code).
- The ledger holds exactly one audit event per completed transition.
- Tier state shows no corruption.

### N7 — 375px rendering and accessibility

Steps:

1. Set the web viewport to 375px width.
2. Open tier indicators, denial states, and upgrade or verification guidance.
3. Run axe on each screen.
4. Repeat on a 375px-class mobile device or simulator.

Expected:

- No control is clipped.
- No page scrolls horizontally.
- Touch targets meet accessible size.
- Contrast meets WCAG 2.1 AA.
- Icons use only approved primitives with zero raw Unicode emojis.

Summary table:

| Case | Expected |
| ---- | -------- |
| Unauthenticated Guest creation | Denial, no row, one audit event |
| Direct ID or deep link as Guest | `403`, no data, identical shape for missing IDs |
| Stale token reuse | Denial of excess privilege, tier refresh |
| Offline cached content after purge | Blocked, guidance shown |
| Church-A caller with church-B ID | `403`, no cross-church data, one audit event |
| Concurrent tier writes | One winner, `409` loser, one audit event per completed transition |
| Missing or malformed claims | Fail-closed denial |
| Clerk outside assigned church | Denial plus one audit event |
| 375px render | No clip, no horizontal scroll, AA contrast |

---

## 9. Automated tests

Run tests after implementation. The release gate requires 95% or higher branch coverage on each required layer. Skips are for iteration only. The final check runs with coverage enabled.

Backend unit and integration (JUnit, Mockito, JaCoCo, Testcontainers):

```bash
cd src/api && ./mvnw -q -pl announcement,api-service,auth,jwt verify
```

Contract tests:

```bash
# Run the tier transition contract suite plus the denial-shape suite.
# Cover Guest creation, upgrades, approvals, downgrades, suspension,
# revocation, scope checks, and identical 403 shapes.
cd src/api && ./mvnw -q -pl api-service -Dtest='*Tier*Contract*,*Scope*Contract*' test
```

Web unit and component (Vitest):

```bash
cd src/web && npm run lint
cd src/web && npm run test -- --coverage
```

Mobile unit (Jest):

```bash
cd src/mobile && npm run lint && npx tsc --noEmit
cd src/mobile && npm run test -- --coverage
```

Web E2E (Playwright):

```bash
cd src/web && npm run prepare:e2e
cd src/web && npx playwright test e2e/member-classification-tiers.spec.ts
cd src/web && npm run test:e2e:ci
```

Mobile E2E (device targets):

```bash
# Run the mobile suite on the iOS target, then on the Android target.
# Cover Guest denial, onboarding upgrade, communicant approval,
# session refresh, downgrade purge, offline cache behavior, and 375px rendering.
cd src/mobile && npm run test:e2e:ios
cd src/mobile && npm run test:e2e:android
```

Coverage gate check:

```bash
# Backend: open one JaCoCo report per module and confirm branch coverage >= 95%.
# Web: read the Vitest coverage summary and confirm branches >= 95%.
# Mobile: read the Jest coverage summary and confirm branches >= 95%.
# E2E: retain Playwright and mobile E2E reports as journey evidence.
```

Expected:

- All suites pass with zero failures.
- Branch coverage reaches 95% or higher on each required layer.
- Security regression covers tier boundaries and cross-church denial on backend, web, and mobile.
- Lint, type, SAST, dependency, and secret scans pass.
- Any open exception names Hirekaan Micheal Hemen as approver and includes owner, rationale, risk, expiry date (YYYY-MM-DD), and remediation plan.
- Evidence lives under `specs/020-member-classification-tiers/` or the CI artifact location (reports, coverage summaries, audit rows, log scan for secret leakage).

---

## 10. Troubleshooting

| Symptom | Likely cause | Resolution |
| ------- | ------------ | ---------- |
| Guest sees restricted content | Client-side check only | Enforce tier plus scope in the backend on every protected request |
| Upgrade stays blocked | Onboarding data incomplete or version stale | Complete all prerequisites and resend with the current version |
| Approval never applies | Self-approval or cross-church clerk | Approve as a clerk of the same church with the current version |
| Old tier persists after change | Session did not refresh | Sign out and sign in again, then confirm within 60 seconds |
| Cached content opens after revoke | Purge did not run | Confirm purge rules ran, then reopen offline and check guidance |
| Cross-church data leaks | Client-supplied ID trusted | Validate scope server-side before lookup, mutation, or response |
| Concurrent updates corrupt state | Missing version check | Require expected version and return `409` on mismatch |
| Audit count mismatches | Duplicate or missing write | Assert exact counts per action and confirm rollback on audit failure |
| 375px layout clips | Fixed widths or raw emoji | Use responsive layout plus approved icon primitives |
