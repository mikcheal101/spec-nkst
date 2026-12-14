// Announcements dialogs-host extract test.
// Proves the form dialog mounts only while the form is open and the
// read-only view dialog mounts only while an announcement is selected.

import { render, screen } from '@testing-library/react'
import type { AnnouncementFormState } from './AnnouncementDialogs'
import type { Announcement } from './AnnouncementsTable'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))

import AnnouncementsDialogsHost from './AnnouncementsDialogsHost'

const FORM: AnnouncementFormState = { title: '', content: '', priority: 'LOW', expiresAt: '', rolesAllowed: [] }
const VIEWING: Announcement = {
  id: 'a1', title: 'Sunday Service', content: 'All welcome', priority: 'HIGH', expiresAt: '', rolesAllowed: [],
}

function host(overrides: Partial<Parameters<typeof AnnouncementsDialogsHost>[0]> = {}) {
  return (
    <AnnouncementsDialogsHost
      showForm={false}
      editing={null}
      form={FORM}
      roles={[]}
      saving={false}
      viewing={null}
      setForm={vi.fn()}
      onToggleRole={vi.fn()}
      onSubmit={vi.fn()}
      onCloseForm={vi.fn()}
      onCloseView={vi.fn()}
      {...overrides}
    />
  )
}

describe('AnnouncementsDialogsHost', () => {
  it('renders neither dialog when both are closed', () => {
    render(host())
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('mounts the create form dialog while the form is open', () => {
    render(host({ showForm: true }))
    expect(screen.getByRole('dialog', { name: 'New Announcement' })).toBeInTheDocument()
  })

  it('mounts the edit form dialog while editing', () => {
    render(host({ showForm: true, editing: VIEWING }))
    expect(screen.getByRole('dialog', { name: 'Edit Announcement' })).toBeInTheDocument()
  })

  it('mounts the read-only view dialog while an announcement is selected', () => {
    render(host({ viewing: VIEWING }))
    expect(screen.getByRole('dialog', { name: 'Sunday Service' })).toBeInTheDocument()
  })
})

describe('Announcement dialog width', () => {
  it('uses one wide card class without narrow limits', () => {
    render(host({ showForm: true }))
    const dialog = screen.getByRole('dialog', { name: 'New Announcement' })
    expect(dialog).toHaveClass('w-full')
    expect(dialog).toHaveClass('max-w-4xl')
    expect(dialog).not.toHaveClass('max-w-lg')
  })
})

describe('Announcement priority no-clip', () => {
  it('wraps priority options and keeps labels on one line', () => {
    render(host({ showForm: true, roles: [] }))
    const group = screen.getByRole('radiogroup', { name: 'Priority' })
    expect(group.className).toMatch(/flex-wrap/)
    for (const name of ['LOW', 'MEDIUM', 'HIGH', 'URGENT']) {
      const option = screen.getByRole('radio', { name })
      expect(option.className).toMatch(/break-words/)
      expect(option.className).toMatch(/min-w-0/)
      expect(option.className).not.toMatch(/whitespace-nowrap/)
      expect(option.className).not.toMatch(/shrink-0/)
    }
    expect(group.closest('div[class*="grid"]')?.className ?? group.parentElement?.className ?? '').toMatch(/min-w-0/)
  })
})

describe('Announcement role option contrast', () => {
  it('shows the selected role with one high-contrast pair only', () => {
    render(host({ showForm: true, roles: ['ADMIN'], form: { ...FORM, rolesAllowed: ['ADMIN'] } }))
    const active = screen.getByRole('button', { name: 'ADMIN' })
    expect(active).toHaveAttribute('aria-pressed', 'true')
    expect(active).toHaveClass('bg-accent-strong')
    expect(active).toHaveClass('text-on-accent')
    expect(active).not.toHaveClass('text-accent-strong')
    expect(active).not.toHaveClass('bg-info-surface')
    expect(active).not.toHaveClass('text-info')
  })

  it('keeps the idle role readable on its idle surface', () => {
    render(host({ showForm: true, roles: ['ADMIN'], form: { ...FORM, rolesAllowed: [] } }))
    const idle = screen.getByRole('button', { name: 'ADMIN' })
    expect(idle).toHaveAttribute('aria-pressed', 'false')
    expect(idle).toHaveClass('bg-info-surface')
    expect(idle).toHaveClass('text-info')
    expect(idle).not.toHaveClass('bg-accent')
  })
})
