import type { RefObject } from 'react'
import { NavLink } from 'react-router-dom'
import { labelWrap } from '../shared/ui/primitives'
import { BrandCrossIcon } from './LayoutNav'
import { NavIcon, type NavItem } from './LayoutNav'

// Removed legacy routes (FR-021). The sidebar never renders them. Legacy
// bookmarks redirect through the App catch-all to a valid management view.
const REMOVED_ROUTES = new Set(['/admins', '/invite-admin'])

// Sidebar navigation with the accent glow treatment.
export default function LayoutSidebar({ open, items, label, logoutLabel, sidebarRef, onNavigate, onLogout }: {
  open: boolean
  items: NavItem[]
  label: (key: string) => string
  logoutLabel: string
  sidebarRef: RefObject<HTMLElement | null>
  onNavigate: () => void
  onLogout: () => void
}) {
  return (
    <aside ref={sidebarRef} id="app-sidebar" tabIndex={-1} className={`sidebar fixed inset-y-0 left-0 z-40 flex w-60 flex-col bg-nav text-nav-text shadow-raised transition-[transform,visibility] focus:outline-none lg:static lg:translate-x-0 lg:visible ${open ? 'translate-x-0 visible' : '-translate-x-full invisible'}`}>
      <div className="sidebar-brand border-b border-white/10 px-5 py-6 text-center">
        <div className="mx-auto flex h-16 w-16 items-center justify-center rounded-full bg-white text-2xl text-nav shadow-raised">
          <BrandCrossIcon size={24} />
        </div>
        <div className="sidebar-brand-name mt-3 text-lg font-semibold tracking-tight text-white">ChurchMS</div>
        <div className={`${labelWrap} mt-0.5 text-micro uppercase tracking-label text-nav-muted`}>{label('app.subtitle')}</div>
      </div>
      <nav aria-label="Primary" className="sidebar-nav flex-1 space-y-1 overflow-y-auto px-3 py-4">
        {items.filter((item) => !REMOVED_ROUTES.has(item.to)).map((item) => (
          <NavLink
            key={item.to}
            to={item.to}
            end={item.to === '/dashboard'}
            tabIndex={0}
            className={({ isActive }) => `sidebar-item sidebar-glow no-underline flex items-center gap-3 rounded-md px-3 py-2 text-sm font-medium transition-colors ${isActive ? 'bg-accent text-on-accent active' : 'text-nav-text hover:bg-nav-hover hover:text-white'}`}
            onClick={onNavigate}
          >
            <span className="inline-flex w-5 shrink-0 items-center justify-center"><NavIcon name={item.icon} /></span>
            <span className={`${labelWrap} flex-1 leading-normal`}>{label(item.labelKey)}</span>
          </NavLink>
        ))}
      </nav>
      <div className="sidebar-footer border-t border-white/10 p-3">
        <button type="button" tabIndex={0} onClick={onLogout} className="sidebar-item sidebar-glow no-underline flex w-full items-center gap-3 rounded-md px-3 py-2 text-left text-sm font-medium text-nav-text transition-colors hover:bg-nav-hover hover:text-white">
          <span className="inline-flex w-5 shrink-0 items-center justify-center"><NavIcon name="logout" /></span>
          <span className={`${labelWrap} flex-1 leading-normal`}>{logoutLabel}</span>
        </button>
      </div>
    </aside>
  )
}
