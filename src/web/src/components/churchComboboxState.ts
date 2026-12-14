import { useEffect, useId, useRef, useState, type RefObject } from 'react'
import type { Church } from '../services/api'

/** Derived presentation values for the combobox. Pure; no DOM access. */
export interface ComboboxView {
  activeChurch: Church | undefined
  displayValue: string
  showEmpty: boolean
  showNoManagedChurches: boolean
  hasOptions: boolean
  showEndOfResults: boolean
  showTotal: boolean
}

/** Compute listbox visibility flags and the display string for the input. */
export function deriveComboboxView(args: {
  open: boolean
  query: string
  selectedName: string
  churches: Church[]
  activeIndex: number
  isLoading: boolean
  isError: boolean
  isPlaceholderData: boolean
  totalElements: number
  hasNextPage: boolean
}): ComboboxView {
  const { open, query, selectedName, churches, activeIndex } = args
  const { isLoading, isError, isPlaceholderData, totalElements, hasNextPage } = args
  const activeChurch = open && activeIndex >= 0 ? churches[activeIndex] : undefined
  const displayValue = open ? query : (query || selectedName)
  const showEmpty = !isLoading && !isError && churches.length === 0
  const showNoManagedChurches = showEmpty && !query.trim() && totalElements === 0
  return {
    activeChurch,
    displayValue,
    showEmpty,
    showNoManagedChurches,
    hasOptions: churches.length > 0,
    showEndOfResults: !isLoading && !isError && churches.length > 0 && !hasNextPage,
    // A scoped total is only truthful once the current query has resolved.
    showTotal: !isLoading && !isError && !isPlaceholderData,
  }
}

/** Clamp the active index when the result list shrinks beneath it. */
export function useActiveIndexClamp(
  count: number,
  activeIndex: number,
  setActiveIndex: React.Dispatch<React.SetStateAction<number>>,
): void {
  useEffect(() => {
    if (activeIndex >= count) setActiveIndex(count - 1)
  }, [count, activeIndex, setActiveIndex])
}

/** Close the listbox and reset highlight on outside pointer interaction. */
export function useDismissOnOutside(
  containerRef: RefObject<HTMLDivElement | null>,
  onDismiss: () => void,
): void {
  const onDismissRef = useRef(onDismiss)
  onDismissRef.current = onDismiss
  useEffect(() => {
    function handleClickOutside(event: MouseEvent) {
      if (containerRef.current && !containerRef.current.contains(event.target as Node)) onDismissRef.current()
    }
    document.addEventListener('mousedown', handleClickOutside)
    return () => document.removeEventListener('mousedown', handleClickOutside)
  }, [containerRef])
}

export interface SelectionCtx {
  onChange: (church: Church | null) => void
  setQuery: (v: string) => void
  setOpen: (v: boolean) => void
  setActiveIndex: React.Dispatch<React.SetStateAction<number>>
  focusInput: () => void
}

/** Commit a church selection and return focus to the input. */
export function selectChurch(church: Church, ctx: SelectionCtx): void {
  ctx.onChange(church)
  ctx.setQuery('')
  ctx.setOpen(false)
  ctx.setActiveIndex(-1)
  ctx.focusInput()
}

/** Clear the selection and return focus to the input. */
export function clearSelection(ctx: SelectionCtx): void {
  ctx.onChange(null)
  ctx.setQuery('')
  ctx.setOpen(false)
  ctx.setActiveIndex(-1)
  ctx.focusInput()
}

export interface KeyCtx extends SelectionCtx {
  open: boolean
  activeIndex: number
  churches: Church[]
}

/** Keyboard contract for the ARIA 1.2 combobox (Escape/arrows/Home/End/Enter). */
export function handleComboboxKeyDown(event: React.KeyboardEvent<HTMLInputElement>, ctx: KeyCtx): void {
  if (event.key === 'Escape') {
    if (!ctx.open) return
    event.preventDefault()
    event.stopPropagation()
    ctx.setOpen(false)
    ctx.setActiveIndex(-1)
    return
  }
  if (['ArrowDown', 'ArrowUp', 'Home', 'End'].includes(event.key)) {
    event.preventDefault()
    ctx.setOpen(true)
    if (ctx.churches.length === 0) {
      ctx.setActiveIndex(-1)
      return
    }
    if (event.key === 'Home') ctx.setActiveIndex(0)
    else if (event.key === 'End') ctx.setActiveIndex(ctx.churches.length - 1)
    else if (event.key === 'ArrowDown') ctx.setActiveIndex((current) => (current + 1) % ctx.churches.length)
    else ctx.setActiveIndex((current) => (current <= 0 ? ctx.churches.length - 1 : current - 1))
    return
  }
  if (event.key === 'Enter' && ctx.open && ctx.churches.length > 0) {
    event.preventDefault()
    const index = ctx.activeIndex >= 0 && ctx.activeIndex < ctx.churches.length ? ctx.activeIndex : 0
    selectChurch(ctx.churches[index], ctx)
  }
}

/** Owned UI state for the combobox: query, visibility, highlight, focus, refs, ids. */
export interface ComboboxUi {
  query: string
  setQuery: (v: string) => void
  open: boolean
  setOpen: (v: boolean) => void
  activeIndex: number
  setActiveIndex: React.Dispatch<React.SetStateAction<number>>
  focused: boolean
  setFocused: (v: boolean) => void
  inputRef: RefObject<HTMLInputElement | null>
  containerRef: RefObject<HTMLDivElement | null>
  inputId: string
  listboxId: string
  optionIdFor: (churchId: number) => string
}

/** All interactive state in one hook so the component body stays small. */
export function useComboboxUi(id: string | undefined): ComboboxUi {
  const [query, setQuery] = useState('')
  const [open, setOpen] = useState(false)
  const [activeIndex, setActiveIndex] = useState(-1)
  const [focused, setFocused] = useState(false)
  const inputRef = useRef<HTMLInputElement>(null)
  const containerRef = useRef<HTMLDivElement>(null)
  const generatedId = useId().replace(/:/g, '')
  const inputId = id ?? `church-combobox-${generatedId}`
  const listboxId = `${inputId}-listbox`
  const optionIdFor = (churchId: number) => `${inputId}-option-${churchId}`
  return { query, setQuery, open, setOpen, activeIndex, setActiveIndex, focused, setFocused, inputRef, containerRef, inputId, listboxId, optionIdFor }
}

export interface ComboboxControllerProps {
  value: number | null
  selectedChurch?: Church | null
  onChange: (church: Church | null) => void
  label?: string
  required?: boolean
  error?: string | null
  disabled?: boolean
  id?: string
}

/** Builds the selection context from UI state and the change callback. */
export function buildSelection(ui: ComboboxUi, onChange: (church: Church | null) => void): SelectionCtx {
  return {
    onChange, setQuery: ui.setQuery, setOpen: ui.setOpen,
    setActiveIndex: ui.setActiveIndex, focusInput: () => ui.inputRef.current?.focus(),
  }
}
