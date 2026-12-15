import type { RefObject } from 'react'
import type { NavItem } from './LayoutNav'
import { SidebarBrand, SidebarFooter, SidebarNavList } from './LayoutSidebarSections'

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
      <SidebarBrand label={label} />
      <SidebarNavList items={items} label={label} onNavigate={onNavigate} />
      <SidebarFooter logoutLabel={logoutLabel} onLogout={onLogout} />
    </aside>
  )
}
