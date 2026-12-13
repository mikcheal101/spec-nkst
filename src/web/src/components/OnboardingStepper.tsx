import { CheckIcon } from './icons'

// One step in the onboarding flow.
export interface OnboardingStep {
  id: string
  label: string
  state: 'completed' | 'active' | 'pending'
}

interface OnboardingStepperProps {
  steps: OnboardingStep[]
}

// Find the active position for the announcement.
function activePosition(steps: OnboardingStep[]): number {
  const found = steps.findIndex((step) => step.state === 'active')
  if (found >= 0) return found + 1
  const done = steps.filter((step) => step.state === 'completed').length
  return Math.min(done + 1, Math.max(steps.length, 1))
}

// Horizontal progress bar with one marker per step.
export default function OnboardingStepper({ steps }: OnboardingStepperProps) {
  const total = steps.length
  const active = activePosition(steps)
  const done = steps.filter((step) => step.state === 'completed').length
  const value = total > 0 ? Math.round((done / total) * 100) : 0
  return (
    <nav aria-label="Onboarding progress" data-testid="onboarding-stepper" className="w-full max-w-full min-w-0 overflow-x-clip">
      <div role="progressbar" aria-valuenow={value} aria-valuemin={0} aria-valuemax={100} aria-label="Onboarding progress" className="h-1 w-full max-w-full overflow-hidden rounded bg-line" >
        <div className="h-full bg-accent transition-all" style={{ width: `${value}%` }} />
      </div>
      <ol className="mt-2 flex w-full max-w-full min-w-0 flex-wrap items-center gap-2">
        {steps.map((step, index) => (
          <li
            key={step.id}
            data-testid={`onboarding-step-${step.id}`}
            aria-current={step.state === 'active' ? 'step' : undefined}
            className="flex min-w-0 max-w-full flex-1 items-center gap-2"
          >
            <span aria-hidden="true" className="flex h-6 w-6 shrink-0 items-center justify-center rounded-full border border-line text-xs font-medium">
              {step.state === 'completed' ? <CheckIcon size={12} /> : (index + 1)}
            </span>
            <strong className="min-w-0 max-w-full break-words whitespace-normal text-sm">{step.label}</strong>
          </li>
        ))}
      </ol>
      <p data-testid="onboarding-stepper-position" aria-live="polite" className="sr-only">
        {`Step ${active} of ${total}`}
      </p>
    </nav>
  )
}
