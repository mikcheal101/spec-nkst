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
    <div className="global-search" ref={rootRef} style={{ position: 'relative', width: '100%' }}>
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
          className="global-search-panel"
          style={{
            position: 'absolute', top: 'calc(100% + 4px)', left: 0, right: 0, zIndex: 50,
            background: 'var(--color-surface)', border: '1px solid var(--color-border)',
            borderRadius: 8, boxShadow: '0 8px 24px rgba(0,0,0,0.12)', maxHeight: 420, overflowY: 'auto',
          }}
        >
          {tooLong && (
            <div role="status" style={{ padding: '0.75rem', fontSize: '0.75rem', color: 'var(--color-text-muted)' }}>
              {t('search.tooLong')}
            </div>
          )}

          {tooShort && (
            <div role="status" style={{ padding: '0.75rem', fontSize: '0.75rem', color: 'var(--color-text-muted)' }}>
              {t('search.minLength')}
            </div>
          )}

          {!tooShort && !tooLong && isLoading && (
            <div role="status" style={{ padding: '0.75rem', fontSize: '0.75rem', color: 'var(--color-text-muted)' }}>
              {t('search.loading')}
            </div>
          )}

          {!tooShort && !tooLong && isError && (
            <div role="alert" style={{ padding: '0.75rem', fontSize: '0.75rem', color: 'var(--color-error)' }}>
              {t('search.error')}{' '}
              <button type="button" onClick={() => refetch()}>{t('search.retry')}</button>
            </div>
          )}

          {!tooShort && !tooLong && !isLoading && !isError && !hasResults && enabled && (
            <div style={{ padding: '0.75rem', fontSize: '0.75rem', color: 'var(--color-text-muted)' }}>
              {t('search.noResults', { query: debouncedQuery })}
            </div>
          )}

          {data?.degraded && !tooShort && !tooLong && !isLoading && !isError && (
            <div role="status" style={{ padding: '0.5rem 0.75rem', fontSize: '0.6875rem', color: 'var(--color-text-muted)' }}>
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
                        aria-hidden="true"
                        style={{ padding: '0.375rem 0.75rem', fontSize: '0.625rem', fontWeight: 700, textTransform: 'uppercase', letterSpacing: '0.04em', color: 'var(--color-text-muted)' }}
                      >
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
                            style={{
                              padding: '0.5rem 0.75rem', cursor: 'pointer',
                              background: index === activeIndex ? 'var(--color-bg)' : 'transparent',
                            }}
                          >
                            <div style={{ fontSize: '0.8125rem', fontWeight: 600 }}>{result.title}</div>
                            {result.context && (
                              <div style={{ fontSize: '0.6875rem', color: 'var(--color-text-muted)' }}>{result.context}</div>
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
              }}
              style={{ width: '100%', padding: '0.5rem 0.75rem', border: 'none', borderTop: '1px solid var(--color-border)', background: 'transparent', cursor: 'pointer', fontSize: '0.75rem' }}
            >
              {t('search.more')}
            </button>
          )}
        </div>
      )}
    </div>
  )
}
