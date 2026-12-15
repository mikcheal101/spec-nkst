import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import '../shared/i18n/i18n'
import Profile from './Profile'
import { ApiError } from '../shared/utils/error'

/**
 * Profile account-section behavior tests (post-remediation).
 *
 * Runs against the REAL locale bundles (no `react-i18next` identity mock):
 * every assertion uses translated human copy, and an after-each scan fails
 * the file if a raw i18n key ever renders again (contracts/screen-layout.md §1).
 */

vi.mock('react-router-dom', () => ({
  Link: ({ to, children }: any) => <a href={to}>{children}</a>,
}))
vi.mock('../shared/utils/swal', () => ({
  showSuccessToast: vi.fn(),
  showErrorToast: vi.fn(),
}))

const mockUpdateAccount = vi.fn()
const mockStatus = vi.fn()
vi.mock('../hooks/useSecurityState', () => ({
  useOnboardingStatus: () => mockStatus(),
  useUpdateOnboardingProfile: () => ({ mutateAsync: mockUpdateAccount, isPending: false }),
}))
const mockProfileResult = {
  data: { firstName: 'Ada', lastName: 'Operator', middleName: '', email: 'ada@example.org', phoneNumber: '08012345678', username: 'super-admin' },
  isLoading: false,
  isError: false,
  error: null,
  refetch: vi.fn(),
}
vi.mock('../hooks/useAuth', () => ({
  // Return a stable object: Profile syncs form state from `profile` in an effect keyed on its
  // identity, so a fresh object per render would loop forever.
  useProfile: () => mockProfileResult,
  useUpdateProfile: () => ({ mutateAsync: vi.fn(), isPending: false }),
  useChangePassword: () => ({ mutateAsync: vi.fn(), isPending: false }),
}))
vi.mock('../services/api', () => ({ authApi: { stepUp: vi.fn() } }))

let mockUser: any
vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({ user: mockUser, updateProfileContext: vi.fn() }),
}))

/** Mirrors the T006 locale-scan helper (e2e/helpers/locale-scan.ts): per-text-node
 *  collection, so element-boundary concatenation can never forge a dotted key. */
// eslint-disable-next-line security/detect-unsafe-regex -- mirrors the vetted T006 helper pattern
const RAW_KEY_PATTERN = /\b[a-zA-Z][a-zA-Z0-9_-]*(?:\.[a-zA-Z0-9_-]+)+\b/g
const NON_KEY_TAILS = new Set([
  'com', 'org', 'net', 'io', 'dev', 'app', 'json',
  'ts', 'tsx', 'js', 'css', 'html', 'svg', 'png', 'jpg',
])
const PROSE_ABBREVIATIONS = new Set(['e.g', 'i.e'])
const NON_RENDERED_TAGS = new Set(['script', 'style', 'noscript', 'option'])

function collectRawI18nKeys(): string[] {
  const found = new Set<string>()
  const walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT)
  let node = walker.nextNode()
  while (node) {
    const text = node.nodeValue ?? ''
    const parent = (node as Text).parentElement
    if (text.trim() && parent && !NON_RENDERED_TAGS.has(parent.tagName.toLowerCase())) {
      for (const match of text.match(RAW_KEY_PATTERN) ?? []) {
        const tail = match.split('.').pop()?.toLowerCase() ?? ''
        if (NON_KEY_TAILS.has(tail)) continue
        if (PROSE_ABBREVIATIONS.has(match.toLowerCase())) continue
        found.add(match)
      }
    }
    node = walker.nextNode()
  }
  return [...found].sort()
}

function expectNoRawI18nKeys() {
  const keys = collectRawI18nKeys()
  expect(keys, `raw i18n keys visible: ${keys.join(', ')}`).toEqual([])
}

/** Scope queries to the account section: the personal-info form below reuses labels like Email. */
async function accountSection() {
  return within(await screen.findByTestId('account-profile-section'))
}

function completeStatus(overrides: Record<string, unknown> = {}) {
  return {
    data: {
      onboardingRequired: false,
      passwordChangeRequired: false,
      profileRequired: false,
      missing: [],
      fullName: 'Ada N. Operator',
      email: 'ada@example.org',
      phoneNumber: '08012345678',
      ...overrides,
    },
    isLoading: false,
  }
}

beforeEach(() => {
  vi.clearAllMocks()
  mockUser = {
    username: 'super-admin',
    roles: ['SUPER_ADMIN'],
    securityState: { mustChangePassword: false, onboardingRequired: false, onboardingMissing: [], credentialState: 'ACTIVE', credentialEpoch: 2 },
  }
  mockStatus.mockReturnValue(completeStatus())
  mockUpdateAccount.mockResolvedValue(completeStatus().data)
})

describe('Profile account section', () => {
  it('displays the persisted onboarding profile after onboarding', async () => {
    render(<Profile />)

    const section = await accountSection()
    expect(section.getByRole('heading', { name: 'Account profile' })).toBeInTheDocument()
    expect(section.getByLabelText('Full name')).toHaveValue('Ada N. Operator')
    expect(section.getByLabelText('Email')).toHaveValue('ada@example.org')
    expect(section.getByLabelText('Phone number')).toHaveValue('08012345678')
    expectNoRawI18nKeys()
  })

  it('places trailing clear buttons inside account inputs with zero centered links', async () => {
    render(<Profile />)
    const section = await accountSection()
    expect(section.queryByText('Clear')).toBeNull()
    for (const name of ['Clear Full name', 'Clear Email', 'Clear Phone number']) {
      const button = section.getByRole('button', { name })
      expect(button.className).toMatch(/absolute/)
      expect(button.className).toMatch(/h-9/)
      expect(button.className).toMatch(/w-9/)
      expect(button.closest('.relative')).not.toBeNull()
    }
    for (const label of ['Full name', 'Email', 'Phone number']) {
      expect(section.getByLabelText(label).className).toMatch(/pr-9/)
    }
    expectNoRawI18nKeys()
  })

  it('warns before sending an explicit clear and requires a second save', async () => {
    const user = userEvent.setup()
    render(<Profile />)

    const section = await accountSection()
    await user.click(section.getByRole('button', { name: 'Clear Email' }))
    await user.click(screen.getByTestId('account-profile-save'))

    expect(mockUpdateAccount).not.toHaveBeenCalled()
    expect(section.getByText('Clearing this field will re-arm onboarding. Save again to confirm.')).toBeInTheDocument()
    expect(section.getByText('Confirm clear')).toBeInTheDocument()

    await user.click(section.getByText('Confirm clear'))
    await waitFor(() => expect(mockUpdateAccount).toHaveBeenCalledWith({
      fullName: 'Ada N. Operator',
      email: '',
      phoneNumber: '08012345678',
    }))
    expectNoRawI18nKeys()
  })

  it('cannot silently remove a field while already incomplete and shows guidance', async () => {
    mockStatus.mockReturnValue(completeStatus({ profileRequired: true, missing: ['PROFILE'], email: null }))
    mockUpdateAccount.mockRejectedValue(new ApiError('clear', {
      status: 400,
      code: 'PROFILE_CLEAR_NOT_ALLOWED',
    }))
    render(<Profile />)

    const section = await accountSection()
    expect(await section.findByText('Your profile is incomplete. Finish onboarding to continue.')).toBeInTheDocument()
    expect(section.getByText('Go to onboarding')).toBeInTheDocument()
    const clearButtons = section.getAllByRole('button', { name: /Clear / })
    expect(clearButtons.length).toBeGreaterThan(0)
    expect(section.queryByText('Clear')).toBeNull()
    expect(clearButtons.every((button) => (button as HTMLButtonElement).disabled)).toBe(true)
    expectNoRawI18nKeys()
  })

  it('shows conflict guidance for email and phone without disclosing the other account', async () => {
    const user = userEvent.setup()
    const { unmount } = render(<Profile />)
    let section = await accountSection()

    mockUpdateAccount.mockRejectedValueOnce(new ApiError('email', {
      status: 409,
      code: 'EMAIL_ALREADY_EXISTS',
    }))
    await user.type(section.getByLabelText('Email'), '.other')
    await user.click(screen.getByTestId('account-profile-save'))
    expect(await section.findByText('That email address is already in use')).toBeInTheDocument()
    expectNoRawI18nKeys()
    unmount()

    mockUpdateAccount.mockRejectedValueOnce(new ApiError('phone', {
      status: 409,
      code: 'PHONE_ALREADY_EXISTS',
    }))
    render(<Profile />)
    section = await accountSection()
    await user.type(section.getByLabelText('Phone number'), '9')
    await user.click(screen.getByTestId('account-profile-save'))
    expect(await section.findByText('That phone number is already in use')).toBeInTheDocument()
    expectNoRawI18nKeys()
  })

  it('shows the explicit-clear rejection after the confirmation step', async () => {
    const user = userEvent.setup()
    render(<Profile />)
    const section = await accountSection()

    await user.click(section.getByRole('button', { name: 'Clear Email' }))
    await user.click(screen.getByTestId('account-profile-save'))
    expect(section.getByText('Clearing this field will re-arm onboarding. Save again to confirm.')).toBeInTheDocument()

    mockUpdateAccount.mockRejectedValueOnce(new ApiError('clear', {
      status: 400,
      code: 'PROFILE_CLEAR_NOT_ALLOWED',
    }))
    await user.click(section.getByText('Confirm clear'))
    expect(await section.findByText('This field cannot be cleared while your profile is incomplete')).toBeInTheDocument()
    expectNoRawI18nKeys()
  })

  it('shows the API message or the generic save fallback for other failures', async () => {
    const user = userEvent.setup()
    const { unmount } = render(<Profile />)
    let section = await accountSection()

    mockUpdateAccount.mockRejectedValueOnce(new ApiError('Profile service unavailable', { status: 503 }))
    await user.type(section.getByLabelText('Full name'), '!')
    await user.click(screen.getByTestId('account-profile-save'))
    expect(await section.findByText('Profile service unavailable')).toBeInTheDocument()
    expectNoRawI18nKeys()
    unmount()

    mockUpdateAccount.mockRejectedValueOnce(new Error('socket closed'))
    render(<Profile />)
    section = await accountSection()
    await user.type(section.getByLabelText('Full name'), '!')
    await user.click(screen.getByTestId('account-profile-save'))
    expect(await section.findByText('Could not save your account profile')).toBeInTheDocument()
    expectNoRawI18nKeys()
  })

  it('renders nothing while the status is loading or absent', () => {
    mockStatus.mockReturnValue({ data: undefined, isLoading: true })
    const { unmount } = render(<Profile />)
    expect(screen.queryByTestId('account-profile-section')).not.toBeInTheDocument()
    unmount()

    mockStatus.mockReturnValue({ data: undefined, isLoading: false })
    render(<Profile />)
    expect(screen.queryByTestId('account-profile-section')).not.toBeInTheDocument()
    expectNoRawI18nKeys()
  })

  it('falls back to empty fields when persisted values are null', async () => {
    mockStatus.mockReturnValue(completeStatus({ fullName: null, email: null, phoneNumber: null }))
    render(<Profile />)

    const section = await accountSection()
    expect(section.getByLabelText('Full name')).toHaveValue('')
    expect(section.getByLabelText('Email')).toHaveValue('')
    expect(section.getByLabelText('Phone number')).toHaveValue('')
    expectNoRawI18nKeys()
  })
})
