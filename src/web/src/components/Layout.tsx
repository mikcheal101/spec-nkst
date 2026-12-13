import { useEffect, useRef, useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { useAuth } from '../context/AuthContext'
import { normalizePermission, hasNormalizedPermission } from '../shared/utils/permissions'
import { BOTTOM_BAR_PRIMARY_COUNT, navItems } from './LayoutNav'
import LayoutSidebar from './LayoutSidebar'
import LayoutBottomBar from './LayoutBottomBar'
import LayoutHeader from './LayoutHeader'

export default function Layout({ children }: { children: ReactNode }) {
  const { t, i18n } = useTranslation()
  const { user, logout } = useAuth()
  const [sidebarOpen, setSidebarOpen] = useState(false)
  const [moreOpen, setMoreOpen] = useState(false)
  const sidebarRef = useRef<HTMLElement>(null)
  const menuButtonRef = useRef<HTMLButtonElement>(null)
  const moreButtonRef = useRef<HTMLButtonElement>(null)
  // Sidebar and phone bottom bar share one permission-filtered list.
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
      {sidebarOpen && <div className="fixed inset-0 z-30 bg-ink/50 lg:hidden sidebar-overlay" onClick={() => setSidebarOpen(false)} />}
      <LayoutSidebar open={sidebarOpen} items={visibleNavItems} label={(k) => t(k)} logoutLabel={t('auth.logout')} sidebarRef={sidebarRef} onNavigate={() => setSidebarOpen(false)} onLogout={logout} />
      <div className="flex min-w-0 flex-1 flex-col">
        <LayoutHeader userName={user?.username ?? ''} notifLabel="Notifications" langLabel="Switch language" lang={i18n.language} onMenu={() => setSidebarOpen(true)} onLang={(v) => { i18n.changeLanguage(v); localStorage.setItem('i18nextLng', v) }} menuOpen={sidebarOpen} menuRef={menuButtonRef} />
        <main className="flex-1 p-4 sm:p-6">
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
      <LayoutBottomBar primary={primaryNavItems} overflow={overflowNavItems} moreOpen={moreOpen} moreLabel={t('nav.more', { defaultValue: 'More' })} label={(k) => t(k)} moreRef={moreButtonRef} onToggle={() => setMoreOpen((open) => !open)} onNavigate={() => setMoreOpen(false)} />
    </div>
  )
}
