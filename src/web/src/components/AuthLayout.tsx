import { useTranslation } from 'react-i18next'
import type { ReactNode } from 'react'

interface AuthLayoutProps {
  title: string
  children: ReactNode
}

const features = [
  { key: 'nav.members', icon: 'M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM23 21v-2a4 4 0 0 0-3-3.87M16 3.13a4 4 0 0 1 0 7.75' },
  { key: 'nav.churches', icon: 'M3 21h18M5 21V7l7-4 7 4v14M9 21v-6h6v6M10 9h.01M14 9h.01' },
  { key: 'nav.contributions', icon: 'M2 7h20v10H2zM12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM6 12h.01M18 12h.01' },
  { key: 'nav.projects', icon: 'M8 2v4M16 2v4M3 10h18M5 4h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z' },
  { key: 'nav.announcements', icon: 'M3 11v2a1 1 0 0 0 1 1h2l4 4V6L6 10H4a1 1 0 0 0-1 1zM15 8a5 5 0 0 1 0 8M18 5a9 9 0 0 1 0 14' },
  { key: 'nav.admins', icon: 'M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10zM9 12l2 2 4-4' },
]

/**
 * Split auth composition from reference/003.jpeg: a branded navy→cyan panel
 * carrying product identity and feature signals beside the credential card.
 * Collapses to one column below the md breakpoint.
 */
export default function AuthLayout({ title, children }: AuthLayoutProps) {
  const { t } = useTranslation()
  return (
    <div data-testid="auth-layout" className="min-h-screen bg-page auth-page">
      <div className="grid min-h-screen md:grid-cols-[45fr_55fr]">
        <section className="relative hidden flex-col justify-between overflow-hidden bg-gradient-to-br from-brand-panel-from to-brand-panel-to p-10 text-white md:flex lg:p-14">
          <div
            aria-hidden="true"
            className="pointer-events-none absolute inset-0 opacity-10 [background-image:radial-gradient(currentColor_1px,transparent_1px)] [background-size:18px_18px]"
          />
          <div className="relative">
            <div className="text-2xl font-bold tracking-tight">ChurchMS</div>
            <div className="mt-1 text-[11px] uppercase tracking-[0.32em] text-white/70">{t('app.subtitle')}</div>

            <div className="mt-10 flex justify-center">
              <div className="flex h-24 w-24 items-center justify-center rounded-full bg-white text-4xl text-brand-panel-from shadow-overlay">
                ✝
              </div>
            </div>

            <p className="mt-8 text-center text-[11px] font-semibold uppercase tracking-[0.32em] text-white/80">
              {t('app.tagline')}
            </p>

            <div className="mt-7 grid grid-cols-3 gap-px overflow-hidden rounded-xl border border-white/20 bg-white/15 backdrop-blur">
              {features.map((feature) => (
                <div
                  key={feature.key}
                  className="flex flex-col items-center justify-center gap-2 bg-white/5 px-3 py-5 text-center"
                >
                  <svg
                    aria-hidden="true"
                    viewBox="0 0 24 24"
                    width="22"
                    height="22"
                    fill="none"
                    stroke="currentColor"
                    strokeWidth="1.6"
                    strokeLinecap="round"
                    strokeLinejoin="round"
                    className="text-white/90"
                  >
                    <path d={feature.icon} />
                  </svg>
                  <span className="text-xs font-medium text-white/90">{t(feature.key)}</span>
                </div>
              ))}
            </div>
          </div>

          <p className="relative max-w-sm text-xs leading-relaxed text-white/70">
            {t('dashboard.description')}
          </p>
        </section>

        <section className="flex items-center justify-center p-5 sm:p-10">
          <div className="w-full max-w-md rounded-card border border-line bg-surface p-7 shadow-overlay auth-card sm:p-9">
            <div className="mb-6 text-center auth-header">
              <div className="mx-auto mb-3 flex h-12 w-12 items-center justify-center rounded-full bg-accent/10 text-xl text-accent-strong auth-cross">
                ✝
              </div>
              <h1 className="text-2xl font-bold tracking-tight text-ink">ChurchMS</h1>
              <p className="mt-1 text-sm text-ink-secondary">{t('app.subtitle')}</p>
            </div>
            <h2 className="mb-6 text-center text-xl font-semibold text-ink">{title}</h2>
            {children}
          </div>
        </section>
      </div>
    </div>
  )
}
