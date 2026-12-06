# Mobile Screen and Component Inventory

**Feature**: `015-web-api-hygiene-cleanup` | **Task**: T002 | **Date**: 2026-12-06
**Scope**: `src/mobile/` excluding `node_modules/`. Read-only audit. No source file changed.
**Rules**: Web hygiene rules FR-002 through FR-008 apply to mobile. One term names one thing.

## Method

The reviewer listed every file outside `node_modules/`. The reviewer read each source file. The reviewer searched for raw graphic path data, emblem characters, header landmarks, magic style values, background patterns, test selectors, and legacy hooks. The reviewer recorded Expo platform files explicitly.

## Result Summary

The mobile app holds 5 source files. The mobile app holds 1 screen. The mobile app holds 0 shared components. The mobile app holds 0 navigation modules. The mobile app holds 0 theme modules. The mobile app holds 0 icon modules. The mobile app holds 0 test files. The `assets/` directory is empty.

## Module Owner Table (C2 Resolution)

Each directory group has exactly one owner. QA verifies all groups but owns none.

| Group | Path | Owner |
|---|---|---|
| M1 | `src/mobile/` root, `App.tsx`, Expo and tool config | Mobile Principal |
| M2 | `src/mobile/src/screens/` | Mobile Senior |
| M3 | `src/mobile/src/hooks/`, `src/mobile/src/featureFlags.ts` | Mobile Developer |
| V | Verification of all groups | QA Principal, with UI/UX Senior for landmark, heading, and icon checks |

## Inventory

### M1 — App entry and platform config — Owner: Mobile Principal

| Path | Kind | Plausible hygiene categories | Notes |
|---|---|---|---|
| `src/mobile/App.tsx` | navigation (entry) | landmark, heading, magic-style, selector | The file renders one placeholder view inside `NavigationContainer`. The file defines no navigator. The file sets no accessibility role. The file sets no test identifier. The file holds one magic color value (`#fff`). |
| `src/mobile/app.json` | theme (Expo platform config) | none | The file declares the Expo app name, portrait orientation, and iOS plus Android targets. The file is platform-specific. |
| `src/mobile/babel.config.js` | theme (Expo platform config) | none | The file loads `babel-preset-expo`. The file is platform-specific. |
| `src/mobile/metro.config.js` | theme (Expo platform config) | none | The file loads the Expo Metro default config. The file is platform-specific. |
| `src/mobile/tsconfig.json` | theme (tool config) | none | The file extends `expo/tsconfig.base` with strict mode. |
| `src/mobile/eslint.config.js` | theme (tool config) | magic-style, legacy-hook | The file disables `no-inline-styles`, `no-color-literals`, and `sort-styles` as pre-existing formatting concerns. A later task re-enables or replaces these checks when theme tokens land. |
| `src/mobile/package.json` | theme (tool config) | none | The file pins Expo 57, React Native 0.86, React 19, and React Navigation 6. The file lists no icon library, no theme library, and no test runner. |

### M2 — Screens — Owner: Mobile Senior

| Path | Kind | Plausible hygiene categories | Notes |
|---|---|---|---|
| `src/mobile/src/screens/RegistrationScreen.tsx` | screen | duplicate-header, landmark, heading, magic-style, selector, legacy-hook | The screen is the only screen in the app. The screen renders one header view and one title text. The screen sets no accessibility role on the header, the title, or any control. The screen sets no test identifier on any input, button, list, or switch. The screen holds magic color values (`#666`, `#ccc`, `#f9f9f9`, `#0066ff`, `#fff`, `#f0f0f0`, `#e0e0e0`) and magic numeric values (padding, font size, radius) inside a file-local style sheet. No theme module exists. The screen holds no icon and no emblem, but no typed icon module exists for future icons. The screen duplicates the register mutation and the double-tap guard from `useMobileRegister`. |

### M3 — Hooks and feature flags — Owner: Mobile Developer

| Path | Kind | Plausible hygiene categories | Notes |
|---|---|---|---|
| `src/mobile/src/hooks/useMobileRegister.ts` | legacy-hook (register hook) | legacy-hook, selector | The hook defines the register mutation and the double-tap guard. The only screen does not use the hook. The hook is dead logic or duplicate logic. A later task removes the hook or rewires the screen to use it. |
| `src/mobile/src/hooks/useBaptism.ts` | legacy-hook (baptism hook) | legacy-hook | The file redeclares `setIsBaptised` over the state setter from `useState`. The redeclaration breaks compilation. The file exports the function with `export type`, which is wrong. A later task fixes the setter name and the export form. |
| `src/mobile/src/featureFlags.ts` | legacy-hook (feature-flag hook) | legacy-hook, magic-style | The file defines `useFeatureFlag` at the `src/` root instead of under `hooks/`. A later task moves the file. The file holds magic numeric values for `staleTime` and `gcTime` (`60 * 1000`). |

## Missing pieces

- The app has no `components/` directory. The app has no shared component.
- The app has no `navigation/` directory. The app declares `NavigationContainer` but no stack or tab navigator.
- The app has no `theme/` directory. All colors and sizes live inside file-local style sheets.
- The app has no icon module. No raw graphic path strings exist. No emblem characters exist. The gap matters because FR-002 and FR-003 require a single approved typed icon module before cleanup ends.
- The app has no test directory and no test file. The `package.json` script list has no test command.
- The `assets/` directory is empty.

## Surprising areas

- `RegistrationScreen.tsx` imports `./featureFlags` and `./hooks/useBaptism`. Both paths resolve wrong from `screens/`. The correct paths are `../featureFlags` and `../hooks/useBaptism`.
- `RegistrationScreen.tsx` uses `username`, `password`, `setUsername`, `setPassword`, and `setSelectedChurchId` without declaring them. The file cannot compile as written.
- `useBaptism.ts` redeclares `setIsBaptised`. The file cannot compile as written.
- The screen carries its own register mutation while `useMobileRegister` carries the same logic unused. One definition must survive.
- `App.tsx` never renders `RegistrationScreen`. No navigator links the screen to the entry point.
- The screen uses `navigation.replace('Dashboard')`. No `Dashboard` screen exists.
- The screen fetches `/api/members/current` and `/api/v1/auth/register` with relative URLs. Relative URLs do not resolve on a native device without a configured base URL.
- The screen nests a `FlatList` inside a `ScrollView`. The nesting risks scroll conflicts on iOS and Android.
