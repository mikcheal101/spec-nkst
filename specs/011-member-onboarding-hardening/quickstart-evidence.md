# Quickstart Execution Evidence

**Feature**: `011-member-onboarding-hardening` (T149)
**Executed**: 2026-12-03T01:21Z – 2026-12-03T01:26Z
**Branch / commit**: `011-member-onboarding-hardening` @ `9cfaf6e`
**Environment**: Docker Compose development stack (MySQL, Redis, Kafka, `auth`, `api-service`, `web`).
Synthetic credentials only; not a deployment target.

This file records a real execution of every scenario in `quickstart.md` against the running
compose stack. Plaintext credentials are never written here; only lengths, booleans, status
codes, and non-secret identifiers are captured.

---

## Environment and reachability

| Component | Endpoint | Result |
|---|---|---|
| auth | `http://localhost:81` | up (`/actuator/health` → `401`, auth-protected by design) |
| api-service | `http://localhost:82` | up (`/actuator/health` → `401`, auth-protected by design) |
| web edge (nginx container) | `http://[::1]:3000` | `200` |
| MySQL (api) | `identity-api-db` | healthy |
| MySQL (auth) | `identity-auth-db` | healthy |
| Redis | `identity-redis` | healthy |
| Kafka | `identity-kafka` | healthy |

`docker compose ps` (relevant services):

```text
church-web             Up 2 hours
identity-api-db        Up 3 hours (healthy)
identity-api-service   Up About an hour (healthy)
identity-auth-db       Up 3 hours (healthy)
identity-auth-service  Up 2 hours (healthy)
identity-kafka         Up 3 hours (healthy)
identity-redis         Up 3 hours (healthy)
```

> The two actuator health URLs are served behind the same bearer/auth chain as the rest of the
> service, so readiness polling must accept `401` as "reachable". Both returned `401` here and both
> services answered authenticated API traffic successfully, so the stack is healthy.

Data baseline:

```text
churches_total=27          (25 deterministic SCALE fixtures + 2 pre-existing churches)
scale_fixture=25
auth_users=13
active_root_super_admins=1
```

The deterministic 25-church corpus is present (ids 5–29, names `SCALE …`, including
`SCALE JOY CHAPEL 25`). It was loaded idempotently with `npm run seed:churches:25`.

### How the scenarios were executed

A scripted capture (`/tmp/t133.sh`, mirroring quickstart §1–§11) performed the checks below and
redacted all secrets. It was run as:

```bash
bash /tmp/t133.sh 2>&1 | tee /tmp/t133-run.log
```

Two capture corrections were applied after the first pass, with no application changes and no
state mutation beyond the probes themselves:

1. **Church paging envelope.** The live endpoint returns Spring Data's
   `{content, page:{size,number,totalElements,totalPages}}`; the first pass read flat
   `totalElements/last` fields and printed `None`. Scenario A was re-captured with the correct
   parser (`/tmp/t133-section4.log`).
2. **Weak-password policy.** The first pass sent an incorrect `currentPassword`, so the request
   failed with `401 AUTH_INVALID_CREDENTIALS` before policy validation. The policy checks were
   re-run with the correct current credential against a second gated member (below).

The `quickstart.md` API spot-check snippet still shows the older `Load Church 249` corpus and a flat
`{totalElements,last}` envelope; the corrected equivalent for this stack is:

```bash
curl -s "http://localhost:82/api/v1/churches?search=JOY%20CHAPEL%2025&page=0&size=20" \
  -H "authorization: Bearer $TOKEN" \
  | jq '{totalElements: .page.totalElements, totalPages: .page.totalPages, names: [.content[].name]}'
```

---

## Summary

| Quickstart | Scenario | Result |
|---|---|---|
| §1 | Prerequisites / stack health | PASS (`401` actuator treated as reachable) |
| §2 | Migration columns and tables | PASS |
| §3 | A — find any authorized church at 25-church scale | PASS |
| §4 | B — church is required | PASS (`400 VALIDATION_ERROR` / `MEMBER_CHURCH_REQUIRED`, no row created) |
| §5 | C — form works at every size | PASS (Playwright viewports + dialog unit/a11y tests) |
| §6 | D — one truthful creation outcome | PASS (ISSUED once, no plaintext in logs, conflict 409) |
| §7 | E — mandatory first-login rotation | PASS (gate, policy, rotation, revocation, audit) |
| §7 | E — expiry and suspension | PASS (`AUTH_TEMPORARY_CREDENTIAL_EXPIRED`, `AUTH_ACCOUNT_NOT_ELIGIBLE`) |
| §8 | F — super-admin onboarding status | PASS (baseline already onboarded; gated member status correct) |
| §9 | G — rollout backfill | PASS (flag, 30-day expiry, gate, resumable/idempotent) |
| §10 | H — negative security | PASS |
| §11 | Automated suites | PASS (see `coverage-baseline.md`, `e2e-coverage-matrix.md`) |
| §11 | Credential log scan | PASS (`clean`) |

---

## §2 Migration checks

Auth database contains every column/table introduced by this feature:

```text
must_change_password temporary_password_expires_at password_issued_at password_issued_by
profile_completed_at profile_required credential_state_version
credential_backfill_state member_processed_events
```

## §3 Scenario A — authorized church search at 25-church scale

Re-captured with the live `page` envelope:

```text
query=SCALE                    status=200 totalElements=25 totalPages=2 last=False returned=20 first=SCALE CENTRAL CHAPEL
query=JOY CHAPEL 25            status=200 totalElements=1 totalPages=1 last=True returned=1 first=SCALE JOY CHAPEL 25
query=Harbour View (address)   status=200 totalElements=1 totalPages=1 last=True returned=1 first=SCALE GRACE CHAPEL 07
query=REGION FOUR (parent)     status=200 totalElements=6 totalPages=1 last=True returned=6 first=SCALE JOY CHAPEL 21
query=zzz (no results)         status=200 totalElements=0 totalPages=0 last=True returned=0 first=None
page1_scale=returned=5 totalElements=25 last_page_contains=SCALE REGION TWO
page0_has_address_parent=name=SCALE GRACE CHAPEL 06 address=6 Scale Close parent=SCALE REGION ONE
```

Interpretation:

- `totalElements` (25) reflects only the authorized corpus and spans two pages; the first page
  returns 20 and the last page returns the remaining 5.
- A church near the end of the list (`SCALE JOY CHAPEL 25`) is selectable by name/paging; a
  name search returns exactly it.
- Address search (`Harbour View` → `SCALE GRACE CHAPEL 07`) and parent-church search
  (`REGION FOUR` → the region plus its five children) both work.
- A zero-result query returns an empty `content` list with `totalElements=0`, which drives the
  explicit empty state and the polite end-of-results state (T150).
- Result rows carry `address` and `parentChurch.name`, satisfying FR-006 parent context.

UI-level assertions for query/selection persistence, keyboard/screen-reader operation, empty/error
states, and the 25-church selection budget are covered by the passing Playwright tests:

- `src/web/e2e/church-selector-performance.spec.ts` — *selects a church only reachable after paging
  in <=3 interactions and <10s*.
- `src/web/e2e/member-onboarding-hardening.spec.ts` — *scans closed, open, results, empty, and error
  states*; *scans the initial loading state before any church page is cached*.

Server-side p95 for the selector is recorded in `e2e-coverage-matrix.md` (latest: church search
within budget; see T145 evidence).

## §4 Scenario B — church is required

A forced server call that omits `churchId`:

```text
status=400 code=VALIDATION_ERROR fieldErrors=[('churchId', 'MEMBER_CHURCH_REQUIRED')]
```

- The server rejects the request with `400` and the specific `MEMBER_CHURCH_REQUIRED` field message.
- No member row is created:

```text
members_with_scenario_b_phone=0
```

The UI path (no request when the selector is empty, required marking, focus move to the selector,
and preservation of other values) is covered by `Members.dialog.test.tsx` and the add-member
Playwright suite.

## §5 Scenario C — the form works at every size

Executed by the Playwright suite (chromium/firefox/webkit/edge) and dialog unit tests:

- *is bounded, keyboard reachable, and accessible in every growth state* asserts zero horizontal
  scrolling, no clipped controls, sticky header/footer, and focus entry/trap across the configured
  viewports.
- *confirms before discarding a dirty form and preserves data when declined* covers FR-017.
- `Members.dialog.test.tsx` covers scroll lock/restore, focus restoration to the invoking control,
  and `prefers-reduced-motion` suppression (`animation/transition: none !important` on
  `.mf-overlay`/`.mf-dialog`).

Latest full Playwright run: **76 passed, 0 failed, 0 skipped** with retained JUnit/HTML artefacts
(see `coverage-baseline.md` and `src/web/test-results/junit.xml`).

## §6 Scenario D — one truthful creation outcome

Live member creation:

```text
create_status=201 memberId=41 credentialStatus=ISSUED reveal_once=True
username=0248022142 expiresAt=2027-01-02T01:21:42Z plaintext_len=20
log_leak_check=clean
placeholder_scan=clean
conflict=status=409 code=MEMBER_PHONE_CONFLICT
```

- Exactly one creation succeeds and returns `ISSUED` with the credential once
  (`reveal_once=True`, non-zero plaintext length).
- The temporary password does not appear in `auth`/`api-service` logs.
- A duplicate phone returns `409 MEMBER_PHONE_CONFLICT` and creates no second identity.
- The lost-response/`PENDING`/retry behavior and the single truthful notification are covered by
  *reports one truthful ISSUED outcome and reveals the credential once* and *reports a pending
  credential without inventing a password* in the Playwright suite.

## §7 Scenario E — mandatory first-login rotation

Temporary-credential sign-in and gate:

```text
signin_state={"mustChangePassword": true, "onboardingRequired": true,
              "onboardingMissing": ["PASSWORD"], "credentialState": "TEMPORARY",
              "credentialEpoch": 1}
gated_members_status=403
gated_permissions_status=403
```

Weak/short, mismatched, and identity-derived passwords (correct current credential):

```text
weak_short         status=400 code=PASSWORD_POLICY_VIOLATION
mismatch           status=400 code=PASSWORD_POLICY_VIOLATION
identity_derived   status=400 code=PASSWORD_POLICY_VIOLATION
```

Valid rotation:

```text
valid_rotation=status=None code=None
  keys=['credentialEpoch','credentialState','mustChangePassword','onboardingMissing','onboardingRequired']
old_temp_signin=401
new_signin_state={"mustChangePassword": false, "onboardingRequired": false,
                  "onboardingMissing": [], "credentialState": "ACTIVE", "credentialEpoch": 2}
post_rotation_permissions_status=200
audit_rows=AUTH_SIGN_IN=3 SECURITY_STATE_DENIED=1 AUTH_SESSION_CUTOFF=1 CREDENTIAL_ROTATED=1
rotation_leak_scan=clean
```

- Rotation succeeds, the old temporary credential stops working, the gate clears, and protected
  access returns `200`.
- A `CREDENTIAL_ROTATED` audit row exists; no secret appears in the row or in the logs.
- `AUTH_SESSION_CUTOFF` records the other-session revocation.
- The pre-rotation token is rejected afterwards:

```text
stale_token_after_rotation=401
```

### Expiry

```text
expired_signin=status=401 code=AUTH_TEMPORARY_CREDENTIAL_EXPIRED
               message=The temporary credential has expired
```

No rotation or protected access is possible with the expired credential.

### Suspended account

```text
suspended_signin=status=401 code=AUTH_ACCOUNT_NOT_ELIGIBLE
```

Both sign-in and rotation are denied; there is no gate escape.

## §8 Scenario F — super-admin onboarding

The live database is already onboarded, so the baseline is captured rather than replaying first-run
completion (which is covered by the Playwright onboarding tests):

```text
super-admin status:
{"onboardingRequired": false, "passwordChangeRequired": false, "profileRequired": false,
 "missing": [], "fullName": "Root Administrator", "email": "root.admin@example.test",
 "phoneNumber": "0244000001"}

gated member status:
{"onboardingRequired": true, "passwordChangeRequired": true, "profileRequired": false,
 "missing": ["PASSWORD"], "fullName": null, "email": null, "phoneNumber": null}

super_admin_profile_required=profile_required=0 completed=2026-12-02 23:41:23
member_profile_required=profile_required=0
active_root_super_admins=1
```

- The status endpoint reports both gate dimensions (`passwordChangeRequired`, `profileRequired`) and
  the missing set; a gated member is routed to `/onboarding`.
- At least one active root super-admin remains.
- Full onboarding completion, partial-completion gating, validation recovery, prefill after
  refresh, and the audit/confirmation are covered by *completes the gated onboarding profile after a
  direct-route attempt* and the onboarding unit tests.

## §9 Scenario G — rollout backfill

A legacy-shaped account was created and its credential reset (test-only) to the predictable phone
value, then `auth` was restarted with `AUTH_BACKFILL_CREDENTIALS_ENABLED=true`.

Before backfill:

```text
pre_backfill=must_change=0 issued_at=NULL expires=NULL
```

After the first run:

```text
post_backfill=must_change=1 issued_at=2026-12-03 01:22:14
              expires=2027-01-02 01:22:14 expiry_days=30
backfill_state=job=existing-predictable-credentials cursor=109 scanned=16 matched=2
               completed=2026-12-03 01:22:14
backfill_log=... ExistingCredentialBackfill : Predictable-credential backfill complete.
             scanned=13, matched=1, skipped=12
backfill_signin_gated=status=None
  securityState={"mustChangePassword": true, "onboardingRequired": true,
                 "onboardingMissing": ["PASSWORD"], "credentialState": "TEMPORARY",
                 "credentialEpoch": 1}
```

- The account is flagged without a password reset and gets `password_issued_at` plus a 30-day
  expiry.
- The next sign-in is gated.
- An account that was already rotated (member A) is skipped because `must_change_password` is
  already set / the hash no longer matches.

Idempotency on a second restart with the flag still enabled:

```text
idempotent_second_restart=matched=2 scanned=29
```

`matched_count` stayed at `2` (no account was re-flagged), while `scanned_count` grew from `16` to
`29` because a completed job restarts from cursor 0 and re-skips already-flagged accounts; the
counter is cumulative across completed re-runs by design. The already-flagged account's
`password_issued_at` stayed at `2026-12-03 01:22:14` (verified after the second restart), so it was
not re-flagged or re-timestamped. Summary audit rows are present:

```text
CREDENTIAL_BACKFILL_SUMMARY  5
```

The flag was restored afterwards and verified in the running container:

```text
restore_backfill_flag=auth recreated with AUTH_BACKFILL_CREDENTIALS_ENABLED=false
docker exec identity-auth-service printenv AUTH_BACKFILL_CREDENTIALS_ENABLED  ->  false
```

## §10 Scenario H — negative security

```text
internal_no_token=401
internal_wrong_token=401
internal_replay=status=200 replayed=True temporaryPassword=None credentialStatus=ISSUED
internal_identity_conflict=status=409 code=IDENTITY_CONFLICT
nginx_internal=404
stale_token_after_rotation=401
no_token_private=401
```

- The internal provisioning endpoint rejects a missing and a wrong service token with `401`.
- A same-member replay returns `200`, `replayed=true`, the same `credentialStatus`, and **no**
  `temporaryPassword`.
- A different member colliding on the username returns `409 IDENTITY_CONFLICT`.
- `/internal/**` is not reachable through the web edge (`404`).
- A stale access token from before rotation is rejected (`401`); unauthenticated private API access
  is rejected (`401`).

## §11 Credential log scan

The scan required by T133/quickstart §11, run against both credential-bearing services:

```bash
docker compose logs auth api-service 2>/dev/null | grep -F '<temporary password>'
```

```text
scan_super_dash=clean
scan_known_plaintexts=clean
```

No placeholder (`<temporary password>`) and none of the plaintext values generated during this run
(temporary credential, rotated password, backfill phone/username) appear in the `auth` or
`api-service` logs. The earlier per-step scans (`log_leak_check`, `placeholder_scan`,
`rotation_leak_scan`) were also `clean`.

---

## Artefacts

- Raw run log: `/tmp/t133-run.log`
- Corrected Scenario A capture: `/tmp/t133-section4.log`
- Automated gate evidence: `coverage-baseline.md` (T131/T132) and `e2e-coverage-matrix.md` (T145)
- Playwright artefacts: `src/web/test-results/junit.xml` (76 tests, 0 failures/skips/errors),
  `src/web/playwright-report/index.html`, `src/web/test-results/timing.json`

## Deviations / notes

1. Both actuator health endpoints are auth-protected and return `401`; readiness was treated as
   "HTTP response received" (`200` or `401`) rather than `-f` success.
2. Scenario A was re-captured because the live church page uses the nested Spring Data `page`
   envelope; the initial flat-envelope parser printed `None`.
3. Weak-password policy checks were re-run with the correct current credential; the initial pass
   sent a wrong current password and stopped at authentication.
4. Scenario F was captured as a baseline (the local super-admin is already onboarded); full
   first-run onboarding is exercised by the Playwright suite.
5. The quickstart's API spot-check snippet references the retired 250-church corpus and a flat page
   envelope; the corrected equivalent is shown in §3 above.
