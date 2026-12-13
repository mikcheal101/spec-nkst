import { describe, expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import AccessDeniedPanel from './Profile.accessDenied'
import en from '../shared/i18n/en.json'

// Resolve keys from the English bundle, as i18n does.
function lookup(key: string): string {
  const value = key.split('.').reduce<unknown>((current, part) => {
    if (current && typeof current === 'object' && part in current) {
      return (current as Record<string, unknown>)[part]
    }
    return undefined
  }, en)
  return typeof value === 'string' ? value : key
}

vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: lookup }) }))

describe('AccessDeniedPanel text', () => {
  it('shows the access denied title', () => {
    render(<AccessDeniedPanel />)
    expect(screen.getByRole('heading', { name: 'Access denied' })).toBeInTheDocument()
  })

  it('shows the administrator guidance body', () => {
    render(<AccessDeniedPanel />)
    expect(screen.getByText('Contact your church administrator for access.')).toBeInTheDocument()
  })

  it('shows no retry button', () => {
    render(<AccessDeniedPanel />)
    expect(screen.getByTestId('profile-access-denied').querySelector('button')).toBeNull()
  })
})
