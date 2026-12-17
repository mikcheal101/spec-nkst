import { PlusIcon } from '../../../components/icons'

export interface MembersHeaderProps {
  title: string
  description: string
  canCreate: boolean
  addLabel: string
  onAdd: (opener: HTMLElement | null) => void
}

/** Page title row with the fail-closed add-member action. */
export function MembersHeader(props: MembersHeaderProps) {
  return (
    <div className="page-header flex flex-wrap items-start justify-between gap-4">
      <div>
        <h1 className="page-title text-2xl font-semibold tracking-tight text-ink">{props.title}</h1>
        <p className="mt-1 text-sm text-ink-secondary">{props.description}</p>
      </div>
      {props.canCreate && (
        <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-accent-strong bg-accent-strong text-on-accent shadow-sm hover:bg-accent-strong" onClick={(e) => props.onAdd(e.currentTarget)}><PlusIcon size={14} /> {props.addLabel}</button>
      )}
    </div>
  )
}
