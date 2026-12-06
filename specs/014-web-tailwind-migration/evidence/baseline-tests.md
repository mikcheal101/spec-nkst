# Pre-Migration Test Baseline (T003)

**Captured**: 2026-12-05 from a detached `git worktree` at `HEAD` (`bd285e5`), with the
current dependency tree linked in. No working-tree files were modified to produce this.

## Baseline (`HEAD`, Bootstrap + `App.css`)

| Metric | Result |
|---|---|
| Test files | **112 passed / 112** |
| Tests | **1432 passed / 1432** |
| Statements | 98.15% (3091/3149) |
| Branches | 95.10% (2661/2798) |
| Functions | 99.01% (1004/1014) |
| Lines | 98.77% (2732/2766) |
| Failures / skips | 0 / 0 |

Command:

```bash
git worktree add --detach "$TMPDIR/nkst-baseline-014" HEAD
ln -s "$PWD/src/web/node_modules" "$TMPDIR/nkst-baseline-014/src/web/node_modules"
cd "$TMPDIR/nkst-baseline-014/src/web" && npx vitest run --coverage
git worktree remove --force "$TMPDIR/nkst-baseline-014"
```

## Converted tree

| Metric | Result |
|---|---|
| Test files | **114 passed / 114** |
| Tests | **1442 passed / 1442** |
| Statements | 98.18% (3131/3189) |
| Branches | 95.13% (2679/2816) |
| Functions | 99.01% (1008/1018) |
| Lines | 98.78% (2769/2803) |

The delta is exactly the two new unit files added for the migration
(`src/shared/ui/cx.test.ts`, `src/shared/ui/primitives.test.ts`); no existing test was deleted
or weakened.

## Notes

- The legacy E2E/browser baseline (Playwright across four browsers) requires the Docker stack
  and is tracked under T083–T085; it is not represented in this unit/component baseline.
- Pre-migration screenshots for all 27 routes (T002) require the same stack; the route
  inventory in `evidence/route-inventory.md` is the structural baseline that survives.
