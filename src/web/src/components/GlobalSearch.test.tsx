import { render, screen, fireEvent, act } from '@testing-library/react'

const navigate = vi.hoisted(() => vi.fn())
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return { ...actual, useNavigate: () => navigate }
})
vi.mock('react-i18next', () => ({
  useTranslation: () => ({
    t: (key: string, options?: Record<string, unknown>) =>
      options && 'query' in options ? `${key}:${options.query}` : key,
  }),
}))
const searchState = vi.hoisted(() => ({ value: {} as any }))
vi.mock('../hooks/useGlobalSearch', () => ({
  useGlobalSearch: () => searchState.value,
}))

import GlobalSearch from './GlobalSearch'

const baseState = {
  data: {
    query: 'grace',
    normalizedQuery: 'grace',
    backend: 'ELASTICSEARCH',
    degraded: false,
    tookMs: 5,
    groups: [
      {
        type: 'CHURCH',
        label: 'Churches',
        total: 1,
        hasMore: false,
        results: [{ type: 'CHURCH', id: 42, title: 'Grace Church', context: null, targetPath: '/churches/42', facets: [] }],
      },
    ],
  },
  isLoading: false,
  isError: false,
  refetch: vi.fn(),
  debouncedQuery: 'grace',
  enabled: true,
  tooShort: false,
}

beforeEach(() => {
  vi.clearAllMocks()
  searchState.value = { ...baseState }
})

describe('GlobalSearch', () => {
  it('renders an accessible combobox and grouped suggestions', () => {
    render(<GlobalSearch />)
    const combobox = screen.getByRole('combobox')
    expect(combobox).toHaveAttribute('aria-expanded', 'false')

    fireEvent.focus(combobox)
    fireEvent.change(combobox, { target: { value: 'gr' } })

    expect(combobox).toHaveAttribute('aria-expanded', 'true')
    expect(screen.getByRole('listbox')).toBeInTheDocument()
    expect(screen.getByText('Grace Church')).toBeInTheDocument()
  })

  it('navigates to the highlighted result with Arrow Down and Enter', () => {
    render(<GlobalSearch />)
    const combobox = screen.getByRole('combobox')
    fireEvent.focus(combobox)
    fireEvent.change(combobox, { target: { value: 'grace' } })
    fireEvent.keyDown(combobox, { key: 'ArrowDown' })
    expect(combobox).toHaveAttribute('aria-activedescendant', 'global-search-option-0')
    fireEvent.keyDown(combobox, { key: 'Enter' })
    expect(navigate).toHaveBeenCalledWith('/churches/42')
  })

  it('opens the full results page on Enter without a highlighted result', () => {
    render(<GlobalSearch />)
    const combobox = screen.getByRole('combobox')
    fireEvent.focus(combobox)
    fireEvent.change(combobox, { target: { value: 'grace church' } })
    fireEvent.keyDown(combobox, { key: 'Enter' })
    expect(navigate).toHaveBeenCalledWith('/search?q=grace%20church')
  })

  it('closes on Escape and shows an explicit no-results state', () => {
    searchState.value = {
      ...baseState,
      data: { ...baseState.data, groups: [] },
    }
    render(<GlobalSearch />)
    const combobox = screen.getByRole('combobox')
    fireEvent.focus(combobox)
    fireEvent.change(combobox, { target: { value: 'zzz' } })
    expect(screen.getByText('search.noResults:grace')).toBeInTheDocument()
    fireEvent.keyDown(combobox, { key: 'Escape' })
    expect(combobox).toHaveAttribute('aria-expanded', 'false')
  })

  it('renders an error with a retry action', () => {
    const refetch = vi.fn()
    searchState.value = { ...baseState, isError: true, refetch }
    render(<GlobalSearch />)
    fireEvent.focus(screen.getByRole('combobox'))
    fireEvent.change(screen.getByRole('combobox'), { target: { value: 'grace' } })
    fireEvent.click(screen.getByText('search.retry'))
    expect(refetch).toHaveBeenCalled()
  })

  const twoGroups = {
    ...baseState.data,
    groups: [
      {
        type: 'CHURCH',
        label: 'Churches',
        total: 1,
        hasMore: false,
        results: [{ type: 'CHURCH', id: 1, title: 'Grace Church', context: 'Main campus', targetPath: '/churches/1', facets: [] }],
      },
      {
        type: 'MEMBER',
        label: 'People',
        total: 1,
        hasMore: false,
        results: [{ type: 'MEMBER', id: 9, title: 'Ada Okafor', context: null, targetPath: '/members/9', facets: [] }],
      },
    ],
  }

  it('cycles through every result and wraps with Arrow Down / Arrow Up', () => {
    searchState.value = { ...baseState, data: twoGroups }
    render(<GlobalSearch />)
    const combobox = screen.getByRole('combobox')
    fireEvent.focus(combobox)
    fireEvent.change(combobox, { target: { value: 'grace' } })

    fireEvent.keyDown(combobox, { key: 'ArrowDown' })
    expect(combobox).toHaveAttribute('aria-activedescendant', 'global-search-option-0')
    fireEvent.keyDown(combobox, { key: 'ArrowDown' })
    expect(combobox).toHaveAttribute('aria-activedescendant', 'global-search-option-1')
    fireEvent.keyDown(combobox, { key: 'ArrowUp' })
    expect(combobox).toHaveAttribute('aria-activedescendant', 'global-search-option-0')
    fireEvent.keyDown(combobox, { key: 'ArrowUp' })
    expect(combobox).toHaveAttribute('aria-activedescendant', 'global-search-option-1')
  })

  it('ignores arrow navigation when there are no results', () => {
    searchState.value = { ...baseState, data: { ...baseState.data, groups: [] } }
    render(<GlobalSearch />)
    const combobox = screen.getByRole('combobox')
    fireEvent.focus(combobox)
    fireEvent.change(combobox, { target: { value: 'grace' } })

    fireEvent.keyDown(combobox, { key: 'ArrowDown' })
    expect(combobox).not.toHaveAttribute('aria-activedescendant')
    fireEvent.keyDown(combobox, { key: 'ArrowUp' })
    expect(combobox).not.toHaveAttribute('aria-activedescendant')
  })

  it('opens the clicked result and renders its context line', () => {
    searchState.value = { ...baseState, data: twoGroups }
    render(<GlobalSearch />)
    const combobox = screen.getByRole('combobox')
    fireEvent.focus(combobox)
    fireEvent.change(combobox, { target: { value: 'grace' } })

    expect(screen.getByText('Main campus')).toBeInTheDocument()
    const option = screen.getByRole('option', { name: /Grace Church/ })
    expect(fireEvent.mouseDown(option)).toBe(false)
    fireEvent.click(option)
    expect(navigate).toHaveBeenCalledWith('/churches/1')
  })

  it('navigates to the full results page from the more action', () => {
    searchState.value = { ...baseState, data: twoGroups }
    render(<GlobalSearch />)
    const combobox = screen.getByRole('combobox')
    fireEvent.focus(combobox)
    fireEvent.change(combobox, { target: { value: 'grace' } })

    const more = screen.getByText('search.more')
    expect(fireEvent.mouseDown(more)).toBe(false)
    fireEvent.click(more)
    expect(navigate).toHaveBeenCalledWith('/search?q=grace')
  })

  it('closes the panel after the blur delay', () => {
    vi.useFakeTimers()
    try {
      render(<GlobalSearch />)
      const combobox = screen.getByRole('combobox')
      fireEvent.focus(combobox)
      fireEvent.change(combobox, { target: { value: 'grace' } })
      expect(screen.getByRole('listbox')).toBeInTheDocument()

      fireEvent.blur(combobox)
      expect(screen.getByRole('listbox')).toBeInTheDocument()
      act(() => {
        vi.advanceTimersByTime(200)
      })
      expect(screen.queryByRole('listbox')).not.toBeInTheDocument()
    } finally {
      vi.useRealTimers()
    }
  })

  it('shows the short-query hint and skips result states', () => {
    searchState.value = { ...baseState, data: undefined, enabled: false, tooShort: true }
    render(<GlobalSearch />)
    const combobox = screen.getByRole('combobox')
    fireEvent.focus(combobox)
    fireEvent.change(combobox, { target: { value: 'g' } })

    // The listbox only owns option/group children, so it is absent while the
    // panel shows a hint; status/empty text must never be listbox children.
    expect(screen.queryByRole('listbox')).not.toBeInTheDocument()
    expect(screen.getByText('search.minLength')).toBeInTheDocument()
    expect(screen.getByRole('status')).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    expect(combobox).not.toHaveAttribute('aria-controls')
  })

  it('shows a length-limit hint and skips result states for an oversized query', () => {
    searchState.value = { ...baseState, data: undefined, enabled: false, tooLong: true }
    render(<GlobalSearch />)
    const combobox = screen.getByRole('combobox')
    fireEvent.focus(combobox)
    fireEvent.change(combobox, { target: { value: 'x'.repeat(201) } })

    expect(screen.queryByRole('listbox')).not.toBeInTheDocument()
    expect(screen.getByText('search.tooLong')).toBeInTheDocument()
    expect(screen.getByRole('status')).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('shows a status while a valid query is loading', () => {
    searchState.value = { ...baseState, data: undefined, isLoading: true }
    render(<GlobalSearch />)
    const combobox = screen.getByRole('combobox')
    fireEvent.focus(combobox)
    fireEvent.change(combobox, { target: { value: 'grace' } })

    expect(screen.getByRole('status')).toHaveTextContent('search.loading')
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    expect(screen.queryByRole('listbox')).not.toBeInTheDocument()
  })

  it('keeps the panel hidden while search is disabled and the query is not short', () => {
    searchState.value = { ...baseState, data: undefined, enabled: false, tooShort: false }
    render(<GlobalSearch />)
    const combobox = screen.getByRole('combobox')
    fireEvent.focus(combobox)
    fireEvent.change(combobox, { target: { value: '' } })

    expect(combobox).toHaveAttribute('aria-expanded', 'false')
    expect(screen.queryByRole('listbox')).not.toBeInTheDocument()
  })

  it('falls back to an empty result set when data has not loaded', () => {
    searchState.value = { ...baseState, data: undefined, isLoading: false }
    render(<GlobalSearch />)
    const combobox = screen.getByRole('combobox')
    fireEvent.focus(combobox)
    fireEvent.change(combobox, { target: { value: 'grace' } })

    expect(screen.getByText('search.noResults:grace')).toBeInTheDocument()
  })

  it('ignores Enter when the query is too short and nothing is highlighted', () => {
    searchState.value = { ...baseState, data: undefined, enabled: false, tooShort: true }
    render(<GlobalSearch />)
    const combobox = screen.getByRole('combobox')
    fireEvent.focus(combobox)
    fireEvent.change(combobox, { target: { value: 'a' } })
    fireEvent.keyDown(combobox, { key: 'Enter' })

    expect(navigate).not.toHaveBeenCalled()
  })

  it('ignores ordinary typing keys while the panel is open', () => {
    render(<GlobalSearch />)
    const combobox = screen.getByRole('combobox')
    fireEvent.focus(combobox)
    fireEvent.change(combobox, { target: { value: 'grace' } })
    fireEvent.keyDown(combobox, { key: 'g' })

    expect(navigate).not.toHaveBeenCalled()
    expect(combobox).toHaveAttribute('aria-expanded', 'true')
  })

  it('marks results as degraded when the fallback index served them', () => {
    searchState.value = {
      ...baseState,
      data: { ...baseState.data, backend: 'MYSQL', degraded: true },
    }
    render(<GlobalSearch />)
    const combobox = screen.getByRole('combobox')
    fireEvent.focus(combobox)
    fireEvent.change(combobox, { target: { value: 'grace' } })

    expect(screen.getByText('search.degraded')).toBeInTheDocument()
    expect(screen.getByRole('listbox')).toBeInTheDocument()
  })

  it('renders the dropdown panel with a single non-important class set', () => {
    render(<GlobalSearch />)
    const combobox = screen.getByRole('combobox')
    fireEvent.focus(combobox)
    fireEvent.change(combobox, { target: { value: 'grace' } })

    const panel = document.querySelector('.global-search-panel')
    expect(panel).not.toBeNull()

    const className = panel!.className
    const tokens = className.split(/\s+/).filter(Boolean)

    // No Tailwind important modifiers (the old className relied on `!` to win conflicts).
    expect(tokens.filter((token) => token.includes('!'))).toEqual([])

    // No conflicting duplicates: at most one positioning/overflow utility from each family.
    const absoluteTokens = tokens.filter((token) => token === 'absolute' || token.startsWith('absolute'))
    const overflowTokens = tokens.filter((token) => token.startsWith('overflow-'))
    expect(absoluteTokens).toHaveLength(1)
    expect(overflowTokens).toHaveLength(1)

    // Preserved positioning/sizing contract.
    expect(className).toContain('global-search-panel')
    expect(className).toContain('absolute')
    expect(className).toContain('top-[calc(100%+4px)]')
    expect(className).toContain('z-50')
    expect(className).toContain('max-h-[420px]')
    expect(className).toContain('overflow-y-auto')
  })
})
