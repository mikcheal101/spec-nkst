import { useNavigate } from 'react-router-dom'
import ConfirmDialog from '../../../shared/components/ConfirmDialog'
import { usePersonDetail } from '../hooks/usePersonDetail'
import { PersonDetailCards } from './PersonDetailCards'
import { PersonDetailEditDialog } from './PersonDetailEditDialog'
import { PersonDetailHero } from './PersonDetailHero'
import { PersonDetailReadonly } from './PersonDetailReadonly'
import { PersonDetailLoading, PersonDetailNotFound } from './PersonDetailStates'

export default function PersonDetail() {
  const detail = usePersonDetail()
  const navigate = useNavigate()

  if (detail.isLoading) {
    return <PersonDetailLoading />
  }

  if (detail.isReadOnlyDirectory || detail.isAccountDirectory) {
    return (
      <PersonDetailReadonly
        model={detail.readonlyModel}
        unavailableLabel={detail.directoryUnavailableLabel}
        onGoBack={detail.goBack}
      />
    )
  }

  if (!detail.person) {
    return <PersonDetailNotFound kindLabel={detail.kindLabel} onGoBack={detail.goBack} />
  }

  const onChurch = (id: string | number) => navigate(`/churches/${id}`)

  return (
    <div className="max-w-detail mx-auto p-6">
      <PersonDetailHero
        crumbLabel={detail.kindLabel}
        fullName={detail.fullName}
        initials={detail.initials}
        age={detail.age}
        gender={detail.person.gender}
        contactEmail={detail.contactEmail}
        contactPhone={detail.contactPhone}
        churchName={detail.churchName}
        churchId={detail.churchId}
        canEdit={detail.canEdit}
        canDelete={detail.canDelete}
        onGoBack={detail.goBack}
        onChurch={onChurch}
        onEdit={detail.openEdit}
        onDelete={() => detail.setDeleteTarget(true)}
      />

      <PersonDetailCards
        person={detail.person}
        baptised={detail.baptised}
        age={detail.age}
        contactEmail={detail.contactEmail}
        contactPhone={detail.contactPhone}
        churchName={detail.churchName}
        churchId={detail.churchId}
        onChurch={onChurch}
      />

      {detail.showEdit && (
        <PersonDetailEditDialog
          entityLabel={detail.entityLabel}
          editForm={detail.editForm}
          setEditForm={detail.setEditForm}
          fieldErrors={detail.editErrors}
          churches={detail.churches}
          canPromoteToAdmin={detail.canPromoteToAdmin}
          updatePending={detail.updatePending}
          makeAdminPending={detail.makeAdminPending}
          onClose={() => detail.setShowEdit(false)}
          onSubmit={detail.handleEdit}
          onMakeAdmin={detail.handleMakeAdmin}
        />
      )}

      <ConfirmDialog
        open={detail.deleteTarget}
        title={'Delete this ' + detail.entityLabel.toLowerCase() + '?'}
        message={'This action cannot be undone. The ' + detail.entityLabel.toLowerCase() + ' will be permanently removed from the system.'}
        onConfirm={detail.handleDelete}
        onCancel={() => detail.setDeleteTarget(false)}
        danger
        loading={detail.deletePending}
      />
    </div>
  )
}
