import type { TFunction } from 'i18next'

export const ASSIGNMENT_ONLY_NOTE_KEY = 'leadership.assignmentOnlyNote' as const

export function assignmentOnlyNote(t: TFunction): string {
  return t(ASSIGNMENT_ONLY_NOTE_KEY)
}

export function removalTitle(t: TFunction, roleLabel: string): string {
  return t('leadership.removalTitle', { roleLabel })
}

export function removalMessage(
  t: TFunction,
  firstName: string,
  lastName: string,
  roleLabel: string,
): string {
  const name = `${firstName} ${lastName}`.trim()
  return t('leadership.removalMessage', { name, roleLabel })
}

export function removalKeptToast(t: TFunction, roleLabel: string): string {
  return t('leadership.removalKeptToast', { roleLabel })
}
