// Rotation feature entry point (028-platform-stabilization T112). Navigation
// and the shell import this file only, never the feature internals.
// Strict TS: no `any`.

export { ForcedRotationScreen } from './components/ForcedRotationScreen';
export { describeRotationError } from './api/rotationError';
export { validateRotationPassword } from './validation/rotationValidation';
