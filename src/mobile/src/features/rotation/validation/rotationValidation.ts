// Rotation password validation (028-platform-stabilization T009: split out
// of ForcedRotationScreen.tsx).

export interface RotationValidationInput {
  currentPassword: string;
  newPassword: string;
  confirmPassword: string;
}

/**
 * Client-side A2 validation mirroring contract 4.2 plus the 12-character
 * policy (FR-007) and reuse/confirm rules (FR-008). Returns one message per
 * violated rule; empty means the input may be submitted. Server 422 details
 * remain authoritative.
 */
export function validateRotationPassword(input: RotationValidationInput): string[] {
  const violations: string[] = [];
  if (input.currentPassword.length === 0) {
    violations.push('Enter your temporary password.');
  }
  if (input.newPassword.length < 12) {
    violations.push('Use at least 12 characters.');
  }
  if (!/[A-Z]/.test(input.newPassword)) {
    violations.push('Add an upper-case letter (A-Z).');
  }
  if (!/[a-z]/.test(input.newPassword)) {
    violations.push('Add a lower-case letter (a-z).');
  }
  if (!/[0-9]/.test(input.newPassword)) {
    violations.push('Add a digit (0-9).');
  }
  if (!/[^A-Za-z0-9]/.test(input.newPassword)) {
    violations.push('Add a special character (for example !@#$%).');
  }
  if (input.newPassword.length > 0 && input.newPassword === input.currentPassword) {
    violations.push('The new password must differ from the temporary password.');
  }
  if (input.confirmPassword !== input.newPassword) {
    violations.push('The confirmation does not match the new password.');
  }
  return violations;
}
