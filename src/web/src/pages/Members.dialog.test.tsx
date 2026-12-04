import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { render, screen, waitFor, fireEvent, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({
    t: (key: string, opts?: Record<string, unknown>) =>
      opts && Object.keys(opts).length
        ? `${key}:${Object.entries(opts).map(([k, v]) => `${k}=${String(v)}`).join(',')}`
        : key,
    i18n: { language: 'en', changeLanguage: vi.fn() },
  }),
  Trans: ({ children }: any) => children,
}))

const mockNavigate = vi.fn()
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return {
    ...actual,
    useNavigate: () => mockNavigate,
    useParams: () => ({ id: '1' }),
    useSearchParams: () => [new URLSearchParams(), vi.fn()],
  }
})

vi.mock('react-hot-toast', () => ({
  default: { success: vi.fn(), error: vi.fn(), dismiss: vi.fn() },
}))

const mockAuth = {
  user: { username: 'admin', churchId: '1', roles: ['ADMIN'] },
  login: vi.fn(),
  logout: vi.fn(),
  loading: false,
  refreshPermissions: vi.fn(),
  hasPermission: (req: any) => {
    const reqs = Array.isArray(req) ? req : [req]
    const perms = [
      'MEMBERS:READ', 'MEMBERS:UPDATE', 'MEMBERS:CREATE', 'MEMBERS:DELETE',
      'CHURCHES:READ', 'CHURCHES:UPDATE', 'CHURCH:READ', 'CHURCH:UPDATE',
      'SETTINGS:READ',
    ]
    return reqs.every((r: string) => perms.includes(String(r).toUpperCase()))
  },
}
vi.mock('../context/AuthContext', () => ({
  useAuth: () => mockAuth,
  AuthProvider: ({ children }: any) => <>{children}</>,
}))

const membersData = [
  {
    id: 1, firstName: 'John', lastName: 'Doe', middleName: 'M',
    emailAddress: 'john@test.com', tel: '1234567', gender: 'Male',
    address: '123 St', baptised: true, admin: false,
    church: { id: 1, name: 'Test Church' },
    baptismRecord: { serialNumber: 101 },
  },
]

vi.mock('../hooks/usePeople', () => ({
  usePeopleList: vi.fn(() => ({
    data: { content: membersData, totalPages: 1, totalElements: 1 },
    isLoading: false,
    refetch: vi.fn().mockResolvedValue(undefined),
  })),
  useCreatePerson: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useUpdatePerson: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useDeletePerson: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useMakeChurchAdmin: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useRetryMemberCredential: () => ({ mutateAsync: vi.fn(), isPending: false }),
}))

vi.mock('../hooks/useChurches', () => ({
  useChurches: () => ({ data: { totalElements: 1 } }),
  useChurchSearch: vi.fn(() => ({
    churches: [{ id: 1, name: 'A very long authorized church name for wrapping checks', address: '1 Test Way' }],
    totalElements: 1,
    isLoading: false,
    isError: false,
    error: null,
    hasNextPage: false,
    isFetchingNextPage: false,
    fetchNextPage: vi.fn(),
    refetch: vi.fn(),
  })),
  useChurch: vi.fn(() => ({ data: null, isLoading: false })),
  useAllChurches: vi.fn(() => ({
    data: { content: [{ id: 1, name: 'Test Church' }] },
  })),
}))

vi.mock('../services/api', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../services/api')>()
  return {
    ...actual,
    peopleApi: { ...actual.peopleApi, list: vi.fn() },
  }
})

import Members from './Members'

const appCss = readFileSync(resolve(process.cwd(), 'src/App.css'), 'utf8')

const FOCUSABLE =
  'button:not([disabled]), a[href], input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])'

function addButton() {
  return screen.getByRole('button', { name: /members\.addMember/ })
}

async function openDialog(user: ReturnType<typeof userEvent.setup>) {
  await user.click(addButton())
  return screen.getByRole('dialog')
}

function formEl() {
  return document.querySelector('.mf-dialog form') as HTMLFormElement
}

let scrollSpy: ReturnType<typeof vi.fn>
let originalScrollIntoView: typeof HTMLElement.prototype.scrollIntoView | undefined

beforeEach(() => {
  vi.clearAllMocks()
  originalScrollIntoView = HTMLElement.prototype.scrollIntoView
  scrollSpy = vi.fn()
  HTMLElement.prototype.scrollIntoView = scrollSpy as unknown as typeof HTMLElement.prototype.scrollIntoView
  document.body.style.overflow = ''
})

afterEach(() => {
  if (originalScrollIntoView) {
    HTMLElement.prototype.scrollIntoView = originalScrollIntoView
  } else {
    // jsdom does not implement scrollIntoView; leave the prototype clean for other suites.
    delete (HTMLElement.prototype as Partial<HTMLElement>).scrollIntoView
  }
  document.body.style.overflow = ''
})

describe('Members add-member dialog shell', () => {
  it('renders a labelled modal with one scrolling body between a static header and footer', async () => {
    const user = userEvent.setup()
    render(<Members />)
    const dialog = await openDialog(user)

    expect(dialog).toHaveAttribute('role', 'dialog')
    expect(dialog).toHaveAttribute('aria-modal', 'true')
    const labelledBy = dialog.getAttribute('aria-labelledby')
    expect(labelledBy).toBeTruthy()
    expect(document.getElementById(labelledBy!)).toHaveTextContent('members.addMember')

    const header = dialog.querySelector('.mf-header')
    const body = dialog.querySelector('.mf-body')
    const footer = dialog.querySelector('.mf-footer')
    expect(header).toBeInTheDocument()
    expect(body).toBeInTheDocument()
    expect(footer).toBeInTheDocument()

    // Exactly one scroll region owns the form content.
    expect(dialog.querySelectorAll('.mf-body')).toHaveLength(1)
    expect(body).toContainElement(document.getElementById('member-first-name'))
    expect(body).not.toContainElement(footer as HTMLElement)
    expect(header).not.toContainElement(document.getElementById('member-first-name'))

    expect(within(footer as HTMLElement).getByRole('button', { name: /common\.cancel/ })).toBeVisible()
    expect(within(footer as HTMLElement).getByRole('button', { name: /common\.save/ })).toBeVisible()
  })

  it('bounds the dialog and keeps header/footer visible through CSS at 375/768/1920', () => {
    expect(appCss).toMatch(/\.mf-dialog\s*\{[^}]*max-height:\s*90vh/s)
    expect(appCss).toMatch(/\.mf-dialog\s*\{[^}]*display:\s*flex/s)
    expect(appCss).toMatch(/\.mf-dialog\s*\{[^}]*flex-direction:\s*column/s)
    expect(appCss).toMatch(/\.mf-dialog\s*\{[^}]*overflow:\s*hidden/s)
    expect(appCss).toMatch(/\.mf-body\s*\{[^}]*overflow-y:\s*auto/s)
    expect(appCss).toMatch(/\.mf-body\s*\{[^}]*min-height:\s*0/s)
    expect(appCss).toMatch(/\.mf-body\s*\{[^}]*flex:\s*1/s)
    expect(appCss).toMatch(/\.mf-header\s*\{[^}]*position:\s*sticky/s)
    expect(appCss).toMatch(/\.mf-footer\s*\{[^}]*position:\s*sticky/s)
    // Long identity strings and messages must wrap instead of forcing a horizontal scrollbar.
    expect(appCss).toMatch(/\.mf-header-title[^{]*\{[^}]*overflow-wrap:\s*anywhere/s)
    expect(appCss).toMatch(/\.mf-footer\s*\{[^}]*flex-wrap:\s*wrap/s)

    const smallScreen = appCss.match(/@media \(max-width: 767px\) \{([\s\S]*?)\n\}/)?.[1] ?? ''
    expect(smallScreen).toMatch(/\.mf-dialog\s*\{[^}]*max-height:\s*calc\(100vh - 2rem\)/s)
    expect(smallScreen).toMatch(/\.mf-grid\s*\{[^}]*grid-template-columns:\s*1fr/s)
  })

  it('suppresses non-essential dialog motion when the user prefers reduced motion', () => {
    const reduced = appCss.match(/@media \(prefers-reduced-motion: reduce\) \{([\s\S]*?)\n\}/)?.[1] ?? ''
    expect(reduced).toContain('.mf-overlay')
    expect(reduced).toContain('.mf-dialog')
    expect(reduced).toContain('animation: none !important')
    expect(reduced).toContain('transition: none !important')
    // The backdrop blur is what collapses WebKit to ~1 fps in CI; keep it off in
    // reduced-motion mode so the deterministic E2E gate measures the app.
    expect(reduced).toContain('backdrop-filter: none !important')
  })

  it('locks body scrolling while open and restores the prior value on close or unmount', async () => {
    const user = userEvent.setup()
    document.body.style.overflow = 'scroll'
    const { unmount } = render(<Members />)
    await openDialog(user)
    expect(document.body.style.overflow).toBe('hidden')

    await user.click(screen.getByRole('button', { name: /common\.cancel/ }))
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(document.body.style.overflow).toBe('scroll')

    await openDialog(user)
    expect(document.body.style.overflow).toBe('hidden')
    unmount()
    expect(document.body.style.overflow).toBe('scroll')
  })
})

describe('Members add-member dialog focus management', () => {
  it('focuses the first field on open and returns focus to the invoking button on close', async () => {
    const user = userEvent.setup()
    render(<Members />)
    const trigger = addButton()
    await user.click(trigger)

    await waitFor(() => expect(document.activeElement).toBe(document.getElementById('member-first-name')))

    await user.click(screen.getByRole('button', { name: /common\.cancel/ }))
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(document.activeElement).toBe(trigger)
  })

  it('cycles Tab and Shift+Tab within the dialog and pulls escaped focus back inside', async () => {
    const user = userEvent.setup()
    render(<Members />)
    const dialog = await openDialog(user)
    const focusables = Array.from(dialog.querySelectorAll<HTMLElement>(FOCUSABLE))
    const first = focusables[0]
    const last = focusables[focusables.length - 1]

    first.focus()
    fireEvent.keyDown(document, { key: 'Tab', shiftKey: true })
    expect(document.activeElement).toBe(last)

    last.focus()
    fireEvent.keyDown(document, { key: 'Tab' })
    expect(document.activeElement).toBe(first)

    // WebKit-style focus escape must be contained.
    addButton().focus()
    await waitFor(() => expect(dialog.contains(document.activeElement)).toBe(true))
  })

  it('scrolls focused fields into view with block nearest after validation growth', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await openDialog(user)

    const firstName = document.getElementById('member-first-name') as HTMLInputElement
    firstName.focus()
    expect(scrollSpy).toHaveBeenCalledWith({ block: 'nearest' })

    scrollSpy.mockClear()
    fireEvent.submit(formEl())
    await waitFor(() => expect(screen.getByText('members.outcome.validationSummary')).toBeInTheDocument())
    expect(scrollSpy).toHaveBeenCalledWith({ block: 'nearest' })
  })
})

describe('Members add-member dialog unsaved-change protection', () => {
  it('closes a clean form without a discard prompt', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await openDialog(user)
    await user.click(screen.getByRole('button', { name: /common\.cancel/ }))
    expect(screen.queryByText('members.discardTitle')).not.toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('asks before discarding on Escape and keeps the dialog and data when declined', async () => {
    const user = userEvent.setup()
    render(<Members />)
    const dialog = await openDialog(user)
    const firstName = document.getElementById('member-first-name') as HTMLInputElement
    await user.type(firstName, 'Ada')

    fireEvent.keyDown(document, { key: 'Escape' })

    expect(await screen.findByText('members.discardTitle')).toBeInTheDocument()
    expect(screen.getByText('members.discardMessage')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: /members\.discardCancel/ }))

    expect(screen.queryByText('members.discardTitle')).not.toBeInTheDocument()
    expect(dialog).toBeInTheDocument()
    expect(firstName.value).toBe('Ada')

    fireEvent.keyDown(document, { key: 'Escape' })
    await user.click(await screen.findByRole('button', { name: /members\.discardConfirm/ }))
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
  })

  it('asks before discarding on outside click and on the close button', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await openDialog(user)
    await user.type(document.getElementById('member-first-name') as HTMLInputElement, 'Grace')

    fireEvent.click(document.querySelector('.mf-overlay')!)
    expect(await screen.findByText('members.discardTitle')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: /members\.discardCancel/ }))
    expect(screen.getByRole('dialog')).toBeInTheDocument()
    expect((document.getElementById('member-first-name') as HTMLInputElement).value).toBe('Grace')

    await user.click(document.querySelector('.mf-close') as HTMLElement)
    expect(await screen.findByText('members.discardTitle')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: /members\.discardConfirm/ }))
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
  })
})
