import { render, screen, fireEvent, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'

const { mockLogout, mockChangeLanguage, mockAuthData } = vi.hoisted(() => {
  const authData = {
    user: {
      username: 'admin',
      permissions: ['can_read_church', 'can_read_members', 'can_read_contribution', 'can_read_announcements'] as string[],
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

describe('Layout', () => {
  it('renders children', () => {
    renderLayout()
    expect(screen.getByText('Child content')).toBeInTheDocument()
  })

  it('renders brand name without the old Tiv slogan', () => {
    renderLayout()
    expect(screen.getByText('ChurchMS')).toBeInTheDocument()
    expect(screen.queryByText(/Nongo u Kristu u ken Sudan hen Tiv/i)).not.toBeInTheDocument()
  })

  it('renders sidebar navigation items based on permissions', () => {
    renderLayout()
    expect(screen.getAllByText('nav.dashboard').length).toBeGreaterThanOrEqual(1)
    expect(screen.getAllByText('nav.churches').length).toBeGreaterThanOrEqual(1)
    expect(screen.getAllByText('nav.members').length).toBeGreaterThanOrEqual(1)
    expect(screen.getAllByText('nav.contributions').length).toBeGreaterThanOrEqual(1)
    expect(screen.getAllByText('nav.announcements').length).toBeGreaterThanOrEqual(1)
  })

  it('matches permissions case-insensitively', () => {
    const saved = { ...mockAuthData.user }
    mockAuthData.user = { ...saved, permissions: ['CAN_READ_ANNOUNCEMENTS', 'CAN_READ_MEMBERS', 'CAN_READ_CHURCH'] }
    renderLayout()
    expect(screen.getAllByText('nav.announcements').length).toBeGreaterThanOrEqual(1)
    expect(screen.getAllByText('nav.members').length).toBeGreaterThanOrEqual(1)
    expect(screen.queryByText('nav.pastors')).not.toBeInTheDocument()
    mockAuthData.user = saved
  })

  it('hides nav items for missing permissions', () => {
    renderLayout()
    expect(screen.queryByText('nav.pastors')).not.toBeInTheDocument()
    expect(screen.queryByText('nav.elders')).not.toBeInTheDocument()
    expect(screen.queryByText('nav.settings')).not.toBeInTheDocument()
  })

  it('shows the admins nav when any governance permission is granted', () => {
    const saved = { ...mockAuthData.user }
    mockAuthData.user = { ...saved, permissions: ['CHURCH:UPDATE'] }
    renderLayout()
    expect(screen.getAllByText('nav.admins').length).toBeGreaterThanOrEqual(1)
    mockAuthData.user = saved
  })

  it('hides the admins nav when no governance permission is granted', () => {
    const saved = { ...mockAuthData.user }
    mockAuthData.user = { ...saved, permissions: ['MEMBERS:READ'] }
    renderLayout()
    expect(screen.queryByText('nav.admins')).not.toBeInTheDocument()
    mockAuthData.user = saved
  })

  it('renders logout button', () => {
    renderLayout()
    expect(screen.getByText('auth.logout')).toBeInTheDocument()
  })

  it('renders user avatar with first letter', () => {
    renderLayout()
    expect(screen.getByText('A')).toBeInTheDocument()
    expect(screen.getByText('admin')).toBeInTheDocument()
  })

  it('opens sidebar on hamburger click', async () => {
    renderLayout()
    const hamburger = screen.getByLabelText('Menu')
    expect(hamburger).toBeInTheDocument()
    await userEvent.setup().click(hamburger)
    expect(document.querySelector('.layout')).toHaveClass('sidebar-open')
  })

  it('closes sidebar when overlay is clicked', async () => {
    renderLayout()
    const hamburger = screen.getByLabelText('Menu')
    await userEvent.setup().click(hamburger)
    const overlay = document.querySelector('.sidebar-overlay')
    if (overlay) {
      fireEvent.click(overlay)
      expect(document.querySelector('.layout')).not.toHaveClass('sidebar-open')
    }
  })

  it('closes sidebar on Escape and returns focus to the menu button', async () => {
    renderLayout()
    const hamburger = screen.getByLabelText('Menu')
    await userEvent.setup().click(hamburger)
    expect(hamburger).toHaveAttribute('aria-expanded', 'true')
    fireEvent.keyDown(document, { key: 'Escape' })
    expect(document.querySelector('.layout')).not.toHaveClass('sidebar-open')
    expect(hamburger).toHaveAttribute('aria-expanded', 'false')
    expect(document.activeElement).toBe(hamburger)
  })

  it('ignores non-Escape keys while the sidebar is open', async () => {
    renderLayout()
    const hamburger = screen.getByLabelText('Menu')
    await userEvent.setup().click(hamburger)
    expect(document.querySelector('.layout')).toHaveClass('sidebar-open')

    fireEvent.keyDown(document, { key: 'a' })
    fireEvent.keyDown(document, { key: 'Tab' })
    expect(document.querySelector('.layout')).toHaveClass('sidebar-open')
    expect(hamburger).toHaveAttribute('aria-expanded', 'true')

    fireEvent.keyDown(document, { key: 'Escape' })
    expect(document.querySelector('.layout')).not.toHaveClass('sidebar-open')
  })

  it('exposes all seven supported locales in the language selector', () => {
    renderLayout()
    const select = screen.getByLabelText('Switch language')
    const values = Array.from(select.querySelectorAll('option')).map((option) => (option as HTMLOptionElement).value)
    expect(values).toEqual(['en', 'es', 'fr', 'ha', 'ig', 'tiv', 'yo'])
  })

  it('renders search input', () => {
    renderLayout()
    expect(screen.getByPlaceholderText('common.search...')).toBeInTheDocument()
  })

  it('renders language select', () => {
    renderLayout()
    expect(screen.getByLabelText('Switch language')).toBeInTheDocument()
  })

  it('renders notification and profile links', () => {
    renderLayout()
    expect(screen.getByLabelText('Notifications')).toHaveAttribute('href', '/notifications')
  })

  it('dashboard nav item has correct link', () => {
    renderLayout()
    const dashLinks = screen.getAllByText('nav.dashboard')
    const dashLink = dashLinks.find((el) => el.closest('a'))?.closest('a')
    expect(dashLink).toHaveAttribute('href', '/dashboard')
  })

  it('changes language via select', async () => {
    renderLayout()
    const select = screen.getByLabelText('Switch language')
    await userEvent.setup().selectOptions(select, 'fr')
    expect(mockChangeLanguage).toHaveBeenCalledWith('fr')
  })

  it('renders profile link', () => {
    renderLayout()
    expect(screen.getByText('admin')).toBeInTheDocument()
  })

  it('calls logout when sidebar footer logout is clicked', async () => {
    renderLayout()
    await userEvent.setup().click(screen.getByText('auth.logout'))
    expect(mockLogout).toHaveBeenCalled()
  })

  it('renders active NavLink when route matches', () => {
    render(
      <MemoryRouter initialEntries={['/dashboard']}>
        <Layout>Child content</Layout>
      </MemoryRouter>
    )
    const dashLinks = screen.getAllByText('nav.dashboard')
    const activeLink = dashLinks.find((el) => el.closest('a')?.classList.contains('active'))
    expect(activeLink).toBeTruthy()
  })

  it('renders fallback avatar when username is missing', () => {
    const saved = { ...mockAuthData.user }
    mockAuthData.user = { ...saved, username: '' }
    renderLayout()
    expect(screen.getByText('U')).toBeInTheDocument()
    mockAuthData.user = saved
  })

  it('renders safely when the user object is null', () => {
    const saved = mockAuthData.user
    mockAuthData.user = null
    renderLayout()
    expect(screen.getByText('Child content')).toBeInTheDocument()
    expect(screen.getByText('U')).toBeInTheDocument()
    expect(screen.queryByText('nav.churches')).not.toBeInTheDocument()
    mockAuthData.user = saved
  })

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

  it('shares one permission-filtered list between the sidebar and the bottom bar', () => {
    renderLayout()
    const sidebar = screen.getByRole('navigation', { name: 'Primary' })
    const bar = screen.getByTestId('bottom-bar')
    for (const key of ['nav.dashboard', 'nav.churches', 'nav.members', 'nav.contributions', 'nav.announcements']) {
      expect(within(sidebar).getByText(key)).toBeInTheDocument()
    }
    for (const key of ['nav.dashboard', 'nav.churches', 'nav.members', 'nav.contributions']) {
      expect(within(bar).getByText(key)).toBeInTheDocument()
    }
    expect(within(bar).queryByText('nav.announcements')).not.toBeInTheDocument()
    expect(within(sidebar).queryByText('nav.pastors')).not.toBeInTheDocument()
    expect(within(bar).queryByText('nav.pastors')).not.toBeInTheDocument()
  })

  it('wraps page content in the tier-cap container', () => {
    renderLayout()
    const child = screen.getByText('Child content')
    expect(child.closest('.tier-cap')).toBeInTheDocument()
  })

  it('exposes a skip link as the first content Tab stop', () => {
    renderLayout()
    const skip = screen.getByRole('link', { name: 'nav.skipToContent' })
    expect(skip).toHaveAttribute('href', '#main-content')
    const target = document.getElementById('main-content')
    expect(target).not.toBeNull()
    expect(target).toHaveClass('tier-cap')
    expect(target).toHaveAttribute('tabindex', '-1')
    expect(screen.getByText('Child content').closest('.tier-cap')).toBe(target)
  })

  it('renders nav labels with wrap-first classes', () => {
    renderLayout()
    const bar = screen.getByTestId('bottom-bar')
    const wrapped = Array.from(bar.querySelectorAll('span')).filter(
      (el) => el.className.includes('whitespace-normal') && el.className.includes('break-words'),
    )
    expect(wrapped.length).toBeGreaterThan(0)
    const sidebar = screen.getByRole('navigation', { name: 'Primary' })
    expect(sidebar.querySelector('.whitespace-normal.break-words')).toBeInTheDocument()
  })
})
