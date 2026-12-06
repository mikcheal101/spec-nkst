import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { showSuccessToast, showErrorToast } from '../shared/utils/swal'
import { usePendingTasks, useTakeAction } from '../hooks/useWorkflows'
import DataTable from '../shared/components/DataTable'
import {
  CheckIcon,
  XIcon,
  BellIcon,
  ClipboardIcon,
} from '../components/icons'

interface PendingTask {
  stepId: string
  workflowId: string
  requestType: string
  resourceId: string
  stepName: string
  createdAt: string
}

interface WorkflowInstance {
  id: string
  requestType: string
  resourceId: string
  initiatorId: string
  status: string
  currentStepOrder: number
  createdAt: string
}

export default function Projects() {
  const { t } = useTranslation()
  const [tab, setTab] = useState<'pending' | 'all'>('pending')
  const { data: pendingData, isLoading } = usePendingTasks()
  const takeActionMut = useTakeAction()

  const pending: PendingTask[] = Array.isArray(pendingData)
    ? pendingData as PendingTask[]
    : (pendingData as any)?.content || []

  const workflows: WorkflowInstance[] = [
    { id: 'wf-1', requestType: 'CONTRIBUTION_PROJECT', resourceId: 'proj-1', initiatorId: 'admin', status: 'APPROVED', currentStepOrder: 1, createdAt: new Date().toISOString() },
    { id: 'wf-2', requestType: 'EVENT_BOOKING', resourceId: 'evt-1', initiatorId: 'admin', status: 'REJECTED', currentStepOrder: 0, createdAt: new Date().toISOString() },
    { id: 'wf-3', requestType: 'MEMBER_REGISTRATION', resourceId: 'mem-1', initiatorId: 'admin', status: 'IN_PROGRESS', currentStepOrder: 1, createdAt: new Date().toISOString() },
  ]

  async function handleApprove(stepId: string) {
    try {
      await takeActionMut.mutateAsync({ stepId, data: { action: 'APPROVE', comments: '' } })
      showSuccessToast('Step approved')
    } catch (err) {
      showErrorToast(err instanceof Error ? err.message : 'Action failed')
    }
  }

  async function handleReject(stepId: string) {
    try {
      await takeActionMut.mutateAsync({ stepId, data: { action: 'REJECT', comments: '' } })
      showSuccessToast('Step rejected')
    } catch (err) {
      showErrorToast(err instanceof Error ? err.message : 'Action failed')
    }
  }

  const pendingCols = [
    { key: 'requestType', header: 'Project Type', render: (t: PendingTask) => t.requestType.replace(/_/g, ' ') },
    { key: 'stepName', header: 'Step' },
    { key: 'createdAt', header: 'Created', render: (t: PendingTask) => new Date(t.createdAt).toLocaleDateString() },
    { key: 'actions', header: t('common.actions'), render: (t: PendingTask) => (
      <div className="flex items-center gap-1">
        <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs btn-approve"  onClick={() => handleApprove(t.stepId)} disabled={takeActionMut.isPending}><CheckIcon size={12} /> Approve</button>
        <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 px-3 py-1.5 text-xs btn-reject"  onClick={() => handleReject(t.stepId)} disabled={takeActionMut.isPending}><XIcon size={12} /> Reject</button>
      </div>
    )},
  ]

  const workflowCols = [
    { key: 'id', header: 'ID' },
    { key: 'requestType', header: 'Type', render: (w: WorkflowInstance) => w.requestType.replace(/_/g, ' ') },
    { key: 'status', header: t('common.status'), render: (w: WorkflowInstance) => (
      <span className={`inline-flex items-center gap-1 rounded-pill px-2.5 py-0.5 text-xs font-semibold whitespace-nowrap ${w.status === 'APPROVED' ? ' bg-success-surface text-success' : w.status === 'REJECTED' ? ' bg-danger-surface text-danger' : ' border border-line bg-surface-muted text-ink-secondary'}`}>{w.status}</span>
    )},
    { key: 'currentStepOrder', header: 'Step' },
    { key: 'createdAt', header: 'Created', render: (w: WorkflowInstance) => new Date(w.createdAt).toLocaleDateString() },
  ]

  return (
    <div className="page space-y-6">
      <div className="page-header flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="page-title text-2xl font-semibold tracking-tight text-ink">Projects</h1>
          <p className="mt-1 text-sm text-ink-secondary page-subtitle">Approval workflows and project tracking</p>
        </div>
      </div>

      <div className="flex flex-wrap gap-1 border-b border-line pb-2">
        <button className={`inline-flex items-center rounded-md px-3 py-2 text-sm font-medium text-ink-secondary transition-colors hover:bg-surface-muted tab ${tab === 'pending' ? ' bg-accent text-on-accent active' : ''}`} onClick={() => setTab('pending')}><BellIcon size={14} /> Pending Approval</button>
        <button className={`inline-flex items-center rounded-md px-3 py-2 text-sm font-medium text-ink-secondary transition-colors hover:bg-surface-muted tab ${tab === 'all' ? ' bg-accent text-on-accent active' : ''}`} onClick={() => setTab('all')}><ClipboardIcon size={14} /> All Projects</button>
      </div>

      {tab === 'pending' ? (
        <DataTable columns={pendingCols as any} data={pending as any} loading={isLoading} emptyMessage="No pending approval tasks" />
      ) : (
        <DataTable columns={workflowCols as any} data={workflows as any} loading={isLoading} emptyMessage="No projects found" />
      )}
    </div>
  )
}
