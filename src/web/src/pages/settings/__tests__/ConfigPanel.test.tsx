import { fireEvent, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'

const auth = vi.hoisted(() => ({ hasPermission: vi.fn() }))
const config = vi.hoisted(() => ({
  useConfig: vi.fn(), useSystemConfigurations: vi.fn(),
  update: vi.fn(), upsert: vi.fn(),
  updatePending: false, upsertPending: false,
}))
vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (key: string) => key }) }))
vi.mock('../../../context/AuthContext', () => ({ useAuth: () => auth }))
vi.mock('../../../shared/utils/swal', () => ({ showErrorToast: vi.fn(), showSuccessToast: vi.fn() }))
vi.mock('../../../hooks/useConfig', () => ({
  useConfig: config.useConfig,
  useSystemConfigurations: config.useSystemConfigurations,
  useUpdateConfig: () => ({ mutate: config.update, isPending: config.updatePending }),
  useUpsertSystemConfiguration: () => ({ mutateAsync: config.upsert, isPending: config.upsertPending }),
}))

import ConfigPanel from '../ConfigPanel'
import { showErrorToast, showSuccessToast } from '../../../shared/utils/swal'

const systemConfig = [
  { configKey: 'theme', configValue: 'dark', description: 'Colour theme', updatedAt: '2025-01-02T03:04:05Z' },
  { configKey: 'locale', configValue: 'en' },
]

beforeEach(() => {
  vi.clearAllMocks()
  auth.hasPermission.mockReturnValue(true)
  config.updatePending = false
  config.upsertPending = false
  config.useConfig.mockReturnValue({
    data: { churchName: 'Grace', churchAddress: '1 Main', defaultCurrency: 'USD' },
    isLoading: false,
  })
  config.useSystemConfigurations.mockReturnValue({ data: systemConfig, isLoading: false, error: null })
  config.update.mockReset()
  config.upsert.mockReset().mockResolvedValue(undefined)
})

describe('ConfigPanel basic configuration', () => {
  it('loads the saved values and only enables save after an edit', async () => {
    const user = userEvent.setup()
    render(<ConfigPanel />)
    expect(screen.getByLabelText('Church Name')).toHaveValue('Grace')
    expect(screen.getByLabelText('Default Currency')).toHaveValue('USD')
    const save = screen.getByRole('button', { name: 'Save Changes' })
    expect(save).toBeDisabled()
    expect(screen.getByText('No changes to save')).toBeInTheDocument()

    await user.clear(screen.getByLabelText('Church Name'))
    await user.type(screen.getByLabelText('Church Name'), 'Hope')
    expect(save).toBeEnabled()
    await user.selectOptions(screen.getByLabelText('Default Currency'), 'NGN')
    fireEvent.submit(screen.getByLabelText('Church Name').closest('form') as HTMLFormElement)
    expect(config.update).toHaveBeenCalledWith(
      expect.objectContaining({ churchName: 'Hope', defaultCurrency: 'NGN' }),
      expect.objectContaining({ onSuccess: expect.any(Function), onError: expect.any(Function) }),
    )
  })

  it('clears the dirty state after a successful save', async () => {
    const user = userEvent.setup()
    config.update.mockImplementationOnce((_form, options) => options.onSuccess())
    render(<ConfigPanel />)
    await user.type(screen.getByLabelText('Church Address'), '2 Side')
    await user.click(screen.getByRole('button', { name: 'Save Changes' }))
    expect(showSuccessToast).toHaveBeenCalledWith('common.success')
    expect(screen.getByText('No changes to save')).toBeInTheDocument()
  })

  it('reports save failures with the message or a fallback', async () => {
    const user = userEvent.setup()
    render(<ConfigPanel />)
    await user.type(screen.getByLabelText('Church Address'), '2 Side')
    config.update.mockImplementationOnce((_form, options) => options.onError(new Error('save boom')))
    await user.click(screen.getByRole('button', { name: 'Save Changes' }))
    expect(showErrorToast).toHaveBeenCalledWith('save boom')
    config.update.mockImplementationOnce((_form, options) => options.onError('plain'))
    await user.click(screen.getByRole('button', { name: 'Save Changes' }))
    expect(showErrorToast).toHaveBeenLastCalledWith('Update failed')
  })

  it('disables editing without update authority', async () => {
    const user = userEvent.setup()
    auth.hasPermission.mockReturnValue(false)
    render(<ConfigPanel />)
    await user.type(screen.getByLabelText('Church Address'), '2 Side')
    expect(screen.getByRole('button', { name: 'Save Changes' })).toBeDisabled()
  })

  it('shows the pending save label', () => {
    config.updatePending = true
    render(<ConfigPanel />)
    expect(screen.getByRole('button', { name: 'Saving…' })).toBeDisabled()
  })
})

describe('ConfigPanel system entries', () => {
  it('renders entries with fallbacks and an empty state', () => {
    render(<ConfigPanel />)
    expect(screen.getByText('theme')).toBeInTheDocument()
    expect(screen.getByText('Colour theme')).toBeInTheDocument()
    expect(screen.getByText(new Date('2025-01-02T03:04:05Z').toLocaleString())).toBeInTheDocument()
    expect(screen.getByText('locale')).toBeInTheDocument()
    expect(screen.getAllByText('—')).toHaveLength(2)

    config.useSystemConfigurations.mockReturnValue({ data: [], isLoading: false, error: null })
    render(<ConfigPanel />)
    expect(screen.getByText('No configuration entries')).toBeInTheDocument()
  })

  it('shows a system configuration error with the message or a fallback', () => {
    config.useSystemConfigurations.mockReturnValue({ data: [], isLoading: false, error: new Error('load boom') })
    render(<ConfigPanel />)
    expect(screen.getByText('load boom')).toBeInTheDocument()

    config.useSystemConfigurations.mockReturnValue({ data: [], isLoading: false, error: 'plain' })
    render(<ConfigPanel />)
    expect(screen.getByText('Failed to load configurations')).toBeInTheDocument()
  })

  it('shows a skeleton while either source loads', () => {
    config.useConfig.mockReturnValue({ data: undefined, isLoading: true })
    const { container } = render(<ConfigPanel />)
    expect(container.querySelector('.skeleton-card')).toBeInTheDocument()

    config.useConfig.mockReturnValue({ data: undefined, isLoading: false })
    config.useSystemConfigurations.mockReturnValue({ data: [], isLoading: true, error: null })
    const second = render(<ConfigPanel />)
    expect(second.container.querySelector('.skeleton-card')).toBeInTheDocument()
  })
})

describe('ConfigPanel upsert entry', () => {
  it('hides the upsert form without update authority', () => {
    auth.hasPermission.mockReturnValue(false)
    render(<ConfigPanel />)
    expect(screen.queryByLabelText('Key')).not.toBeInTheDocument()
  })

  it('ignores an empty key', () => {
    render(<ConfigPanel />)
    fireEvent.submit(screen.getByLabelText('Key').closest('form') as HTMLFormElement)
    expect(config.upsert).not.toHaveBeenCalled()
  })

  it('saves a trimmed entry and clears the inputs on success', async () => {
    const user = userEvent.setup()
    render(<ConfigPanel />)
    await user.type(screen.getByLabelText('Key'), ' feature ')
    await user.type(screen.getByLabelText('Value'), 'on')
    await user.type(screen.getByLabelText('Description'), 'Toggle')
    await user.click(screen.getByRole('button', { name: 'Save Configuration' }))
    expect(config.upsert).toHaveBeenCalledWith({ key: 'feature', value: 'on', description: 'Toggle' })
    expect(showSuccessToast).toHaveBeenCalledWith('Configuration saved')
    expect(screen.getByLabelText('Key')).toHaveValue('')
  })

  it('omits a blank description', async () => {
    const user = userEvent.setup()
    render(<ConfigPanel />)
    await user.type(screen.getByLabelText('Key'), 'flag')
    await user.type(screen.getByLabelText('Value'), 'on')
    await user.click(screen.getByRole('button', { name: 'Save Configuration' }))
    expect(config.upsert).toHaveBeenCalledWith({ key: 'flag', value: 'on', description: undefined })
  })

  it('reports upsert failures with the message or a fallback', async () => {
    const user = userEvent.setup()
    render(<ConfigPanel />)
    await user.type(screen.getByLabelText('Key'), 'flag')
    await user.type(screen.getByLabelText('Value'), 'on')
    config.upsert.mockRejectedValueOnce(new Error('upsert boom'))
    await user.click(screen.getByRole('button', { name: 'Save Configuration' }))
    expect(showErrorToast).toHaveBeenCalledWith('upsert boom')
    config.upsert.mockRejectedValueOnce('plain')
    await user.click(screen.getByRole('button', { name: 'Save Configuration' }))
    expect(showErrorToast).toHaveBeenLastCalledWith('Save failed')
  })

  it('shows the pending upsert label', () => {
    config.upsertPending = true
    render(<ConfigPanel />)
    expect(screen.getByRole('button', { name: 'Saving…' })).toBeDisabled()
  })
})
