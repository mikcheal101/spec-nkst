import { render, screen } from '@testing-library/react'

const state = { pending: false }

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key }),
}))
vi.mock('../hooks/useAuth', () => ({
  useChangePassword: () => ({ mutateAsync: vi.fn(), isPending: state.pending }),
}))
vi.mock('../services/api', () => ({ authApi: { stepUp: vi.fn() } }))
vi.mock('../shared/utils/swal', () => ({ showSuccessToast: vi.fn(), showErrorToast: vi.fn() }))

import SecurityForm from './Profile.securityForm'

// Covers the pending branch of the save button.
describe('SecurityForm save state', () => {
  it('shows the update action when idle', () => {
    state.pending = false
    render(<SecurityForm />)
    expect(screen.getByRole('button', { name: 'profile.updatePassword' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'profile.updatePassword' })).toBeEnabled()
  })

  it('shows the saving state and locks the button when pending', () => {
    state.pending = true
    render(<SecurityForm />)
    expect(screen.getByRole('button', { name: 'common.saving' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'common.saving' })).toBeDisabled()
  })
})
