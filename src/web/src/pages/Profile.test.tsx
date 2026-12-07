import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import '../shared/i18n/i18n'
import Profile from './Profile'

/**
 * T020 — Profile translated-copy tests (contracts/screen-layout.md §1).
 *
 * Deliberately NO `react-i18next` mock: these tests run against the REAL
 * locale bundles so a raw i18n key rendered by Profile fails loudly instead
 * of being fossilised as expected text.
 */

const mockUseProfile = vi.fn()
const mockUpdateMutateAsync = vi.fn()
const mockChangePwMutateAsync = vi.fn()
const mockUpdateAccount = vi.fn()
const mockOnboardingStatus = vi.fn()

vi.mock('../shared/utils/swal', () => ({
  showSuccessToast: vi.fn(),
  showErrorToast: vi.fn(),
}))
let mockUser: any
const mockUpdateProfileContext = vi.fn()
vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({ user: mockUser, updateProfileContext: mockUpdateProfileContext }),
}))
vi.mock('../hooks/useAuth', () => ({
  useProfile: () => mockUseProfile(),
  useUpdateProfile: () => ({ mutateAsync: mockUpdateMutateAsync, isPending: false }),
  useChangePassword: () => ({ mutateAsync: mockChangePwMutateAsync, isPending: false }),
}))
vi.mock('../hooks/useSecurityState', () => ({
  useOnboardingStatus: () => mockOnboardingStatus(),
  useUpdateOnboardingProfile: () => ({ mutateAsync: mockUpdateAccount, isPending: false }),
}))
vi.mock('../services/api', () => ({
  authApi: { stepUp: vi.fn() },
}))
vi.mock('react-router-dom', () => ({
  Link: ({ to, children }: any) => <a href={to}>{children}</a>,
}))

import { showSuccessToast, showErrorToast } from '../shared/utils/swal'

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

function collectTextNodes(): string[] {
  const texts: string[] = []
  const walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT)
  let node = walker.nextNode()
  while (node) {
    const parent = (node as Text).parentElement
    if ((node.nodeValue ?? '').trim() && parent && !NON_RENDERED_TAGS.has(parent.tagName.toLowerCase())) {
      texts.push(node.nodeValue as string)
    }
    node = walker.nextNode()
  }
  return texts
}

function collectRawI18nKeys(): string[] {
  const found = new Set<string>()
  for (const text of collectTextNodes()) {
    for (const match of text.match(RAW_KEY_PATTERN) ?? []) {
      const tail = match.split('.').pop()?.toLowerCase() ?? ''
      if (NON_KEY_TAILS.has(tail)) continue
      if (PROSE_ABBREVIATIONS.has(match.toLowerCase())) continue
      found.add(match)
    }
  }
  return [...found].sort()
}

function expectNoRawI18nKeys() {
  const keys = collectRawI18nKeys()
  expect(keys, `raw i18n keys visible: ${keys.join(', ')}`).toEqual([])
}

function expectNoLeakNamespaces() {
  // Namespace-specific tripwire on top of the generic scan: neither the old
  // account keys nor the onboarding-namespace labels may render as raw text.
  // (Plain English prose such as "... from onboarding." is translated copy,
  // not a key leak, so this filters collected dotted keys instead of raw
  // substring matching.)
  const keys = collectRawI18nKeys()
  expect(
    keys.filter((k) => k.startsWith('profile.account.') || k.startsWith('onboarding.')),
    'leaked namespace keys',
  ).toEqual([])
}

function renderProfile() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(<QueryClientProvider client={qc}><Profile /></QueryClientProvider>)
}

const baseUser = {
  username: 'jdoe',
  phoneNumber: '1234567',
  roles: ['ADMIN'],
}

beforeEach(() => {
  vi.clearAllMocks()
  mockUser = { ...baseUser }
  mockUseProfile.mockReturnValue({
    data: { firstName: 'John', lastName: 'Doe', middleName: 'M', email: 'john@test.com', phoneNumber: '1234567890', username: 'jdoe' },
    isLoading: false,
    isError: false,
    error: null,
  })
  mockUpdateMutateAsync.mockResolvedValue({
    confirmed: true,
    refreshFailed: false,
    refreshError: null,
    profile: { firstName: 'Jane', lastName: 'Doe', middleName: 'M', email: 'john@test.com', phoneNumber: '1234567890', username: 'jdoe' },
  })
  mockOnboardingStatus.mockReturnValue({ data: undefined, isLoading: true })
  mockUpdateAccount.mockResolvedValue({})
})

describe('Profile', () => {
  it('hydrates form fields from profile data', async () => {
    renderProfile()
    expect(await screen.findByDisplayValue('John')).toBeInTheDocument()
    expect(screen.getByDisplayValue('Doe')).toBeInTheDocument()
    expect(screen.getByDisplayValue('john@test.com')).toBeInTheDocument()
    expect(screen.getByDisplayValue('1234567890')).toBeInTheDocument()
  })

  it('shows validation error for invalid phone and does not submit', async () => {
    const user = userEvent.setup()
    renderProfile()
    const tel = await screen.findByDisplayValue('1234567890')
    await user.clear(tel)
    await user.type(tel, '12')
    await user.click(screen.getByRole('button', { name: 'Save' }))
    expect(showErrorToast).toHaveBeenCalled()
    expect(mockUpdateMutateAsync).not.toHaveBeenCalled()
  })

  it('submits valid changes and shows success', async () => {
    const user = userEvent.setup()
    renderProfile()
    const first = await screen.findByDisplayValue('John')
    await user.clear(first)
    await user.type(first, 'Jane')
    await user.click(screen.getByRole('button', { name: 'Save' }))
    await waitFor(() => expect(mockUpdateMutateAsync).toHaveBeenCalled())
    expect(showSuccessToast).toHaveBeenCalledWith('Profile updated successfully')
  })

  it('preserves input on save error', async () => {
    const user = userEvent.setup()
    mockUpdateMutateAsync.mockRejectedValueOnce(new Error('boom'))
    renderProfile()
    const first = await screen.findByDisplayValue('John')
    await user.clear(first)
    await user.type(first, 'Jane')
    await user.click(screen.getByRole('button', { name: 'Save' }))
    await waitFor(() => expect(showErrorToast).toHaveBeenCalledWith('boom'))
    expect(screen.getByDisplayValue('Jane')).toBeInTheDocument()
  })

  it('shows load error state and allows retry', async () => {
    const user = userEvent.setup()
    const refetch = vi.fn()
    mockUseProfile.mockReturnValue({ data: undefined, isLoading: false, isError: true, error: new Error('load failed'), refetch })
    renderProfile()
    expect(await screen.findByTestId('profile-load-error')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Retry' }))
    expect(refetch).toHaveBeenCalled()
  })

  it('rehydrates on remount/navigation return', async () => {
    const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    mockUseProfile.mockReturnValue({ data: { firstName: 'John', lastName: 'Doe', middleName: 'M', email: 'john@test.com', phoneNumber: '1234567890', username: 'jdoe' }, isLoading: false, isError: false, error: null })
    const { unmount } = render(<QueryClientProvider client={qc}><Profile /></QueryClientProvider>)
    expect(await screen.findByDisplayValue('John')).toBeInTheDocument()
    unmount()
    mockUseProfile.mockReturnValue({ data: { firstName: 'Alice', lastName: 'Doe', middleName: 'M', email: 'alice@test.com', phoneNumber: '1234567890', username: 'jdoe' }, isLoading: false, isError: false, error: null })
    render(<QueryClientProvider client={qc}><Profile /></QueryClientProvider>)
    expect(await screen.findByDisplayValue('Alice')).toBeInTheDocument()
  })

  it('renders translated headings and zero raw keys on the personal-info tab', async () => {
    renderProfile()
    expect(await screen.findByRole('heading', { name: 'Profile' })).toBeInTheDocument()
    expect(screen.getByText('Your account information')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Personal Info' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Security' })).toBeInTheDocument()
    expect(screen.getByLabelText('First Name')).toBeInTheDocument()
    expect(screen.getByLabelText('Last Name')).toBeInTheDocument()
    expect(screen.getByLabelText('Email')).toBeInTheDocument()
    expect(screen.getByLabelText('Phone Number')).toBeInTheDocument()
    expectNoRawI18nKeys()
    expectNoLeakNamespaces()
  })

  it('renders translated security-tab labels and zero raw keys', async () => {
    const user = userEvent.setup()
    renderProfile()
    await user.click(await screen.findByRole('button', { name: 'Security' }))
    expect(screen.getByLabelText('Current Password')).toBeInTheDocument()
    expect(screen.getByLabelText('New Password')).toBeInTheDocument()
    expect(screen.getByLabelText('Confirm New Password')).toBeInTheDocument()
    expect(screen.getByLabelText('Step-up confirmation')).toBeInTheDocument()
    expectNoRawI18nKeys()
    expectNoLeakNamespaces()
  })

  describe('account section copy', () => {
    beforeEach(() => {
      mockUser = {
        ...baseUser,
        securityState: { mustChangePassword: false, onboardingRequired: false, onboardingMissing: [] },
        securityStateGated: false,
        mustChangePassword: false,
      }
      mockOnboardingStatus.mockReturnValue({
        data: {
          onboardingRequired: false,
          passwordChangeRequired: false,
          profileRequired: false,
          missing: [],
          fullName: 'John Doe',
          email: 'john@test.com',
          phoneNumber: '1234567890',
        },
        isLoading: false,
      })
    })

    it('renders translated account copy and zero raw keys (no onboarding-namespace labels)', async () => {
      renderProfile()
      const section = within(await screen.findByTestId('account-profile-section'))
      expect(section.getByRole('heading', { name: 'Account profile' })).toBeInTheDocument()
      expect(section.getByLabelText('Full name')).toHaveValue('John Doe')
      expect(section.getByLabelText('Email')).toHaveValue('john@test.com')
      expect(section.getByLabelText('Phone number')).toHaveValue('1234567890')
      expectNoRawI18nKeys()
      expectNoLeakNamespaces()
    })
  })
})
