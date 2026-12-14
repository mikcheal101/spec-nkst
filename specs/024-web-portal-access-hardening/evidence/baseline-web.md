# Baseline Web — `src/web/` (T002)

**Branch**: `024-web-portal-access-hardening`
**Date (UTC)**: 2026-12-14
**Command**: `npm run test` in `src/web/` (`vitest run`, non-watch)

## Result

- Exit code: 0
- Test Files: 216 passed (216 total), 0 failed
- Tests: 2082 passed (2082 total), 0 failed, 0 skipped
- Duration: 98.38s (second run; first run 108.93s identical counts)

## Raw output

```
> church-management-web@1.0.0 test
> vitest run


 RUN  v4.1.12 /Users/apple/code/nkst-sys/src/web

Not implemented: navigation to another Document
Not implemented: navigation to another Document

 Test Files  216 passed (216)
      Tests  2082 passed (2082)
   Start at  00:30:26
   Duration  98.38s (transform 28.61s, setup 53.05s, import 121.05s, tests 530.73s, environment 621.33s)
```

## Notes

- `Not implemented: navigation to another Document` is pre-existing jsdom noise, not a failure.
- Vitest default reporter emits summary only; log above is complete.
- No files modified, no commits.
