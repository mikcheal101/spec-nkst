import { render, screen, fireEvent } from '@testing-library/react'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string, options?: Record<string, unknown>) => options ? `${key}:${options.date}` : key }),
}))

import CredentialReveal from './CredentialReveal'

const writeText = vi.fn()

beforeEach(() => {
  vi.clearAllMocks()
  writeText.mockResolvedValue(undefined)
  Object.defineProperty(navigator, 'clipboard', {
    value: { writeText },
    configurable: true,
  })
})

const props = {
  open: true,
  username: '0240000001',
  temporaryPassword: 'Plain!Passw0rd',
  expiresAt: '2027-01-01T00:00:00Z',
  onDismiss: vi.fn(),
}

describe('CredentialReveal', () => {
  it('renders the username, the one-time password, and the expiry once', () => {
    render(<CredentialReveal {...props} />)

    expect(screen.getByText('0240000001')).toBeInTheDocument()
    expect(screen.getByText('Plain!Passw0rd')).toBeInTheDocument()
    expect(screen.getByText('credentials.expiresAt:2027-01-01T00:00:00Z')).toBeInTheDocument()
    expect(screen.getByText('credentials.shownOnce')).toBeInTheDocument()
  })

  it('copies the password and reports success', async () => {
    render(<CredentialReveal {...props} />)

    fireEvent.click(screen.getByText('credentials.copy'))

    expect(await screen.findByText('credentials.copied')).toBeInTheDocument()
    expect(writeText).toHaveBeenCalledTimes(1)
    expect(writeText).toHaveBeenCalledWith('Plain!Passw0rd')
  })

  it('reports a copy failure without hiding the password', async () => {
    writeText.mockRejectedValue(new Error('denied'))
    render(<CredentialReveal {...props} />)

    fireEvent.click(screen.getByText('credentials.copy'))

    expect(await screen.findByText('credentials.copyFailed')).toBeInTheDocument()
    expect(screen.getByText('Plain!Passw0rd')).toBeInTheDocument()
  })

  it('renders nothing after dismissal', () => {
    const { rerender } = render(<CredentialReveal {...props} />)

    fireEvent.click(screen.getByText('credentials.dismiss'))

    expect(props.onDismiss).toHaveBeenCalledTimes(1)
    expect(screen.queryByText('Plain!Passw0rd')).not.toBeInTheDocument()

    rerender(<CredentialReveal {...props} open={false} />)
    expect(screen.queryByText('Plain!Passw0rd')).not.toBeInTheDocument()
  })

  it('never persists the credential to storage or logs', () => {
    const setItem = vi.spyOn(Storage.prototype, 'setItem')
    const log = vi.spyOn(console, 'log').mockImplementation(() => {})
    const info = vi.spyOn(console, 'info').mockImplementation(() => {})

    render(<CredentialReveal {...props} />)
    fireEvent.click(screen.getByText('credentials.dismiss'))

    expect(setItem).not.toHaveBeenCalled()
    expect(log).not.toHaveBeenCalled()
    expect(info).not.toHaveBeenCalled()
  })

  it('is concealed by default when the reveal is not active', () => {
    render(<CredentialReveal {...props} open={false} />)

    expect(screen.queryByText('Plain!Passw0rd')).not.toBeInTheDocument()
    expect(screen.queryByText('0240000001')).not.toBeInTheDocument()
    expect(document.body.textContent).not.toContain('Plain!Passw0rd')
  })

  it('stays concealed after dismissal even when the parent keeps it open', () => {
    const { rerender } = render(<CredentialReveal {...props} />)
    fireEvent.click(screen.getByText('credentials.dismiss'))

    // A parent that re-renders with the same `open` state must not resurrect the plaintext.
    rerender(<CredentialReveal {...props} />)
    expect(screen.queryByText('Plain!Passw0rd')).not.toBeInTheDocument()

    rerender(<CredentialReveal {...props} open={false} />)
    expect(screen.queryByText('Plain!Passw0rd')).not.toBeInTheDocument()
  })

  it('reveals only the new credential when a fresh offer is opened', () => {
    const { rerender } = render(<CredentialReveal {...props} open={false} />)
    expect(screen.queryByText('Plain!Passw0rd')).not.toBeInTheDocument()

    rerender(<CredentialReveal {...props} />)
    expect(screen.getByText('Plain!Passw0rd')).toBeInTheDocument()

    fireEvent.click(screen.getByText('credentials.dismiss'))
    rerender(
      <CredentialReveal
        {...props}
        open={false}
        username="0240000002"
        temporaryPassword="Second!Passw0rd"
      />,
    )
    expect(screen.queryByText('Plain!Passw0rd')).not.toBeInTheDocument()
    expect(screen.queryByText('Second!Passw0rd')).not.toBeInTheDocument()

    rerender(
      <CredentialReveal
        {...props}
        username="0240000002"
        temporaryPassword="Second!Passw0rd"
      />,
    )
    expect(screen.getByText('Second!Passw0rd')).toBeInTheDocument()
    expect(screen.queryByText('Plain!Passw0rd')).not.toBeInTheDocument()
  })
})
