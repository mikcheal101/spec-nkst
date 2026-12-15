import { NavLink } from 'react-router-dom'
import { labelWrap } from '../shared/ui/primitives'
import { BrandCrossIcon } from './LayoutNav'
import { NavIcon, type NavItem } from './LayoutNav'

// Removed legacy routes (FR-021). The sidebar never renders them. Legacy
// bookmarks redirect through the App catch-all to a valid management view.
const REMOVED_ROUTES = new Set(['/admins', '/invite-admin'])

/** Returns the nav items visible in the sidebar (legacy routes excluded). */
export function visibleSidebarItems(items: NavItem[]): NavItem[] {
  return items.filter((item) => !REMOVED_ROUTES.has(item.to))
}

/** Brand header block for the sidebar. */
export function SidebarBrand({ label }: { label: (key: string) => string }) {
  return (
    <div className="sidebar-brand border-b border-white/10 px-5 py-6 text-center">
      <div className="mx-auto flex h-16 w-16 items-center justify-center rounded-full bg-white text-2xl text-nav shadow-raised">
        <BrandCrossIcon size={24} />
      </div>
      <div className="sidebar-brand-name mt-3 text-lg font-semibold tracking-tight text-white">ChurchMS</div>
      <div className={`${labelWrap} mt-0.5 text-micro uppercase tracking-label text-nav-muted`}>{label('app.subtitle')}</div>
    </div>
  )
}

/** Primary navigation link list for the sidebar. */
export function SidebarNavList({ items, label, onNavigate }: {
  items: NavItem[]
  label: (key: string) => string
  onNavigate: () => void
}) {
  return (
    <nav aria-label="Primary" className="sidebar-nav flex-1 space-y-1 overflow-y-auto px-3 py-4">
      {visibleSidebarItems(items).map((item) => (
        <NavLinkRow key={item.to} item={item} label={label} onNavigate={onNavigate} />
      ))}
    </nav>
  )
}

function NavLinkRow({ item, label, onNavigate }: {
  item: NavItem
  label: (key: string) => string
  onNavigate: () => void
}) {
  return (
    <NavLinkRowInner item={item} label={label} onNavigate={onNavigate} />
  )
}

// Split to keep every function under the 35-line ceiling.
function NavLinkRowInner({ item, label, onNavigate }: {
  item: NavItem
  label: (key: string) => string
  onNavigate: () => void
}) {
  return (
    <NavLink
      to={item.to}
      end={item.to === '/dashboard'}
      tabIndex={0}
      className={({ isActive }) => `sidebar-item sidebar-glow no-underline flex items-center gap-3 rounded-md px-3 py-2 text-sm font-medium transition-colors ${isActive ? 'bg-accent text-on-accent active' : 'text-nav-text hover:bg-nav-hover hover:text-white'}`}
      onClick={onNavigate}
    >
      <span className="inline-flex w-5 shrink-0 items-center justify-center"><NavIcon name={item.icon} /></span>
      <span className={`${labelWrap} flex-1 leading-normal`}>{label(item.labelKey)}</span>
    </NavLink>
  )
}

/** Footer block with the sign-out action. */
export function SidebarFooter({ logoutLabel, onLogout }: {
  logoutLabel: string
  onLogout: () => void
}) {
  return (
    <div className="sidebar-footer border-t border-white/10 p-3">
      <button type="button" tabIndex={0} onClick={onLogout} className="sidebar-item sidebar-glow no-underline flex w-full items-center gap-3 rounded-md px-3 py-2 text-left text-sm font-medium text-nav-text transition-colors hover:bg-nav-hover hover:text-white">
        <span className="inline-flex w-5 shrink-0 items-center justify-center"><NavIcon name="logout" /></span>
        <span className={`${labelWrap} flex-1 leading-normal`}>{logoutLabel}</span>
      </button>
    </div>
  )
}
