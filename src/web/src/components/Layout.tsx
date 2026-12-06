import { useEffect, useRef, useState, type ReactNode } from 'react'
import { NavLink } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { useAuth } from '../context/AuthContext'
import { normalizePermission, hasNormalizedPermission } from '../shared/utils/permissions'
import GlobalSearch from './GlobalSearch'

const languages = [
  { code: 'en', label: 'English' },
  { code: 'es', label: 'Español' },
  { code: 'fr', label: 'Français' },
  { code: 'ha', label: 'Hausa' },
  { code: 'ig', label: 'Igbo' },
  { code: 'tiv', label: 'Tiv' },
  { code: 'yo', label: 'Yorùbá' },
]

type IconName =
  | 'dashboard' | 'church' | 'cross' | 'user' | 'handshake' | 'users' | 'shield'
  | 'clipboard' | 'banknote' | 'megaphone' | 'bell' | 'settings' | 'logout' | 'search'

const iconPaths: Record<IconName, ReactNode> = {
  dashboard: <><rect x="3" y="3" width="7" height="7" rx="1" /><rect x="14" y="3" width="7" height="7" rx="1" /><rect x="3" y="14" width="7" height="7" rx="1" /><rect x="14" y="14" width="7" height="7" rx="1" /></>,
  church: <><path d="M12 2v5" /><path d="M9.5 4.5h5" /><path d="M4 22V11l8-5 8 5v11" /><path d="M9 22v-5h6v5" /></>,
  cross: <><path d="M12 3v18" /><path d="M6 9h12" /></>,
  user: <><path d="M19 21v-2a4 4 0 0 0-4-4H9a4 4 0 0 0-4 4v2" /><circle cx="12" cy="7" r="4" /></>,
  handshake: <><path d="M8 13l2.5 2.5a2 2 0 0 0 2.8 0L17 12" /><path d="M2 12l4-4 4 2 4-2 4 4" /><path d="M6 16l3 3 3-3" /><path d="M13 19l3-3" /></>,
  users: <><path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2" /><circle cx="9" cy="7" r="4" /><path d="M22 21v-2a4 4 0 0 0-3-3.87" /><path d="M16 3.13a4 4 0 0 1 0 7.75" /></>,
  shield: <><path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z" /></>,
  clipboard: <><rect x="8" y="2" width="8" height="4" rx="1" /><path d="M16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h2" /></>,
  banknote: <><rect x="2" y="6" width="20" height="12" rx="2" /><circle cx="12" cy="12" r="2" /><path d="M6 12h.01M18 12h.01" /></>,
  megaphone: <><path d="m3 11 18-5v12L3 14v-3z" /><path d="M11.6 16.8a3 3 0 1 1-5.8-1.6" /></>,
  bell: <><path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9" /><path d="M13.73 21a2 2 0 0 1-3.46 0" /></>,
  settings: <><circle cx="12" cy="12" r="3" /><path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 1 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 1 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z" /></>,
  logout: <><path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4" /><polyline points="16 17 21 12 16 7" /><line x1="21" y1="12" x2="9" y2="12" /></>,
  search: <><circle cx="11" cy="11" r="8" /><line x1="21" y1="21" x2="16.65" y2="16.65" /></>,
}

function NavIcon({ name, size = 18 }: { name: IconName; size?: number }) {
  return (
    <svg viewBox="0 0 24 24" width={size} height={size} fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      {iconPaths[name]}
    </svg>
  )
}

interface NavItem {
  to: string
  icon: IconName
  labelKey: string
  permission?: string | string[]
}

const navItems: NavItem[] = [
  { to: '/dashboard', icon: 'dashboard', labelKey: 'nav.dashboard' },
  { to: '/churches', icon: 'church', labelKey: 'nav.churches', permission: 'can_read_church' },
  { to: '/pastors', icon: 'cross', labelKey: 'nav.pastors', permission: 'can_read_pastor' },
  { to: '/elders', icon: 'user', labelKey: 'nav.elders', permission: 'can_read_elders' },
  { to: '/deacons', icon: 'handshake', labelKey: 'nav.deacons', permission: 'can_read_deacons' },
  { to: '/members', icon: 'users', labelKey: 'nav.members', permission: 'can_read_members' },
  { to: '/admins', icon: 'shield', labelKey: 'nav.admins', permission: ['MEMBERS:UPDATE', 'CHURCH:UPDATE', 'CHURCHES:UPDATE', 'can_update_members', 'can_update_church'] },
  { to: '/projects', icon: 'clipboard', labelKey: 'nav.projects', permission: 'can_read_projects' },
  { to: '/contributions', icon: 'banknote', labelKey: 'nav.contributions', permission: 'can_read_contribution' },
  { to: '/announcements', icon: 'megaphone', labelKey: 'nav.announcements', permission: 'can_read_announcements' },
  { to: '/notifications', icon: 'bell', labelKey: 'nav.notifications', permission: 'can_read_notification' },
  { to: '/settings', icon: 'settings', labelKey: 'nav.settings', permission: 'can_read_settings' },
]

export default function Layout({ children }: { children: ReactNode }) {
  const { t, i18n } = useTranslation()
  const { user, logout } = useAuth()
  const [sidebarOpen, setSidebarOpen] = useState(false)
  const sidebarRef = useRef<HTMLElement>(null)
  const menuButtonRef = useRef<HTMLButtonElement>(null)

  function closeSidebar() { setSidebarOpen(false) }

  useEffect(() => {
    if (!sidebarOpen) return
    sidebarRef.current?.focus()
    function onKeyDown(event: KeyboardEvent) {
      if (event.key !== 'Escape') return
      setSidebarOpen(false)
      menuButtonRef.current?.focus()
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [sidebarOpen])

  return (
    <div className={`flex min-h-screen bg-page layout${sidebarOpen ? ' sidebar-open' : ''}`}>
      {sidebarOpen && <div className="fixed inset-0 z-30 bg-ink/50 lg:hidden sidebar-overlay" onClick={closeSidebar} />}
      <aside ref={sidebarRef} id="app-sidebar" tabIndex={-1} className={`sidebar fixed inset-y-0 left-0 z-40 flex w-60 flex-col bg-nav text-nav-text shadow-raised transition-transform focus:outline-none lg:static lg:translate-x-0 ${sidebarOpen ? 'translate-x-0' : '-translate-x-full'}`}>
        <div className="sidebar-brand border-b border-white/10 px-5 py-6 text-center">
          <div className="mx-auto flex h-16 w-16 items-center justify-center rounded-full bg-white text-2xl text-nav shadow-raised">
            ✝
          </div>
          <div className="sidebar-brand-name mt-3 text-lg font-semibold tracking-tight text-white">ChurchMS</div>
          <div className="mt-0.5 text-[10px] uppercase tracking-[0.25em] text-nav-muted">{t('app.subtitle')}</div>
        </div>
        <nav className="sidebar-nav flex-1 space-y-1 overflow-y-auto px-3 py-4">
          {navItems
            .filter((item) => {
              if (!item.permission) return true
              const perms = Array.isArray(item.permission) ? item.permission : [item.permission]
              // Navigation declarations use the historical `can_read_*` aliases while the
              // permission store is canonical (`CHURCHES:READ`). Normalize both sides so a
              // successful `/me/permissions` refresh cannot hide menu entries.
              const userPerms = new Set(
                (user?.permissions ?? [])
                  .map((p) => normalizePermission(String(p)))
                  .filter((p): p is string => Boolean(p)),
              )
              return perms.some((p) => hasNormalizedPermission(userPerms, p))
            })
            .map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              end={item.to === '/dashboard'}
              className={({ isActive }) => `sidebar-item flex items-center gap-3 rounded-md px-3 py-2 text-sm font-medium transition-colors ${isActive ? 'bg-accent text-on-accent active' : 'text-nav-text hover:bg-nav-hover hover:text-white'}`}
              onClick={closeSidebar}
            >
              <span className="inline-flex w-5 shrink-0 items-center justify-center"><NavIcon name={item.icon} /></span>
              {t(item.labelKey)}
            </NavLink>
          ))}
        </nav>
        <div className="sidebar-footer border-t border-white/10 p-3">
          <button type="button" onClick={logout} className="sidebar-item flex w-full items-center gap-3 rounded-md px-3 py-2 text-left text-sm font-medium text-nav-text transition-colors hover:bg-nav-hover hover:text-white">
            <span className="inline-flex w-5 shrink-0 items-center justify-center"><NavIcon name="logout" /></span>
            {t('auth.logout')}
          </button>
        </div>
      </aside>
      <div className="flex min-w-0 flex-1 flex-col">
        <header className="sticky top-0 z-20 border-b border-line bg-surface/95 backdrop-blur">
          <div className="flex h-16 items-center justify-between gap-2 px-4 sm:gap-4 sm:px-6">
            <div className="flex min-w-0 flex-1 items-center gap-2 sm:gap-3">
              <button ref={menuButtonRef} aria-label="Menu" aria-expanded={sidebarOpen} aria-controls="app-sidebar" className="inline-flex h-9 w-9 flex-col items-center justify-center gap-1 rounded-md text-ink-secondary hover:bg-surface-muted lg:hidden" onClick={() => setSidebarOpen(true)}>
                <span className="block h-0.5 w-4 rounded bg-current" />
                <span className="block h-0.5 w-4 rounded bg-current" />
                <span className="block h-0.5 w-4 rounded bg-current" />
              </button>
              <div className="flex min-w-0 flex-1 items-center gap-2 text-ink-muted">
                <NavIcon name="search" size={16} />
                <GlobalSearch />
              </div>
            </div>
            <div className="flex shrink-0 items-center gap-2 sm:gap-3">
              <div className="relative flex items-center gap-1.5 rounded-md border border-line px-2 py-1.5 text-xs font-medium text-ink-secondary focus-within:border-accent focus-within:ring-2 focus-within:ring-accent/25">
                <svg className="text-ink-muted" viewBox="0 0 24 24" width="16" height="16" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                  <circle cx="12" cy="12" r="10"/>
                  <line x1="2" y1="12" x2="22" y2="12"/>
                  <path d="M12 2a15.3 15.3 0 0 1 4 10 15.3 15.3 0 0 1-4 10 15.3 15.3 0 0 1-4-10 15.3 15.3 0 0 1 4-10z"/>
                </svg>
                <span className="hidden text-ink-muted md:inline">{i18n.language.toUpperCase()}</span>
                <svg className="text-ink-muted" viewBox="0 0 24 24" width="12" height="12" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                  <polyline points="6 9 12 15 18 9"/>
                </svg>
                <select
                  value={i18n.language}
                  onChange={(e) => { i18n.changeLanguage(e.target.value); localStorage.setItem('i18nextLng', e.target.value) }}
                  aria-label="Switch language"
                  className="absolute inset-0 h-full w-full cursor-pointer appearance-none opacity-0"
                >
                  {languages.map((l) => <option key={l.code} value={l.code}>{l.label}</option>)}
                </select>
              </div>
              <a href="/notifications" aria-label="Notifications" className="relative inline-flex h-9 w-9 items-center justify-center rounded-md text-ink-secondary hover:bg-surface-muted">
                <NavIcon name="bell" />
                <span className="absolute right-1.5 top-1.5 h-2 w-2 rounded-full bg-danger" />
              </a>
              <a href="/profile" className="flex items-center gap-2 rounded-md px-1.5 py-1 text-inherit no-underline hover:bg-surface-muted">
                <div className="flex h-8 w-8 items-center justify-center rounded-full bg-accent text-xs font-bold text-on-accent">
                  {user?.username?.charAt(0).toUpperCase() || 'U'}
                </div>
                <span className="hidden text-sm font-medium text-ink sm:inline">{user?.username}</span>
              </a>
            </div>
          </div>
        </header>
        <main className="flex-1 p-4 sm:p-6">{children}</main>
      </div>
    </div>
  )
}
