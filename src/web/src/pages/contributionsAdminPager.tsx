import { useTranslation } from 'react-i18next'
import { ADMIN_PAGE_SIZE } from './contributionsAdminApi'

/** Client-side cap: DataTables never receive unbounded arrays. */
export function paginate<T>(rows: T[], page: number, size: number = ADMIN_PAGE_SIZE): T[] {
  return rows.slice(page * size, page * size + size)
}

interface PagerProps {
  total: number
  page: number
  size?: number
  onPage: (page: number) => void
}

/** "Showing X–Y of Z" with Prev/Next; buttons appear only past one page. */
export function AdminPager({ total, page, size = ADMIN_PAGE_SIZE, onPage }: PagerProps) {
  const { t } = useTranslation()
  if (total === 0) return null
  const pages = Math.max(1, Math.ceil(total / size))
  const safe = Math.min(page, pages - 1)
  const start = safe * size + 1
  const end = Math.min(total, (safe + 1) * size)
  return (
    <div className="flex flex-wrap items-center justify-between gap-2 text-sm text-ink-secondary">
      <span aria-live="polite">{t('common.showing', `Showing ${start}–${end} of ${total}`)}</span>
      {pages > 1 && (
        <div className="flex gap-2">
          <button type="button" className="rounded-md border border-line-strong px-3 py-1 text-xs" disabled={safe === 0} onClick={() => onPage(safe - 1)}>{t('common.previous', 'Previous')}</button>
          <button type="button" className="rounded-md border border-line-strong px-3 py-1 text-xs" disabled={safe >= pages - 1} onClick={() => onPage(safe + 1)}>{t('common.next', 'Next')}</button>
        </div>
      )}
    </div>
  )
}
