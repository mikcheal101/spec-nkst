import { useEffect, useState } from 'react';
import { useTranslation } from 'react-i18next';

interface Column<T> {
  key: string;
  header: string;
  render?: (item: T) => React.ReactNode;
}

interface DataTableProps<T> {
  columns: Column<T>[];
  data: T[];
  loading?: boolean;
  onRowClick?: (item: T) => void;
  emptyMessage?: string;
}

/** Below 600px wide tables render stacked cards; tablet/desktop keep the table.
 * The 600px boundary is the phone-tier edge from the viewport layout contract
 * (`--breakpoint-tablet: 600px` / `--tier-phone-max: 599px` in theme.css). */
const NARROW_VIEWPORT_QUERY = '(max-width: 599px)';

function useNarrowViewport() {
  const [isNarrow, setIsNarrow] = useState(() =>
    typeof window !== 'undefined' && typeof window.matchMedia === 'function'
      ? window.matchMedia(NARROW_VIEWPORT_QUERY).matches
      : false,
  );
  useEffect(() => {
    if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return;
    const query = window.matchMedia(NARROW_VIEWPORT_QUERY);
    const update = () => setIsNarrow(query.matches);
    update();
    query.addEventListener('change', update);
    return () => query.removeEventListener('change', update);
  }, []);
  return isNarrow;
}

export default function DataTable<T extends Record<string, any>>({ columns, data, loading, onRowClick, emptyMessage }: DataTableProps<T>) {
  const { t } = useTranslation();
  const isNarrowViewport = useNarrowViewport();
  if (loading) return <div className="p-8 text-center text-sm text-ink-muted">{t('common.loading')}</div>;
  if (!data.length) return <div className="p-8 text-center text-sm text-ink-muted">{emptyMessage || t('common.noData')}</div>;
  if (isNarrowViewport) {
    return (
      <div className="tier-container-phone tier-gutter grid min-w-0 max-w-full grid-cols-1">
        {data.map((item, i) => (
          <article
            key={item.id as string || i}
            onClick={() => onRowClick?.(item)}
            className={onRowClick ? 'clickable min-w-0 max-w-full overflow-hidden rounded-card border border-line bg-surface p-4 shadow-card' : 'min-w-0 max-w-full overflow-hidden rounded-card border border-line bg-surface p-4 shadow-card'}
          >
            <dl className="min-w-0 space-y-1.5 text-sm">
              {columns.map((col) => (
                <div key={col.key} data-label={col.header} className="flex min-w-0 items-baseline justify-between gap-4">
                  <dt className="shrink-0 text-xs text-ink-muted">{col.header}</dt>
                  <dd className="min-w-0 break-words text-right text-sm text-ink">{col.render ? col.render(item) : String(item[col.key] ?? '')}</dd>
                </div>
              ))}
            </dl>
          </article>
        ))}
      </div>
    );
  }
  return (
    <div className="overflow-x-auto rounded-card border border-line bg-surface shadow-card">
      <table className="w-full border-collapse text-sm">
        <thead>
          <tr>{columns.map((col) => <th key={col.key}>{col.header}</th>)}</tr>
        </thead>
        <tbody>
          {data.map((item, i) => (
            <tr key={item.id as string || i} onClick={() => onRowClick?.(item)} className={onRowClick ? 'clickable' : ''}>
              {columns.map((col) => <td key={col.key}>{col.render ? col.render(item) : String(item[col.key] ?? '')}</td>)}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
