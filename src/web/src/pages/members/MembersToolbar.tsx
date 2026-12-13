import type { KeyboardEvent as ReactKeyboardEvent } from 'react'
import { ChevronDownIcon, SearchIcon, XIcon } from '../../components/icons'
import { GENDERS, MEMBER_POSITIONS, SORTS, STATUSES } from './memberTypes'

export function SelectFilter({ value, onChange, options, placeholder }: {
  value: string
  onChange: (v: string) => void
  options: readonly string[] | { value: string; label: string }[]
  placeholder?: string
}) {
  const items = typeof options[0] === 'string'
    ? (options as unknown as readonly string[]).map((o) => ({ value: o, label: o || placeholder || 'All' }))
    : (options as { value: string; label: string }[])

  function commitOptionIndex(next: number) {
    if (items.length === 0) return
    const clamped = Math.max(0, Math.min(items.length - 1, next))
    const nextValue = items[clamped].value
    if (nextValue !== value) onChange(nextValue)
  }

  function handleSelectKeyDown(event: ReactKeyboardEvent<HTMLSelectElement>) {
    const current = items.findIndex((opt) => opt.value === value)
    switch (event.key) {
      case 'ArrowDown':
        event.preventDefault()
        commitOptionIndex((current === -1 ? -1 : current) + 1)
        break
      case 'ArrowUp':
        event.preventDefault()
        commitOptionIndex((current === -1 ? items.length : current) - 1)
        break
      case 'Home':
        event.preventDefault()
        commitOptionIndex(0)
        break
      case 'End':
        event.preventDefault()
        commitOptionIndex(items.length - 1)
        break
      default:
        break
    }
  }

  return (
    <div className="relative">
      <select
        value={value}
        onChange={(e) => onChange(e.target.value)}
        onKeyDown={handleSelectKeyDown}
        aria-label={placeholder ?? 'Filter'}
        className="w-27.5 max-w-full cursor-pointer appearance-none rounded-sm border border-line bg-surface py-1.5 pl-2.5 pr-7 text-xs font-medium outline-none font-inherit transition-colors duration-150"
        style={{ color: value ? 'var(--color-ink)' : 'var(--color-ink-muted)' }}
        onFocus={(e) => e.currentTarget.style.borderColor = 'var(--color-accent-strong)'}
        onBlur={(e) => e.currentTarget.style.borderColor = 'var(--color-line)'}
      >
        {items.map((opt) => (
          <option key={opt.value} value={opt.value}>{opt.label}</option>
        ))}
      </select>
      <span className="absolute right-1.5 top-1/2 -translate-y-1/2 text-ink-muted pointer-events-none flex">
        <ChevronDownIcon size={11} />
      </span>
    </div>
  )
}

export interface MembersToolbarProps {
  query: string
  position: string
  genderFilter: string
  statusFilter: string
  sort: string
  hasAnyFilter: boolean
  filteredCount: number
  totalElements: number
  onSearch: (val: string) => void
  onPosition: (v: string) => void
  onGender: (v: string) => void
  onStatus: (v: string) => void
  onSort: (v: string) => void
  onClear: () => void
}

/** Search input, directory filters, sort select, and result count. */
export function MembersToolbar(props: MembersToolbarProps) {
  return (
    <div role="toolbar" aria-label="Member filters and actions" className="members-toolbar flex min-w-0 max-w-full flex-wrap items-center gap-3 rounded-card border border-line bg-surface p-4 shadow-card">
      <div className="members-filter-group flex min-w-full flex-1 flex-wrap items-center gap-2.5 sm:min-w-0">
        <div className="relative min-w-0 max-w-xs grow basis-24 max-sm:basis-full">
          <span className="absolute left-2.5 top-1/2 -translate-y-1/2 text-ink-muted pointer-events-none flex">
            <SearchIcon size={15} />
          </span>
          <input
            type="text"
            value={props.query}
            onChange={(e) => props.onSearch(e.target.value)}
            placeholder="Search by name, email or phone" className="w-full pt-1.75 pr-8 pb-1.75 pl-8 border border-line rounded-sm bg-surface text-ink text-caption outline-none font-inherit transition-colors duration-150"onFocus={(e) => e.currentTarget.style.borderColor = 'var(--color-accent-strong)'}
            onBlur={(e) => e.currentTarget.style.borderColor = 'var(--color-line)'}
          />
          {props.query && (
            <button
              aria-label="Clear search" className="absolute right-1.5 top-1/2 -translate-y-1/2 flex items-center justify-center w-4.5 h-4.5 border-0 rounded-full bg-page text-ink-muted cursor-pointer p-0"onClick={() => props.onSearch('')}
            >
              <XIcon size={13} />
            </button>
          )}
        </div>
        <SelectFilter value={props.position} onChange={props.onPosition} options={MEMBER_POSITIONS} placeholder="Position" />
        <SelectFilter value={props.genderFilter} onChange={props.onGender} options={GENDERS} placeholder="Gender" />
        <SelectFilter value={props.statusFilter} onChange={props.onStatus} options={STATUSES} placeholder="Status" />
      </div>
      <div className="members-sort-group flex min-w-0 max-w-full flex-wrap items-center gap-2 ml-auto">
        {props.hasAnyFilter && (
          <button className="inline-flex items-center gap-1 px-2.5 py-1.5 text-xs font-medium border border-line rounded-sm bg-surface text-ink-secondary cursor-pointer font-inherit transition-colors duration-120"onMouseEnter={(e) => e.currentTarget.style.background = 'var(--color-page)'}
            onMouseLeave={(e) => e.currentTarget.style.background = 'var(--color-surface)'}
            onClick={props.onClear}
          >
            <XIcon size={13} /> Clear
          </button>
        )}
        <SelectFilter value={props.sort} onChange={props.onSort} options={SORTS} placeholder="Sort" />
        {props.totalElements > 0 && (
          <span className="text-xs text-ink-muted whitespace-nowrap ml-1">
            {props.filteredCount} of {props.totalElements}
          </span>
        )}
      </div>
    </div>
  )
}
