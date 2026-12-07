import { useEffect, useRef, useState, type ComponentType, type ReactNode } from 'react'
import { NavLink } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { useAuth } from '../context/AuthContext'
import { normalizePermission, hasNormalizedPermission } from '../shared/utils/permissions'
import GlobalSearch from './GlobalSearch'
import { labelWrap } from '../shared/ui/primitives'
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

// Phone bottom bar shows this many primary destinations. The rest move
// into the compact More disclosure. Four keeps every target reachable
// without page-level overflow at 320 px.
const BOTTOM_BAR_PRIMARY_COUNT = 4

export default function Layout({ children }: { children: ReactNode }) {
  const { t, i18n } = useTranslation()
  const { user, logout } = useAuth()
  const [sidebarOpen, setSidebarOpen] = useState(false)
  const [moreOpen, setMoreOpen] = useState(false)
  const sidebarRef = useRef<HTMLElement>(null)
  const menuButtonRef = useRef<HTMLButtonElement>(null)
  const moreButtonRef = useRef<HTMLButtonElement>(null)

  function closeSidebar() { setSidebarOpen(false) }

  // Sidebar and phone bottom bar share one permission-filtered list so
  // routes, labels, and visibility stay identical across tiers.
  // Navigation declarations use the historical `can_read_*` aliases while the
  // permission store is canonical (`CHURCHES:READ`). Normalize both sides so a
  // successful `/me/permissions` refresh cannot hide menu entries.
  const visibleNavItems = navItems.filter((item) => {
    if (!item.permission) return true
    const perms = Array.isArray(item.permission) ? item.permission : [item.permission]
    const userPerms = new Set(
      (user?.permissions ?? [])
        .map((p) => normalizePermission(String(p)))
        .filter((p): p is string => Boolean(p)),
    )
    return perms.some((p) => hasNormalizedPermission(userPerms, p))
  })
  const primaryNavItems = visibleNavItems.slice(0, BOTTOM_BAR_PRIMARY_COUNT)
  const overflowNavItems = visibleNavItems.slice(BOTTOM_BAR_PRIMARY_COUNT)

  function closeMoreMenu() { setMoreOpen(false) }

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

  useEffect(() => {
    if (!moreOpen) return
    function onKeyDown(event: KeyboardEvent) {
      if (event.key !== 'Escape') return
      setMoreOpen(false)
      moreButtonRef.current?.focus()
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [moreOpen])

  return (
    <div className={`flex min-h-screen bg-page layout${sidebarOpen ? ' sidebar-open' : ''}`}>
      {sidebarOpen && <div className="fixed inset-0 z-30 bg-ink/50 lg:hidden sidebar-overlay" onClick={closeSidebar} />}
      <aside ref={sidebarRef} id="app-sidebar" tabIndex={-1} className={`sidebar fixed inset-y-0 left-0 z-40 flex w-60 flex-col bg-nav text-nav-text shadow-raised transition-transform focus:outline-none lg:static lg:translate-x-0 ${sidebarOpen ? 'translate-x-0' : '-translate-x-full'}`}>
        <div className="sidebar-brand border-b border-white/10 px-5 py-6 text-center">
          <div className="mx-auto flex h-16 w-16 items-center justify-center rounded-full bg-white text-2xl text-nav shadow-raised">
            <BrandCrossIcon size={24} />
          </div>
          <div className="sidebar-brand-name mt-3 text-lg font-semibold tracking-tight text-white">ChurchMS</div>
          <div className={`${labelWrap} mt-0.5 text-micro uppercase tracking-label text-nav-muted`}>{t('app.subtitle')}</div>
        </div>
        {/* Explicit tabIndex={0}: WebKit's sequential focus navigation skips
            tabindex-less anchors and buttons, which would leave keyboard and
            TV directional users with no sidebar stops. Redundant elsewhere:
            matching DOM order keeps every other engine unchanged. */}
        <nav aria-label="Primary" className="sidebar-nav flex-1 space-y-1 overflow-y-auto px-3 py-4">
          {visibleNavItems
            .map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              end={item.to === '/dashboard'}
              tabIndex={0}
              className={({ isActive }) => `sidebar-item flex items-center gap-3 rounded-md px-3 py-2 text-sm font-medium transition-colors ${isActive ? 'bg-accent text-on-accent active' : 'text-nav-text hover:bg-nav-hover hover:text-white'}`}
              onClick={closeSidebar}
            >
              <span className="inline-flex w-5 shrink-0 items-center justify-center"><NavIcon name={item.icon} /></span>
              <span className={`${labelWrap} flex-1 leading-normal`}>{t(item.labelKey)}</span>
            </NavLink>
          ))}
        </nav>
        <div className="sidebar-footer border-t border-white/10 p-3">
          <button type="button" tabIndex={0} onClick={logout} className="sidebar-item flex w-full items-center gap-3 rounded-md px-3 py-2 text-left text-sm font-medium text-nav-text transition-colors hover:bg-nav-hover hover:text-white">
            <span className="inline-flex w-5 shrink-0 items-center justify-center"><NavIcon name="logout" /></span>
            <span className={`${labelWrap} flex-1 leading-normal`}>{t('auth.logout')}</span>
          </button>
        </div>
      </aside>
      <div className="flex min-w-0 flex-1 flex-col">
        <header className="sticky top-0 z-20 border-b border-line bg-surface/95 backdrop-blur">
          <div className="flex min-h-16 min-w-0 items-center justify-between gap-2 px-4 sm:gap-4 sm:px-6">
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
            <div className="flex min-w-0 max-w-full flex-wrap items-center gap-2 overflow-x-clip sm:gap-3">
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
              <a href="/notifications" tabIndex={0} aria-label="Notifications" className="relative inline-flex h-9 w-9 items-center justify-center rounded-md text-ink-secondary hover:bg-surface-muted">
                <NavIcon name="bell" />
                <span className="absolute right-1.5 top-1.5 h-2 w-2 rounded-full bg-danger" />
              </a>
              <a href="/profile" tabIndex={0} className="flex items-center gap-2 rounded-md px-1.5 py-1 text-inherit no-underline hover:bg-surface-muted">
                <div className="flex h-8 w-8 items-center justify-center rounded-full bg-accent text-xs font-bold text-on-accent">
                  {user?.username?.charAt(0).toUpperCase() || 'U'}
                </div>
                <span className={`${labelWrap} hidden text-sm font-medium leading-normal text-ink sm:inline`}>{user?.username}</span>
              </a>
            </div>
          </div>
        </header>
        <main className="flex-1 p-4 sm:p-6">
          {/* First content Tab stop for keyboard and TV directional users.
              Content regions such as the dashboard render no native tabbables,
              so without this link focus would never land inside `main`. The
              link reveals on focus and preserves the relative order of every
              existing stop; the target stays out of the Tab order. The explicit
              tabIndex keeps WebKit in the same order: its sequential focus
              navigation skips tabindex-less anchors. */}
          <a
            href="#main-content"
            tabIndex={0}
            className="sr-only focus:not-sr-only focus:rounded-md focus:bg-surface focus:px-4 focus:py-2 focus:text-sm focus:font-semibold focus:text-accent-strong focus:underline"
          >
            {t('nav.skipToContent', { defaultValue: 'Skip to main content' })}
          </a>
          <div id="main-content" className="tier-cap" tabIndex={-1}>{children}</div>
        </main>
        <div aria-hidden="true" className="h-16 shrink-0 tablet:hidden" />
      </div>
      <nav data-testid="bottom-bar" aria-label="Primary mobile" className="fixed inset-x-0 bottom-0 z-30 border-t border-line bg-surface/95 backdrop-blur tablet:hidden" style={{ paddingBottom: 'env(safe-area-inset-bottom)' }}>
        {moreOpen && overflowNavItems.length > 0 && (
          <div id="bottom-bar-more" className="max-h-[40vh] overflow-y-auto border-b border-line px-2 py-1">
            {overflowNavItems.map((item) => (
              <NavLink
                key={item.to}
                to={item.to}
                end={item.to === '/dashboard'}
                className={({ isActive }) => `flex min-h-[44px] w-full items-center gap-3 rounded-md px-3 text-sm font-medium ${isActive ? 'bg-accent text-on-accent' : 'text-ink-secondary hover:bg-surface-muted'}`}
                onClick={closeMoreMenu}
              >
                <span className="inline-flex w-5 shrink-0 items-center justify-center"><NavIcon name={item.icon} /></span>
                <span className={`${labelWrap} flex-1 leading-normal`}>{t(item.labelKey)}</span>
              </NavLink>
            ))}
          </div>
        )}
        <div className="flex items-stretch">
          {primaryNavItems.map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              end={item.to === '/dashboard'}
              className={({ isActive }) => `flex min-h-[44px] min-w-[44px] flex-1 flex-col items-center justify-center gap-0.5 px-1 py-1.5 text-center text-label font-medium leading-tight ${isActive ? 'text-accent-strong' : 'text-ink-muted hover:text-ink'}`}
              onClick={closeMoreMenu}
            >
              <NavIcon name={item.icon} size={20} />
              <span className={`${labelWrap} leading-tight`}>{t(item.labelKey)}</span>
            </NavLink>
          ))}
          {overflowNavItems.length > 0 && (
            <button
              ref={moreButtonRef}
              type="button"
              aria-expanded={moreOpen}
              aria-controls="bottom-bar-more"
              aria-label={t('nav.more', { defaultValue: 'More' })}
              onClick={() => setMoreOpen((open) => !open)}
              className={`flex min-h-[44px] min-w-[44px] flex-1 flex-col items-center justify-center gap-1 px-1 py-1.5 text-label font-medium leading-tight ${moreOpen ? 'text-accent-strong' : 'text-ink-muted hover:text-ink'}`}
            >
              <span aria-hidden="true" className="flex items-center gap-1">
                <span className="block h-1 w-1 rounded-full bg-current" />
                <span className="block h-1 w-1 rounded-full bg-current" />
                <span className="block h-1 w-1 rounded-full bg-current" />
              </span>
              <span className={`${labelWrap} leading-tight`}>{t('nav.more', { defaultValue: 'More' })}</span>
            </button>
          )}
        </div>
      </nav>
    </div>
  )
}
