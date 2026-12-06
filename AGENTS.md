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
