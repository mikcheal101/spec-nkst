import { useEffect, useRef, useState, type ComponentType, type ReactNode } from 'react'
import { NavLink } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { useAuth } from '../context/AuthContext'
import { normalizePermission, hasNormalizedPermission } from '../shared/utils/permissions'
import GlobalSearch from './GlobalSearch'
import {
  DashboardIcon,
  ChurchIcon,
  CrossIcon,
  UserIcon,
  HandshakeIcon,
  UsersIcon,
  ShieldIcon,
  ClipboardIcon,
  BanknoteIcon,
  MegaphoneIcon,
  BellIcon,
  SettingsIcon,
  LogoutIcon,
  SearchIcon,
  GlobeIcon,
  ChevronDownIcon,
  BrandCrossIcon,
  type IconProps,
} from './icons'

const languages = [
  { code: 'en', label: 'English' },
  { code: 'es', label: 'Español' },
  { code: 'fr', label: 'Français' },
  { code: 'ha', label: 'Hausa' },
  { code: 'ig', label: 'Igbo' },
  { code: 'tiv', label: 'Tiv' },
  { code: 'yo', label: 'Yorùbá' },
]

const navIconMap = {
  dashboard: DashboardIcon,
  church: ChurchIcon,
  cross: CrossIcon,
  user: UserIcon,
  handshake: HandshakeIcon,
  users: UsersIcon,
  shield: ShieldIcon,
  clipboard: ClipboardIcon,
  banknote: BanknoteIcon,
  megaphone: MegaphoneIcon,
  bell: BellIcon,
  settings: SettingsIcon,
  logout: LogoutIcon,
  search: SearchIcon,
} as const satisfies Record<string, ComponentType<IconProps>>

type IconName = keyof typeof navIconMap

function NavIcon({ name, size = 18 }: { name: IconName; size?: number }) {
  const TypedIcon = navIconMap[name]
  return <TypedIcon size={size} />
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
            <BrandCrossIcon size={24} />
          </div>
          <div className="sidebar-brand-name mt-3 text-lg font-semibold tracking-tight text-white">ChurchMS</div>
          <div className="mt-0.5 text-micro uppercase tracking-label text-nav-muted">{t('app.subtitle')}</div>
        </div>
        <nav aria-label="Primary" className="sidebar-nav flex-1 space-y-1 overflow-y-auto px-3 py-4">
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
                <GlobeIcon size={16} className="text-ink-muted" />
                <span className="hidden text-ink-muted md:inline">{i18n.language.toUpperCase()}</span>
                <ChevronDownIcon size={12} className="text-ink-muted" />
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
