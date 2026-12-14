import { useEffect, useId, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useChurchSearch } from '../hooks/useChurches'
import type { Church } from '../services/api'
import { ClearIcon } from './icons'

export interface ChurchComboboxProps {
  /** Canonical selected church id, owned by the caller. */
  value: number | null
  /** The selected church object; kept outside the result list so it survives queries. */
  selectedChurch?: Church | null
  onChange: (church: Church | null) => void
  label?: string
  required?: boolean
  error?: string | null
  disabled?: boolean
  id?: string
}

/**
 * Accessible ARIA 1.2 combobox backed by the authorization-scoped, paged
 * church search. The selected church is rendered outside the result list, so
 * it is never lost while the query or page changes.
 */
export default function ChurchCombobox({
  value,
  selectedChurch,
  onChange,
  label,
  required = false,
  error,
  disabled = false,
  id,
}: ChurchComboboxProps) {
  const { t } = useTranslation()
  const [query, setQuery] = useState('')
  const [open, setOpen] = useState(false)
  const [activeIndex, setActiveIndex] = useState(-1)
  const [focused, setFocused] = useState(false)
  const inputRef = useRef<HTMLInputElement>(null)
  const containerRef = useRef<HTMLDivElement>(null)
  const generatedId = useId().replace(/:/g, '')
  const inputId = id ?? `church-combobox-${generatedId}`
  const listboxId = `${inputId}-listbox`
  const optionId = (churchId: number) => `${inputId}-option-${churchId}`

  const {
    churches,
    totalElements,
    isLoading,
    isError,
    isPlaceholderData,
    hasNextPage,
    isFetchingNextPage,
    fetchNextPage,
    refetch,
  } = useChurchSearch({ query, enabled: !disabled })

  useEffect(() => {
    if (activeIndex >= churches.length) setActiveIndex(churches.length - 1)
  }, [churches.length, activeIndex])

  useEffect(() => {
    function handleClickOutside(event: MouseEvent) {
      if (containerRef.current && !containerRef.current.contains(event.target as Node)) {
        setOpen(false)
        setActiveIndex(-1)
      }
    }
    document.addEventListener('mousedown', handleClickOutside)
    return () => document.removeEventListener('mousedown', handleClickOutside)
  }, [])

  function select(church: Church) {
    onChange(church)
    setQuery('')
    setOpen(false)
    setActiveIndex(-1)
    inputRef.current?.focus()
  }

  function clear() {
    onChange(null)
    setQuery('')
    setOpen(false)
    setActiveIndex(-1)
    inputRef.current?.focus()
  }

  function handleKeyDown(event: React.KeyboardEvent<HTMLInputElement>) {
    if (event.key === 'Escape') {
      if (!open) return
      event.preventDefault()
      event.stopPropagation()
      setOpen(false)
      setActiveIndex(-1)
      return
    }

    if (['ArrowDown', 'ArrowUp', 'Home', 'End'].includes(event.key)) {
      event.preventDefault()
      setOpen(true)
      if (churches.length === 0) {
        setActiveIndex(-1)
        return
      }
      if (event.key === 'Home') setActiveIndex(0)
      else if (event.key === 'End') setActiveIndex(churches.length - 1)
      else if (event.key === 'ArrowDown') setActiveIndex((current) => (current + 1) % churches.length)
      else setActiveIndex((current) => (current <= 0 ? churches.length - 1 : current - 1))
      return
    }

    if (event.key === 'Enter' && open && churches.length > 0) {
      event.preventDefault()
      const index = activeIndex >= 0 && activeIndex < churches.length ? activeIndex : 0
      select(churches[index])
    }
  }

  const activeChurch = open && activeIndex >= 0 ? churches[activeIndex] : undefined
  const displayValue = open ? query : (query || selectedChurch?.name || '')
  const showEmpty = !isLoading && !isError && churches.length === 0
  const showNoManagedChurches = showEmpty && !query.trim() && totalElements === 0
  const hasOptions = churches.length > 0
  const showEndOfResults = !isLoading && !isError && hasOptions && !hasNextPage
  // A scoped total is only truthful once the current query has resolved. While the
  // first page is loading, while keepPreviousData placeholder results are shown for
  // a new query, or while the search is failing, the total is unknown or stale.
  const showTotal = !isLoading && !isError && !isPlaceholderData

  return (
    <div
      ref={containerRef}
      className="relative relative!"
      data-focused={focused ? 'true' : 'false'}
      data-disabled={disabled ? 'true' : 'false'}
      
    >
      <label className="text-sm font-medium text-ink mf-label" htmlFor={inputId}>
        {label ?? t('members.churchSearch.label')}
        {required && <span className="text-danger"> *</span>}
      </label>

      {selectedChurch && (
        <div
          className="inline-flex items-center gap-1 rounded-pill bg-accent/10 px-2 py-0.5 text-xs text-accent-strong inline-flex! items-center! gap-1.5! mb-1.5! px-2! py-1! rounded-full! bg-tint-accent-strong-10! border! border-edge-accent-strong-30! text-xs! font-semibold!"
          aria-label={`${t('members.churchSearch.selected')}: ${selectedChurch.name}`}
          
        >
          <span>{selectedChurch.name}</span>
          <button
            type="button"
            aria-label={t('members.churchSearch.clear')}
            onClick={clear}
            disabled={disabled} className="border-0 bg-transparent cursor-pointer leading-none p-0">
            <ClearIcon size={12} />
          </button>
        </div>
      )}

      <input
        ref={inputRef}
        id={inputId}
        type="text"
        role="combobox"
        className="w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 mf-input w-full!"
        
        aria-autocomplete="list"
        aria-expanded={open}
        aria-controls={listboxId}
        aria-activedescendant={activeChurch ? optionId(activeChurch.id) : undefined}
        aria-invalid={error ? 'true' : undefined}
        aria-describedby={error ? `${inputId}-error` : undefined}
        aria-required={required || undefined}
        required={required}
        disabled={disabled}
        autoComplete="off"
        placeholder={t('members.churchSearch.placeholder')}
        value={displayValue}
        onChange={(event) => {
          const next = event.target.value
          setQuery(next)
          setOpen(true)
          setActiveIndex(next ? 0 : -1)
        }}
        onFocus={() => {
          setFocused(true)
          setOpen(true)
          const selectedIndex = churches.findIndex((church) => church.id === value)
          setActiveIndex(selectedIndex)
        }}
        onBlur={() => setFocused(false)}
        onKeyDown={handleKeyDown}
      />

      {error && (
        <div className="form-error text-xs font-medium text-danger" id={`${inputId}-error`} role="alert">
          {error}
        </div>
      )}

      {open && (
        <div
          id={listboxId}
          role={hasOptions ? 'listbox' : undefined}
          aria-label={hasOptions ? t('members.churchSearch.listLabel') : undefined}
          className="parent-church-menu absolute z-50 mt-1 max-h-60 w-full overflow-y-auto rounded-md border border-line bg-surface text-ink shadow-overlay absolute! z-50! left-0! right-0! mt-1! max-h-menu! overflow-y-auto! bg-surface! border! border-line! rounded-control! shadow-overlay! text-ink!"
          
        >
          {showTotal && (
            <div className="px-3 py-1 text-xs text-ink-muted px-3! py-2! text-xs! text-ink-muted!" >
              {t('members.churchSearch.total', { count: totalElements })}
            </div>
          )}

          {isLoading && (
            <div role="status" aria-live="polite" className="px-3 py-2 text-ink">
              {t('members.churchSearch.loading')}
            </div>
          )}

          {isError && (
            <div className="px-3 py-2">
              <div role="status" aria-live="polite" className="mb-1.5">
                {t('members.churchSearch.error')}
              </div>
              <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted px-3 py-1.5 text-xs" onClick={() => refetch()}>
                {t('members.churchSearch.retry')}
              </button>
            </div>
          )}

          {showEmpty && (
            <div
              role="status"
              aria-live="polite" className="px-3 py-2 text-ink-muted">
              <div>
                {showNoManagedChurches
                  ? t('scoping.noManagedChurches')
                  : t('members.churchSearch.noResults')}
              </div>
              {!showNoManagedChurches && (
                <div className="mt-1">{t('members.churchSearch.noResultsHint')}</div>
              )}
            </div>
          )}

          {churches.map((church, index) => (
            <div
              key={church.id}
              id={optionId(church.id)}
              role="option"
              aria-selected={church.id === value}
              className={`cursor-pointer px-3 py-2 text-sm text-ink hover:bg-surface-muted${church.id === value ? ' bg-accent/10 selected' : ''}${index === activeIndex ? ' active' : ''}`}
              style={{
                background: index === activeIndex ? 'color-mix(in srgb, var(--color-accent-strong) 12%, transparent)' : 'transparent',
              }}
              onMouseDown={(event) => event.preventDefault()}
              onMouseEnter={() => setActiveIndex(index)}
              onClick={() => select(church)}
            >
              <div className="font-semibold">{church.name}</div>
              {church.address && (
                <div className="text-xs text-ink-muted">{church.address}</div>
              )}
              {church.parentChurch?.name && (
                <div className="text-xs text-ink-muted">
                  {church.parentChurch.name}
                </div>
              )}
            </div>
          ))}

          {hasNextPage && (
            <div className="px-3 py-2">
              <button
                type="button"
                className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted px-3 py-1.5 text-xs"
                disabled={isFetchingNextPage}
                onClick={() => fetchNextPage()}
              >
                {isFetchingNextPage ? t('members.churchSearch.loadingMore') : t('members.churchSearch.loadMore')}
              </button>
            </div>
          )}

          {showEndOfResults && (
            <div
              className="px-3 py-2 text-xs text-ink-muted px-3! py-2! border-t! border-line! text-xs! text-ink-muted!"
              
            >
              {t('members.churchSearch.endOfResults')}
            </div>
          )}
        </div>
      )}

      {open && showEndOfResults && (
        <div role="status" aria-live="polite" className="sr-only">
          {t('members.churchSearch.endOfResults')}
        </div>
      )}
    </div>
  )
}
