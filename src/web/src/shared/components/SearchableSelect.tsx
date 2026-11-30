import { useState, useRef, useEffect, useId } from 'react'

interface Option {
  id: number
  label: string
}

interface SearchableSelectProps {
  options: Option[]
  value: number | null
  onChange: (id: number | null) => void
  placeholder?: string
  excludeIds?: Set<number>
}

export default function SearchableSelect({ options, value, onChange, placeholder, excludeIds }: SearchableSelectProps) {
  const [open, setOpen] = useState(false)
  const [search, setSearch] = useState('')
  const [activeIndex, setActiveIndex] = useState(-1)
  const inputRef = useRef<HTMLInputElement>(null)
  const containerRef = useRef<HTMLDivElement>(null)
  const suppressFocusOpenRef = useRef(false)
  const idPrefix = `searchable-select-${useId().replace(/:/g, '')}`
  const listboxId = `${idPrefix}-listbox`
  const optionId = (id: number) => `${idPrefix}-option-${id}`

  const selected = options.find((o) => o.id === value)

  const filtered = options.filter((o) => {
    if (excludeIds?.has(o.id)) return false
    if (!search) return true
    return o.label.toLowerCase().includes(search.toLowerCase())
  })

  useEffect(() => {
    if (activeIndex >= filtered.length) setActiveIndex(filtered.length - 1)
  }, [filtered.length, activeIndex])

  useEffect(() => {
    function handleClickOutside(e: MouseEvent) {
      if (containerRef.current && !containerRef.current.contains(e.target as Node)) {
        setOpen(false)
        setActiveIndex(-1)
      }
    }
    document.addEventListener('mousedown', handleClickOutside)
    return () => document.removeEventListener('mousedown', handleClickOutside)
  }, [])

  function focusInput() {
    if (inputRef.current && document.activeElement !== inputRef.current) {
      suppressFocusOpenRef.current = true
      inputRef.current.focus()
    }
  }

  function handleSelect(id: number | null, keepFocus = false) {
    onChange(id)
    setSearch('')
    setOpen(false)
    setActiveIndex(-1)
    if (keepFocus) focusInput()
    else inputRef.current?.blur()
  }

  function handleKeyDown(e: React.KeyboardEvent) {
    if (e.key === 'Escape') {
      if (!open) return
      e.preventDefault()
      // Consume Escape only while the listbox is open, so a surrounding
      // modal's document-level handler does not dismiss the whole dialog.
      // When the listbox is closed the event bubbles and the dialog handles it.
      e.stopPropagation()
      setOpen(false)
      setActiveIndex(-1)
      focusInput()
      return
    }

    if (['ArrowDown', 'ArrowUp', 'Home', 'End'].includes(e.key)) {
      e.preventDefault()
      focusInput()
      if (!open) {
        setSearch('')
        setOpen(true)
      }
      if (filtered.length === 0) {
        setActiveIndex(-1)
        return
      }
      if (e.key === 'Home') setActiveIndex(0)
      else if (e.key === 'End') setActiveIndex(filtered.length - 1)
      else if (e.key === 'ArrowDown') setActiveIndex((current) => (current + 1) % filtered.length)
      else setActiveIndex((current) => (current <= 0 ? filtered.length - 1 : current - 1))
      return
    }

    if (e.key === 'Enter' && open && filtered.length > 0) {
      e.preventDefault()
      const index = activeIndex >= 0 && activeIndex < filtered.length ? activeIndex : 0
      handleSelect(filtered[index].id, true)
    }
  }

  const activeOption = open && activeIndex >= 0 ? filtered[activeIndex] : undefined

  return (
    <div className="searchable-select" ref={containerRef}>
      <input
        ref={inputRef}
        type="text"
        role="combobox"
        aria-autocomplete="list"
        aria-expanded={open}
        aria-controls={listboxId}
        aria-activedescendant={activeOption ? optionId(activeOption.id) : undefined}
        className="searchable-select-input"
        value={open ? search : (selected?.label || '')}
        onChange={(e) => {
          setSearch(e.target.value)
          setOpen(true)
          setActiveIndex(e.target.value ? 0 : -1)
        }}
        onFocus={() => {
          if (suppressFocusOpenRef.current) {
            suppressFocusOpenRef.current = false
            return
          }
          const selectedIndex = filtered.findIndex((o) => o.id === value)
          setSearch('')
          setOpen(true)
          setActiveIndex(selectedIndex)
        }}
        onKeyDown={handleKeyDown}
        placeholder={placeholder || 'Search...'}
        autoComplete="off"
      />
      {value && !open && (
        <button
          type="button"
          className="searchable-select-clear"
          onClick={() => handleSelect(null)}
          tabIndex={-1}
        >
          ×
        </button>
      )}
      {open && (
        <div className="searchable-select-dropdown" id={listboxId} role="listbox" aria-label={placeholder || 'Options'}>
          {filtered.length === 0 && (
            <div className="searchable-select-empty">No results</div>
          )}
          {filtered.map((opt, index) => (
            <div
              key={opt.id}
              id={optionId(opt.id)}
              role="option"
              aria-selected={opt.id === value}
              className={`searchable-select-option${opt.id === value ? ' selected' : ''}${index === activeIndex ? ' active' : ''}`}
              onClick={() => handleSelect(opt.id)}
              onMouseDown={(e) => e.preventDefault()}
              onMouseEnter={() => setActiveIndex(index)}
            >
              {opt.label}
            </div>
          ))}
        </div>
      )}
    </div>
  )
}
