# Approval records: 019 member mobile onboarding (Constitution IX)

Owner: Hirekaan Micheal Hemen — sign-off GRANTED 2026-12-07 (owner decision recorded in-session).

## T107 — A3 gated-success (auth-contract §5.4)

- Decision: A3 never emits `403 ROTATION_REQUIRED`. A rotation-pending account that presents valid credentials receives gated success with `rotationRequired: true`. The filters enforce the `403 ROTATION_REQUIRED` gate on every protected route.
- Owner: Hirekaan Micheal Hemen.
- Status: GRANTED 2026-12-07.
- Expiry/review: 2027-03-07 (proposed to match T128/T131). Expiry still needed — the owner confirms or revises by this date.

## T126 — AUTH_* table names (auth-contract §5.6)

- Decision: the A3/refresh audit table keeps the emitter verbs `AUTH_SIGN_IN` and `AUTH_REFRESH`. The A1/A2 tables keep the dotted `auth.first_login.*` and `auth.rotation.*` actions. Contract codes on the wire stay unchanged.
- Owner: Hirekaan Micheal Hemen.
- Status: GRANTED 2026-12-07.
- Expiry/review: 2027-03-07.

## T128 — Common-limiter fail-open flag plus single-key use (FR-012)

- Decision: the `auth.ratelimit.fail-open-enabled` override flag and the continued single-key use of the common limiter on non-019 governance surfaces stay as a time-bound residual risk. Production stays fail-closed by default. The 019 member paths (A1/A2/A3/refresh) use the fail-closed member limiter and stay unaffected.
- Owner: Hirekaan Micheal Hemen.
- Status: GRANTED 2026-12-07.
- Expiry/review: 2027-03-07. Re-confirm or complete the migration by then.

## T131 — T052 same-transaction crash window (Constitution IX)

- Decision: the status change and its audit event commit in one local transaction with no outbox for 019. Crash-window audit loss stays accepted for 019. A future outbox task follows if audit rows must survive a process crash.
- Owner: Hirekaan Micheal Hemen.
- Status: GRANTED 2026-12-07.
- Expiry/review: 2027-03-07.

## T141 — FR-004/015/021 scoping notes (spec.md)

- Decision: login-ops carve-out, token-integrity scoping, and api-service scoping notes stand as written (proposed text, sign-off pending at authoring).
- Owner: Hirekaan Micheal Hemen.
- Status: GRANTED 2026-12-07.
- Expiry/review: 2027-03-07.

## T145 — Deleted contacts never free (FR-117)

- Decision: contact identity is never recycled; re-registration must use a new contact.
- Owner: Hirekaan Micheal Hemen.
- Status: GRANTED 2026-12-07.
- Expiry/review: 2027-03-07.

## T148 — correctionSteps optional (SC-005)

- Decision: rejection reasons mandatory; correctionSteps optional (null/empty → []).
- Owner: Hirekaan Micheal Hemen.
- Status: GRANTED 2026-12-07.
- Expiry/review: 2027-03-07.

## T150 — AUTH vs dotted action names (auth-contract §5.6)

- Decision: amendment stands; future alias table noted.
- Owner: Hirekaan Micheal Hemen.
- Status: GRANTED 2026-12-07.
- Expiry/review: 2027-03-07.

## T138 — StepUp unknown-account audit asymmetry (FR-015)

- Decision: trusted-surface acceptance. Wire shapes are identical (401 AUTH_STEP_UP_INVALID either way); audit asymmetry (unknown = no row, wrong-password = DENIED with username) is accepted because audit is admin-only and wire parity is the guarantee.
- Owner: Hirekaan Micheal Hemen.
- Status: GRANTED 2026-12-07.
- Expiry/review: 2027-03-07.

## T145-addendum — Deleted contacts permanently burned (FR-117)

- Decision: no re-registration/reactivate/purge path. Deleted members' phone/email stay reserved forever; a re-joining member must use a new contact.
- Owner: Hirekaan Micheal Hemen.
- Status: GRANTED 2026-12-07.
- Expiry/review: 2027-03-07.

## Supersession

- T022/T031 A3-403 text is superseded by §5.4 gated-success. Referenced, not edited — append-only.
- P3 idempotent replay (`409 UPLOAD_ALREADY_COMPLETED` vs `201` plus first `photoId`) lives in profile-contract §5.4 (T072 pending decision). The T072 trace reference naming verification-contract §5.4 is in error; the replay decision and its losing-side alignment belong to the profile contract, not the verification contract.
