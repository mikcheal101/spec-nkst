# Foundational Primitives — Test Evidence (T025)

**Date**: 2026-12-05

```bash
npx vitest run src/shared/ui src/shared/components src/components/LanguageSwitcher.test.tsx
```

**Result**: **11 files / 89 tests passed**, 0 failed, 0 skipped.

Covered primitives/components:

- `cx` class composer and `primitives.ts` variant maps (new unit tests)
- `Skeleton`, `LoadingSpinner`, `LoadingScreen`
- `ConfirmDialog` (focus trap, Escape, destructive action)
- `DataTable` (empty/loading states, table semantics)
- `SearchableSelect` (combobox roles, keyboard)
- `ErrorBoundary`
- `LanguageSwitcher` (accessible name, persisted choice)

The full suite and coverage are recorded in `release-gate.md`; Playwright ax/browser runs are
tracked under T083–T086.
