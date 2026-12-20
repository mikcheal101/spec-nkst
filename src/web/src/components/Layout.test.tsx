import type { JSX, RefObject } from 'react'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { render, screen, fireEvent, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'

const { mockLogout, mockChangeLanguage, mockAuthData } = vi.hoisted(() => {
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
    mockAuthData.user = { ...saved, permissions: ['CAN_READ_ANNOUNCEMENTS', 'CAN_VIEW_MEMBERS', 'CAN_READ_CHURCH'] }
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

  it('shows settings nav to an audit-only principal, matching the route', () => {
    const saved = { ...mockAuthData.user }
    mockAuthData.user = { ...saved, permissions: ['AUDIT:READ'] }
    renderLayout()
    expect(screen.getAllByText('nav.settings').length).toBeGreaterThanOrEqual(1)
    mockAuthData.user = saved
  })

  it('shows settings nav to a roles-view principal, matching the route and tab', () => {
    const saved = { ...mockAuthData.user }
    mockAuthData.user = { ...saved, permissions: ['ROLES:VIEW'] }
    renderLayout()
    expect(screen.getAllByText('nav.settings').length).toBeGreaterThanOrEqual(1)
    mockAuthData.user = saved
  })

  it('shows no admins nav even when any governance permission is granted', () => {
    const saved = { ...mockAuthData.user }
    mockAuthData.user = { ...saved, permissions: ['CHURCH:UPDATE'] }
    renderLayout()
    expect(screen.queryByText('nav.admins')).not.toBeInTheDocument()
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
    render(<MemoryRouter initialEntries={['/dashboard']}><Layout>Child content</Layout></MemoryRouter>)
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

describe('US6 card focus and clear-button rules (FR-004 to FR-006)', () => {
  it('defines a card-no-ring guard that suppresses outer focus rings', () => {
    const css = readFileSync(resolve(process.cwd(), 'src/styles/utilities.css'), 'utf8')
    expect(css).toContain('.card-no-ring')
    expect(css).toMatch(/\.card-no-ring[^{]*:focus-within/)
    expect(css).toMatch(/outline:\s*none|outline-style:\s*none/)
  })

  it('keeps a 24px gap between the tab pill bar and the Account profile heading', () => {
    const css = readFileSync(resolve(process.cwd(), 'src/styles/utilities.css'), 'utf8')
    expect(css).toContain('account-profile-section')
    expect(css).toMatch(/margin-top:\s*(1\.5rem|24px)/)
  })

  it('provides an inline trailing clear button with no centered clear control', async () => {
    const fields = await import('../pages/Profile.fields')
    expect(typeof (fields as Record<string, unknown>).ClearFieldButton).toBe('function')
    const { ClearFieldButton } = fields as unknown as {
      ClearFieldButton: (props: { fieldName: string; hasValue: boolean; onClear: () => void }) => JSX.Element | null
    }
    const { container, rerender } = render(<ClearFieldButton fieldName="Full name" hasValue onClear={() => {}} />)
    const button = screen.getByRole('button', { name: /clear full name/i })
    expect(button.className).toMatch(/absolute/)
    expect(button.className).toMatch(/h-9|h-10|h-11/)
    expect(button.className).toMatch(/w-9|w-10|w-11/)
    expect(container.querySelector('.profile-clear-centered')).toBeNull()
    rerender(<ClearFieldButton fieldName="Full name" hasValue={false} onClear={() => {}} />)
    expect(screen.queryByRole('button', { name: /clear full name/i })).toBeNull()
  })

  it('removes legacy admins and invite-admin entries from sidebar items', async () => {
    const sidebar = await import('./LayoutSidebar')
    expect(typeof (sidebar as Record<string, unknown>).default).toBe('function')
    const LayoutSidebar = (sidebar as unknown as { default: typeof import('./LayoutSidebar').default }).default
    const ref = { current: null } as unknown as RefObject<HTMLElement | null>
    render(
      <MemoryRouter>
        <LayoutSidebar
          open
          items={[
            { to: '/dashboard', icon: 'dashboard', labelKey: 'nav.dashboard' },
            { to: '/admins', icon: 'shield', labelKey: 'nav.admins' },
            { to: '/invite-admin', icon: 'shield', labelKey: 'nav.invite' },
          ]}
          label={(key: string) => key}
          logoutLabel="auth.logout"
          sidebarRef={ref}
          onNavigate={() => {}}
          onLogout={() => {}}
        />
      </MemoryRouter>,
    )
    expect(screen.queryByText('nav.admins')).toBeNull()
    expect(screen.queryByText('nav.invite')).toBeNull()
    expect(screen.getByText('nav.dashboard')).toBeInTheDocument()
  })
})
