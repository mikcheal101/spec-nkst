import { useNavigate, useSearchParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { useGlobalSearch } from '../hooks/useGlobalSearch'
import Skeleton from '../shared/components/Skeleton'
import {
  PagingPrevIcon,
  PagingNextIcon,
} from '../components/icons'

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
    <div className="page space-y-6">
      <div className="page-header flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="page-title text-2xl font-semibold tracking-tight text-ink">{t('search.more')}</h1>
          <p className="mt-1 text-sm text-ink-secondary page-subtitle">{q}</p>
        </div>
      </div>

      {data?.degraded && (
        <div role="status" className="px-0 py-2 text-xs text-ink-muted">
          {t('search.degraded')}
        </div>
      )}

      {(isBlank || tooShort) && (
        <div className="px-0 py-8 text-center text-ink-muted">
          {tooShort ? t('search.minLength') : t('search.placeholder')}
        </div>
      )}

      {tooLong && (
        <div role="status" className="px-0 py-8 text-center text-ink-muted">
          {t('search.tooLong')}
        </div>
      )}

      {!isBlank && !tooShort && !tooLong && isLoading && (
        <div className="grid gap-3">
          {Array.from({ length: 4 }, (_, index) => <Skeleton.Card key={index} />)}
        </div>
      )}

      {!isBlank && !tooShort && !tooLong && isError && (
        <div role="alert" className="px-0 py-8 text-center text-danger">
          {t('search.error')}{' '}
          <button type="button" onClick={() => refetch()}>{t('search.retry')}</button>
        </div>
      )}

      {!isBlank && !tooShort && !tooLong && !isLoading && !isError && !hasAnyResult && (
        <div className="px-0 py-8 text-center text-ink-muted">
          {t('search.noResults', { query: q })}
        </div>
      )}

      {!isBlank && !tooShort && !tooLong && !isError && groups.map((group) => (
        <section key={group.type} className="mb-6">
          <h2 className="flex items-center gap-2 text-subhead mb-2">
            {group.type === 'CHURCH' ? t('search.groups.churches') : t('search.groups.people')}
            <span className="text-xs font-medium text-ink-muted">{group.total}</span>
          </h2>
          <div className="grid gap-2">
            {group.results.map((result) => (
              <button
                key={`${result.type}-${result.id}`}
                type="button"
                onClick={() => navigate(result.targetPath)} className="text-left px-4 py-3 rounded-md border border-line bg-surface cursor-pointer">
                {/* A visually hidden prefix keeps "Open <title>" in the
                    accessible name without overriding the visible text, which
                    WCAG label-in-name requires to be part of the name. */}
                <span className="sr-only">{t('search.openResult', { title: result.title })} </span>
                <div className="text-sm font-semibold">{result.title}</div>
                {result.subtitle && (
                  <div className="text-xs text-ink-secondary">{result.subtitle}</div>
                )}
                {result.context && (
                  <div className="text-label text-ink-muted">{result.context}</div>
                )}
              </button>
            ))}
            {group.hasMore && (
              <div className="text-xs text-ink-muted">{t('search.more')}</div>
            )}
          </div>
        </section>
      ))}

      {!isBlank && !tooShort && !tooLong && !isError && (page > 0 || hasMore) && (
        <div className="flex flex-wrap items-center gap-1 pt-4 justify-end mt-5!" >
          <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" disabled={page === 0} onClick={() => goToPage(page - 1)} aria-label="Previous page"><PagingPrevIcon size={14} /></button>
          <span className="text-xs text-ink-muted my-0 mx-2">{page + 1}</span>
          <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" disabled={!hasMore} onClick={() => goToPage(page + 1)} aria-label="Next page"><PagingNextIcon size={14} /></button>
        </div>
      )}
    </div>
  )
}
