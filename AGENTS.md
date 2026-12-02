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
