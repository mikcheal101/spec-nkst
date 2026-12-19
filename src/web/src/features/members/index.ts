// Members feature entry point (028-platform-stabilization T109).
// Composition code (pages, App) imports the feature through this module,
// never through its internals.
export { default as MembersPage } from './components/MembersPage'
export { default as PersonDetail } from './components/PersonDetail'
export { CommunicantApprovalPage as CommunicantApprovalPageDefault } from './components/CommunicantApprovalPage'
export { VerificationReviewGuard } from './components/VerificationReviewGuards'
export { VerificationReviewQueue } from './components/VerificationReviewQueue'
