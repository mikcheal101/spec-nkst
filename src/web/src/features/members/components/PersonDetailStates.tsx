import { ArrowLeftIcon, UserIcon } from '../../../components/icons'
import Skeleton from '../../../shared/components/Skeleton'

export function PersonDetailLoading() {
  return (
    <div className="max-w-detail mx-auto p-6">
      <div className="flex items-center gap-1.5 mb-5 text-caption">
        <Skeleton width={80} height={14} />
      </div>
      <div className="rounded-control border border-line mb-6 overflow-hidden">
        <div className="p-6 bg-white border-b border-line">
          <div className="flex items-center gap-4">
            <Skeleton.Circle size={52} />
            <div className="flex-1 min-w-0">
              <Skeleton width="200px" height={22} className="mb-2"/>
              <Skeleton width="120px" height={14} />
            </div>
          </div>
        </div>
      </div>
      <div className="grid gap-4 lg:grid-cols-3">
        <div className="flex flex-col gap-4">
          <Skeleton.Card rows={4} />
          <Skeleton.Card rows={3} />
        </div>
        <div className="flex flex-col gap-4">
          <Skeleton.Card rows={3} />
          <Skeleton.Card rows={5} />
        </div>
      </div>
    </div>
  )
}

export function PersonDetailNotFound({ kindLabel, onGoBack }: { kindLabel: string; onGoBack: () => void }) {
  return (
    <div className="max-w-detail mx-auto p-8">
      <div className="text-center px-4 py-20">
        <div className="w-12 h-12 rounded-full bg-page mx-auto mt-0 mb-3 flex items-center justify-center text-ink-muted">
          <UserIcon size={14} />
        </div>
        <h1 className="text-base font-semibold mb-1 text-ink">
          Member not found
        </h1>
        <p className="text-caption text-ink-muted mb-5">
          This member may have been removed or the link is incorrect.
        </p>
        <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={onGoBack}>
          <ArrowLeftIcon size={16} /> Back to {kindLabel}
        </button>
      </div>
    </div>
  )
}
