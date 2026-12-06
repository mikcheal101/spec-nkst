import { render, screen, fireEvent } from '@testing-library/react'

const navigate = vi.hoisted(() => vi.fn())
const searchParams = vi.hoisted(() => ({ value: new URLSearchParams('q=grace') }))
const setSearchParams = vi.hoisted(() =>
  vi.fn((next: URLSearchParams) => {
    searchParams.value = new URLSearchParams(next)
  }),
)
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return {
    ...actual,
    useNavigate: () => navigate,
    useSearchParams: () => [searchParams.value, setSearchParams],
  }
})
vi.mock('react-i18next', () => ({
  useTranslation: () => ({
    t: (key: string, options?: Record<string, unknown>) =>
      options && 'query' in options ? `${key}:${options.query}` : key,
  }),
}))
const searchState = vi.hoisted(() => ({ value: {} as any }))
vi.mock('../hooks/useGlobalSearch', () => ({ useGlobalSearch: () => searchState.value }))

import SearchResults from './SearchResults'

const loaded = {
  data: {
    groups: [
      {
        type: 'CHURCH', label: 'Churches', total: 2, hasMore: true,
        results: [{ type: 'CHURCH', id: 1, title: 'Grace Church', subtitle: '1 Way', context: null, targetPath: '/churches/1', facets: [] }],
      },
      {
        type: 'MEMBER', label: 'People', total: 1, hasMore: false,
        results: [{ type: 'MEMBER', id: 9, title: 'Ada Okafor', subtitle: '080', context: 'Grace Church', targetPath: '/members/9', facets: [] }],
      },
    ],
  },
  isLoading: false,
  isError: false,
  refetch: vi.fn(),
  tooShort: false,
}

beforeEach(() => {
  vi.clearAllMocks()
  searchParams.value = new URLSearchParams('q=grace')
  searchState.value = { ...loaded }
})

describe('SearchResults', () => {
  it('renders group headers, counts, and results', () => {
    render(<SearchResults />)
    expect(screen.getAllByText('search.groups.churches').length).toBeGreaterThan(0)
    expect(screen.getAllByText('search.groups.people').length).toBeGreaterThan(0)
    expect(screen.getAllByText('Grace Church').length).toBeGreaterThan(0)
    expect(screen.getByText('Ada Okafor')).toBeInTheDocument()
  })

  it('navigates to the server-computed target path', () => {
    render(<SearchResults />)
    fireEvent.click(screen.getAllByText('search.openResult')[0])
    expect(navigate).toHaveBeenCalledWith('/churches/1')
  })

  it('shows loading skeletons', () => {
    searchState.value = { ...loaded, data: undefined, isLoading: true }
    const { container } = render(<SearchResults />)
    expect(container.querySelectorAll('.skeleton-card').length).toBeGreaterThan(0)
  })

  it('shows an explicit no-results state', () => {
    searchState.value = { ...loaded, data: { groups: [{ type: 'CHURCH', label: 'Churches', total: 0, hasMore: false, results: [] }] } }
    render(<SearchResults />)
    expect(screen.getByText('search.noResults:grace')).toBeInTheDocument()
  })

  it('shows an error with retry', () => {
    const refetch = vi.fn()
    searchState.value = { ...loaded, isError: true, refetch }
    render(<SearchResults />)
    fireEvent.click(screen.getByText('search.retry'))
    expect(refetch).toHaveBeenCalled()
  })

  it('renders pagination when more results exist', () => {
    render(<SearchResults />)
    expect(screen.getByText('2')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Next page' })).toBeInTheDocument()
  })

  it('moves forward and back through result pages', () => {
    const { rerender } = render(<SearchResults />)
    expect(screen.getByRole('button', { name: 'Previous page' })).toBeDisabled()

    fireEvent.click(screen.getByRole('button', { name: 'Next page' }))
    // The mocked router does not re-render on its own; a real navigation does.
    rerender(<SearchResults />)
    expect(screen.getByRole('button', { name: 'Previous page' })).not.toBeDisabled()

    fireEvent.click(screen.getByRole('button', { name: 'Previous page' }))
    rerender(<SearchResults />)
    expect(screen.getByRole('button', { name: 'Previous page' })).toBeDisabled()
  })

  it('treats a missing q parameter as an empty query and shows guidance', () => {
    searchParams.value = new URLSearchParams()
    searchState.value = { ...loaded, data: undefined, isBlank: true }
    render(<SearchResults />)
    expect(document.querySelector('.page-subtitle')).toHaveTextContent('')
    expect(screen.getByText('search.placeholder')).toBeInTheDocument()
    expect(screen.queryByText('Grace Church')).not.toBeInTheDocument()
  })

  it('resets pagination when the query changes', () => {
    const { rerender } = render(<SearchResults />)
    fireEvent.click(screen.getByRole('button', { name: 'Next page' }))
    rerender(<SearchResults />)
    expect(screen.getByRole('button', { name: 'Previous page' })).not.toBeDisabled()

    searchParams.value = new URLSearchParams('q=another')
    rerender(<SearchResults />)

    expect(screen.getByRole('button', { name: 'Previous page' })).toBeDisabled()
  })

  it('shows the prompt instead of results for a too-short query', () => {
    searchState.value = { ...loaded, tooShort: true }
    render(<SearchResults />)
    expect(screen.getByText('search.minLength')).toBeInTheDocument()
    expect(screen.queryByText('search.groups.churches')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Next page' })).not.toBeInTheDocument()
  })
})
