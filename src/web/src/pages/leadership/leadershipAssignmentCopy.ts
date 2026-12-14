export const ASSIGNMENT_ONLY_NOTE =
  'Assign to an existing member only. No new account is created.'

export function removalTitle(roleLabel: string): string {
  return `Remove ${roleLabel} title?`
}

export function removalMessage(
  firstName: string,
  lastName: string,
  roleLabel: string,
): string {
  const name = `${firstName} ${lastName}`.trim()
  return `Remove ${name} as ${roleLabel}? The member record stays. The title becomes inactive.`
}

export function removalKeptToast(roleLabel: string): string {
  return `${roleLabel} title removed. Member record kept.`
}
