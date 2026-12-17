import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
  Trans: ({ children }: any) => children,
}))

vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return {
    ...actual,
    useNavigate: () => vi.fn(),
    useParams: () => ({ id: '1' }),
    useSearchParams: () => [new URLSearchParams(), vi.fn()],
  }
})
vi.mock('react-hot-toast', () => ({ default: { success: vi.fn(), error: vi.fn() } }))
vi.mock('../../../context/AuthContext', () => ({
  useAuth: () => ({ user: { username: 'admin' }, hasPermission: () => true }),
  AuthProvider: ({ children }: any) => <>{children}</>,
}))

const membersData = [
  { id: 1, firstName: 'John', lastName: 'Doe', middleName: 'M', emailAddress: 'john@test.com', tel: '1234567', gender: 'Male', address: '123 St', baptised: true, admin: false, church: { id: 1, name: 'Test Church' }, baptismRecord: { serialNumber: 101 } },
]

vi.mock('../../../hooks/usePeople', () => ({
  usePeopleList: () => ({ data: { content: membersData, totalPages: 1, totalElements: 1 }, isLoading: false, refetch: vi.fn() }),
  useCreatePerson: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useUpdatePerson: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useDeletePerson: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useMakeChurchAdmin: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useRetryMemberCredential: () => ({ mutateAsync: vi.fn(), isPending: false }),
}))
vi.mock('../../../hooks/useChurches', () => ({
  useChurches: () => ({ data: { totalElements: 1 } }),
  useChurch: () => ({ data: null, isLoading: false }),
  useChurchSearch: () => ({
    churches: [{ id: 1, name: 'Test Church', address: '1 Test Way' }],
    totalElements: 1, isLoading: false, isError: false, error: null,
    hasNextPage: false, isFetchingNextPage: false, fetchNextPage: vi.fn(), refetch: vi.fn(),
  }),
}))

import Members from '../components/MembersPage'

type ResizeCallback = (entries: unknown[], observer: unknown) => void

const zoomEnv = vi.hoisted(() => ({
  layoutHeight: 100,
  renderedHeight: 200,
  callbacks: [] as ResizeCallback[],
  observed: [] as unknown[],
  disconnected: 0,
}))

let originalOffsetHeight: PropertyDescriptor | undefined
let originalResizeObserver: unknown

function mockMatchMedia() {
  Object.defineProperty(window, 'matchMedia', {
    writable: true,
    configurable: true,
    value: vi.fn().mockImplementation((query: string) => ({
      matches: false,
      media: query,
      onchange: null,
      addListener: vi.fn(),
      removeListener: vi.fn(),
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
      dispatchEvent: vi.fn(),
    })),
  })
}

function installZoomMocks() {
  originalOffsetHeight = Object.getOwnPropertyDescriptor(HTMLElement.prototype, 'offsetHeight')
  Object.defineProperty(HTMLElement.prototype, 'offsetHeight', {
    configurable: true,
    get: () => zoomEnv.layoutHeight,
  })
  vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockImplementation(
    () => ({ height: zoomEnv.renderedHeight }) as DOMRect,
  )
  originalResizeObserver = (window as any).ResizeObserver
  ;(window as any).ResizeObserver = class {
    callback: ResizeCallback
    constructor(callback: ResizeCallback) {
      this.callback = callback
      zoomEnv.callbacks.push(callback)
    }
    observe(target: unknown) {
      zoomEnv.observed.push(target)
    }
    unobserve() {}
    disconnect() {
      zoomEnv.disconnected += 1
    }
  }
}

function restoreZoomMocks() {
  vi.restoreAllMocks()
  if (originalOffsetHeight) {
    Object.defineProperty(HTMLElement.prototype, 'offsetHeight', originalOffsetHeight)
    originalOffsetHeight = undefined
  }
  ;(window as any).ResizeObserver = originalResizeObserver
}

function dialogPanel(): HTMLElement {
  return screen.getByRole('dialog') as HTMLElement
}

function zoomOf(panel: HTMLElement): string {
  return (panel.style as CSSStyleDeclaration & { zoom: string }).zoom ?? ''
}

function dispatchResize() {
  window.dispatchEvent(new Event('resize'))
}

beforeEach(() => {
  vi.clearAllMocks()
  mockMatchMedia()
  zoomEnv.layoutHeight = 100
  zoomEnv.renderedHeight = 200
  zoomEnv.callbacks = []
  zoomEnv.observed = []
  zoomEnv.disconnected = 0
  const originalScroll = HTMLElement.prototype.scrollIntoView
  HTMLElement.prototype.scrollIntoView = vi.fn() as unknown as typeof HTMLElement.prototype.scrollIntoView
  return () => {
    restoreZoomMocks()
    HTMLElement.prototype.scrollIntoView = originalScroll
  }
})

describe('Members dialog zoom compensation', () => {
  it('applies the inverse zoom at 200% and clears it back at 100%', async () => {
    installZoomMocks()
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => expect(screen.getByText(/John/)).toBeInTheDocument())
    await user.click(screen.getByRole('button', { name: /members\.addMember/ }))
    const panel = dialogPanel()
    expect(zoomEnv.observed.length).toBeGreaterThan(0)
    expect(zoomOf(panel)).toBe('0.5')

    dispatchResize()
    expect(zoomOf(panel)).toBe('0.5')

    zoomEnv.renderedHeight = 100
    dispatchResize()
    expect(zoomOf(panel)).toBe('')
  })

  it('keeps the current zoom when the rendered box cannot be measured', async () => {
    installZoomMocks()
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => expect(screen.getByText(/John/)).toBeInTheDocument())
    await user.click(screen.getByRole('button', { name: /members\.addMember/ }))
    const panel = dialogPanel()
    expect(zoomOf(panel)).toBe('0.5')

    zoomEnv.renderedHeight = Number.NaN
    dispatchResize()
    expect(zoomOf(panel)).toBe('0.5')

    zoomEnv.renderedHeight = 0
    dispatchResize()
    expect(zoomOf(panel)).toBe('0.5')

    zoomEnv.renderedHeight = -50
    dispatchResize()
    expect(zoomOf(panel)).toBe('0.5')
  })

  it('disconnects observers on close and ignores callbacks after the dialog is gone', async () => {
    installZoomMocks()
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => expect(screen.getByText(/John/)).toBeInTheDocument())
    await user.click(screen.getByRole('button', { name: /members\.addMember/ }))
    expect(dialogPanel()).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: /common\.cancel/ }))
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(zoomEnv.disconnected).toBeGreaterThan(0)

    for (const callback of zoomEnv.callbacks) {
      expect(() => callback([], {})).not.toThrow()
    }
  })
})

describe('Members dialog focus fallback and discard cleanup', () => {
  it('falls back to the first focusable control when the first field is missing', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => expect(screen.getByText(/John/)).toBeInTheDocument())

    const realGetById = document.getElementById.bind(document)
    const spy = vi.spyOn(document, 'getElementById')
      .mockImplementation((id: string) => (id === 'member-first-name' ? null : realGetById(id)))
    try {
      await user.click(screen.getByRole('button', { name: /members\.addMember/ }))
      const panel = await screen.findByRole('dialog')
      expect(panel.contains(document.activeElement)).toBe(true)
      expect(document.activeElement).not.toBe(document.body)
      expect((document.activeElement as HTMLElement).className).toMatch(/mf-close/)
    } finally {
      spy.mockRestore()
    }
  })

  it('keeps the dialog mounted through the discard prompt after Escape', async () => {
    const user = userEvent.setup()
    render(<Members />)
    await waitFor(() => expect(screen.getByText(/John/)).toBeInTheDocument())
    await user.click(screen.getByRole('button', { name: /members\.addMember/ }))
    await user.type(document.getElementById('member-first-name')!, 'Ada')

    fireEvent.keyDown(document, { key: 'Escape' })
    expect(await screen.findByText('members.discardTitle')).toBeInTheDocument()
    expect(document.querySelectorAll('.mf-dialog')).toHaveLength(1)
  })
})
