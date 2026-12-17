// Sign-in feature entry point (028-platform-stabilization T112). Navigation
// and the shell import this file only, never the feature internals.
// Strict TS: no `any`.

export { SignInScreen } from './components/SignInScreen';
export { FIRST_LOGIN_PATH, SIGN_IN_PATH } from './api/signInApi';
export { NON_DISCLOSING_SIGN_IN_MESSAGE, describeSignInError } from './api/signInError';
export { normalizeSignInSession } from './api/sessionNormalization';
