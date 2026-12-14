# Story 5 results (T054) — Add-member Baptism single toggle

- Date (UTC): 2026-12-14T01:11:31Z
- Branch: `024-web-portal-access-hardening` (commit `fe3e6c1`, short SHA at run time)
- Scope: T054 only. No source files modified by this run; this evidence file is the only write.
- Verdict: GREEN — all story and gate checks PASS. Both prior blockers are fixed: 8 Members.* files migrated checkbox→switch (70/70) and MemberBaptismFields.test lint split (8/8 + eslint clean). Gate "green before polish" is MET.

## Story-scoped tests (GREEN)

### T049 — Single toggle, label alignment, touch target, contrast (`MemberBaptismFields.test.tsx`)
- Command (in `src/web/`): `npx vitest run src/pages/members/MemberBaptismFields.test.tsx`
- Exit code: 0
- Result: `Test Files 1 passed (1)` / `Tests 8 passed (8)` (8/8 PASS)

### Blocker-fix confirmation — 8 Members.* files checkbox→switch (70/70)
- Command (in `src/web/`): `npx vitest run src/pages/Members.admin-flows.test.tsx src/pages/Members.baptism-form.test.tsx src/pages/Members.baptism.test.tsx src/pages/Members.create-outcomes-a.test.tsx src/pages/Members.create-validation.test.tsx src/pages/Members.member-form-b.test.tsx src/pages/Members.permissions.test.tsx src/pages/Members.sort-pagination.test.tsx`
- Exit code: 0
- Result: `Test Files 8 passed (8)` / `Tests 70 passed (70)` (70/70 PASS)
- Files: `Members.admin-flows.test.tsx`, `Members.baptism-form.test.tsx`, `Members.baptism.test.tsx`, `Members.create-outcomes-a.test.tsx`, `Members.create-validation.test.tsx`, `Members.member-form-b.test.tsx`, `Members.permissions.test.tsx`, `Members.sort-pagination.test.tsx`.

### Legacy-removal guard (`legacy-removal.test.ts`)
- Command (in `src/web/`): `npx vitest run src/styles/legacy-removal.test.ts`
- Exit code: 0
- Result: `Test Files 1 passed (1)` / `Tests 4 passed (4)` (4/4 PASS)

### T050 — Playwright Baptism control journey (`e2e/member-baptism.spec.ts`) — LIST ONLY, not executed
- Command (in `src/web/`): `npx playwright test e2e/member-baptism.spec.ts --list`
- Exit code: 0
- Result: `Total: 28 tests in 1 file` (7 tests × chromium, firefox, webkit, edge)
- Breakdown: 3 viewport layout checks (375px / 768px / desktop) + pointer toggle + keyboard toggle + 44px/AA/emoji check + touch tap.
- NOT executed: browsers were never launched — execution needs the dev server + seeded auth per task instructions.

## Full suite (GREEN — gate MET)

### Web unit suite
- Command (in `src/web/`): `npm run test`
- Exit code: 0
- Result: `Test Files 220 passed (220)` / `Tests 2099 passed (2099)` (2099/2099 PASS)

## Static analysis (GREEN — lint PASS, typecheck PASS)

### Web lint (GREEN)
- Command (in `src/web/`): `npm run lint` (`eslint src --max-warnings=0`)
- Exit code: 0
- Result: PASS, clean (no errors, no warnings). Prior `max-lines-per-function` error in `MemberBaptismFields.test.tsx` is resolved via lint split.

### Web typecheck (GREEN)
- Command (in `src/web/`): `npx tsc --noEmit`
- Exit code: 0
- Result: PASS, clean (no output).

## Styling note (required by T054)
- `src/web/src/styles/baptism.css` is delivered (7622 bytes) but unwired: repo-wide search for `baptism.css` in `src/` returns only the self-referencing wiring comment inside `baptism.css` itself — zero imports.
- T051 keeps inline Tailwind utilities in `src/web/src/pages/members/MemberBaptismFields.tsx` to satisfy T049 `className` assertions; wiring `baptism.css` is an explicit polish follow-up, not part of this story gate.

## Summary table

| Check | Command (cwd) | Exit | Count / status |
|---|---|---|---|
| T049 component | `npx vitest run src/pages/members/MemberBaptismFields.test.tsx` (`src/web/`) | 0 | 8/8 PASS |
| Members.* blocker fix (8 files) | `npx vitest run src/pages/Members.*.test.tsx` (8 files, `src/web/`) | 0 | 70/70 PASS |
| Legacy removal | `npx vitest run src/styles/legacy-removal.test.ts` (`src/web/`) | 0 | 4/4 PASS |
| T050 Playwright | `npx playwright test e2e/member-baptism.spec.ts --list` (`src/web/`) | 0 | 28 listed (7×4 projects), not executed |
| Web full suite | `npm run test` (`src/web/`) | 0 | 220 files / 2099 tests, all PASS — GREEN |
| Web lint | `npm run lint` (`src/web/`) | 0 | PASS, clean |
| Web typecheck | `npx tsc --noEmit` (`src/web/`) | 0 | PASS |
