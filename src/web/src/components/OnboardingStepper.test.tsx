import { render, screen } from '@testing-library/react'
import OnboardingStepper from './OnboardingStepper'

function twoSteps() {
  return [
    { id: 'password', label: 'Password', state: 'completed' as const },
    { id: 'profile', label: 'Profile', state: 'active' as const },
  ]
}

describe('OnboardingStepper', () => {
  it('shows each step label in a horizontal bar', () => {
    render(<OnboardingStepper steps={twoSteps()} />)
    expect(screen.getByText('Password')).toBeInTheDocument()
    expect(screen.getByText('Profile')).toBeInTheDocument()
    expect(screen.getByRole('list')).toBeInTheDocument()
  })

  it('marks done steps and the active step', () => {
    const { container } = render(<OnboardingStepper steps={twoSteps()} />)
    expect(screen.getByTestId('onboarding-step-password')).toHaveTextContent('Password')
    expect(screen.getByTestId('onboarding-step-profile')).toHaveAttribute('aria-current', 'step')
    expect(container.querySelector('svg')).not.toBeNull()
  })

  it('announces the active position as Step X of Y', () => {
    render(<OnboardingStepper steps={twoSteps()} />)
    expect(screen.getByTestId('onboarding-stepper-position')).toHaveTextContent('Step 2 of 2')
  })

  it('accepts more steps without code change', () => {
    render(
      <OnboardingStepper
        steps={[
          { id: 'password', label: 'Password', state: 'completed' },
          { id: 'profile', label: 'Profile', state: 'completed' },
          { id: 'review', label: 'Review', state: 'active' },
        ]}
      />,
    )
    expect(screen.getByTestId('onboarding-stepper-position')).toHaveTextContent('Step 3 of 3')
    expect(screen.getByTestId('onboarding-step-review')).toHaveAttribute('aria-current', 'step')
  })

  it('keeps zero overflow at 375 px width', () => {
    render(
      <div style={{ width: '375px' }}>
        <OnboardingStepper steps={twoSteps()} />
      </div>,
    )
    const bar = screen.getByTestId('onboarding-stepper')
    expect(bar.className).toMatch(/max-w-full/)
    expect(bar.className).toMatch(/overflow/)
    expect(bar.scrollWidth).toBeLessThanOrEqual(375)
  })
})
