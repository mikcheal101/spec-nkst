import { useTranslation } from 'react-i18next'

function PagerButtons({ safe, pages, onPage }: { safe: number; pages: number; onPage: (page: number) => void }) {
  const { t } = useTranslation()
  if (pages <= 1) return null
  return (
    <div className="flex gap-2">
      <button
        type="button"
        className="rounded-md border border-line-strong px-3 py-1 text-xs"
        disabled={safe === 0}
        onClick={() => onPage(safe - 1)}
      >
        {t('common.previous', 'Previous')}
      </button>
      <button
        type="button"
        className="rounded-md border border-line-strong px-3 py-1 text-xs"
        disabled={safe >= pages - 1}
        onClick={() => onPage(safe + 1)}
      >
        {t('common.next', 'Next')}
      </button>
    </div>
  )
}

/** "Showing X–Y of Z" with Prev/Next; buttons appear only past one page. */
export function AuditTrailPager({
  total,
  page,
  size,
  onPage,
}: {
  total: number
  page: number
  size: number
  onPage: (page: number) => void
}) {
  const { t } = useTranslation()
  if (total === 0) return null
  const pages = Math.max(1, Math.ceil(total / size))
  const safe = Math.min(page, pages - 1)
  const end = Math.min(total, (safe + 1) * size)
  return (
    <div className="flex flex-wrap items-center justify-between gap-2 text-sm text-ink-secondary">
      <span aria-live="polite">{t('common.showing', `Showing ${safe * size + 1}–${end} of ${total}`)}</span>
      <PagerButtons safe={safe} pages={pages} onPage={onPage} />
    </div>
  )
}
