import { ArrowLeftIcon, FacebookBrandIcon, UserIcon } from '../../../components/icons'
import Skeleton from '../../../shared/components/Skeleton'
import type { PersonReadonlyModel } from '../hooks/usePersonDetail'
import { Card, Field, Muted } from './PersonDetailPrimitives'

export interface PersonDetailReadonlyProps {
  model: PersonReadonlyModel
  unavailableLabel: string
  onGoBack: () => void
}

export function PersonDetailReadonly({ model, unavailableLabel, onGoBack }: PersonDetailReadonlyProps) {
  if (model.loading) {
    return (
      <div className="max-w-detail mx-auto p-6">
        <Skeleton.Card rows={4} />
      </div>
    )
  }
  if (model.unavailable) {
    return (
      <div className="max-w-detail mx-auto p-8 text-center">
        <h1 className="text-base font-semibold">{unavailableLabel}</h1>
        <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={onGoBack}>
          <ArrowLeftIcon size={16} /> Back to Members
        </button>
      </div>
    )
  }
  return (
    <div className="max-w-detail mx-auto p-6">
      <nav aria-label="Breadcrumb" className="flex items-center gap-1.5 mb-5 text-caption">
        <button className="border-0 bg-none p-0 text-accent-strong text-inherit font-medium cursor-pointer inline-flex items-center gap-1"onClick={onGoBack}
        >
          <ArrowLeftIcon size={16} /> Members
        </button>
        <span className="text-ink-muted">/</span>
        <span className="text-ink-secondary font-medium">{model.displayName}</span>
      </nav>

      <div className="rounded-control border border-line mb-6 overflow-hidden">
        <div className="p-6 bg-white border-b border-line">
          <h1 className="text-title font-bold m-0">{model.displayName}</h1>
          <p role="status" className="mt-1.5 text-caption text-ink-muted">
            {model.heading}
          </p>
        </div>
        <div className="grid grid-cols-2 gap-4 px-6 py-4">
          <Card icon={<UserIcon size={14} />} title="Personal Information">
            {model.username && <Field label="Username" value={model.username} />}
            {model.gender && <Field label="Gender" value={model.gender} />}
            {model.address && <Field label="Address" value={model.address} />}
          </Card>
          <Card icon={<FacebookBrandIcon size={14} />} title="Contact &amp; Affiliation">
            <Field label="Email" value={model.email || <Muted text="Not provided" />} />
            <Field label="Phone" value={model.phone || <Muted text="Not provided" />} />
            <Field label="Church" value={model.churchName || <Muted text="Not assigned" />} />
          </Card>
        </div>
      </div>
    </div>
  )
}
