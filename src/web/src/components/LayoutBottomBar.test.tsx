import { render, screen, fireEvent, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'

const { mockChangeLanguage, mockAuthData } = vi.hoisted(() => {
  const authData = {
    user: {
      username: 'admin',
      permissions: ['can_read_church', 'can_view_members', 'can_read_contribution', 'can_read_announcements'] as string[],
      churchId: '1',
      roles: ['ADMIN'],
    },
    logout: vi.fn(),
    loading: false,
  } as any
  return {
    mockLogout: authData.logout,
    mockChangeLanguage: vi.fn(),
    mockAuthData: authData,
  }
})

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: mockChangeLanguage } }),
}))
vi.mock('../context/AuthContext', () => ({
  useAuth: () => mockAuthData,
}))
vi.mock('./GlobalSearch', () => ({
  default: () => <input type="text" placeholder="common.search..." />,
}))

import Layout from './Layout'

function renderLayout() {
  return render(
    <MemoryRouter>
      <Layout>Child content</Layout>
    </MemoryRouter>
  )
}

describe('Layout bottom bar', () => {
  it('renders the phone bottom bar with primary destinations and a More disclosure', () => {
    window.innerWidth = 500
    renderLayout()
    const bar = screen.getByTestId('bottom-bar')
    expect(bar).toHaveAttribute('aria-label', 'Primary mobile')
    expect(within(bar).getByText('nav.dashboard')).toBeInTheDocument()
    expect(within(bar).getByText('nav.churches')).toBeInTheDocument()
    expect(within(bar).getByText('nav.members')).toBeInTheDocument()
    expect(within(bar).getByText('nav.contributions')).toBeInTheDocument()
    const moreButton = within(bar).getByRole('button', { name: 'nav.more' })
    expect(moreButton).toHaveAttribute('aria-expanded', 'false')
    expect(moreButton).toHaveAttribute('aria-controls', 'bottom-bar-more')
    expect(document.getElementById('bottom-bar-more')).not.toBeInTheDocument()
  })

  it('opens the More disclosure on toggle and closes it on second toggle', async () => {
    renderLayout()
    const user = userEvent.setup()
    await user.click(screen.getByRole('button', { name: 'nav.more' }))
    const moreButton = screen.getByRole('button', { name: 'nav.more' })
    expect(moreButton).toHaveAttribute('aria-expanded', 'true')
    const panel = document.getElementById('bottom-bar-more')
    expect(panel).toBeInTheDocument()
    expect(within(panel as HTMLElement).getByText('nav.announcements')).toBeInTheDocument()
    await user.click(moreButton)
    expect(screen.getByRole('button', { name: 'nav.more' })).toHaveAttribute('aria-expanded', 'false')
    expect(document.getElementById('bottom-bar-more')).not.toBeInTheDocument()
  })

  it('closes the More disclosure on Escape and returns focus to the More button', async () => {
    renderLayout()
    await userEvent.setup().click(screen.getByRole('button', { name: 'nav.more' }))
    expect(document.getElementById('bottom-bar-more')).toBeInTheDocument()
    fireEvent.keyDown(document, { key: 'Escape' })
    expect(document.getElementById('bottom-bar-more')).not.toBeInTheDocument()
    const moreButton = screen.getByRole('button', { name: 'nav.more' })
    expect(moreButton).toHaveAttribute('aria-expanded', 'false')
    expect(document.activeElement).toBe(moreButton)
  })

  it('ignores non-Escape keys while the More disclosure is open', async () => {
    renderLayout()
    await userEvent.setup().click(screen.getByRole('button', { name: 'nav.more' }))
    expect(document.getElementById('bottom-bar-more')).toBeInTheDocument()
    fireEvent.keyDown(document, { key: 'a' })
    fireEvent.keyDown(document, { key: 'Tab' })
    expect(document.getElementById('bottom-bar-more')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'nav.more' })).toHaveAttribute('aria-expanded', 'true')
    fireEvent.keyDown(document, { key: 'Escape' })
    expect(document.getElementById('bottom-bar-more')).not.toBeInTheDocument()
  })

  it('closes the More disclosure when a bottom-bar destination is activated', async () => {
    renderLayout()
    const user = userEvent.setup()
    await user.click(screen.getByRole('button', { name: 'nav.more' }))
    const panel = document.getElementById('bottom-bar-more') as HTMLElement
    await user.click(within(panel).getByText('nav.announcements'))
    expect(document.getElementById('bottom-bar-more')).not.toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'nav.more' }))
    expect(document.getElementById('bottom-bar-more')).toBeInTheDocument()
    await user.click(within(screen.getByTestId('bottom-bar')).getByText('nav.dashboard'))
    expect(document.getElementById('bottom-bar-more')).not.toBeInTheDocument()
  })

  it('marks the matching overflow destination active inside the More disclosure', async () => {
    render(
      <MemoryRouter initialEntries={['/announcements']}>
        <Layout>Child content</Layout>
      </MemoryRouter>
    )
    await userEvent.setup().click(screen.getByRole('button', { name: 'nav.more' }))
    const panel = document.getElementById('bottom-bar-more') as HTMLElement
    const link = within(panel).getByText('nav.announcements').closest('a')
    expect(link).toHaveClass('bg-accent')
  })

  it('hides the More disclosure when every destination fits the primary row', () => {
    const saved = { ...mockAuthData.user }
    mockAuthData.user = { ...saved, permissions: [] as string[] }
    renderLayout()
    const bar = screen.getByTestId('bottom-bar')
    expect(within(bar).getByText('nav.dashboard')).toBeInTheDocument()
    expect(within(bar).queryByRole('button', { name: 'nav.more' })).not.toBeInTheDocument()
    expect(document.getElementById('bottom-bar-more')).not.toBeInTheDocument()
    mockAuthData.user = saved
  })
})
