import type { TFunction } from 'i18next'
import type { Church } from '../services/api'

export interface MenuStatusProps {
  showTotal: boolean
  totalElements: number
  isLoading: boolean
  isError: boolean
  showEmpty: boolean
  showNoManagedChurches: boolean
  refetch: () => void
  t: TFunction
}

/** Total count, loading, error, and empty states above the option list. */
export function MenuStatus({ showTotal, totalElements, isLoading, isError, showEmpty, showNoManagedChurches, refetch, t }: MenuStatusProps) {
  return (
    <>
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
      {showEmpty && <MenuEmptyState showNoManagedChurches={showNoManagedChurches} t={t} />}
    </>
  )
}

/** Empty-result message, distinguishing "no managed churches" from "no match". */
function MenuEmptyState({ showNoManagedChurches, t }: { showNoManagedChurches: boolean; t: TFunction }) {
  return (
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
  )
}

export interface ChurchOptionProps {
  church: Church
  selected: boolean
  active: boolean
  optionId: string
  onSelect: (church: Church) => void
  onHover: () => void
}

/** One church result row with name, address, and parent church. */
export function ChurchOption({ church, selected, active, optionId, onSelect, onHover }: ChurchOptionProps) {
  return (
    <div
      key={church.id}
      id={optionId}
      role="option"
      aria-selected={selected}
      className={`cursor-pointer px-3 py-2 text-sm text-ink hover:bg-surface-muted${selected ? ' bg-accent/10 selected' : ''}${active ? ' active' : ''}`}
      style={{
        background: active ? 'color-mix(in srgb, var(--color-accent-strong) 12%, transparent)' : 'transparent',
      }}
      onMouseDown={(event) => event.preventDefault()}
      onMouseEnter={onHover}
      onClick={() => onSelect(church)}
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
  )
}

export interface MenuFooterProps {
  hasNextPage: boolean
  isFetchingNextPage: boolean
  fetchNextPage: () => void
  showEndOfResults: boolean
  t: TFunction
}

/** Load-more control and end-of-results marker at the menu bottom. */
export function MenuFooter({ hasNextPage, isFetchingNextPage, fetchNextPage, showEndOfResults, t }: MenuFooterProps) {
  return (
    <>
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
    </>
  )
}

export interface ComboboxMenuProps extends MenuStatusProps, MenuFooterProps {
  hasOptions: boolean
  listboxId: string
  listLabel: string
  churches: Church[]
  value: number | null
  activeIndex: number
  optionIdFor: (churchId: number) => string
  onSelect: (church: Church) => void
  onHoverOption: (index: number) => void
}

/** The dropdown listbox: status rows, options, and footer. */
export function ChurchComboboxMenu(props: ComboboxMenuProps) {
  const { hasOptions, listboxId, listLabel } = props
  return (
    <div
      id={listboxId}
      role={hasOptions ? 'listbox' : undefined}
      aria-label={hasOptions ? listLabel : undefined}
      className="parent-church-menu absolute z-50 mt-1 max-h-60 w-full overflow-y-auto rounded-md border border-line bg-surface text-ink shadow-overlay absolute! z-50! left-0! right-0! mt-1! max-h-menu! overflow-y-auto! bg-surface! border! border-line! rounded-control! shadow-overlay! text-ink!"

    >
      <MenuStatus {...props} />
      {props.churches.map((church, index) => (
        <ChurchOption
          key={church.id}
          church={church}
          selected={church.id === props.value}
          active={index === props.activeIndex}
          optionId={props.optionIdFor(church.id)}
          onSelect={props.onSelect}
          onHover={() => props.onHoverOption(index)}
        />
      ))}
      <MenuFooter {...props} />
    </div>
  )
}
