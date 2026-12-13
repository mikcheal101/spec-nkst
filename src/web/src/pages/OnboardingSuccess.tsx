import { useTranslation } from 'react-i18next'
import { useNavigate } from 'react-router-dom'

interface OnboardingSuccessProps {
  target: string
  fullName: string
  email: string
  phoneNumber: string
}

// End state after a saved profile.
export default function OnboardingSuccess({ target, fullName, email, phoneNumber }: OnboardingSuccessProps) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  return (
    <div className="rounded-md border px-4 py-3 text-sm leading-relaxed border-success/25 bg-success-surface text-success" role="status" data-testid="onboarding-success">
      <strong>{t('onboarding.success.title')}</strong>
      <p>{t('onboarding.success.description')}</p>
      <dl className="rounded-card border border-line bg-surface p-5 shadow-card">
        <dt>{t('onboarding.fields.fullName')}</dt><dd>{fullName}</dd>
        <dt>{t('onboarding.fields.email')}</dt><dd>{email}</dd>
        <dt>{t('onboarding.fields.phoneNumber')}</dt><dd>{phoneNumber}</dd>
      </dl>
      <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" onClick={() => navigate(target, { replace: true })}>
        {t('onboarding.success.continue')}
      </button>
    </div>
  )
}
