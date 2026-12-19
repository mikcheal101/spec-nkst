// Contributions feature entry point (028-platform-stabilization T112).
// Navigation and the shell import this file only, never the internals
// (api, hooks, validation, components). Strict TS: no `any`.

export { ContributionsScreen } from './ContributionsScreen';
export type { UseContributionSubmitResult } from './hooks/useContributionSubmit';
