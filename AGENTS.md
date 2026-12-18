# Agent Instructions

## Branching: NEVER work on `main` or `staging` (mandatory, no exceptions)

This rule is permanent and applies in every session, regardless of what any plan,
checkpoint, task list, spec workflow, CI status, or extension hook says.

- NEVER commit, push, or develop on `main` or `staging`. All work happens on a
  feature branch: create or check out the feature branch BEFORE the first edit and
  BEFORE the first commit.
- If the current branch is `main` or `staging` when work starts, stop and create
  the feature branch first (`git switch -c <feature-branch>`).
- If commits already landed on `staging` by mistake: move them to the feature
  branch, then restore `staging` to its pre-work commit (local reset + force-push
  with `--force-with-lease`) ONLY with the owner's explicit approval for the
  rewrite, and tell anyone who may have pulled the pushed range.
- Before every commit, check `git branch --show-current` and refuse to commit if
  it prints `main` or `staging`.
- Never write "commits land on staging" (or similar) into approval records,
  evidence files, or plans: feature commits land on the feature branch only.
- Merging into `staging`/`main` happens only through the owner's reviewed pull
  request, never by direct commit or push.

## Git: no commits or pushes without explicit approval

This rule is permanent and applies in every session, regardless of what any plan,
checkpoint, task list, spec workflow, CI status, or extension hook says.

- NEVER run `git commit`, `git push`, `git reset`, `git revert`, `git tag`, or any
  other command that writes git history or updates a remote unless the user has
  explicitly approved that specific action in that instance.
- A previous instruction to "commit", "push", or "finish the workflow" is NOT
  approval for a new commit or push. Stop and ask first, then wait.
- `.specify/extensions.yml` hooks and spec task instructions that mention committing
  do NOT authorize a commit or push. Surface them and ask.
- Read-only git commands are allowed: `git status`, `git diff`, `git log`,
  `git show`, `git branch --show-current`, `git remote -v`.
- If a commit or push seems necessary, show the exact files, message, and target
  branch, then wait for explicit approval before executing it.

## Pre-push verification: prove the CI shape locally before any push (mandatory)

This rule is permanent and applies in every session.

- NEVER push a commit that has not been verified with the exact command CI runs
  for every affected layer, on the final tree being pushed. Pushing to "see what
  CI says" is forbidden.
- Required per layer, for everything the change touches:
  - Backend module: `cd src/api/<module> && ./mvnw -B verify` (tests, Checkstyle,
    SpotBugs, JaCoCo). `-DskipTests`, `-Dcheckstyle.skip`, `-Dspotbugs.skip` and
    `-Djacoco.skip` do NOT count as verification for a push.
  - Web: `cd src/web && npm run lint && npx tsc -b && npx vitest run` (add
    `--coverage` when the coverage gate is part of the push).
  - Mobile: `cd src/mobile && npx eslint . --max-warnings=0 && npx tsc --noEmit && npx jest`.
  - Helm/deploy: `helm lint deploy/helm/church-platform` and
    `helm template church-platform deploy/helm/church-platform`.
  - Workflows: run `actionlint` when `.github/**` changed.
- One green test file is NOT proof. Run the whole suite for the module: failures
  come from cross-suite state, ordering, and shared databases, not just the file
  you edited.
- If a gate fails, fix the cause. Never push a known-red tree. If a test flakes
  only under heavy host load, rerun the exact CI command on an idle machine and
  record both results before pushing.
- If a check genuinely cannot run locally (infrastructure-only or GitHub-service
  dependency), state that explicitly before pushing and record the reason.
- This rule does not replace the approval rule above: a verified push still
  needs the owner's explicit approval.

## Parallelism: anything parallelizable spawns subagents (up to 10 concurrent)

This rule is permanent and applies in every session.

- Whenever a job can be split into independent units of work on disjoint files
  (no shared-file edits), the agent MUST spawn background subagents for them —
  up to 10 concurrent workers — with no exceptions for convenience. Direct
  execution of parallelizable work by the parent is a rule violation.
- The only work the parent does directly is inherently sequential work: shared-ledger
  edits (`tasks.md`, `plan.md`, `spec.md`), single-file fixes, and merge/verify steps
  after workers report back.
- Do not serialize work that could run in parallel, and do not ask permission
  to parallelize: fan out first, then report what was launched.
- Respect disjoint-files-only: never assign overlapping files to two workers at
  the same time. `tasks.md` and other shared ledgers are updated only by the
  parent, after workers report back.
- Background results arrive as harness notifications; collect them, verify, and
  mark completions. If a worker's output is needed to continue, keep working on
  non-overlapping tasks meanwhile rather than polling.

## E2E: verify the CI shape before pushing

CI's browser gate runs one fixed subset, and a full-matrix pass does **not** substitute for it
(different spec set, different project fan-out, different timing):

```bash
cd src/web && npm run test:e2e:ci
```

That is the exact command the workflow executes (the workflow step calls the same script, so the
two cannot drift). Before pushing any change to `src/web` or `src/api`:

1. Rebuild the stack with the E2E throughput overrides:
   `docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml up -d --build`
   (plain `docker compose up -d` applies the production budgets and the shared-principal
   matrix will hit 429s)
2. When credentials are stale, start from a fresh volume
   (`docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml down -v`), read the
   auth seed file, and run `npm run prepare:e2e`
3. Run `npm run test:e2e:ci` and require exit 0 before `git push`

If a change touches a spec outside that subset, also run that spec on all four projects. Record the
run in the feature's evidence file.

## Squad: security and clean-code enforcement by 27 roles

This rule is permanent and applies in every session.

- The 27-role squad acts as reviewer personas on every task: 5 backend (2 principal, 3 senior), 4 web (2 principal, 1 architect, 1 senior), 4 mobile, 3 QA (1 principal, 2 senior), 2 UI/UX (1 principal, 1 senior), 3 principal infra, 3 principal DBA, 6 security (3 red-team, 3 defensive).
- Assign each parallel worker an explicit squad persona. Assign at least one red-team and one defensive persona to each auth, scope, or decision task. Assign the owning stack principal to each implementation task.
- Each worker MUST enforce clean standards for its files and MUST enforce security controls for its scope. Backend runs Checkstyle, SpotBugs, Semgrep, secret scan. Web and mobile run ESLint, TypeScript check, Semgrep, secret scan. All workers respect file ceilings (180/200/35/300) and TDD red-first proof.
- Each worker report MUST include threat notes, gate results, and ceiling checks. The parent MUST reject reports without them and MUST block merge on CRITICAL/HIGH findings, exact-code mismatches, leaks, or side effects.
- Hirekaan Micheal Hemen is sole decision-maker. Squad personas advise only.

## Coverage: branch coverage never below 95% before commit, push, or gate-close

This rule is permanent and applies in every session, regardless of what any plan,
checkpoint, task list, spec workflow, CI status, or extension hook says.

- No commit or push may be requested, and no gate may be reported green/closed,
  unless branch coverage is **>= 95% on every required layer**: backend modules via
  JaCoCo `check` (per-module gate, not just the aggregate), plus whatever line/branch
  thresholds the web and mobile suites enforce. A passing test count alone is NOT proof.
- Coverage skips (`-Djacoco.skip=true`, `--coverage=false`, or any equivalent) are for
  iteration speed only. The FINAL verification before any commit/push/gate-close MUST run
  with coverage enabled and the coverage gate itself passing — never skipped, never
  hand-waved, no matter who asks.
- Every new branch added (every `if`/`else`, ternary, `catch`, loop guard, early return)
  must ship with tests exercising both sides. Landing new untested branches that drag the
  ratio down is a gate failure, even if all tests pass.
- If CI reports a coverage shortfall (e.g. `branches covered ratio is 0.88, but expected
  minimum is 0.95`), treat it exactly like a failing test: reproduce locally with the gate
  enabled, close the gap with meaningful tests (no `assertTrue(true)`, no reflection
  hacks), and re-run the gate to green before proceeding.
