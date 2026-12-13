import { labelWrap } from '../shared/ui/primitives'
import GlobalSearch from './GlobalSearch'
import { GlobeIcon, ChevronDownIcon, languages, NavIcon } from './LayoutNav'

function LangSelect({ lang, label, onChange }: { lang: string; label: string; onChange: (v: string) => void }) {
  return (
    <div className="relative flex items-center gap-1.5 rounded-md border border-line px-2 py-1.5 text-xs font-medium text-ink-secondary focus-within:border-accent focus-within:ring-2 focus-within:ring-accent/25">
      <GlobeIcon size={16} className="text-ink-muted" />
      <span className="hidden text-ink-muted md:inline">{lang.toUpperCase()}</span>
      <ChevronDownIcon size={12} className="text-ink-muted" />
      <select
        value={lang}
        onChange={(e) => onChange(e.target.value)}
        aria-label={label}
        className="absolute inset-0 h-full w-full cursor-pointer appearance-none opacity-0"
      >
        {languages.map((l) => <option key={l.code} value={l.code}>{l.label}</option>)}
      </select>
    </div>
  )
}

// Top header with menu control, search, locale, and identity.
export default function LayoutHeader({ userName, notifLabel, langLabel, lang, onMenu, onLang, menuOpen, menuRef }: {
  userName: string
  notifLabel: string
  langLabel: string
  lang: string
  onMenu: () => void
  onLang: (v: string) => void
  menuOpen: boolean
  menuRef: React.RefObject<HTMLButtonElement | null>
}) {
  return (
    <header className="sticky top-0 z-20 border-b border-line bg-surface/95 backdrop-blur">
      <div className="flex min-h-16 min-w-0 items-center justify-between gap-2 px-4 sm:gap-4 sm:px-6">
        <div className="flex min-w-0 flex-1 items-center gap-2 sm:gap-3">
          <button ref={menuRef} aria-label="Menu" aria-expanded={menuOpen} aria-controls="app-sidebar" className="inline-flex h-9 w-9 flex-col items-center justify-center gap-1 rounded-md text-ink-secondary hover:bg-surface-muted lg:hidden" onClick={onMenu}>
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
          <LangSelect lang={lang} label={langLabel} onChange={onLang} />
          <a href="/notifications" tabIndex={0} aria-label={notifLabel} className="relative inline-flex h-9 w-9 items-center justify-center rounded-md text-ink-secondary hover:bg-surface-muted">
            <NavIcon name="bell" />
            <span className="absolute right-1.5 top-1.5 h-2 w-2 rounded-full bg-danger" />
          </a>
          <a href="/profile" tabIndex={0} className="flex items-center gap-2 rounded-md px-1.5 py-1 text-inherit no-underline hover:bg-surface-muted">
            <div className="flex h-8 w-8 items-center justify-center rounded-full bg-accent text-xs font-bold text-on-accent">
              {userName?.charAt(0).toUpperCase() || 'U'}
            </div>
            <span className={`${labelWrap} hidden text-sm font-medium leading-normal text-ink sm:inline`}>{userName}</span>
          </a>
        </div>
      </div>
    </header>
  )
}
