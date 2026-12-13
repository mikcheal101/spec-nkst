import { render, screen } from '@testing-library/react'
import OnboardingStepper from './OnboardingStepper'

// Cover fallback path with no active step.
describe('OnboardingStepper fallback', () => {
  it('shows last position when all steps are done', () => {
    render(
      <OnboardingStepper
        steps={[
          { id: 'password', label: 'Password', state: 'completed' },
          { id: 'profile', label: 'Profile', state: 'completed' },
        ]}
      />,
    )
    expect(screen.getByTestId('onboarding-stepper-position')).toHaveTextContent('Step 2 of 2')
  })

  it('shows first position when no step is done', () => {
    render(
      <OnboardingStepper
        steps={[
          { id: 'password', label: 'Password', state: 'pending' },
          { id: 'profile', label: 'Profile', state: 'pending' },
        ]}
      />,
    )
    expect(screen.getByTestId('onboarding-stepper-position')).toHaveTextContent('Step 1 of 2')
  })

  it('shows zero progress for an empty list', () => {
    render(<OnboardingStepper steps={[]} />)
    expect(screen.getByRole('progressbar')).toHaveAttribute('aria-valuenow', '0')
    expect(screen.getByTestId('onboarding-stepper-position')).toHaveTextContent('Step 1 of 0')
  })
})
