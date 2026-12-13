import type { RefObject } from 'react'
import { NavLink } from 'react-router-dom'
import { labelWrap } from '../shared/ui/primitives'
import { NavIcon, type NavItem } from './LayoutNav'

function MorePanel({ items, label, onNavigate }: { items: NavItem[]; label: (key: string) => string; onNavigate: () => void }) {
  return (
    <div id="bottom-bar-more" className="max-h-[40vh] overflow-y-auto border-b border-line px-2 py-1">
      {items.map((item) => (
        <NavLink
          key={item.to}
          to={item.to}
          end={item.to === '/dashboard'}
          className={({ isActive }) => `flex min-h-[44px] w-full items-center gap-3 rounded-md px-3 text-sm font-medium ${isActive ? 'bg-accent text-on-accent' : 'text-ink-secondary hover:bg-surface-muted'}`}
          onClick={onNavigate}
        >
          <span className="inline-flex w-5 shrink-0 items-center justify-center"><NavIcon name={item.icon} /></span>
          <span className={`${labelWrap} flex-1 leading-normal`}>{label(item.labelKey)}</span>
        </NavLink>
      ))}
    </div>
  )
}

// Phone bottom bar with primary destinations and a More disclosure.
export default function LayoutBottomBar({ primary, overflow, moreOpen, moreLabel, label, moreRef, onToggle, onNavigate }: {
  primary: NavItem[]
  overflow: NavItem[]
  moreOpen: boolean
  moreLabel: string
  label: (key: string) => string
  moreRef: RefObject<HTMLButtonElement | null>
  onToggle: () => void
  onNavigate: () => void
}) {
  return (
    <nav data-testid="bottom-bar" aria-label="Primary mobile" className="fixed inset-x-0 bottom-0 z-30 border-t border-line bg-surface/95 backdrop-blur tablet:hidden" style={{ paddingBottom: 'env(safe-area-inset-bottom)' }}>
      {moreOpen && overflow.length > 0 && <MorePanel items={overflow} label={label} onNavigate={onNavigate} />}
      <div className="flex items-stretch">
        {primary.map((item) => (
          <NavLink
            key={item.to}
            to={item.to}
            end={item.to === '/dashboard'}
            className={({ isActive }) => `flex min-h-[44px] min-w-[44px] flex-1 flex-col items-center justify-center gap-0.5 px-1 py-1.5 text-center text-label font-medium leading-tight ${isActive ? 'text-accent-strong' : 'text-ink-muted hover:text-ink'}`}
            onClick={onNavigate}
          >
            <NavIcon name={item.icon} size={20} />
            <span className={`${labelWrap} leading-tight`}>{label(item.labelKey)}</span>
          </NavLink>
        ))}
        {overflow.length > 0 && (
          <button
            ref={moreRef}
            type="button"
            aria-expanded={moreOpen}
            aria-controls="bottom-bar-more"
            aria-label={moreLabel}
            onClick={onToggle}
            className={`flex min-h-[44px] min-w-[44px] flex-1 flex-col items-center justify-center gap-1 px-1 py-1.5 text-label font-medium leading-tight ${moreOpen ? 'text-accent-strong' : 'text-ink-muted hover:text-ink'}`}
          >
            <span aria-hidden="true" className="flex items-center gap-1">
              <span className="block h-1 w-1 rounded-full bg-current" />
              <span className="block h-1 w-1 rounded-full bg-current" />
              <span className="block h-1 w-1 rounded-full bg-current" />
            </span>
            <span className={`${labelWrap} leading-tight`}>{moreLabel}</span>
          </button>
        )}
      </div>
    </nav>
  )
}
