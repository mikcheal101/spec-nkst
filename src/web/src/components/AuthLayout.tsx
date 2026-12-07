import { useTranslation } from 'react-i18next'
import type { ComponentType, ReactNode } from 'react'
import {
  FeatureMembersIcon,
  FeatureChurchesIcon,
  FeatureContributionsIcon,
  FeatureProjectsIcon,
  FeatureAnnouncementsIcon,
  FeatureAdminsIcon,
  BrandCrossIcon,
  type IconProps,
} from './icons'

interface AuthLayoutProps {
  title: string
  children: ReactNode
}

const features: { key: string; icon: ComponentType<IconProps> }[] = [
  { key: 'nav.members', icon: FeatureMembersIcon },
  { key: 'nav.churches', icon: FeatureChurchesIcon },
  { key: 'nav.contributions', icon: FeatureContributionsIcon },
  { key: 'nav.projects', icon: FeatureProjectsIcon },
  { key: 'nav.announcements', icon: FeatureAnnouncementsIcon },
  { key: 'nav.admins', icon: FeatureAdminsIcon },
]

/**
 * Split auth composition from reference/003.jpeg: a branded navy→cyan panel
 * carrying product identity and feature signals beside the credential card.
 * Collapses to one column below the md breakpoint.
 */
export default function AuthLayout({ title, children }: AuthLayoutProps) {
  const { t } = useTranslation()
  return (
    <div data-testid="auth-layout" className="min-h-screen w-full max-w-full overflow-x-clip bg-page auth-page">
      <div className="grid min-h-screen w-full max-w-full min-w-0 overflow-x-clip md:grid-cols-auth">
        <section aria-label={t('app.subtitle')} className="relative hidden min-w-0 max-w-full flex-col justify-between overflow-hidden overflow-x-clip bg-gradient-to-br from-brand-panel-from to-brand-panel-to p-10 break-words text-white md:flex lg:p-14">
          <div
            aria-hidden="true"
            className="pointer-events-none absolute inset-0 opacity-10 bg-dot-matrix"
          />
          <div className="relative min-w-0 max-w-full">
            <div className="max-w-full min-w-0 text-2xl font-bold tracking-tight break-words whitespace-normal">ChurchMS</div>
            <div className="mt-1 max-w-full min-w-0 text-label uppercase tracking-display break-words whitespace-normal text-white/70">{t('app.subtitle')}</div>

            <div className="mt-10 flex min-w-0 max-w-full flex-wrap justify-center">
              <div className="flex h-24 w-24 max-w-full shrink-0 items-center justify-center rounded-full bg-white text-4xl text-brand-panel-from shadow-overlay">
                <BrandCrossIcon size={36} />
              </div>
            </div>

            <p className="mt-8 max-w-full min-w-0 text-center text-label font-semibold uppercase tracking-display break-words whitespace-normal text-white/80">
              {t('app.tagline')}
            </p>

            <div className="mt-7 grid min-w-0 max-w-full grid-cols-3 gap-px overflow-hidden rounded-xl border border-white/20 bg-white/15 backdrop-blur">
              {features.map((feature) => (
                <div
                  key={feature.key}
                  className="flex min-w-0 max-w-full flex-col flex-wrap items-center justify-center gap-2 bg-white/5 px-3 py-5 text-center break-words"
                >
                  <feature.icon size={22} className="max-w-full shrink-0 text-white/90" />
                  <span className="min-w-0 max-w-full text-xs font-medium break-words whitespace-normal leading-snug text-white/90">{t(feature.key)}</span>
                </div>
              ))}
            </div>
          </div>

          <p className="relative mt-8 min-w-0 max-w-full text-xs leading-relaxed break-words whitespace-normal text-white/70">
            {t('dashboard.description')}
          </p>
        </section>

        <main aria-labelledby="auth-page-title" className="flex min-w-0 w-full max-w-full items-center justify-center overflow-x-clip p-5 sm:p-10">
          <div className="w-full max-w-full min-w-0 overflow-x-clip rounded-card border border-line bg-surface p-7 shadow-overlay auth-card break-words sm:max-w-md sm:p-9">
            <div className="mb-6 min-w-0 max-w-full text-center break-words auth-header">
              <div className="mx-auto mb-3 flex h-12 w-12 max-w-full shrink-0 items-center justify-center rounded-full bg-accent/10 text-xl text-accent-strong auth-cross">
                <BrandCrossIcon size={20} />
              </div>
              <p className="min-w-0 max-w-full text-2xl font-bold tracking-tight break-words whitespace-normal text-ink">ChurchMS</p>
              <p className="mt-1 min-w-0 max-w-full text-sm break-words whitespace-normal text-ink-secondary">{t('app.subtitle')}</p>
            </div>
            <h1 id="auth-page-title" className="mb-6 min-w-0 max-w-full text-center text-xl font-semibold break-words whitespace-normal text-ink">{title}</h1>
            <div className="min-w-0 max-w-full break-words">
            {children}
            </div>
          </div>
        </main>
      </div>
    </div>
  )
}
