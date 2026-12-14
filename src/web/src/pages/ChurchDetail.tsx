import { useState, useMemo } from 'react'
import { useParams, useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { useAuth } from '../context/AuthContext'
import { useChurch, useSubChurches, useSubChurchAdminAssignments } from '../hooks/useChurches'
import { useChurchMembers } from '../hooks/usePeople'
import type { Church, Person, PositionHolder, SubChurchAdminAssignmentResponse } from '../services/api'
import ConfirmDialog from '../shared/components/ConfirmDialog'
import { useChurchActions, type PositionKey } from './useChurchDetail'
import { AdminAssignmentsCard } from './ChurchDetailAdminTable'
import ChurchDetailSummary, { PositionTables, SubChurchesCard, MembersCard, EditPositionModal } from './ChurchDetailSummary'
import { AssignPersonModal, LoadingView, NotFoundView } from './ChurchDetailAssignModal'
import { ArrowLeftIcon } from '../components/icons'

const POSITIONS = ['pastors', 'elders', 'deacons'] as const
const positionPerms: Record<PositionKey, string> = { pastors: 'can_read_pastor', elders: 'can_read_elders', deacons: 'can_read_deacons' }
export type DetailActions = ReturnType<typeof useChurchActions>
function PositionDialogs({ target, excludeIds, holder, actions, onCloseTarget, onCloseHolder }: {
  target: PositionKey | null
  excludeIds: Set<number>
  holder: { holder: PositionHolder; key: PositionKey } | null
  actions: DetailActions
  onCloseTarget: () => void
  onCloseHolder: () => void
}) {
  return (
    <>
      {target && (
        <AssignPersonModal
          title={target.charAt(0).toUpperCase() + target.slice(1)}
          excludeIds={excludeIds}
          onAssign={(person) => actions.assignPosition(target, person)}
          onClose={onCloseTarget}
        />
      )}
      {holder && (
        <EditPositionModal
          holder={holder.holder}
          onSave={(updated) => actions.editPosition(holder.key, updated)}
          onClose={onCloseHolder}
        />
      )}
    </>
  )
}
function AdminAssignDialogs({ showAssign, adminExclude, changeTarget, changeExclude, actions, onCloseAssign, onCloseChange }: {
  showAssign: boolean
  adminExclude: Set<number>
  changeTarget: SubChurchAdminAssignmentResponse | null
  changeExclude: Set<number>
  actions: DetailActions
  onCloseAssign: () => void
  onCloseChange: () => void
}) {
  return (
    <>
      {showAssign && (
        <AssignPersonModal
          title="Sub-Church Administrator"
          excludeIds={adminExclude}
          onAssign={(person) => actions.assignAdmin(person, onCloseAssign)}
          onClose={onCloseAssign}
          requireLinkedUser
          toastOnAssign={false}
        />
      )}
      {changeTarget && (
        <AssignPersonModal
          title={`Change Assignment #${changeTarget.assignmentId}`}
          excludeIds={changeExclude}
          onAssign={(person) => actions.changeAdmin(person, changeTarget, onCloseChange)}
          onClose={onCloseChange}
          requireLinkedUser
          toastOnAssign={false}
        />
      )}
    </>
  )
}
function AdminDialogs({ showAssign, adminExclude, changeTarget, changeExclude, removeTarget, actions, onCloseAssign, onCloseChange, onCloseRemove, onConfirmRemove }: {
  showAssign: boolean
  adminExclude: Set<number>
  changeTarget: SubChurchAdminAssignmentResponse | null
  changeExclude: Set<number>
  removeTarget: SubChurchAdminAssignmentResponse | null
  actions: DetailActions
  onCloseAssign: () => void
  onCloseChange: () => void
  onCloseRemove: () => void
  onConfirmRemove: () => void
}) {
  return (
    <>
      <AdminAssignDialogs showAssign={showAssign} adminExclude={adminExclude} changeTarget={changeTarget} changeExclude={changeExclude} actions={actions} onCloseAssign={onCloseAssign} onCloseChange={onCloseChange} />
      <ConfirmDialog
        open={!!removeTarget}
        title="Remove Administrator Assignment"
        message={removeTarget ? `Remove assignment for user ${removeTarget.assigneeUserId} from this sub-church?` : ''}
        onConfirm={onConfirmRemove}
        onCancel={onCloseRemove}
        confirmLabel="Remove"
        danger
        loading={actions.removePending}
      />
    </>
  )
}
function DetailBreadcrumb({ name, onBack }: { name: string; onBack: () => void }) {
  return (
    <nav aria-label="Breadcrumb" className="cd-breadcrumb flex min-w-0 max-w-full flex-nowrap items-center gap-2 overflow-x-clip text-xs text-ink-muted">
      <button className="cd-breadcrumb-link inline-flex shrink-0 items-center gap-1 whitespace-nowrap text-info hover:underline" onClick={onBack}>
        <ArrowLeftIcon size={14} /> Churches
      </button>
      <span className="cd-breadcrumb-sep shrink-0 text-line-strong">/</span>
      <span className="cd-breadcrumb-current truncate font-medium text-ink">{name}</span>
    </nav>
  )
}
function DetailBody({ church, membersList, subChurches, canManage, adminAssignments, assignmentsLoading, setters }: { church: Church; membersList: Person[]; subChurches: Church[]; canManage: boolean; adminAssignments: SubChurchAdminAssignmentResponse[]; assignmentsLoading: boolean; setters: { assign: (k: PositionKey) => void; edit: (key: PositionKey, holder: PositionHolder) => void; remove: (key: PositionKey, holder: PositionHolder) => void; viewChurch: (c: Church) => void; viewMember: (p: Person) => void; showAdmin: () => void; change: (a: SubChurchAdminAssignmentResponse) => void; removeAdmin: (a: SubChurchAdminAssignmentResponse) => void } }) {
  const { user } = useAuth()
  const churchAdmin = useMemo(() => membersList.find((m) => m.admin), [membersList])
  const visible = POSITIONS.filter((key) => user?.permissions?.includes(positionPerms[key]))
  const adminName = churchAdmin ? `${churchAdmin.firstName} ${churchAdmin.lastName}` : null
  return (
    <>
      <ChurchDetailSummary church={church} adminName={adminName} memberCount={membersList.length} subCount={subChurches.length} />
      <div className="grid min-w-0 max-w-full gap-4 lg:grid-cols-2 cd-tables">
        <PositionTables church={church} visible={visible} onAdd={setters.assign} onEdit={setters.edit} onRemove={setters.remove} />
        {user?.permissions?.includes('can_read_church') && <SubChurchesCard churches={subChurches} onView={setters.viewChurch} />}
        {canManage && <AdminAssignmentsCard assignments={adminAssignments} loading={assignmentsLoading} onAssign={setters.showAdmin} onChange={setters.change} onRemove={setters.removeAdmin} />}
        {user?.permissions?.includes('can_read_members') && <MembersCard members={membersList} onView={setters.viewMember} />}
      </div>
    </>
  )
}
export default function ChurchDetail() {
  const { t } = useTranslation()
  const { hasPermission } = useAuth()
  const { id } = useParams<{ id: string }>()
  const navigate = useNavigate()
  const churchId = id ? Number(id) : null
  const { data: church, isLoading: churchLoading } = useChurch(churchId)
  const { data: subChurches = [] } = useSubChurches(churchId)
  const { data: membersPage } = useChurchMembers(churchId)
  const membersList = membersPage?.content ?? []
  const canManage = hasPermission(['CHURCHES:UPDATE', 'CHURCH:UPDATE'])
  const { data: adminAssignments = [], isLoading: assignmentsLoading } = useSubChurchAdminAssignments(churchId, canManage)
  const actions = useChurchActions(church ?? null, churchId)
  const [assignTarget, setAssignTarget] = useState<PositionKey | null>(null)
  const [editHolder, setEditHolder] = useState<{ holder: PositionHolder; key: PositionKey } | null>(null)
  const [showAssignAdmin, setShowAssignAdmin] = useState(false)
  const [changeTarget, setChangeTarget] = useState<SubChurchAdminAssignmentResponse | null>(null)
  const [removeTarget, setRemoveTarget] = useState<SubChurchAdminAssignmentResponse | null>(null)
  const excludeIds = useMemo(() => {
    if (!assignTarget || !church) return new Set<number>()
    return new Set((church[assignTarget] ?? []).map((h) => h.id).filter(Boolean))
  }, [assignTarget, church])
  if (churchLoading) return <LoadingView />
  if (!church) return <NotFoundView onBack={() => navigate('/churches')} title={t('churches.notFound')} label={t('common.back')} />
  return (
    <div className="tier-container min-w-0 max-w-full space-y-6 overflow-x-clip cd-page">
      <DetailBreadcrumb name={church.name} onBack={() => navigate('/churches')} />
      <DetailBody church={church} membersList={membersList} subChurches={subChurches} canManage={canManage} adminAssignments={adminAssignments} assignmentsLoading={assignmentsLoading} setters={{ assign: setAssignTarget, edit: (key, h) => setEditHolder({ holder: h, key }), remove: (key, h) => actions.removePosition(key, h), viewChurch: (c) => navigate(`/churches/${c.id}`), viewMember: (p) => navigate(`/members/${p.id}`), showAdmin: () => setShowAssignAdmin(true), change: setChangeTarget, removeAdmin: setRemoveTarget }} />
      <PositionDialogs target={assignTarget} excludeIds={excludeIds} holder={editHolder} actions={actions} onCloseTarget={() => setAssignTarget(null)} onCloseHolder={() => setEditHolder(null)} />
      <AdminDialogs showAssign={showAssignAdmin} adminExclude={new Set(adminAssignments.filter((a) => a.status === 'ACTIVE').map((a) => Number(a.assigneeUserId)).filter(Boolean))} changeTarget={changeTarget} changeExclude={new Set([Number(changeTarget?.assigneeUserId)].filter(Boolean))} removeTarget={removeTarget} actions={actions} onCloseAssign={() => setShowAssignAdmin(false)} onCloseChange={() => setChangeTarget(null)} onCloseRemove={() => setRemoveTarget(null)} onConfirmRemove={() => actions.removeAdmin(removeTarget!, () => setRemoveTarget(null))} />
    </div>
  )
}
