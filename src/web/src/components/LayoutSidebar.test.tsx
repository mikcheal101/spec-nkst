import fs from 'node:fs'
import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'

const { mockLogout } = vi.hoisted(() => ({ mockLogout: vi.fn() }))

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
}))
vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({
    user: { username: 'admin', permissions: ['can_read_church'], churchId: '1', roles: ['ADMIN'] },
    logout: mockLogout,
    loading: false,
  }),
}))
vi.mock('./GlobalSearch', () => ({
  default: () => <input type="text" placeholder="common.search..." />,
}))

import Layout from './Layout'
import LayoutSidebar from './LayoutSidebar'
import { navItems } from './LayoutNav'
import { createRef } from 'react'

function readCss(name: string): string {
  const cands = [
    `${process.cwd()}/src/styles/${name}`,
    `${process.cwd()}/src/web/src/styles/${name}`,
  ]
  for (const p of cands) {
    try {
      // eslint-disable-next-line security/detect-non-literal-fs-filename -- test reads fixed candidate style paths only
      return fs.readFileSync(p, 'utf8')
    } catch {
      continue
    }
  }
  throw new Error(`missing ${name}`)
}

const themeCss = readCss('theme.css')
const baseCss = readCss('base.css')

function renderLayout() {
  return render(
    <MemoryRouter>
      <Layout>Child content</Layout>
    </MemoryRouter>,
  )
}

describe('Layout sidebar glow', () => {
  it('defines the accent text-glow token in theme.css', () => {
    expect(themeCss).toMatch(/--text-glow-accent\s*:/)
  })

  it('scopes sidebar hover and active glow to sidebar links', () => {
    const rules = baseCss.match(/\.sidebar[^{]*\.sidebar-item[^{]*\{[^}]*\}/g) ?? []
    expect(rules.length).toBeGreaterThan(0)
    const text = rules.join('\n')
    expect(text).toMatch(/text-shadow\s*:\s*var\(--text-glow-accent\)/)
  })

  it('keeps sidebar glow free of underline', () => {
    const rules = baseCss.match(/\.sidebar[^{]*\.sidebar-item[^{]*\{[^}]*\}/g) ?? []
    const text = rules.join('\n')
    expect(text).toMatch(/text-decoration\s*:\s*none/)
    expect(text).not.toMatch(/text-decoration\s*:\s*underline/)
  })

  it('keeps global link rules unchanged', () => {
    expect(baseCss).toMatch(/a:hover\s*\{[^}]*text-decoration:\s*underline/)
  })

  it('renders sidebar links with glow classes and no underline', () => {
    renderLayout()
    const nav = screen.getByRole('navigation', { name: 'Primary' })
    const link = nav.querySelector('a.sidebar-item')
    expect(link).toBeTruthy()
    expect(link!.classList.contains('sidebar-glow')).toBe(true)
    expect(link!.classList.contains('no-underline')).toBe(true)
  })

  it('hides the closed drawer from clipping checks below desktop', () => {
    render(
      <MemoryRouter>
        <LayoutSidebar open={false} items={navItems} label={(k) => k} logoutLabel="auth.logout" sidebarRef={createRef<HTMLElement>()} onNavigate={() => {}} onLogout={() => {}} />
      </MemoryRouter>,
    )
    const aside = document.getElementById('app-sidebar')
    expect(aside).toHaveClass('invisible')
    expect(aside).toHaveClass('-translate-x-full')
    expect(aside).toHaveClass('lg:visible')
  })

  it('shows the open drawer above the page content', () => {
    render(
      <MemoryRouter>
        <LayoutSidebar open={true} items={navItems} label={(k) => k} logoutLabel="auth.logout" sidebarRef={createRef<HTMLElement>()} onNavigate={() => {}} onLogout={() => {}} />
      </MemoryRouter>,
    )
    const aside = document.getElementById('app-sidebar')
    expect(aside).toHaveClass('visible')
    expect(aside).toHaveClass('translate-x-0')
  })
})
