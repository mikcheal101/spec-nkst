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
