import { render, screen, fireEvent } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import '../shared/i18n/i18n'
import Profile from './Profile'

/**
 * T021 — password/security responsive grid tests (contracts/screen-layout.md §1).
 *
 * The grid is 2-per-row at ≥768px and 1-per-row below 768px with even
 * gutters, aligned lock/shield icons, and validation errors that do not
 * collapse the grid. jsdom cannot apply stylesheets, so the breakpoint
 * contract is asserted through the responsive grid classes (`grid-cols-1`
 * base + `md:grid-cols-2` at the 768px `md` breakpoint — never `sm:` which
 * would split at 640px); the Playwright spec (T022) proves the real geometry.
 *
 * Runs against the REAL bundles (no `react-i18next` mock) so raw-key leaks
 * in the security section fail here too.
 */

const mockShowErrorToast = showErrorToast as unknown as ReturnType<typeof vi.fn>
const mockChangePwMutateAsync = vi.fn()

vi.mock('../shared/utils/swal', () => ({
  showSuccessToast: vi.fn(),
  showErrorToast: vi.fn(),
}))
vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({
    user: { username: 'jdoe', phoneNumber: '1234567', roles: ['ADMIN'] },
    updateProfileContext: vi.fn(),
  }),
}))
// Stable across renders: Profile syncs form state in an effect keyed on the
// profile object identity, so a fresh literal per render would loop forever.
const stableProfile = {
  data: { firstName: 'John', lastName: 'Doe', middleName: 'M', email: 'john@test.com', phoneNumber: '1234567890', username: 'jdoe' },
  isLoading: false,
  isError: false,
  error: null,
  refetch: vi.fn(),
}
vi.mock('../hooks/useAuth', () => ({
  useProfile: () => stableProfile,
  useUpdateProfile: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useChangePassword: () => ({ mutateAsync: mockChangePwMutateAsync, isPending: false }),
}))
vi.mock('../hooks/useSecurityState', () => ({
  useOnboardingStatus: () => ({ data: undefined, isLoading: true }),
  useUpdateOnboardingProfile: () => ({ mutateAsync: vi.fn(), isPending: false }),
}))
vi.mock('../services/api', () => ({
  authApi: { stepUp: vi.fn() },
}))
vi.mock('react-router-dom', () => ({
  Link: ({ to, children }: any) => <a href={to}>{children}</a>,
}))

import { showErrorToast } from '../shared/utils/swal'

function openSecurityTab() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  const view = render(<QueryClientProvider client={qc}><Profile /></QueryClientProvider>)
  fireEvent.click(screen.getByRole('button', { name: 'Security' }))
  return view
}

beforeEach(() => {
  vi.clearAllMocks()
})

describe('Profile password grid', () => {
  it('groups exactly the four password fields in a 1-col base / 2-col ≥768px grid', () => {
    const { container } = openSecurityTab()
    const grid = container.querySelector('.password-grid')
    expect(grid, 'security section must render a .password-grid container').toBeInTheDocument()

    const classes = (grid as HTMLElement).className.split(/\s+/)
    expect(classes).toContain('grid')
    // 1-per-row below 768px…
    expect(classes).toContain('grid-cols-1')
    // …2-per-row at ≥768px (`md:` = 768px; `sm:` would wrongly split at 640px).
    expect(classes).toContain('md:grid-cols-2')
    expect(classes.filter((c) => /^(sm|lg|xl):grid-cols-/.test(c))).toEqual([])

    const passwords = Array.from(grid!.querySelectorAll('input[type="password"]'))
    expect(passwords.map((input) => input.getAttribute('name')).sort()).toEqual(
      ['confirmPassword', 'currentPassword', 'newPassword', 'stepUpPassword'].sort(),
    )
    expect(screen.getByLabelText('Current Password')).toBeInTheDocument()
    expect(screen.getByLabelText('New Password')).toBeInTheDocument()
    expect(screen.getByLabelText('Confirm New Password')).toBeInTheDocument()
    expect(screen.getByLabelText('Step-up confirmation')).toBeInTheDocument()
  })

  it('keeps even gutters on the grid', () => {
    const { container } = openSecurityTab()
    const grid = container.querySelector('.password-grid') as HTMLElement
    expect(grid).toBeInTheDocument()
    const classes = grid.className.split(/\s+/)
    // One horizontal + one vertical gutter utility keeps columns/rows even.
    expect(classes.some((c) => /^gap-x-/.test(c))).toBe(true)
    expect(classes.some((c) => /^gap-y-/.test(c) || c === 'gap-4' || c === 'gap-5')).toBe(true)
  })

  it('aligns one icon per field: locks for passwords, shield for step-up', () => {
    const { container } = openSecurityTab()
    const grid = container.querySelector('.password-grid') as HTMLElement
    expect(grid).toBeInTheDocument()
    const text = grid.textContent ?? ''
    expect(text.match(/🔒/g)?.length).toBe(3)
    expect(text.match(/🛡️/g)?.length).toBe(1)
    for (const name of ['currentPassword', 'newPassword', 'confirmPassword', 'stepUpPassword']) {
      const input = grid.querySelector(`input[name="${name}"]`)?.closest('div')
      expect(input?.textContent ?? '', `field ${name} keeps its aligned icon`).toMatch(/🔒|🛡️/)
    }
  })

  it('uses one responsive grid container at 375px, 768px and 1920px widths', () => {
    for (const width of [375, 768, 1920]) {
      window.innerWidth = width
      const { container, unmount } = openSecurityTab()
      const grids = container.querySelectorAll('.password-grid')
      expect(grids.length, `single password grid at ${width}px`).toBe(1)
      const classes = (grids[0] as HTMLElement).className.split(/\s+/)
      expect(classes).toContain('grid-cols-1')
      expect(classes).toContain('md:grid-cols-2')
      unmount()
    }
    window.innerWidth = 1024
  })

  it('survives validation errors without collapsing the grid', async () => {
    const user = userEvent.setup()
    const { container } = openSecurityTab()
    const before = (container.querySelector('.password-grid') as HTMLElement).className

    await user.type(screen.getByLabelText('Current Password'), 'oldpassword1')
    await user.type(screen.getByLabelText('New Password'), 'newpassword1')
    await user.type(screen.getByLabelText('Confirm New Password'), 'different-password')
    await user.click(screen.getByRole('button', { name: 'Update Password' }))

    expect(mockShowErrorToast).toHaveBeenCalled()
    expect(mockChangePwMutateAsync).not.toHaveBeenCalled()
    const after = container.querySelector('.password-grid') as HTMLElement
    expect(after).toBeInTheDocument()
    expect(after.className).toBe(before)
    expect(after.querySelectorAll('input[type="password"]').length).toBe(4)
  })
})
