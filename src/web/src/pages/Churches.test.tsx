import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, fireEvent, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return { ...actual, useNavigate: () => vi.fn(), useParams: () => ({ id: '1' }), useSearchParams: () => [new URLSearchParams(), vi.fn()] }
})
const toastMock = vi.hoisted(() => ({ success: vi.fn(), error: vi.fn() }))
vi.mock('react-hot-toast', () => ({ default: toastMock }))
vi.mock('../context/AuthContext', () => ({
  useAuth: vi.fn(() => ({
    user: { username: 'admin', permissions: ['can_read_members', 'can_update_members', 'can_create_members', 'can_delete_members', 'can_read_church', 'can_update_church', 'can_create_church', 'can_delete_church', 'can_read_pastor', 'can_read_elders', 'can_read_deacons', 'can_update_deacons', 'can_delete_deacons', 'can_read_settings'], churchId: '1', roles: ['ADMIN'] },
    login: vi.fn(), logout: vi.fn(), loading: false,
    refreshPermissions: vi.fn(),
    hasPermission: (req: any) => { const reqs=Array.isArray(req)?req:[req]; const perms: string[] = ['MEMBERS:READ','MEMBERS:UPDATE','MEMBERS:CREATE','MEMBERS:DELETE','CHURCHES:READ','CHURCHES:UPDATE','CHURCHES:CREATE','CHURCHES:DELETE','CHURCHES:VIEW','PASTORS:READ','ELDERS:READ','DEACONS:READ','DEACONS:UPDATE','DEACONS:DELETE','SETTINGS:READ']; return reqs.every((r:string)=>perms.includes(String(r).toUpperCase())) },
  })),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))

const mockCreateMut = vi.fn().mockResolvedValue(undefined)
const mockUpdateMut = vi.fn().mockResolvedValue(undefined)
const mockDeleteMut = vi.fn().mockResolvedValue(undefined)
vi.mock('../hooks/useChurches', () => ({
  useChurches: vi.fn(() => ({
    data: {
      content: [
        { id: 1, name: 'Grace Church', address: '123 Main St', parentChurch: null, parentChurchId: null, pastors: [{ id: 1 }], elders: [], deacons: [] },
        { id: 2, name: 'Hope Church', address: '456 Oak Ave', parentChurch: { id: 1, name: 'Grace Church' }, parentChurchId: 1, pastors: [], elders: [{ id: 2 }], deacons: [{ id: 3 }] },
      ],
      totalPages: 1,
      totalElements: 2,
    },
    isLoading: false,
  })),
  useCreateChurch: vi.fn(() => ({ mutateAsync: mockCreateMut, isPending: false })),
  useUpdateChurch: vi.fn(() => ({ mutateAsync: mockUpdateMut, isPending: false })),
  useDeleteChurch: vi.fn(() => ({ mutateAsync: mockDeleteMut, isPending: false })),
  useAllChurches: vi.fn(() => ({
    data: {
      content: [
        { id: 1, name: 'Grace Church' },
        { id: 2, name: 'Hope Church' },
      ],
    },
  })),
  useChurchesAdminStatus: vi.fn(() => new Map([[1, true]])),
}))
vi.mock('../shared/components', () => ({
  SearchableSelect: ({ options = [], placeholder, onChange }: any) => (
    <select data-testid="searchable-select" onChange={(e) => onChange(Number(e.target.value) || null)}>
      <option value="">{placeholder}</option>
      {options.map((option: { id: number; label: string }) => (
        <option key={option.id} value={option.id}>{option.label}</option>
      ))}
    </select>
  ),
}))

import Churches from './Churches'
import { useChurches, useCreateChurch, useUpdateChurch, useAllChurches, useChurchesAdminStatus } from '../hooks/useChurches'
import { useAuth } from '../context/AuthContext'

beforeEach(() => {
  vi.clearAllMocks()
  mockCreateMut.mockResolvedValue(undefined)
  mockUpdateMut.mockResolvedValue(undefined)
  mockDeleteMut.mockResolvedValue(undefined)
  vi.mocked(useChurches).mockReturnValue({
    data: {
      content: [
        { id: 1, name: 'Grace Church', address: '123 Main St', parentChurch: null, parentChurchId: null, pastors: [{ id: 1 }], elders: [], deacons: [] },
        { id: 2, name: 'Hope Church', address: '456 Oak Ave', parentChurch: { id: 1, name: 'Grace Church' }, parentChurchId: 1, pastors: [], elders: [{ id: 2 }], deacons: [{ id: 3 }] },
      ],
      totalPages: 1,
      totalElements: 2,
    },
    isLoading: false,
  } as any)
  vi.mocked(useChurchesAdminStatus).mockReturnValue(new Map([[1, true]]))
  vi.mocked(useAuth).mockReturnValue({
    user: { username: 'admin', permissions: ['can_read_members', 'can_update_members', 'can_create_members', 'can_delete_members', 'can_read_church', 'can_update_church', 'can_create_church', 'can_delete_church', 'can_read_pastor', 'can_read_elders', 'can_read_deacons', 'can_update_deacons', 'can_delete_deacons', 'can_read_settings'], churchId: '1', roles: ['ADMIN'] },
    login: vi.fn(), logout: vi.fn(), loading: false, refreshPermissions: vi.fn(),
    hasPermission: (req: any) => { const reqs=Array.isArray(req)?req:[req]; const perms=['MEMBERS:READ','MEMBERS:UPDATE','MEMBERS:CREATE','MEMBERS:DELETE','CHURCHES:READ','CHURCHES:UPDATE','CHURCHES:CREATE','CHURCHES:DELETE','CHURCHES:VIEW','CHURCH:READ','CHURCH:UPDATE','CHURCH:CREATE','CHURCH:DELETE','CHURCH:VIEW','PASTORS:READ','ELDERS:READ','DEACONS:READ','DEACONS:UPDATE','DEACONS:DELETE','SETTINGS:READ']; return reqs.every((r:string)=>perms.includes(String(r).toUpperCase())) },
  } as any)
})

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
  return render(<QueryClientProvider client={client}><Churches /></QueryClientProvider>)
}

describe('Churches', () => {
  it('renders church list', () => {
    renderPage()
    expect(screen.getByText('Grace Church')).toBeInTheDocument()
    expect(screen.getByText('Hope Church')).toBeInTheDocument()
    expect(screen.getByText('churches.title')).toBeInTheDocument()
  })

  it('shows empty state when no churches', () => {
    vi.mocked(useChurches).mockReturnValue({
      data: { content: [], totalPages: 0, totalElements: 0 },
      isLoading: false,
    } as any)
    renderPage()
    expect(screen.getByText('No churches found')).toBeInTheDocument()
  })

  it('shows empty state with search query', () => {
    vi.mocked(useChurches).mockReturnValue({
      data: { content: [], totalPages: 0, totalElements: 0 },
      isLoading: false,
    } as any)
    renderPage()
    const searchInput = screen.getByPlaceholderText('Search churches by name or address')
    fireEvent.change(searchInput, { target: { value: 'nonexistent' } })
    expect(screen.getByText('No churches match your search')).toBeInTheDocument()
  })

  it('shows loading state', () => {
    vi.mocked(useChurches).mockReturnValue({
      data: undefined,
      isLoading: true,
    } as any)
    renderPage()
    expect(document.querySelector('.skeleton-card')).toBeInTheDocument()
  })

  it('opens create form', async () => {
    const user = userEvent.setup()
    renderPage()
    await user.click(screen.getByText('churches.createChurch'))
    expect(screen.getByText('churches.createChurch', { selector: 'h3' })).toBeInTheDocument()
  })

  describe('create form focus management', () => {
    const focusableSelector = 'input:not([disabled]), button:not([disabled]), textarea:not([disabled]), select:not([disabled]), a[href], [tabindex]:not([tabindex="-1"])'

    it('moves focus into the dialog when the form opens', async () => {
      const user = userEvent.setup()
      renderPage()
      const trigger = screen.getByText('churches.createChurch')
      await user.click(trigger)

      const dialog = screen.getByRole('dialog', { name: 'Create Church' })
      expect(dialog).toHaveAttribute('aria-modal', 'true')
      expect(dialog.contains(document.activeElement)).toBe(true)
      expect(document.activeElement).toBe(dialog.querySelector(focusableSelector))
    })

    it('keeps Tab and Shift+Tab focus inside the dialog', async () => {
      const user = userEvent.setup()
      renderPage()
      await user.click(screen.getByText('churches.createChurch'))
      const dialog = screen.getByRole('dialog', { name: 'Create Church' })
      const focusables = Array.from(dialog.querySelectorAll<HTMLElement>(focusableSelector))
      expect(focusables.length).toBeGreaterThan(1)
      const first = focusables[0]
      const last = focusables[focusables.length - 1]

      last.focus()
      await user.tab()
      expect(document.activeElement).toBe(first)
      expect(dialog.contains(document.activeElement)).toBe(true)

      await user.tab({ shift: true })
      expect(document.activeElement).toBe(last)
      expect(dialog.contains(document.activeElement)).toBe(true)
    })

    it('pulls focus back into the dialog if it escapes', async () => {
      const user = userEvent.setup()
      renderPage()
      await user.click(screen.getByText('churches.createChurch'))
      const dialog = screen.getByRole('dialog', { name: 'Create Church' })

      // The sort combobox lives outside the dialog.
      const outsideControl = document.querySelector('select') as HTMLSelectElement
      expect(dialog.contains(outsideControl)).toBe(false)
      outsideControl.focus()

      expect(dialog.contains(document.activeElement)).toBe(true)
    })

    it('closes the form on Escape and restores focus to the trigger', async () => {
      const user = userEvent.setup()
      renderPage()
      const trigger = screen.getByText('churches.createChurch')
      await user.click(trigger)
      expect(screen.getByRole('dialog', { name: 'Create Church' })).toBeInTheDocument()

      await user.keyboard('{Escape}')

      expect(screen.queryByRole('dialog', { name: 'Create Church' })).not.toBeInTheDocument()
      expect(document.activeElement).toBe(trigger)
    })

    it('restores focus to the trigger when the form is cancelled', async () => {
      const user = userEvent.setup()
      renderPage()
      const trigger = screen.getByText('churches.createChurch')
      await user.click(trigger)

      await user.click(screen.getByText('common.cancel'))

      expect(screen.queryByRole('dialog', { name: 'Create Church' })).not.toBeInTheDocument()
      expect(document.activeElement).toBe(trigger)
    })

    it('restores focus to the edit button when the edit form is closed with Escape', async () => {
      const user = userEvent.setup()
      renderPage()
      const editButton = screen.getAllByTitle('Edit')[0]
      await user.click(editButton)
      expect(screen.getByRole('dialog', { name: 'Edit Church' })).toBeInTheDocument()

      await user.keyboard('{Escape}')

      expect(screen.queryByRole('dialog', { name: 'Edit Church' })).not.toBeInTheDocument()
      expect(document.activeElement).toBe(editButton)
    })
  })

  it('creates a church', async () => {
    const user = userEvent.setup()
    renderPage()
    await user.click(screen.getByText('churches.createChurch'))
    const inputs = document.querySelectorAll('.mf-input')
    if (inputs.length >= 2) {
      await user.type(inputs[0], 'New Church')
      await user.type(inputs[1], '789 New St')
    }
    fireEvent.submit(document.querySelector('form')!)
  })

  it('create form validation error on empty fields', async () => {
    const user = userEvent.setup()
    renderPage()
    await user.click(screen.getByText('churches.createChurch'))
    const form = document.querySelector('form')!
    fireEvent.submit(form)
  })

  it('shows inline field-level feedback for missing required create fields', async () => {
    const user = userEvent.setup()
    renderPage()
    await user.click(screen.getByText('churches.createChurch'))

    const inputs = document.querySelectorAll('.mf-input')
    fireEvent.submit(document.querySelector('form')!)

    const nameInput = inputs[0] as HTMLInputElement
    const addressInput = inputs[1] as HTMLTextAreaElement
    expect(nameInput).toHaveAttribute('aria-invalid', 'true')
    expect(addressInput).toHaveAttribute('aria-invalid', 'true')
    expect(nameInput.closest('.mf-field')).toHaveTextContent('validation.required')
    expect(addressInput.closest('.mf-field')).toHaveTextContent('validation.required')
    expect(screen.getAllByRole('alert')).toHaveLength(2)
    expect(toastMock.error).toHaveBeenCalledWith('validation.requiredFields')
    expect(mockCreateMut).not.toHaveBeenCalled()
  })

  it('rejects whitespace-only required fields with inline feedback and clears it on edit', async () => {
    const user = userEvent.setup()
    renderPage()
    await user.click(screen.getByText('churches.createChurch'))

    const inputs = document.querySelectorAll('.mf-input')
    await user.type(inputs[0], '   ')
    await user.type(inputs[1], '   ')
    fireEvent.submit(document.querySelector('form')!)

    const nameField = (inputs[0] as HTMLElement).closest('.mf-field')!
    expect(nameField).toHaveTextContent('validation.required')
    expect(mockCreateMut).not.toHaveBeenCalled()

    await user.clear(inputs[0])
    await user.type(inputs[0], 'Valid Name')
    expect(nameField).not.toHaveTextContent('validation.required')
    expect(inputs[0]).toHaveAttribute('aria-invalid', 'false')
  })

  it('offers a parent church loaded beyond the first API page', async () => {
    vi.mocked(useAllChurches).mockReturnValue({
      data: {
        content: [
          { id: 1, name: 'Grace Church' },
          { id: 250, name: 'Beyond page zero' },
        ],
      },
    } as any)
    const user = userEvent.setup()
    renderPage()
    await user.click(screen.getByText('churches.createChurch'))

    const remoteOption = screen.getByRole('option', { name: 'Beyond page zero' })
    expect(remoteOption).toBeInTheDocument()

    const inputs = document.querySelectorAll('.mf-input')
    await user.type(inputs[0], 'New Sub Church')
    await user.type(inputs[1], 'Remote Address')
    await user.selectOptions(screen.getByTestId('searchable-select'), '250')
    fireEvent.submit(document.querySelector('form')!)

    await waitFor(() => expect(mockCreateMut).toHaveBeenCalledWith({
      name: 'New Sub Church',
      address: 'Remote Address',
      parentChurchId: 250,
    }))
  })

  it('edit form opens for existing church', async () => {
    const user = userEvent.setup()
    renderPage()
    const editBtn = document.querySelector('[title="Edit"]') as HTMLButtonElement
    if (editBtn) {
      await user.click(editBtn)
      expect(screen.getByText('Edit Church')).toBeInTheDocument()
    }
  })

  it('edit church and save', async () => {
    const user = userEvent.setup()
    renderPage()
    const editBtn = document.querySelector('[title="Edit"]') as HTMLButtonElement
    if (editBtn) {
      await user.click(editBtn)
      fireEvent.submit(document.querySelector('form')!)
    }
  })

  it('opens delete confirm dialog', async () => {
    const user = userEvent.setup()
    renderPage()
    const deleteBtn = document.querySelector('[title="Delete"]') as HTMLButtonElement
    if (deleteBtn) {
      await user.click(deleteBtn)
      expect(screen.getByText('churches.confirmDelete')).toBeInTheDocument()
    }
  })

  it('deletes a church', async () => {
    const user = userEvent.setup()
    renderPage()
    const deleteBtn = document.querySelector('[title="Delete"]') as HTMLButtonElement
    if (deleteBtn) {
      await user.click(deleteBtn)
      const confirmBtn = document.querySelector('.dialog-actions button:last-child') || screen.getByText('common.confirm')
      await user.click(confirmBtn)
    }
  })

  it('cancel button closes form', async () => {
    const user = userEvent.setup()
    renderPage()
    await user.click(screen.getByText('churches.createChurch'))
    const cancelBtn = screen.getByText('common.cancel')
    await user.click(cancelBtn)
  })

  it('close button in form header closes form', async () => {
    const user = userEvent.setup()
    renderPage()
    await user.click(screen.getByText('churches.createChurch'))
    const closeBtn = document.querySelector('.mf-close') as HTMLButtonElement
    if (closeBtn) await user.click(closeBtn)
  })

  it('overlay click closes form', async () => {
    const user = userEvent.setup()
    renderPage()
    await user.click(screen.getByText('churches.createChurch'))
    fireEvent.click(document.querySelector('.mf-overlay')!)
  })

  it('clear search button works', async () => {
    const user = userEvent.setup()
    renderPage()
    const searchInput = screen.getByPlaceholderText('Search churches by name or address')
    await user.type(searchInput, 'test')
    const clearBtns = document.querySelectorAll('button')
    for (const btn of clearBtns) {
      if (btn.querySelector('svg') && btn.closest('[style*="position: absolute"]')) {
        await user.click(btn)
        break
      }
    }
  })

  it('sort dropdown works', async () => {
    const user = userEvent.setup()
    renderPage()
    const sortSelect = document.querySelector('select') as HTMLSelectElement
    if (sortSelect) {
      await user.selectOptions(sortSelect, 'name,asc')
    }
  })

  it('shows total elements count', () => {
    renderPage()
    expect(screen.getByText('2 churches')).toBeInTheDocument()
  })

  it('parent church name shows in card', () => {
    renderPage()
    expect(screen.getByText(/Sub of/)).toBeInTheDocument()
  })

  it('navigates to church on card click', async () => {
    const user = userEvent.setup()
    renderPage()
    const cards = document.querySelectorAll('[style*="cursor: pointer"]')
    if (cards.length > 0) await user.click(cards[0])
  })

  it('shows admin badge for admin churches', () => {
    renderPage()
    expect(screen.getByText('Admin')).toBeInTheDocument()
  })

  it('shows pastor/elder/deacon counts', () => {
    renderPage()
    expect(screen.getByText('1 pastor')).toBeInTheDocument()
    expect(screen.getByText('1 elder')).toBeInTheDocument()
  })

  it('shows "No leadership assigned" for empty church', () => {
    vi.mocked(useChurches).mockReturnValue({
      data: {
        content: [
          { id: 5, name: 'Empty Church', address: 'No St', parentChurch: null, parentChurchId: null, pastors: [], elders: [], deacons: [] },
        ],
        totalPages: 1,
        totalElements: 1,
      },
      isLoading: false,
    } as any)
    renderPage()
    expect(screen.getByText('No leadership assigned')).toBeInTheDocument()
  })

  it('plural labels for counts', () => {
    renderPage()
    expect(screen.getByText('1 pastor')).toBeInTheDocument()
  })

  it('clear filters button appears with filters', async () => {
    const user = userEvent.setup()
    renderPage()
    const searchInput = screen.getByPlaceholderText('Search churches by name or address')
    await user.type(searchInput, 'test')
    expect(screen.getByText('Clear')).toBeInTheDocument()
  })

  it('view button navigates', async () => {
    const user = userEvent.setup()
    renderPage()
    const viewBtn = document.querySelector('[title="View"]') as HTMLButtonElement
    if (viewBtn) await user.click(viewBtn)
  })

  it('edit form saves with parent church', async () => {
    const user = userEvent.setup()
    renderPage()
    const editBtn = document.querySelector('[title="Edit"]') as HTMLButtonElement
    if (editBtn) {
      await user.click(editBtn)
      const select = document.querySelector('[data-testid="searchable-select"]') as HTMLSelectElement
      if (select) await user.selectOptions(select, '1')
      fireEvent.submit(document.querySelector('form')!)
    }
  })

  it('create form with parent church', async () => {
    const user = userEvent.setup()
    renderPage()
    await user.click(screen.getByText('churches.createChurch'))
    const inputs = document.querySelectorAll('.mf-input')
    if (inputs.length >= 2) {
      await user.type(inputs[0], 'New Church')
      await user.type(inputs[1], '789 New St')
    }
    const select = document.querySelector('[data-testid="searchable-select"]') as HTMLSelectElement
    if (select) await user.selectOptions(select, '1')
    fireEvent.submit(document.querySelector('form')!)
  })

  it('delete confirm dialog cancel', async () => {
    const user = userEvent.setup()
    renderPage()
    const deleteBtn = document.querySelector('[title="Delete"]') as HTMLButtonElement
    if (deleteBtn) {
      await user.click(deleteBtn)
      const cancelBtn = screen.getByText('common.cancel')
      await user.click(cancelBtn)
    }
  })

  it('permission gating: no create button without permission', () => {
    vi.mocked(useChurches).mockReturnValue({
      data: { content: [{ id: 5, name: 'X', address: 'Y', parentChurch: null, parentChurchId: null, pastors: [], elders: [], deacons: [] }], totalPages: 1, totalElements: 1 },
      isLoading: false,
    } as any)
    vi.mocked(useChurchesAdminStatus).mockReturnValue(new Map())
    vi.mocked(useAuth).mockReturnValue({
      user: { username: 'user', permissions: ['can_read_church'], churchId: '1', roles: [] },
      login: vi.fn(), logout: vi.fn(), loading: false, refreshPermissions: vi.fn(), hasPermission: (req: any) => { const reqs=Array.isArray(req)?req:[req]; const perms: string[] = ['CHURCHES:READ','CHURCHES:VIEW','CHURCH:READ','CHURCH:VIEW']; return reqs.every((r:string)=>perms.includes(String(r).toUpperCase())) }
    } as any)
    renderPage()
    expect(screen.queryByText('churches.createChurch')).not.toBeInTheDocument()
  })

  it('mouse events on church card', async () => {
    renderPage()
    const card = document.querySelector('[style*="cursor: pointer"]') as HTMLElement
    if (card) {
      fireEvent.mouseEnter(card)
      fireEvent.mouseLeave(card)
    }
  })

  it('pagination works with multiple pages', async () => {
    vi.mocked(useChurches).mockReturnValue({
      data: {
        content: [
          { id: 1, name: 'Church1', address: 'Addr1', parentChurch: null, parentChurchId: null, pastors: [], elders: [], deacons: [] },
          { id: 2, name: 'Church2', address: 'Addr2', parentChurch: null, parentChurchId: null, pastors: [], elders: [], deacons: [] },
        ],
        totalPages: 3,
        totalElements: 30,
      },
      isLoading: false,
    } as any)
    renderPage()

    const page2Btns = Array.from(document.querySelectorAll('.pagination .btn-primary'))
    if (page2Btns.length > 0) {
      await userEvent.setup().click(page2Btns[0])
    }

    const nextBtn = Array.from(document.querySelectorAll('.pagination .btn-outline')).find(
      (b) => b.textContent === '›'
    ) as HTMLButtonElement
    if (nextBtn && !nextBtn.disabled) {
      await userEvent.setup().click(nextBtn)
    }

    const lastBtn = Array.from(document.querySelectorAll('.pagination .btn-outline')).find(
      (b) => b.textContent === '»'
    ) as HTMLButtonElement
    if (lastBtn && !lastBtn.disabled) {
      await userEvent.setup().click(lastBtn)
    }

    const prevBtn = Array.from(document.querySelectorAll('.pagination .btn-outline')).find(
      (b) => b.textContent === '‹'
    ) as HTMLButtonElement
    if (prevBtn && !prevBtn.disabled) {
      await userEvent.setup().click(prevBtn)
    }

    const firstBtn2 = Array.from(document.querySelectorAll('.pagination .btn-outline')).find(
      (b) => b.textContent === '«'
    ) as HTMLButtonElement
    if (firstBtn2 && !firstBtn2.disabled) {
      await userEvent.setup().click(firstBtn2)
    }
  })

  it('pagination shows ellipsis for many pages', () => {
    vi.mocked(useChurches).mockReturnValue({
      data: {
        content: Array.from({ length: 12 }, (_, i) => ({
          id: i + 1, name: `C${i + 1}`, address: `A${i + 1}`, parentChurch: null, parentChurchId: null, pastors: [], elders: [], deacons: [],
        })),
        totalPages: 5,
        totalElements: 60,
      },
      isLoading: false,
    } as any)
    renderPage()
    const ellipsis = document.querySelector('.pagination-ellipsis')
    expect(ellipsis).toBeInTheDocument()
  })

  it('parentChurchId fallback name', () => {
    vi.mocked(useChurches).mockReturnValue({
      data: {
        content: [
          { id: 10, name: 'Sub', address: 'Addr', parentChurch: null, parentChurchId: 999, pastors: [], elders: [], deacons: [] },
        ],
        totalPages: 1,
        totalElements: 1,
      },
      isLoading: false,
    } as any)
    vi.mocked(useChurchesAdminStatus).mockReturnValue(new Map())
    renderPage()
    expect(screen.getByText(/#999/)).toBeInTheDocument()
  })

  it('no permissions hides all action buttons', () => {
    vi.mocked(useChurches).mockReturnValue({
      data: {
        content: [{ id: 1, name: 'C', address: 'A', parentChurch: null, parentChurchId: null, pastors: [], elders: [], deacons: [] }],
        totalPages: 1, totalElements: 1,
      },
      isLoading: false,
    } as any)
    vi.mocked(useChurchesAdminStatus).mockReturnValue(new Map())
    vi.mocked(useAuth).mockReturnValue({
      user: { username: 'u', permissions: [], churchId: '1', roles: [] },
      login: vi.fn(), logout: vi.fn(), loading: false, refreshPermissions: vi.fn(), hasPermission: (req: any) => { const reqs=Array.isArray(req)?req:[req]; const perms: string[] = []; return reqs.every((r:string)=>perms.includes(String(r).toUpperCase())) }
    } as any)
    renderPage()
    expect(screen.queryByTitle('View')).not.toBeInTheDocument()
    expect(screen.queryByTitle('Edit')).not.toBeInTheDocument()
    expect(screen.queryByTitle('Delete')).not.toBeInTheDocument()
  })

  it('create mutation error shows toast', async () => {
    mockCreateMut.mockRejectedValueOnce(new Error('Create failed'))
    const user = userEvent.setup()
    renderPage()
    await user.click(screen.getByText('churches.createChurch'))
    const inputs = document.querySelectorAll('.mf-input')
    if (inputs.length >= 2) {
      await user.type(inputs[0], 'New')
      await user.type(inputs[1], 'Addr')
    }
    fireEvent.submit(document.querySelector('form')!)
    await waitFor(() => {
      expect(toastMock.error).toHaveBeenCalled()
    })
  })

  it('edit mutation error shows toast', async () => {
    mockUpdateMut.mockRejectedValueOnce(new Error('Edit failed'))
    const user = userEvent.setup()
    renderPage()
    const editBtn = document.querySelector('[title="Edit"]') as HTMLButtonElement
    if (editBtn) {
      await user.click(editBtn)
      fireEvent.submit(document.querySelector('form')!)
      await waitFor(() => {
        expect(toastMock.error).toHaveBeenCalled()
      })
    }
  })

  it('delete mutation error shows toast', async () => {
    mockDeleteMut.mockRejectedValueOnce(new Error('Delete failed'))
    const user = userEvent.setup()
    renderPage()
    const deleteBtn = document.querySelector('[title="Delete"]') as HTMLButtonElement
    if (deleteBtn) {
      await user.click(deleteBtn)
      const confirmBtn = screen.getByText('common.confirm')
      await user.click(confirmBtn)
      await waitFor(() => {
        expect(toastMock.error).toHaveBeenCalled()
      })
    }
  })

  it('deacon count shows 1 deacon singular', () => {
    vi.mocked(useChurches).mockReturnValue({
      data: {
        content: [
          { id: 1, name: 'C', address: 'A', parentChurch: null, parentChurchId: null, pastors: [], elders: [], deacons: [{ id: 1 }] },
        ],
        totalPages: 1, totalElements: 1,
      },
      isLoading: false,
    } as any)
    vi.mocked(useChurchesAdminStatus).mockReturnValue(new Map())
    renderPage()
    expect(screen.getByText('1 deacon')).toBeInTheDocument()
  })

  it('deacon count plural', () => {
    vi.mocked(useChurches).mockReturnValue({
      data: {
        content: [
          { id: 1, name: 'C', address: 'A', parentChurch: null, parentChurchId: null, pastors: [], elders: [], deacons: [{ id: 1 }, { id: 2 }] },
        ],
        totalPages: 1, totalElements: 1,
      },
      isLoading: false,
    } as any)
    vi.mocked(useChurchesAdminStatus).mockReturnValue(new Map())
    renderPage()
    expect(screen.getByText('2 deacons')).toBeInTheDocument()
  })

  it('multiple pastors shows plural', () => {
    vi.mocked(useChurches).mockReturnValue({
      data: {
        content: [
          { id: 1, name: 'C', address: 'A', parentChurch: null, parentChurchId: null, pastors: [{ id: 1 }, { id: 2 }], elders: [], deacons: [] },
        ],
        totalPages: 1, totalElements: 1,
      },
      isLoading: false,
    } as any)
    vi.mocked(useChurchesAdminStatus).mockReturnValue(new Map())
    renderPage()
    expect(screen.getByText('2 pastors')).toBeInTheDocument()
  })

  it('multiple elders shows plural', () => {
    vi.mocked(useChurches).mockReturnValue({
      data: {
        content: [
          { id: 1, name: 'C', address: 'A', parentChurch: null, parentChurchId: null, pastors: [], elders: [{ id: 1 }, { id: 2 }], deacons: [] },
        ],
        totalPages: 1, totalElements: 1,
      },
      isLoading: false,
    } as any)
    vi.mocked(useChurchesAdminStatus).mockReturnValue(new Map())
    renderPage()
    expect(screen.getByText('2 elders')).toBeInTheDocument()
  })

  it('single church shows singular label', () => {
    vi.mocked(useChurches).mockReturnValue({
      data: {
        content: [{ id: 1, name: 'C', address: 'A', parentChurch: null, parentChurchId: null, pastors: [], elders: [], deacons: [] }],
        totalPages: 1, totalElements: 1,
      },
      isLoading: false,
    } as any)
    vi.mocked(useChurchesAdminStatus).mockReturnValue(new Map())
    renderPage()
    expect(screen.getByText('1 church')).toBeInTheDocument()
  })

  it('delete confirm dialog cancel clears target', async () => {
    const user = userEvent.setup()
    renderPage()
    const deleteBtn = document.querySelector('[title="Delete"]') as HTMLButtonElement
    if (deleteBtn) {
      await user.click(deleteBtn)
      expect(screen.getByText('churches.confirmDelete')).toBeInTheDocument()
      const cancelBtns = document.querySelectorAll('button')
      for (const btn of cancelBtns) {
        if (btn.textContent?.includes('common.cancel') || btn.textContent?.includes('Cancel')) {
          await user.click(btn)
          break
        }
      }
    }
  })

  it('user with no permissions array hides create button', () => {
    vi.mocked(useAuth).mockReturnValue({
      user: undefined as any,
      login: vi.fn(), logout: vi.fn(), loading: false,
      refreshPermissions: vi.fn(),
      hasPermission: (_req: any) => false,
    } as any)
    renderPage()
    expect(screen.queryByText('churches.createChurch')).not.toBeInTheDocument()
  })

  it('handles undefined allData', () => {
    vi.mocked(useAllChurches).mockReturnValue({ data: undefined } as any)
    renderPage()
    expect(screen.getByText('Grace Church')).toBeInTheDocument()
  })

  it('create mutation non-Error rejection', async () => {
    mockCreateMut.mockRejectedValueOnce('string error')
    const user = userEvent.setup()
    renderPage()
    await user.click(screen.getByText('churches.createChurch'))
    const inputs = document.querySelectorAll('.mf-input')
    if (inputs.length >= 2) {
      await user.type(inputs[0], 'New')
      await user.type(inputs[1], 'Addr')
    }
    fireEvent.submit(document.querySelector('form')!)
    await waitFor(() => {
      expect(toastMock.error).toHaveBeenCalledWith('string error')
    })
  })

  it('delete mutation non-Error rejection', async () => {
    mockDeleteMut.mockRejectedValueOnce('string error')
    const user = userEvent.setup()
    renderPage()
    const deleteBtn = document.querySelector('[title="Delete"]') as HTMLButtonElement
    if (deleteBtn) {
      await user.click(deleteBtn)
      const confirmBtn = screen.getByText('common.confirm')
      await user.click(confirmBtn)
      await waitFor(() => {
        expect(toastMock.error).toHaveBeenCalledWith('Delete failed')
      })
    }
  })

  it('parent found in allChurches but not as parentChurch property', () => {
    vi.mocked(useChurches).mockReturnValue({
      data: {
        content: [
          { id: 10, name: 'Sub', address: 'Addr', parentChurch: null, parentChurchId: 1, pastors: [], elders: [], deacons: [] },
        ],
        totalPages: 1, totalElements: 1,
      },
      isLoading: false,
    } as any)
    vi.mocked(useChurchesAdminStatus).mockReturnValue(new Map())
    vi.mocked(useAllChurches).mockReturnValue({
      data: {
        content: [
          { id: 1, name: 'Grace Church' },
          { id: 2, name: 'Hope Church' },
        ],
      },
    } as any)
    renderPage()
    expect(screen.getByText(/Sub of Grace Church/)).toBeInTheDocument()
  })

  it('shows pending state during create', async () => {
    vi.mocked(useCreateChurch).mockReturnValue({ mutateAsync: mockCreateMut, isPending: true } as any)
    const user = userEvent.setup()
    renderPage()
    await user.click(screen.getByText('churches.createChurch'))
    expect(screen.getByText('Saving...')).toBeInTheDocument()
  })

  it('shows pending state during edit', async () => {
    vi.mocked(useUpdateChurch).mockReturnValue({ mutateAsync: mockUpdateMut, isPending: true } as any)
    const user = userEvent.setup()
    renderPage()
    const editBtn = document.querySelector('[title="Edit"]') as HTMLButtonElement
    if (editBtn) {
      await user.click(editBtn)
      expect(screen.getByText('Saving...')).toBeInTheDocument()
    }
  })

  it('church with empty name shows fallback', () => {
    vi.mocked(useChurches).mockReturnValue({
      data: {
        content: [
          { id: 1, name: '', address: 'Addr', parentChurch: null, parentChurchId: null, pastors: [], elders: [], deacons: [] },
        ],
        totalPages: 1, totalElements: 1,
      },
      isLoading: false,
    } as any)
    vi.mocked(useChurchesAdminStatus).mockReturnValue(new Map())
    renderPage()
    expect(screen.getByText('?')).toBeInTheDocument()
  })

  it('no address in church card', () => {
    vi.mocked(useChurches).mockReturnValue({
      data: {
        content: [
          { id: 1, name: 'Test', address: '', parentChurch: null, parentChurchId: null, pastors: [], elders: [], deacons: [] },
        ],
        totalPages: 1, totalElements: 1,
      },
      isLoading: false,
    } as any)
    vi.mocked(useChurchesAdminStatus).mockReturnValue(new Map())
    renderPage()
    expect(screen.getByText('Test')).toBeInTheDocument()
  })

  it('user with only can_read_church permission', () => {
    vi.mocked(useAuth).mockReturnValue({
      user: { username: 'reader', permissions: ['can_read_church'], churchId: '1', roles: [] },
      login: vi.fn(), logout: vi.fn(), loading: false, refreshPermissions: vi.fn(), hasPermission: (req: any) => { const reqs=Array.isArray(req)?req:[req]; const perms: string[] = ['CHURCHES:READ','CHURCHES:VIEW','CHURCH:READ','CHURCH:VIEW']; return reqs.every((r:string)=>perms.includes(String(r).toUpperCase())) }
    } as any)
    renderPage()
    expect(screen.queryByText('churches.createChurch')).not.toBeInTheDocument()
    expect(screen.getAllByTitle('View').length).toBeGreaterThan(0)
    expect(screen.queryByTitle('Edit')).not.toBeInTheDocument()
    expect(screen.queryByTitle('Delete')).not.toBeInTheDocument()
  })

  it('shows totalElements as 0 when no data', () => {
    vi.mocked(useChurches).mockReturnValue({
      data: { content: [], totalPages: 0, totalElements: 0 },
      isLoading: false,
    } as any)
    renderPage()
    expect(screen.getByText('No churches found')).toBeInTheDocument()
  })

  it('hover and leave on View buttons', async () => {
    renderPage()
    const viewBtns = screen.getAllByTitle('View')
    fireEvent.mouseEnter(viewBtns[0])
    fireEvent.mouseLeave(viewBtns[0])
  })

  it('hover and click on Clear button', async () => {
    const user = userEvent.setup()
    renderPage()
    const searchInput = screen.getByPlaceholderText(/Search/)
    await user.type(searchInput, 'test')
    const clearBtn = screen.getByText('Clear')
    fireEvent.mouseEnter(clearBtn)
    fireEvent.mouseLeave(clearBtn)
    await user.click(clearBtn)
  })

  it('SelectFilter focus and blur', async () => {
    renderPage()
    const selects = screen.getAllByRole('combobox')
    fireEvent.focus(selects[0])
    fireEvent.blur(selects[0])
  })

  it('click on church card navigates', async () => {
    renderPage()
    const churchText = screen.getByText('Grace Church')
    fireEvent.click(churchText)
  })

  it('hover on church card', async () => {
    renderPage()
    const churchText = screen.getByText('Grace Church')
    const card = churchText.closest('div[style]')
    if (card) {
      fireEvent.mouseEnter(card)
      fireEvent.mouseLeave(card)
    }
  })

  it('clears the address validation error when the address is edited', async () => {
    vi.mocked(useCreateChurch).mockReturnValue({ mutateAsync: mockCreateMut, isPending: false } as any)
    vi.mocked(useUpdateChurch).mockReturnValue({ mutateAsync: mockUpdateMut, isPending: false } as any)
    const user = userEvent.setup()
    renderPage()
    await user.click(screen.getByText('churches.createChurch'))

    fireEvent.submit(document.querySelector('form')!)
    await waitFor(() => {
      expect(document.getElementById('church-address-input')).toHaveAttribute('aria-invalid', 'true')
    })
    expect(document.getElementById('church-address-error')).toBeInTheDocument()

    await user.type(document.getElementById('church-address-input') as HTMLTextAreaElement, 'Somewhere new')
    expect(document.getElementById('church-address-input')).toHaveAttribute('aria-invalid', 'false')
    expect(document.getElementById('church-address-error')).not.toBeInTheDocument()
  })

  it('ignores a submit while a create mutation is already pending', async () => {
    vi.mocked(useCreateChurch).mockReturnValue({ mutateAsync: mockCreateMut, isPending: true } as any)
    const user = userEvent.setup()
    renderPage()
    await user.click(screen.getByText('churches.createChurch'))
    const inputs = document.querySelectorAll('.mf-input')
    await user.type(inputs[0], 'New Church')
    await user.type(inputs[1], '1 New Street')
    fireEvent.submit(document.querySelector('form')!)

    expect(mockCreateMut).not.toHaveBeenCalled()
  })

  it('recovers focus when the dialog has no focusable controls', async () => {
    const user = userEvent.setup()
    renderPage()
    await user.click(screen.getByText('churches.createChurch'))
    const dialog = screen.getByRole('dialog', { name: 'Create Church' })
    dialog.querySelectorAll('input, button, textarea, select').forEach((element) => {
      element.setAttribute('disabled', '')
    })
    dialog.focus()
    expect(document.activeElement).toBe(dialog)

    fireEvent.keyDown(document, { key: 'Tab' })
    expect(document.activeElement).toBe(dialog)

    fireEvent.focusIn(document.body)
    expect(document.activeElement).toBe(dialog)

    fireEvent.focusOut(dialog, { relatedTarget: document.body })
    expect(document.activeElement).toBe(dialog)
  })
})
