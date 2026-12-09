import type { Dispatch, SetStateAction } from 'react'
import { SearchIcon, XIcon } from '../components/icons'

interface AnnouncementsToolbarProps {
  query: string
  setQuery: Dispatch<SetStateAction<string>>
  filteredCount: number
}

export default function AnnouncementsToolbar({ query, setQuery, filteredCount }: AnnouncementsToolbarProps) {
  return (
    <div className="flex items-center gap-2.5 mb-4 flex-wrap">
      <div className="relative flex-1 min-w-50 max-w-xs">
        <span className="absolute left-2.5 top-1/2 -translate-y-1/2 text-ink-muted pointer-events-none flex">
          <SearchIcon size={15} />
        </span>
        <input
          type="text"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder="Search announcements..." className="w-full pt-1.75 pr-8 pb-1.75 pl-8 border border-line rounded-sm bg-surface text-ink text-caption outline-none font-inherit transition-colors duration-150"onFocus={(e) => e.currentTarget.style.borderColor = 'var(--color-accent-strong)'}
          onBlur={(e) => e.currentTarget.style.borderColor = 'var(--color-line)'}
        />
        {query && (
          <button className="absolute right-1.5 top-1/2 -translate-y-1/2 flex items-center justify-center w-4.5 h-4.5 border-0 rounded-full bg-page text-ink-muted cursor-pointer p-0"onClick={() => setQuery('')}
            aria-label="Clear search"
          >
            <XIcon size={13} />
          </button>
        )}
      </div>
      <span className="text-xs text-ink-muted whitespace-nowrap ml-auto">
        {filteredCount} announcement{filteredCount !== 1 ? 's' : ''}
      </span>
    </div>
  )
}
