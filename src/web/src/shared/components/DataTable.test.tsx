import { render, screen, fireEvent, act } from '@testing-library/react'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))

import DataTable from './DataTable'

const columns = [
  { key: 'name', header: 'Name' },
  { key: 'age', header: 'Age' },
]

const data = [
  { id: '1', name: 'Alice', age: 30 },
  { id: '2', name: 'Bob', age: 25 },
]

const matchMediaMock = vi.fn()

function stubViewport(isNarrow: boolean) {
  matchMediaMock.mockImplementation((query: string) => ({
    matches: isNarrow,
    media: query,
    onchange: null,
    addEventListener: vi.fn(),
    removeEventListener: vi.fn(),
    dispatchEvent: vi.fn(() => false),
  }))
  vi.stubGlobal('matchMedia', matchMediaMock)
}

beforeEach(() => {
  matchMediaMock.mockClear()
  stubViewport(false)
})

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('DataTable', () => {
  it('shows loading message', () => {
    render(<DataTable columns={columns} data={[]} loading />)
    expect(screen.getByText('common.loading')).toBeInTheDocument()
  })

  it('shows default empty message when no data', () => {
    render(<DataTable columns={columns} data={[]} />)
    expect(screen.getByText('common.noData')).toBeInTheDocument()
  })

  it('shows custom empty message', () => {
    render(<DataTable columns={columns} data={[]} emptyMessage="Nothing here" />)
    expect(screen.getByText('Nothing here')).toBeInTheDocument()
  })

  it('renders table rows with data', () => {
    render(<DataTable columns={columns} data={data} />)
    expect(screen.getByText('Name')).toBeInTheDocument()
    expect(screen.getByText('Age')).toBeInTheDocument()
    expect(screen.getByText('Alice')).toBeInTheDocument()
    expect(screen.getByText('30')).toBeInTheDocument()
    expect(screen.getByText('Bob')).toBeInTheDocument()
    expect(screen.getByText('25')).toBeInTheDocument()
  })

  it('calls onRowClick when row clicked', () => {
    const onRowClick = vi.fn()
    render(<DataTable columns={columns} data={data} onRowClick={onRowClick} />)
    fireEvent.click(screen.getByText('Alice'))
    expect(onRowClick).toHaveBeenCalledWith(data[0])
  })

  it('uses custom render function for columns', () => {
    const customColumns = [
      { key: 'name', header: 'Name', render: (item: any) => <strong>{item.name}</strong> },
    ]
    render(<DataTable columns={customColumns} data={data} />)
    expect(screen.getByText('Alice').tagName).toBe('STRONG')
  })

  it('adds clickable class when onRowClick provided', () => {
    const onRowClick = vi.fn()
    const { container } = render(<DataTable columns={columns} data={data} onRowClick={onRowClick} />)
    const rows = container.querySelectorAll('tbody tr')
    rows.forEach((row) => expect(row).toHaveClass('clickable'))
  })

  it('does not add clickable class when no onRowClick', () => {
    const { container } = render(<DataTable columns={columns} data={data} />)
    const rows = container.querySelectorAll('tbody tr')
    rows.forEach((row) => expect(row).not.toHaveClass('clickable'))
  })

  it('renders null/undefined values as empty string', () => {
    const sparseData = [{ id: '1', name: 'Alice' }]
    render(<DataTable columns={columns} data={sparseData} />)
    expect(screen.getByText('Alice')).toBeInTheDocument()
    const { container } = render(<DataTable columns={columns} data={sparseData} />)
    const cells = container.querySelectorAll('tbody td')
    expect(cells[1]).toHaveTextContent('')
  })
})

describe('DataTable stacked-card layout (below 600px)', () => {
  beforeEach(() => {
    stubViewport(true)
  })

  it('renders one vertical card per row instead of a table', () => {
    const { container } = render(<DataTable columns={columns} data={data} />)
    expect(matchMediaMock).toHaveBeenCalledWith('(max-width: 599px)')
    expect(container.querySelector('table')).not.toBeInTheDocument()
    expect(container.querySelector('thead')).not.toBeInTheDocument()
    const cards = container.querySelectorAll('article')
    expect(cards).toHaveLength(data.length)
    // Each card holds one label-value pair per column.
    cards.forEach((card) => {
      expect(card.querySelectorAll('dl > div')).toHaveLength(columns.length)
    })
    expect(screen.getAllByText('Alice').length).toBeGreaterThanOrEqual(1)
    expect(screen.getAllByText('Bob').length).toBeGreaterThanOrEqual(1)
  })

  it('tags every pair with a data-label matching its column header', () => {
    const { container } = render(<DataTable columns={columns} data={data} />)
    const pairs = Array.from(container.querySelectorAll('[data-label]'))
    expect(pairs).toHaveLength(data.length * columns.length)
    expect(pairs.map((pair) => pair.getAttribute('data-label'))).toEqual([
      'Name', 'Age', 'Name', 'Age',
    ])
    const cards = Array.from(container.querySelectorAll('article'))
    cards.forEach((card, rowIndex) => {
      const rowPairs = Array.from(card.querySelectorAll('[data-label]'))
      expect(rowPairs).toHaveLength(columns.length)
      rowPairs.forEach((pair, colIndex) => {
        expect(pair.querySelector('dt')).toHaveTextContent(columns[colIndex].header)
        expect(pair.querySelector('dd')).toHaveTextContent(
          String(data[rowIndex][columns[colIndex].key as keyof typeof data[0]]),
        )
      })
    })
  })

  it('introduces no page-level horizontal overflow', () => {
    const { container } = render(<DataTable columns={columns} data={data} />)
    expect(container.querySelector('.overflow-x-auto')).not.toBeInTheDocument()
    expect(container.querySelectorAll('.overflow-x-scroll')).toHaveLength(0)
    const wrapper = container.firstElementChild as HTMLElement
    expect(wrapper.className).toMatch(/max-w-full/)
    expect(wrapper.className).toMatch(/min-w-0/)
    container.querySelectorAll('article').forEach((card) => {
      expect(card.className).toMatch(/max-w-full/)
      expect(card.className).toMatch(/min-w-0/)
    })
  })

  it('forwards row clicks from stacked cards', () => {
    const onRowClick = vi.fn()
    stubViewport(true)
    render(<DataTable columns={columns} data={data} onRowClick={onRowClick} />)
    fireEvent.click(screen.getByText('Alice'))
    expect(onRowClick).toHaveBeenCalledWith(data[0])
  })

  it('renders the table markup at desktop width', () => {
    stubViewport(false)
    const { container } = render(<DataTable columns={columns} data={data} />)
    expect(container.querySelector('table')).toBeInTheDocument()
    expect(container.querySelectorAll('article')).toHaveLength(0)
    expect(container.querySelector('.overflow-x-auto')).toBeInTheDocument()
    expect(screen.getByText('Name').tagName).toBe('TH')
    expect(container.querySelectorAll('tbody tr')).toHaveLength(data.length)
  })

  it('falls back to row index keys when items have no id', () => {
    const idLessData = [
      { name: 'Alice', age: 30 },
      { name: 'Bob', age: 25 },
    ]
    const { container } = render(<DataTable columns={columns} data={idLessData} />)
    expect(container.querySelectorAll('article')).toHaveLength(idLessData.length)
    expect(screen.getByText('Alice')).toBeInTheDocument()
    expect(screen.getByText('Bob')).toBeInTheDocument()
  })

  it('uses custom render functions in stacked cards', () => {
    const customColumns = [
      { key: 'name', header: 'Name', render: (item: any) => <strong>{item.name}</strong> },
    ]
    render(<DataTable columns={customColumns} data={data} />)
    expect(screen.getByText('Alice').tagName).toBe('STRONG')
    expect(screen.getByText('Bob').tagName).toBe('STRONG')
  })

  it('renders null/undefined values as empty string in stacked cards', () => {
    const sparseData = [{ id: '1', name: 'Alice' }]
    const { container } = render(<DataTable columns={columns} data={sparseData} />)
    const values = container.querySelectorAll('article dd')
    expect(values).toHaveLength(columns.length)
    expect(values[0]).toHaveTextContent('Alice')
    expect(values[1]).toHaveTextContent('')
  })

  it('marks stacked cards clickable only when onRowClick is provided', () => {
    const onRowClick = vi.fn()
    const { container, unmount } = render(
      <DataTable columns={columns} data={data} onRowClick={onRowClick} />,
    )
    container.querySelectorAll('article').forEach((card) => {
      expect(card.className).toMatch(/clickable/)
    })
    unmount()
    const plain = render(<DataTable columns={columns} data={data} />)
    plain.container.querySelectorAll('article').forEach((card) => {
      expect(card.className).not.toMatch(/clickable/)
    })
    plain.unmount()
  })
})

describe('DataTable narrow-viewport hook fallbacks', () => {
  it('falls back to table layout when matchMedia is unavailable', () => {
    vi.stubGlobal('matchMedia', undefined)
    const { container } = render(<DataTable columns={columns} data={data} />)
    expect(container.querySelector('table')).toBeInTheDocument()
    expect(container.querySelectorAll('article')).toHaveLength(0)
    expect(screen.getByText('Alice')).toBeInTheDocument()
  })

  it('switches layout when the viewport query changes and cleans up the listener', () => {
    const listeners = new Map<string, () => void>()
    let matches = false
    const query = {
      get matches() {
        return matches
      },
      media: '(max-width: 599px)',
      onchange: null,
      addEventListener: vi.fn((event: string, cb: () => void) => {
        listeners.set(event, cb)
      }),
      removeEventListener: vi.fn((event: string) => {
        listeners.delete(event)
      }),
      dispatchEvent: vi.fn(() => false),
    }
    matchMediaMock.mockImplementation(() => query)
    const { container, unmount } = render(<DataTable columns={columns} data={data} />)
    expect(container.querySelector('table')).toBeInTheDocument()
    expect(query.addEventListener).toHaveBeenCalledWith('change', expect.any(Function))
    matches = true
    act(() => {
      listeners.get('change')?.()
    })
    expect(container.querySelector('table')).not.toBeInTheDocument()
    expect(container.querySelectorAll('article')).toHaveLength(data.length)
    unmount()
    expect(query.removeEventListener).toHaveBeenCalledWith('change', expect.any(Function))
  })
})

describe('DataTable table-layout fallbacks', () => {
  it('falls back to row index keys when items have no id', () => {
    stubViewport(false)
    const idLessData = [
      { name: 'Alice', age: 30 },
      { name: 'Bob', age: 25 },
    ]
    const { container } = render(<DataTable columns={columns} data={idLessData} />)
    expect(container.querySelector('table')).toBeInTheDocument()
    expect(container.querySelectorAll('tbody tr')).toHaveLength(idLessData.length)
    expect(screen.getByText('Alice')).toBeInTheDocument()
  })
})
