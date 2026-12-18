import {
  ArrowLeftIcon, EditIcon, FacebookBrandIcon,
  MailIcon, PhoneIcon, TrashIcon,
} from '../../../components/icons'
import { StatusBadge } from './PersonDetailPrimitives'

export interface PersonDetailHeroProps {
  crumbLabel: string
  fullName: string
  initials: string
  age: number | null
  gender?: string
  contactEmail?: string
  contactPhone?: string
  churchName?: string
  churchId: string | number | null
  canEdit: boolean
  canDelete: boolean
  onGoBack: () => void
  onChurch: (id: string | number) => void
  onEdit: () => void
  onDelete: () => void
}

export function PersonDetailHero(props: PersonDetailHeroProps) {
  const { contactEmail, contactPhone, churchName, churchId } = props
  return (
    <>
      <nav aria-label="Breadcrumb" className="flex items-center gap-1.5 mb-5 text-caption">
        <button className="border-0 bg-none p-0 text-accent-strong text-inherit font-medium cursor-pointer inline-flex items-center gap-1"onClick={props.onGoBack}
        >
          <ArrowLeftIcon size={16} /> {props.crumbLabel}
        </button>
        <span className="text-ink-muted">/</span>
        <span className="text-ink-secondary font-medium">{props.fullName}</span>
      </nav>

      <div className="rounded-control border border-line mb-6 overflow-hidden">
        <div className="p-6 bg-white border-b border-line">
          <div className="flex flex-wrap items-center gap-4">
            <div className="flex items-center justify-center w-13 h-13 rounded-full bg-avatar-brand text-white text-xl font-bold shrink-0 shadow-pop">
              {props.initials}
            </div>
            <div className="flex-1 min-w-48">
              <h1 className="text-title font-bold m-0 text-ink leading-tight">
                {props.fullName}
              </h1>
              <div className="flex items-center gap-2 mt-1.5 flex-wrap">
                <StatusBadge active label="Member" />
                {props.age !== null && (
                  <span className="text-caption text-ink-muted">
                    {props.age} years old
                  </span>
                )}
                <span className="text-caption text-ink-muted">
                  {props.gender}
                </span>
              </div>
            </div>
            <div className="flex items-center gap-1.5 shrink-0">
              {props.canEdit && (
                <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted px-3 py-1.5 text-xs" onClick={props.onEdit}>
                  <EditIcon size={14} /> Edit
                </button>
              )}
              {props.canDelete && (
                <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted px-3 py-1.5 text-xs text-danger!" onClick={props.onDelete}>
                  <TrashIcon size={14} /> Delete
                </button>
              )}
            </div>
          </div>
        </div>

        {(contactEmail || contactPhone || churchName) && (
          <div className="flex gap-6 flex-wrap px-6 py-2.5 bg-page">
            {contactEmail && (
              <a href={`mailto:${contactEmail}`} className="inline-flex items-center gap-1.5 text-caption text-ink-secondary no-underline">
                <span className="text-ink-muted flex"><MailIcon size={14} /></span>
                {contactEmail}
              </a>
            )}
            {contactPhone && (
              <a href={`tel:${contactPhone}`} className="inline-flex items-center gap-1.5 text-caption text-ink-secondary no-underline">
                <span className="text-ink-muted flex"><PhoneIcon size={14} /></span>
                {contactPhone}
              </a>
            )}
            {churchName && (
              <span className="inline-flex items-center gap-1.5 text-caption text-ink-secondary">
                <span className="text-ink-muted flex"><FacebookBrandIcon size={14} /></span>
                {churchId ? (
                  <button className="border-0 bg-none p-0 text-accent-strong font-medium text-inherit cursor-pointer"onClick={() => props.onChurch(churchId)}
                  >
                    {churchName}
                  </button>
                ) : churchName}
              </span>
            )}
          </div>
        )}
      </div>
    </>
  )
}
