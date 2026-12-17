// Profile feature entry point. Navigation imports this file only; the
// internals (api, hooks, validation, components) stay private to the feature.
// Strict TS: no `any`.

export { ProfileView } from './components/ProfileView';
export { useMemberProfileContainer } from './hooks/useMemberProfileContainer';
export type { MemberProfile, ProfileRequest } from './api/profileApi';
