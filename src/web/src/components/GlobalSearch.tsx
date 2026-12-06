import { useMemo, useRef, useState, type KeyboardEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { useGlobalSearch } from '../hooks/useGlobalSearch'
import type { SearchResult } from '../services/api'

const LISTBOX_ID = 'global-search-results'

export default function GlobalSearch() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const [query, setQuery] = useState('')
  const [open, setOpen] = useState(false)
  const [activeIndex, setActiveIndex] = useState(-1)
  const rootRef = useRef<HTMLDivElement>(null)
  const { data, isLoading, isError, refetch, debouncedQuery, enabled, tooShort, tooLong } = useGlobalSearch({ q: query, limit: 5 })

  const groups = useMemo(() => data?.groups ?? [], [data])

  const results = useMemo<SearchResult[]>(
    () => groups.flatMap((group) => group.results),
    [groups],
  )

  const hasResults = results.length > 0
  const showPanel = Boolean(open && (enabled || tooShort || tooLong))

  function openResult(result: SearchResult) {
    setOpen(false)
    setQuery('')
    navigate(result.targetPath)
  }

  function handleKeyDown(event: KeyboardEvent<HTMLInputElement>) {
    if (event.key === 'Escape') {
      setOpen(false)
      setActiveIndex(-1)
      return
    }
    if (event.key === 'ArrowDown') {
      event.preventDefault()
      if (!hasResults) return
      setOpen(true)
      setActiveIndex((index) => (index + 1) % results.length)
      return
    }
    if (event.key === 'ArrowUp') {
      event.preventDefault()
      if (!hasResults) return
      setActiveIndex((index) => (index <= 0 ? results.length - 1 : index - 1))
      return
    }
    if (event.key === 'Enter') {
      event.preventDefault()
      const active = activeIndex >= 0 ? results[activeIndex] : null
      if (active) {
        openResult(active)
        return
      }
      if (query.trim().length >= 2) {
        setOpen(false)
        navigate(`/search?q=${encodeURIComponent(query.trim())}`)
      }
    }
  }

  return (
    <div className="global-search relative w-full max-w-md relative! w-full!" ref={rootRef} >
      <input
        type="text"
        role="combobox"
        aria-label={t('search.placeholder')}
        aria-autocomplete="list"
        aria-expanded={showPanel}
        aria-controls={hasResults ? LISTBOX_ID : undefined}
        aria-activedescendant={activeIndex >= 0 ? `global-search-option-${activeIndex}` : undefined}
        placeholder={t('search.placeholder')}
        maxLength={200}
        value={query}
        onChange={(event) => {
          setQuery(event.target.value)
          setActiveIndex(-1)
          setOpen(true)
        }}
        onFocus={() => setOpen(true)}
        onBlur={() => setTimeout(() => setOpen(false), 150)}
        onKeyDown={handleKeyDown}
      />

      {showPanel && (
        <div
          className="global-search-panel absolute left-0 right-0 top-full z-30 mt-2 overflow-hidden rounded-card border border-line bg-surface shadow-overlay absolute! top-[calc(100%_+_4px)]! left-0! right-0! z-[50]! bg-surface! border! border-line! rounded-[8px]! shadow-raised! max-h-[420px]! overflow-y-auto!"
          
        >
          {tooLong && (
            <div role="status" className="p-3 text-xs text-ink-muted">
              {t('search.tooLong')}
            </div>
          )}

          {tooShort && (
            <div role="status" className="p-3 text-xs text-ink-muted">
              {t('search.minLength')}
            </div>
          )}

          {!tooShort && !tooLong && isLoading && (
            <div role="status" className="p-3 text-xs text-ink-muted">
              {t('search.loading')}
            </div>
          )}

          {!tooShort && !tooLong && isError && (
            <div role="alert" className="p-3 text-xs text-danger">
              {t('search.error')}{' '}
              <button type="button" onClick={() => refetch()}>{t('search.retry')}</button>
            </div>
          )}

          {!tooShort && !tooLong && !isLoading && !isError && !hasResults && enabled && (
            <div className="p-3 text-xs text-ink-muted">
              {t('search.noResults', { query: debouncedQuery })}
            </div>
          )}

          {data?.degraded && !tooShort && !tooLong && !isLoading && !isError && (
            <div role="status" className="px-3 py-2 text-[0.6875rem] text-ink-muted">
              {t('search.degraded')}
            </div>
          )}

          {/* Only option/group children live inside the listbox; status and
              empty-state text must stay outside or axe flags
              aria-required-children. */}
          {!tooShort && !tooLong && !isError && hasResults && (
            <div id={LISTBOX_ID} role="listbox" aria-label={t('search.placeholder')}>
              {groups
                .filter((group) => group.results.length > 0)
                .map((group) => {
                  const groupLabel = group.type === 'CHURCH'
                    ? t('search.groups.churches')
                    : t('search.groups.people')
                  return (
                    <div key={group.type} role="group" aria-label={groupLabel}>
                      <div
                        aria-hidden="true" className="px-3 py-1.5 text-[0.625rem] font-bold uppercase tracking-[0.04em] text-ink-muted">
                        {groupLabel} ({group.total})
                      </div>
                      {group.results.map((result) => {
                        const index = results.findIndex((item) => item.type === result.type && item.id === result.id)
                        return (
                          <div
                            key={`${result.type}-${result.id}`}
                            id={`global-search-option-${index}`}
                            role="option"
                            aria-selected={index === activeIndex}
                            onMouseDown={(event) => event.preventDefault()}
                            onClick={() => openResult(result)}
                            className="px-3 py-2 cursor-pointer"
                            style={{
                              background: index === activeIndex ? 'var(--color-page)' : 'transparent',
                            }}
                          >
                            <div className="text-[0.8125rem] font-semibold">{result.title}</div>
                            {result.context && (
                              <div className="text-[0.6875rem] text-ink-muted">{result.context}</div>
                            )}
                          </div>
                        )
                      })}
                    </div>
                  )
                })}
            </div>
          )}

          {!tooShort && hasResults && (
            <button
              type="button"
              onMouseDown={(event) => event.preventDefault()}
              onClick={() => {
                setOpen(false)
                navigate(`/search?q=${encodeURIComponent(query.trim())}`)
              }} className="w-full px-3 py-2 border-0 border-t border-line bg-transparent cursor-pointer text-xs">
              {t('search.more')}
            </button>
          )}
        </div>
      )}
    </div>
  )
}
