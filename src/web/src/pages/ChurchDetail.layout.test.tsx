import { render, screen, fireEvent } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

const mockUseParams = vi.fn().mockReturnValue({ id: '1' })

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return { ...actual, useNavigate: () => vi.fn(), useParams: (...args: any[]) => mockUseParams(...args), useSearchParams: () => [new URLSearchParams(), vi.fn()] }
})
vi.mock('react-hot-toast', () => ({ default: { success: vi.fn(), error: vi.fn() } }))
vi.mock('../context/AuthContext', () => ({
  useAuth: vi.fn(() => ({
    user: { username: 'admin', permissions: ['can_read_pastor', 'can_read_elders', 'can_read_deacons', 'can_read_members', 'can_read_church'], churchId: '1', roles: ['ADMIN'] },
    hasPermission: vi.fn(() => true),
    login: vi.fn(), logout: vi.fn(), loading: false,
  })),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))
vi.mock('../shared/utils/swal', () => ({
  showSuccessToast: vi.fn(),
  showErrorToast: vi.fn(),
  showConfirm: vi.fn().mockResolvedValue(true),
}))

const mockPeopleApiList = vi.fn()
vi.mock('../hooks/useChurches', () => ({
  useChurch: vi.fn(() => ({ data: null, isLoading: false })),
  useUpdateChurch: vi.fn(() => ({ mutateAsync: vi.fn().mockResolvedValue(undefined), isPending: false })),
  useSubChurches: vi.fn(() => ({ data: [] })),
  useSubChurchAdminAssignments: vi.fn(() => ({ data: [], isLoading: false })),
  useAssignSubChurchAdmin: vi.fn(() => ({ mutateAsync: vi.fn(), isPending: false })),
  useChangeSubChurchAdmin: vi.fn(() => ({ mutateAsync: vi.fn(), isPending: false })),
  useRemoveSubChurchAdmin: vi.fn(() => ({ mutateAsync: vi.fn(), isPending: false })),
}))
vi.mock('../hooks/usePeople', () => ({
  useChurchMembers: vi.fn(() => ({ data: { content: [] } })),
}))
vi.mock('../hooks/useApi', () => ({
  unwrap: vi.fn((p: any) => Promise.resolve(p)),
}))
vi.mock('../services/api', () => ({
  peopleApi: { list: (...args: any[]) => mockPeopleApiList(...args), search: vi.fn().mockResolvedValue([]) },
}))

import ChurchDetail from './ChurchDetail'
import { useChurch, useSubChurchAdminAssignments } from '../hooks/useChurches'
import { useChurchMembers } from '../hooks/usePeople'
import { useAuth } from '../context/AuthContext'

const PARENT_NAME = '009-PARENT-9GDN1493'

const churchWithParent = {
  id: 9, name: 'Child Church', address: '1 Branch Rd',
  parentChurch: { id: 7, name: PARENT_NAME }, parentChurchId: 7,
  pastors: [{ id: 1, name: 'Pastor John', phoneNumber: '1111111', email: 'pastor@test.com' }],
  elders: [], deacons: [],
}

const churchWithoutParent = {
  id: 10, name: 'Standalone Church', address: '2 Solo Ave',
  parentChurch: null, parentChurchId: null,
  pastors: [], elders: [], deacons: [],
}

function hasGapSeparation(el: Element | null): boolean {
  if (!el) return false
  const cls = Array.from(el.classList)
  const isFlexOrGrid = cls.includes('flex') || cls.includes('inline-flex') || cls.includes('grid')
  const hasGap = cls.some((c) => /^gap(-[xy])?-.+/.test(c))
  return isFlexOrGrid && hasGap
}

function alignmentOf(el: Element): string {
  const cls = Array.from(el.classList)
  if (cls.includes('text-right')) return 'right'
  if (cls.includes('text-center')) return 'center'
  return 'left'
}

function hasExplicitAlignment(el: Element): boolean {
  const cls = Array.from(el.classList)
  return cls.includes('text-left') || cls.includes('text-center') || cls.includes('text-right')
}

beforeEach(() => {
  vi.clearAllMocks()
  mockUseParams.mockReturnValue({ id: '1' })
  mockPeopleApiList.mockResolvedValue({ content: [] })
  vi.mocked(useChurch).mockReturnValue({ data: churchWithParent, isLoading: false } as any)
  vi.mocked(useChurchMembers).mockReturnValue({ data: { content: [] } } as any)
  vi.mocked(useSubChurchAdminAssignments).mockReturnValue({ data: [], isLoading: false } as any)
  vi.mocked(useAuth).mockReturnValue({
    user: { username: 'admin', permissions: ['can_read_pastor', 'can_read_elders', 'can_read_deacons', 'can_read_members', 'can_read_church'], churchId: '1', roles: ['ADMIN'] },
    hasPermission: vi.fn(() => true),
    login: vi.fn(), logout: vi.fn(), loading: false,
  } as any)
})

describe('ChurchDetail layout — US3 metadata separation (contracts/screen-layout.md §2)', () => {
  it('renders parent/identity metadata as distinct label-value units', () => {
    render(<ChurchDetail />)
    const items = document.querySelectorAll('.cd-hero-meta-item')
    expect(items.length).toBeGreaterThan(0)
    for (const item of items) {
      const labels = item.querySelectorAll(':scope > .cd-hero-meta-label')
      const values = item.querySelectorAll(':scope > .cd-hero-meta-value')
      expect(labels.length).toBe(1)
      expect(values.length).toBe(1)
      expect(labels[0].textContent).not.toBe(values[0].textContent)
    }
  })

  it('separates label and value with flex/grid gap (never concatenated)', () => {
    render(<ChurchDetail />)
    const items = document.querySelectorAll('.cd-hero-meta-item')
    expect(items.length).toBeGreaterThan(0)
    for (const item of items) {
      expect(hasGapSeparation(item), `meta item "${item.textContent}" has no gap separation`).toBe(true)
    }
  })

  it('with parent: parent name and identity render in separate value units, not concatenated', () => {
    render(<ChurchDetail />)
    const items = Array.from(document.querySelectorAll('.cd-hero-meta-item'))
    const parentItem = items.find((el) => el.querySelector('.cd-hero-meta-label')?.textContent === 'Parent Church')
    expect(parentItem).toBeTruthy()
    const value = parentItem!.querySelector('.cd-hero-meta-value')!
    expect(value.textContent).toBe(PARENT_NAME)
    // The label must not leak into the value unit (e.g. "Parent Church009-PARENT-9GDN1493").
    expect(value.textContent).not.toContain('Parent Church')
    expect(value.textContent).not.toMatch(/^Parent Church/i)
  })

  it('without parent: placeholder stays a distinct value unit with gap separation', () => {
    vi.mocked(useChurch).mockReturnValue({ data: churchWithoutParent, isLoading: false } as any)
    render(<ChurchDetail />)
    const items = Array.from(document.querySelectorAll('.cd-hero-meta-item'))
    const parentItem = items.find((el) => el.querySelector('.cd-hero-meta-label')?.textContent === 'Parent Church')
    expect(parentItem).toBeTruthy()
    expect(parentItem!.querySelector('.cd-hero-meta-value')?.textContent).toBe('—')
    expect(hasGapSeparation(parentItem!)).toBe(true)
  })

  it('keeps pagination and action hooks intact (.st-page-btn, aria labels)', () => {
    render(<ChurchDetail />)
    expect(document.querySelectorAll('.st-page-btn').length).toBeGreaterThan(0)
    expect(screen.getAllByLabelText('Previous page').length).toBeGreaterThan(0)
    expect(screen.getAllByLabelText('Next page').length).toBeGreaterThan(0)
  })
})

describe('ChurchDetail layout — US3 full-width tables (contracts/screen-layout.md §2)', () => {
  it('detail tables span the full container width with fixed balanced layout', () => {
    render(<ChurchDetail />)
    const tables = document.querySelectorAll('table.st-grid')
    expect(tables.length).toBeGreaterThan(0)
    for (const table of tables) {
      expect(table.classList.contains('w-full'), 'detail table does not span full container width').toBe(true)
      expect(table.classList.contains('table-fixed'), 'detail table columns are not balanced (table-layout must be fixed)').toBe(true)
    }
  })

  it('headers and cells share alignment (no skewed columns)', () => {
    render(<ChurchDetail />)
    const tables = document.querySelectorAll('table.st-grid')
    expect(tables.length).toBeGreaterThan(0)
    for (const table of tables) {
      const headers = Array.from(table.querySelectorAll('thead th'))
      const firstRowCells = Array.from(table.querySelectorAll('tbody tr:first-child td, tbody tr:first-child th'))
      expect(headers.length).toBeGreaterThan(0)
      for (const th of headers) {
        expect(hasExplicitAlignment(th), `header "${th.textContent}" has no explicit alignment`).toBe(true)
      }
      if (firstRowCells.length === headers.length) {
        headers.forEach((th, i) => {
          expect(alignmentOf(firstRowCells[i]), `column ${i} header/cell alignment mismatch`).toBe(alignmentOf(th))
        })
      }
    }
  })

  it('empty tables keep headers visible with the empty message in-frame', () => {
    vi.mocked(useChurch).mockReturnValue({ data: churchWithoutParent, isLoading: false } as any)
    render(<ChurchDetail />)
    expect(screen.getByText('No pastor assigned')).toBeInTheDocument()
    const emptyMsg = screen.getByText('No pastor assigned')
    const table = emptyMsg.closest('table.st-grid')
    expect(table, 'empty message is not rendered in-frame inside the detail table').toBeTruthy()
    expect(table!.querySelectorAll('thead th').length).toBeGreaterThan(0)
  })

  it('populated tables render rows in-frame at full width', () => {
    render(<ChurchDetail />)
    expect(screen.getByText('Pastor John')).toBeInTheDocument()
    const row = screen.getByText('Pastor John').closest('tr')!
    const table = row.closest('table.st-grid')!
    expect(table).toBeTruthy()
    expect(table.classList.contains('w-full')).toBe(true)
    expect(table.classList.contains('table-fixed')).toBe(true)
  })

  it('assign-person modal renders searched-empty results in-frame as a table', async () => {
    mockPeopleApiList.mockResolvedValueOnce({ content: [] })
    const user = userEvent.setup()
    render(<ChurchDetail />)
    await user.click(document.querySelectorAll('.cd-add-btn')[0])
    fireEvent.submit(screen.getByText('Search').closest('form')!)
    const emptyMsg = await screen.findByText('No matching people found')
    const table = emptyMsg.closest('table.st-grid')
    expect(table, 'modal empty state is not rendered in-frame inside a table').toBeTruthy()
    expect(table!.querySelectorAll('thead th').length).toBeGreaterThan(0)
  })

  it('assignments loading state renders in-frame with a status role', () => {
    vi.mocked(useSubChurchAdminAssignments).mockReturnValue({ data: [], isLoading: true } as any)
    render(<ChurchDetail />)
    const status = screen.getByRole('status')
    expect(status.closest('.cd-card-body')).toBeTruthy()
  })
})

describe('ChurchDetail layout — admin width match and 375px scroll', () => {
  it('admin card width equals summary content width', () => {
    render(<ChurchDetail />)
    const summary = document.querySelector('.cd-summary')
    const admin = document.querySelector('.cd-admin-card')
    expect(summary, 'summary block is missing').toBeTruthy()
    expect(admin, 'admin card is missing').toBeTruthy()
    expect(summary!.classList.contains('w-full')).toBe(true)
    expect(admin!.classList.contains('w-full')).toBe(true)
  })

  it('admin table wrapper scrolls at 375px', () => {
    render(<ChurchDetail />)
    const wrap = document.querySelector('.cd-admin-card .cd-admin-scroll')
    expect(wrap, 'admin scroll wrapper is missing').toBeTruthy()
    expect(wrap!.classList.contains('overflow-x-auto')).toBe(true)
    expect(wrap!.classList.contains('max-w-full')).toBe(true)
  })

  it('search, filter, and pagination use shared spacing', () => {
    render(<ChurchDetail />)
    const search = document.querySelector('.cd-admin-card .st-search')
    const pages = document.querySelector('.cd-admin-card .st-pages')
    expect(search, 'admin search block is missing').toBeTruthy()
    expect(pages, 'admin pagination block is missing').toBeTruthy()
    expect(search!.classList.contains('mb-4')).toBe(true)
    expect(pages!.classList.contains('mt-4') || pages!.classList.contains('pt-4')).toBe(true)
  })

  it('workspace header has no thick container border', () => {
    render(<ChurchDetail />)
    const hero = document.querySelector('.cd-hero')
    expect(hero, 'workspace header is missing').toBeTruthy()
    expect(hero!.classList.contains('border')).toBe(false)
    expect(hero!.classList.contains('border-2')).toBe(false)
  })

  it('keeps focus-visible outlines on controls only', () => {
    render(<ChurchDetail />)
    const focusables = Array.from(document.querySelectorAll('.cd-page button, .cd-page input, .cd-page select'))
    expect(focusables.length).toBeGreaterThan(0)
    const withRing = focusables.filter((el) => /focus-visible:/.test((el as HTMLElement).className))
    expect(withRing.length).toBeGreaterThan(0)
    const page = document.querySelector('.cd-page')!
    expect(page.classList.contains('outline-none')).toBe(false)
  })
})
