# Inline Style Inventory (T099)

**Measured**: 2026-12-05 on `src/web/src/**/*.tsx` (tests excluded).
**Final state**: 15 `style={{…}}` instances remain across 8 files. Every remaining instance
contains at least one runtime-computed value (props, conditionals, or data-derived colors);
0 literal-only objects remain convertible.

## Final inventory

| File | Inline styles | Runtime-computed value(s) retained |
|---|---:|---|
| `pages/Members.tsx` | 5 | avatar gradient/shadow, baptism status colors, admin button color, filter color |
| `pages/Settings.tsx` | 3 | permission action color map and CSS custom property |
| `pages/PersonDetail.tsx` | 2 | status badge colors/border, status dot color |
| `shared/components/Skeleton.tsx` | 1 | `width`/`height`/`borderRadius` props forwarded to the primitive |
| `shared/components/LoadingSpinner.tsx` | 1 | `size` prop |
| `pages/Churches.tsx` | 1 | filter color based on selected value |
| `components/GlobalSearch.tsx` | 1 | active-option background |
| `components/ChurchCombobox.tsx` | 1 | active-option background |

## Conversion record

- 426 literal style objects were converted across 18 files by
  `evidence/tools/inline-to-tailwind.py`.
- 18 objects were skipped by the codemod because they contained dynamic values. Of those,
  3 literal declarations nested inside dynamic objects (two `paddingLeft`/`resize` styles in
  `Churches.tsx`, one conditional margin in `Skeleton.tsx`) were moved manually to utilities,
  leaving only the dynamic declaration inline.
- A further 6 reconstructed files (`Members.tsx`, `Churches.tsx`, `PersonDetail.tsx`,
  `Settings.tsx`, `ChurchCombobox.tsx`, `GlobalSearch.tsx`) were rebuilt from `HEAD` with
  `tailwind-codemod.py` after the first codemod run corrupted overlapping JSX tags, then
  re-processed with the fixed inline codemod.
- Generated utilities received a trailing `!` only when merged into an existing plain
  `className`, preserving the previous inline-style precedence.
- The Phase 7 review found two module-level static style objects in `pages/Profile.tsx`
  (`inputWrapStyle` and `iconStyle`) that the object-literal scan did not count because they
  were applied through variables. They were converted to utilities (`relative flex items-center`
  and the absolutely positioned icon classes), so the final tree has **zero static inline
  style objects** in that file.

## Policy

- Keep inline only for values computed at runtime: avatar/toggle colors, progress widths,
  dropdown coordinates, and library props that cannot be expressed as a static class.
- Every literal declaration (`padding`, `fontSize`, `display`, `gap`, `borderRadius`, literal
  colors) now lives in a Tailwind utility or shared component.
- Visual parity was verified with `computed-style-snapshot.mjs` on `/login`, `/dashboard`,
  `/members`, `/churches`, `/settings`, and `/search?q=grace` before and after conversion:
  identical element counts and zero substantive computed-style differences (only a
  timing-dependent spinner transform differed).

## Verification

```bash
python3 specs/014-web-tailwind-migration/evidence/tools/inline-to-tailwind.py --dry-run src/web/src
# DRY RUN: 0 objects converted in 0 files; 15 skipped
```

`npm run build`, `npm run lint`, and `npx vitest run --coverage` (114 files / 1,442 tests)
pass on the final tree.
