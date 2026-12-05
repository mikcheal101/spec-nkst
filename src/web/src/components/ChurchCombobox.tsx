import { useEffect, useId, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useChurchSearch } from '../hooks/useChurches'
import type { Church } from '../services/api'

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
      className="church-combobox"
      data-focused={focused ? 'true' : 'false'}
      data-disabled={disabled ? 'true' : 'false'}
      style={{ position: 'relative' }}
    >
      <label className="mf-label" htmlFor={inputId}>
        {label ?? t('members.churchSearch.label')}
        {required && <span className="required"> *</span>}
      </label>

      {selectedChurch && (
        <div
          className="church-combobox-chip"
          aria-label={`${t('members.churchSearch.selected')}: ${selectedChurch.name}`}
          style={{
            display: 'inline-flex',
            alignItems: 'center',
            gap: '0.375rem',
            marginBottom: '0.375rem',
            padding: '0.25rem 0.5rem',
            borderRadius: 999,
            background: 'color-mix(in srgb, var(--color-primary) 10%, transparent)',
            border: '1px solid color-mix(in srgb, var(--color-primary) 30%, transparent)',
            fontSize: '0.75rem',
            fontWeight: 600,
          }}
        >
          <span>{selectedChurch.name}</span>
          <button
            type="button"
            aria-label={t('members.churchSearch.clear')}
            onClick={clear}
            disabled={disabled}
            style={{ border: 0, background: 'transparent', cursor: 'pointer', lineHeight: 1, padding: 0 }}
          >
            ×
          </button>
        </div>
      )}

      <input
        ref={inputRef}
        id={inputId}
        type="text"
        role="combobox"
        className="mf-input"
        style={{ width: '100%' }}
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
        <div className="form-error" id={`${inputId}-error`} role="alert">
          {error}
        </div>
      )}

      {open && (
        <div
          id={listboxId}
          role={hasOptions ? 'listbox' : undefined}
          aria-label={hasOptions ? t('members.churchSearch.listLabel') : undefined}
          className="church-combobox-listbox"
          style={{
            position: 'absolute',
            zIndex: 30,
            left: 0,
            right: 0,
            marginTop: '0.25rem',
            maxHeight: 280,
            overflowY: 'auto',
            background: 'var(--color-surface)',
            border: '1px solid var(--color-border)',
            borderRadius: 10,
            boxShadow: '0 12px 32px rgba(0,0,0,0.18)',
          }}
        >
          {showTotal && (
            <div className="church-combobox-total" style={{ padding: '0.5rem 0.75rem', fontSize: '0.75rem', color: 'var(--color-text-muted)' }}>
              {t('members.churchSearch.total', { count: totalElements })}
            </div>
          )}

          {isLoading && (
            <div role="status" aria-live="polite" style={{ padding: '0.5rem 0.75rem' }}>
              {t('members.churchSearch.loading')}
            </div>
          )}

          {isError && (
            <div style={{ padding: '0.5rem 0.75rem' }}>
              <div role="status" aria-live="polite" style={{ marginBottom: '0.375rem' }}>
                {t('members.churchSearch.error')}
              </div>
              <button type="button" className="btn btn-outline btn-sm" onClick={() => refetch()}>
                {t('members.churchSearch.retry')}
              </button>
            </div>
          )}

          {showEmpty && (
            <div
              role="status"
              aria-live="polite"
              style={{ padding: '0.5rem 0.75rem', color: 'var(--color-text-muted)' }}
            >
              <div>
                {showNoManagedChurches
                  ? t('scoping.noManagedChurches')
                  : t('members.churchSearch.noResults')}
              </div>
              {!showNoManagedChurches && (
                <div style={{ marginTop: '0.25rem' }}>{t('members.churchSearch.noResultsHint')}</div>
              )}
            </div>
          )}

          {churches.map((church, index) => (
            <div
              key={church.id}
              id={optionId(church.id)}
              role="option"
              aria-selected={church.id === value}
              className={`church-combobox-option${church.id === value ? ' selected' : ''}${index === activeIndex ? ' active' : ''}`}
              style={{
                padding: '0.5rem 0.75rem',
                cursor: 'pointer',
                background: index === activeIndex ? 'color-mix(in srgb, var(--color-primary) 12%, transparent)' : 'transparent',
              }}
              onMouseDown={(event) => event.preventDefault()}
              onMouseEnter={() => setActiveIndex(index)}
              onClick={() => select(church)}
            >
              <div style={{ fontWeight: 600 }}>{church.name}</div>
              {church.address && (
                <div style={{ fontSize: '0.75rem', color: 'var(--color-text-muted)' }}>{church.address}</div>
              )}
              {church.parentChurch?.name && (
                <div style={{ fontSize: '0.75rem', color: 'var(--color-text-muted)' }}>
                  {church.parentChurch.name}
                </div>
              )}
            </div>
          ))}

          {hasNextPage && (
            <div style={{ padding: '0.5rem 0.75rem' }}>
              <button
                type="button"
                className="btn btn-outline btn-sm"
                disabled={isFetchingNextPage}
                onClick={() => fetchNextPage()}
              >
                {isFetchingNextPage ? t('members.churchSearch.loadingMore') : t('members.churchSearch.loadMore')}
              </button>
            </div>
          )}

          {showEndOfResults && (
            <div
              className="church-combobox-end"
              style={{
                padding: '0.5rem 0.75rem',
                borderTop: '1px solid var(--color-border)',
                fontSize: '0.75rem',
                color: 'var(--color-text-muted)',
              }}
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
