import type { TFunction } from 'i18next'
import en from '../../shared/i18n/en.json'
import {
  ASSIGNMENT_ONLY_NOTE_KEY,
  assignmentOnlyNote,
  removalKeptToast,
  removalMessage,
  removalTitle,
} from './leadershipAssignmentCopy'

function fill(template: string, params: Record<string, string>): string {
  return Object.entries(params).reduce(
    (text, [name, value]) => text.split(`{{${name}}}`).join(value),
    template,
  )
}

function lookup(key: string, opts?: Record<string, string>): string {
  const value = key.split('.').reduce<unknown>((current, part) => {
    if (current && typeof current === 'object' && part in (current as Record<string, unknown>)) {
      return (current as Record<string, unknown>)[part]
    }
    return undefined
  }, en)
  if (typeof value !== 'string') return key
  if (!opts) return value
  return fill(value, opts)
}

const t = lookup as unknown as TFunction

describe('leadershipAssignmentCopy i18n wiring (T092)', () => {
  it('exposes the assignment-only note key', () => {
    expect(ASSIGNMENT_ONLY_NOTE_KEY).toBe('leadership.assignmentOnlyNote')
  })

  it('resolves the assignment-only note from the en bundle', () => {
    expect(assignmentOnlyNote(t)).toBe(en.leadership.assignmentOnlyNote)
  })

  it('resolves the removal title from the en bundle', () => {
    expect(removalTitle(t, 'Pastor')).toBe(fill(en.leadership.removalTitle, { roleLabel: 'Pastor' }))
  })

  it('resolves the removal message from the en bundle', () => {
    expect(removalMessage(t, 'John', 'Doe', 'elder')).toBe(
      fill(en.leadership.removalMessage, { name: 'John Doe', roleLabel: 'elder' }),
    )
  })

  it('trims the member name in the removal message', () => {
    expect(removalMessage(t, '  John  ', '', 'elder')).toBe(
      fill(en.leadership.removalMessage, { name: 'John', roleLabel: 'elder' }),
    )
  })

  it('resolves the member-kept toast from the en bundle', () => {
    expect(removalKeptToast(t, 'Deacon')).toBe(
      fill(en.leadership.removalKeptToast, { roleLabel: 'Deacon' }),
    )
  })
})
