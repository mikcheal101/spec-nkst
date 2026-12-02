import { useNavigate, useSearchParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { useGlobalSearch } from '../hooks/useGlobalSearch'
import Skeleton from '../shared/components/Skeleton'

export default function SearchResults() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const [params, setParams] = useSearchParams()
  const q = params.get('q') ?? ''
  const pageFromUrl = (() => {
    const parsed = Number.parseInt(params.get('page') ?? '0', 10)
    return Number.isFinite(parsed) && parsed > 0 ? parsed : 0
  })()
  // The URL is the single source of truth for the page so browser back/forward and
  // shared links always render the same result set.
  const page = pageFromUrl
  const { data, isLoading, isError, refetch, tooShort, isBlank, tooLong } = useGlobalSearch({
    q,
    limit: 20,
    page,
    debounceMs: 0,
    includeEmpty: false,
  })

  const goToPage = (next: number) => {
    const bounded = Math.max(0, next)
    const nextParams = new URLSearchParams(params)
    if (bounded > 0) {
      nextParams.set('page', String(bounded))
    } else {
      nextParams.delete('page')
    }
    setParams(nextParams, { replace: true })
  }

  const groups = data?.groups ?? []
  const hasAnyResult = groups.some((group) => group.results.length > 0)
  const hasMore = groups.some((group) => group.hasMore)

  return (
    <div className="page">
      <div className="page-header">
        <div>
          <h2 className="page-title">{t('search.more')}</h2>
          <p className="page-subtitle">{q}</p>
        </div>
      </div>

      {data?.degraded && (
        <div role="status" style={{ padding: '0.5rem 0', fontSize: '0.75rem', color: 'var(--color-text-muted)' }}>
          {t('search.degraded')}
        </div>
      )}

      {(isBlank || tooShort) && (
        <div style={{ padding: '2rem 0', textAlign: 'center', color: 'var(--color-text-muted)' }}>
          {tooShort ? t('search.minLength') : t('search.placeholder')}
        </div>
      )}

      {tooLong && (
        <div role="status" style={{ padding: '2rem 0', textAlign: 'center', color: 'var(--color-text-muted)' }}>
          {t('search.tooLong')}
        </div>
      )}

      {!isBlank && !tooShort && !tooLong && isLoading && (
        <div style={{ display: 'grid', gap: '0.75rem' }}>
          {Array.from({ length: 4 }, (_, index) => <Skeleton.Card key={index} />)}
        </div>
      )}

      {!isBlank && !tooShort && !tooLong && isError && (
        <div role="alert" style={{ padding: '2rem 0', textAlign: 'center', color: 'var(--color-error)' }}>
          {t('search.error')}{' '}
          <button type="button" onClick={() => refetch()}>{t('search.retry')}</button>
        </div>
      )}

      {!isBlank && !tooShort && !tooLong && !isLoading && !isError && !hasAnyResult && (
        <div style={{ padding: '2rem 0', textAlign: 'center', color: 'var(--color-text-muted)' }}>
          {t('search.noResults', { query: q })}
        </div>
      )}

      {!isBlank && !tooShort && !tooLong && !isError && groups.map((group) => (
        <section key={group.type} style={{ marginBottom: '1.5rem' }}>
          <h3 style={{ display: 'flex', alignItems: 'center', gap: '0.5rem', fontSize: '0.9375rem', marginBottom: '0.5rem' }}>
            {group.type === 'CHURCH' ? t('search.groups.churches') : t('search.groups.people')}
            <span style={{ fontSize: '0.75rem', fontWeight: 500, color: 'var(--color-text-muted)' }}>{group.total}</span>
          </h3>
          <div style={{ display: 'grid', gap: '0.5rem' }}>
            {group.results.map((result) => (
              <button
                key={`${result.type}-${result.id}`}
                type="button"
                onClick={() => navigate(result.targetPath)}
                style={{
                  textAlign: 'left', padding: '0.75rem 1rem', borderRadius: 8,
                  border: '1px solid var(--color-border)', background: 'var(--color-surface)',
                  cursor: 'pointer',
                }}
              >
                {/* A visually hidden prefix keeps "Open <title>" in the
                    accessible name without overriding the visible text, which
                    WCAG label-in-name requires to be part of the name. */}
                <span className="sr-only">{t('search.openResult', { title: result.title })} </span>
                <div style={{ fontSize: '0.875rem', fontWeight: 600 }}>{result.title}</div>
                {result.subtitle && (
                  <div style={{ fontSize: '0.75rem', color: 'var(--color-text-secondary)' }}>{result.subtitle}</div>
                )}
                {result.context && (
                  <div style={{ fontSize: '0.6875rem', color: 'var(--color-text-muted)' }}>{result.context}</div>
                )}
              </button>
            ))}
            {group.hasMore && (
              <div style={{ fontSize: '0.75rem', color: 'var(--color-text-muted)' }}>{t('search.more')}</div>
            )}
          </div>
        </section>
      ))}

      {!isBlank && !tooShort && !tooLong && !isError && (page > 0 || hasMore) && (
        <div className="pagination pagination-right" style={{ marginTop: '1.25rem' }}>
          <button className="btn btn-sm btn-outline" disabled={page === 0} onClick={() => goToPage(page - 1)}>‹</button>
          <span style={{ fontSize: '0.75rem', color: 'var(--color-text-muted)', margin: '0 0.5rem' }}>{page + 1}</span>
          <button className="btn btn-sm btn-outline" disabled={!hasMore} onClick={() => goToPage(page + 1)}>›</button>
        </div>
      )}
    </div>
  )
}
