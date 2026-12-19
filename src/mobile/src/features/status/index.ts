// Status feature entry point (028-platform-stabilization T112). Navigation
// and the shell import this file only, never the feature internals.
// Strict TS: no `any`.

export { StatusScreen } from './components/StatusScreen';
// The verification gate stays a shared hook (the shell and the API client
// read it); the feature re-exports it so composition reads one entry point.
export {
  STATUS_ROUTE,
  RESTRICTED_ROUTES,
  canAccessRestricted,
  isRestrictedRoute,
} from '../../hooks/useVerificationStatus';
export type { VerificationGateStatus } from '../../hooks/useVerificationStatus';
