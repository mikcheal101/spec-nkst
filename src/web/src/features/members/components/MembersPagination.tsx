import { PagingFirstIcon, PagingLastIcon, PagingNextIcon, PagingPrevIcon } from '../../../components/icons'

export interface MembersPaginationProps {
  totalPages: number
  safePage: number
  onPage: (page: number) => void
}

/** First/prev/numbered/next/last pager with boundary ellipsis. */
export function MembersPagination({ totalPages, safePage, onPage }: MembersPaginationProps) {
  const btn = 'inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted btn btn-sm btn-outline'
  return (
    <div className="flex flex-wrap items-center gap-1 pt-4 justify-end mt-5! pagination" >
      <button className={btn} disabled={totalPages <= 1 || safePage === 0} onClick={() => onPage(0)} aria-label="First page"><PagingFirstIcon size={14} /></button>
      <button className={btn} disabled={totalPages <= 1 || safePage === 0} onClick={() => onPage(safePage - 1)} aria-label="Previous page"><PagingPrevIcon size={14} /></button>
      {Array.from({ length: totalPages }, (_, i) => i)
        .filter((i) => totalPages <= 1 || i === 0 || i === totalPages - 1 || Math.abs(i - safePage) <= 1)
        .map((i, idx, arr) => (
          <span key={i} className="contents">
            {totalPages > 1 && idx > 0 && arr[idx - 1] !== i - 1 && <span className="px-2 text-xs text-ink-muted pagination-ellipsis">…</span>}
            <button className={`inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs btn btn-sm ${i === safePage ? 'bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong btn-primary' : 'bg-transparent text-ink-secondary border-line-strong btn-outline'}`} disabled={totalPages <= 1} onClick={() => onPage(i)}>{i + 1}</button>
          </span>
        ))}
      <button className={btn} disabled={totalPages <= 1 || safePage >= totalPages - 1} onClick={() => onPage(safePage + 1)} aria-label="Next page"><PagingNextIcon size={14} /></button>
      <button className={btn} disabled={totalPages <= 1 || safePage >= totalPages - 1} onClick={() => onPage(totalPages - 1)} aria-label="Last page"><PagingLastIcon size={14} /></button>
    </div>
  )
}
