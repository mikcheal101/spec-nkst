# Agent Instructions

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
