import { useTranslation } from 'react-i18next'
import { useChurchSearch } from '../hooks/useChurches'
import type { ComboboxMenuProps } from './ChurchComboboxMenu'
import type { ComboboxInputProps, ComboboxTopProps } from './ChurchComboboxTop'
import {
  buildSelection, deriveComboboxView, handleComboboxKeyDown, selectChurch, clearSelection,
  useActiveIndexClamp, useComboboxUi, useDismissOnOutside,
  type ComboboxControllerProps, type ComboboxUi, type ComboboxView, type KeyCtx, type SelectionCtx,
} from './churchComboboxState'

type SearchResult = ReturnType<typeof useChurchSearch>

/** Input prop bundle: query editing, focus behavior, keyboard, and ARIA. */
export function useComboboxInputProps(
  ui: ComboboxUi,
  search: SearchResult,
  view: ComboboxView,
  selection: SelectionCtx,
  value: number | null,
): ComboboxInputProps {
  const { t } = useTranslation()
  const keyCtx: KeyCtx = { ...selection, open: ui.open, activeIndex: ui.activeIndex, churches: search.churches }
  return {
    inputRef: ui.inputRef, inputId: ui.inputId, displayValue: view.displayValue, open: ui.open,
    listboxId: ui.listboxId, activeOptionId: view.activeChurch ? ui.optionIdFor(view.activeChurch.id) : undefined,
    error: null, required: false, disabled: false,
    placeholder: t('members.churchSearch.placeholder'),
    onQueryChange: (next) => { ui.setQuery(next); ui.setOpen(true); ui.setActiveIndex(next ? 0 : -1) },
    onFocusInput: () => { ui.setFocused(true); ui.setOpen(true); ui.setActiveIndex(search.churches.findIndex((c) => c.id === value)) },
    onBlurInput: () => ui.setFocused(false),
    onKeyDown: (event) => handleComboboxKeyDown(event, keyCtx),
  }
}

/** Top-section prop bundle: label, badge, and input. */
export function useComboboxTopProps(
  ui: ComboboxUi,
  selection: SelectionCtx,
  inputProps: ComboboxInputProps,
  props: ComboboxControllerProps,
): ComboboxTopProps {
  const { t } = useTranslation()
  return {
    inputId: ui.inputId, label: props.label ?? t('members.churchSearch.label'),
    required: props.required ?? false, selectedChurch: props.selectedChurch,
    disabled: props.disabled ?? false, t, onClear: () => clearSelection(selection),
    inputProps: { ...inputProps, error: props.error ?? null, required: props.required ?? false, disabled: props.disabled ?? false },
  }
}

/** Menu prop bundle, or null while the listbox is closed. */
export function useComboboxMenuProps(
  ui: ComboboxUi,
  search: SearchResult,
  view: ComboboxView,
  selection: SelectionCtx,
  value: number | null,
): ComboboxMenuProps | null {
  const { t } = useTranslation()
  if (!ui.open) return null
  return {
    showTotal: view.showTotal, totalElements: search.totalElements, isLoading: search.isLoading,
    isError: search.isError, showEmpty: view.showEmpty, showNoManagedChurches: view.showNoManagedChurches,
    refetch: () => void search.refetch(), t, hasNextPage: search.hasNextPage,
    isFetchingNextPage: search.isFetchingNextPage, fetchNextPage: () => void search.fetchNextPage(),
    showEndOfResults: view.showEndOfResults, hasOptions: view.hasOptions, listboxId: ui.listboxId,
    listLabel: t('members.churchSearch.listLabel'), churches: search.churches, value,
    activeIndex: ui.activeIndex, optionIdFor: ui.optionIdFor, onSelect: (church) => selectChurch(church, selection),
    onHoverOption: (index) => ui.setActiveIndex(index),
  }
}

/** Wires query state, derived view, and child prop bundles for the combobox. */
export function useComboboxController(props: ComboboxControllerProps): {
  ui: ComboboxUi
  topProps: ComboboxTopProps
  menuProps: ComboboxMenuProps | null
  showEndOfResultsSr: boolean
  endOfResultsText: string
} {
  const { t } = useTranslation()
  const ui = useComboboxUi(props.id)
  const search = useChurchSearch({ query: ui.query, enabled: !props.disabled })
  useActiveIndexClamp(search.churches.length, ui.activeIndex, ui.setActiveIndex)
  useDismissOnOutside(ui.containerRef, () => { ui.setOpen(false); ui.setActiveIndex(-1) })
  const view = deriveComboboxView({
    open: ui.open, query: ui.query, selectedName: props.selectedChurch?.name ?? '',
    churches: search.churches, activeIndex: ui.activeIndex, isLoading: search.isLoading,
    isError: search.isError, isPlaceholderData: search.isPlaceholderData,
    totalElements: search.totalElements, hasNextPage: search.hasNextPage,
  })
  const selection = buildSelection(ui, props.onChange)
  const topProps = useComboboxTopProps(ui, selection, useComboboxInputProps(ui, search, view, selection, props.value), props)
  const menuProps = useComboboxMenuProps(ui, search, view, selection, props.value)
  return { ui, topProps, menuProps, showEndOfResultsSr: ui.open && view.showEndOfResults, endOfResultsText: t('members.churchSearch.endOfResults') }
}
