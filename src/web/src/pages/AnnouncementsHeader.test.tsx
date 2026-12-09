// Announcements header extract test.
// Proves the create button renders only with the create permission and
// forwards the click to the create handler.

import { render, screen, fireEvent } from '@testing-library/react'
import AnnouncementsHeader from './AnnouncementsHeader'

describe('AnnouncementsHeader', () => {
  it('renders the title and subtitle', () => {
    render(<AnnouncementsHeader canCreate={false} onCreate={vi.fn()} />)
    expect(screen.getByText('Announcements')).toBeInTheDocument()
    expect(screen.getByText('Manage church announcements')).toBeInTheDocument()
  })

  it('opens the create form when permitted', () => {
    const onCreate = vi.fn()
    render(<AnnouncementsHeader canCreate onCreate={onCreate} />)
    fireEvent.click(screen.getByRole('button', { name: 'New Announcement' }))
    expect(onCreate).toHaveBeenCalledTimes(1)
  })

  it('hides the create button without the permission', () => {
    render(<AnnouncementsHeader canCreate={false} onCreate={vi.fn()} />)
    expect(screen.queryByRole('button', { name: 'New Announcement' })).not.toBeInTheDocument()
  })
})
