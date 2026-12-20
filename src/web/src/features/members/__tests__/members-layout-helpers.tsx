import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import Members from '../components/MembersPage'

export function mockMatchMedia(matches: boolean) {
  Object.defineProperty(window, 'matchMedia', {
    writable: true,
    configurable: true,
    value: vi.fn().mockImplementation((query: string) => ({
      matches,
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

export async function renderPopulated() {
  render(<Members />)
  await waitFor(() => { expect(screen.getByText(/John/)).toBeInTheDocument() })
}

// TEST-ONLY stub: canned create response for layout tests.
export function issuedResponse(overrides: Record<string, unknown> = {}) {
  return {
    id: 99, firstName: 'New', lastName: 'Member', tel: '08012345678', gender: 'MALE',
    emailAddress: 'new@example.com', isBaptised: false, church: { id: 1, name: 'Test Church' },
    userId: 5, credentialStatus: 'ISSUED',
    credential: { username: 'new.member', temporaryPassword: 'Temp!Passw0rd123', expiresAt: '2027-01-01T00:00:00Z' },
    ...overrides,
  }
}

export function fieldInput(labelKey: string): HTMLInputElement {
  const input = Array.from(document.querySelectorAll<HTMLInputElement>('.mf-input')).find((el) =>
    el.closest('.mf-field')?.querySelector('.mf-label')?.textContent?.includes(labelKey))
  if (!input) throw new Error(`Input not found for ${labelKey}`)
  return input
}

export async function selectChurch(user: ReturnType<typeof userEvent.setup>, name = /Test Church/) {
  const combobox = screen.getByRole('combobox', { name: /members\.churchSearch\.label/ })
  await user.click(combobox)
  await user.click(within(screen.getByRole('listbox')).getByRole('option', { name }))
}

export async function fillCreateForm(user: ReturnType<typeof userEvent.setup>, fields: { firstName?: string; lastName?: string; phone?: string } = {}) {
  await user.click(screen.getByText('members.addMember'))
  const { firstName = 'Test', lastName = 'Person', phone = '08012345678' } = fields
  if (firstName) await user.type(fieldInput('members.firstName'), firstName)
  if (lastName) await user.type(fieldInput('members.lastName'), lastName)
  if (phone) await user.type(fieldInput('members.phone'), phone)
  await selectChurch(user)
}

export function submitForm() {
  fireEvent.submit(document.querySelector('form')!)
}

export const FOCUSABLE =
  'button:not([disabled]), a[href], input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])'

export function addButton() {
  return screen.getByRole('button', { name: /members\.addMember/ })
}
