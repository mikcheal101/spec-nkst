import { useEffect, useId, useRef } from 'react'
import { useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { useAuth } from '../context/AuthContext'
import { useChurch } from '../hooks/useChurches'
import Skeleton from '../shared/components/Skeleton'
import { MembersHeader } from './members/MembersHeader'
import { MembersToolbar } from './members/MembersToolbar'
import { MembersTable } from './members/MembersTable'
import { MembersCards } from './members/MembersCards'
import { MembersPagination } from './members/MembersPagination'
import { MemberFormDialog } from './members/MemberFormDialog'
import { MemberConfirmDialogs } from './members/MemberConfirmDialogs'
import { MemberNotices, MembersEmptyState } from './members/MemberStatusSections'
import { useNarrowViewport } from './members/useNarrowViewport'
import { useMembersDirectory } from './members/useMembersDirectory'
import { useMemberFormState } from './members/useMemberFormState'
import { useMemberDialogA11y } from './members/useMemberDialogA11y'
import { useMemberSubmit } from './members/useMemberSubmit'
import { useMemberRowActions } from './members/useMemberRowActions'

export default function Members() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const { hasPermission, user } = useAuth()
  const canCreate = hasPermission(['MEMBERS:CREATE'])
  const canUpdate = hasPermission(['MEMBERS:UPDATE'])
  const canDelete = hasPermission(['MEMBERS:DELETE'])
  const canMakeAdmin = hasPermission(['CHURCHES:UPDATE','CHURCH:UPDATE']) && hasPermission(['MEMBERS:UPDATE'])

  const directory = useMembersDirectory()
  const isNarrowViewport = useNarrowViewport()
  const dialogRef = useRef<HTMLDivElement | null>(null)
  const dialogTitleId = useId()
  const formState = useMemberFormState(dialogRef, dialogTitleId)
  const submit = useMemberSubmit({
    form: formState.form, editing: formState.editing, submitGuardRef: formState.submitGuardRef,
    setSubmitting: formState.setSubmitting, setShowForm: formState.setShowForm,
    setFieldErrors: formState.setFieldErrors, setFormSummary: formState.setFormSummary,
    setChurchError: formState.setChurchError,
    filterState: { query: directory.query, position: directory.position, genderFilter: directory.genderFilter, statusFilter: directory.statusFilter, sort: directory.sort, page: directory.page },
    refetch: directory.refetch, clearFilters: directory.clearFilters,
  })
  // Closing the dialog clears any revealed credential, matching prior behavior.
  const requestCloseAndClear = () => {
    if (!formState.isFormDirty()) submit.setCredential(null)
    formState.requestClose()
  }
  const discardAndCloseCleared = () => { submit.setCredential(null); formState.discardAndClose() }
  const { handleDialogFocus } = useMemberDialogA11y(
    formState.showForm, formState.discardOpen, dialogRef,
    formState.dialogOpenerRef, formState.churchError, requestCloseAndClear,
  )
  const rows = useMemberRowActions()

  const { data: fetchedChurch } = useChurch(formState.editing?.church?.id ?? null)
  const formChurchId = formState.form.churchId
  const setSelectedChurch = formState.setSelectedChurch
  useEffect(() => {
    if (fetchedChurch && formChurchId && String(fetchedChurch.id) === formChurchId) {
      setSelectedChurch(fetchedChurch)
    }
  }, [fetchedChurch, formChurchId, setSelectedChurch])

  const viewMember = (id: string | number) => navigate(`/members/${id}`)
  const showDirectory = !directory.isLoading && directory.filtered.length > 0
  const showEmpty = !directory.isLoading && directory.filtered.length === 0

  return (
    <div className="page members-page min-w-0 max-w-full space-y-6 overflow-x-clip">
      <MembersHeader
        title={t('members.title')} description={t('members.description')}
        canCreate={canCreate} addLabel={t('members.addMember')}
        onAdd={(opener) => formState.openCreate(opener)}
      />

      <MembersToolbar
        query={directory.query} position={directory.position} genderFilter={directory.genderFilter}
        statusFilter={directory.statusFilter} sort={directory.sort} hasAnyFilter={directory.hasAnyFilter}
        filteredCount={directory.filtered.length} totalElements={directory.totalElements}
        onSearch={directory.handleSearch} onPosition={directory.setPosition} onGender={directory.setGenderFilter}
        onStatus={directory.setStatusFilter} onSort={directory.setSort} onClear={directory.clearFilters}
      />

      {directory.isLoading && (
        <div className="pb-4">
          <Skeleton.Table rows={5} cols={5} />
        </div>
      )}

      {showEmpty && (
        <MembersEmptyState
          emptyMessage={!directory.hasAnyFilter && directory.totalElements === 0 && directory.hasNoManagedScope
            ? t('scoping.noAccessEmptyState')
            : directory.hasAnyFilter ? 'No members match your filters' : 'No members found'}
        />
      )}

      {showDirectory && (
        <>
          {!isNarrowViewport && (
            <MembersTable
              members={directory.filtered} churchHasAdmin={directory.churchHasAdmin}
              currentUserId={user?.userId} canUpdate={canUpdate} canDelete={canDelete}
              canMakeAdmin={canMakeAdmin} adminPending={rows.adminPending}
              onView={(p) => viewMember(p.id)} onEdit={(p, opener) => formState.openEdit(p, opener)}
              onAdmin={(p) => rows.setAdminTarget(p)} onDelete={(p) => rows.setDeleteTarget(p)}
            />
          )}

          {isNarrowViewport && (
            <MembersCards
              members={directory.filtered} churchHasAdmin={directory.churchHasAdmin}
              currentUserId={user?.userId} canUpdate={canUpdate} canDelete={canDelete}
              canMakeAdmin={canMakeAdmin} adminPending={rows.adminPending}
              onView={(p) => viewMember(p.id)} onEdit={(p, opener) => formState.openEdit(p, opener)}
              onAdmin={(p) => rows.setAdminTarget(p)} onDelete={(p) => rows.setDeleteTarget(p)}
            />
          )}

          <MembersPagination totalPages={directory.totalPages} safePage={directory.safePage} onPage={directory.setPage} />
        </>
      )}

      <MemberNotices
        hiddenMemberName={submit.hiddenMemberName}
        hiddenBannerLabel={t('members.outcome.hiddenByFiltersLabel')}
        hiddenMessage={(name) => t('members.outcome.hiddenByFilters', { name })}
        hiddenRevealLabel={(name) => t('members.outcome.revealMember', { name })}
        outcome={submit.outcome} retryFeedback={submit.retryFeedback} retryBusy={submit.retryPending}
        outcomeTitle={t('members.outcome.savedCredentialOutcome')}
        outcomePending={(name) => t('members.outcome.credentialPending', { name })}
        outcomeFailed={(name) => t('members.outcome.credentialFailed', { name })}
        outcomeNotReady={t('members.outcome.notSignInReady')}
        outcomeRetryIssued={t('members.outcome.retryIssued')}
        outcomeRetryFailed={t('members.outcome.retryFailed')}
        outcomeRetryPending={t('members.outcome.retryPending')}
        outcomeRetry={t('members.outcome.retryCredential')}
        outcomeRetrying={t('members.outcome.retryingCredential')}
        outcomeDismiss={t('members.outcome.dismiss')}
        credential={submit.credential}
        onRevealHidden={submit.revealHiddenMember}
        onRetry={submit.handleRetryCredential}
        onDismissOutcome={submit.dismissOutcome}
        onDismissCredential={() => submit.setCredential(null)}
      />

      {formState.showForm && (
        <MemberFormDialog
          editing={formState.editing} form={formState.form} fieldErrors={formState.fieldErrors}
          formSummary={formState.formSummary} churchError={formState.churchError}
          selectedChurch={formState.selectedChurch} canMakeAdmin={canMakeAdmin}
          submitting={formState.submitting} createPending={submit.createPending} updatePending={submit.updatePending}
          dialogRef={dialogRef} dialogTitleId={dialogTitleId}
          setForm={formState.setForm} setSelectedChurch={formState.setSelectedChurch}
          setChurchError={formState.setChurchError} clearFieldError={formState.clearFieldError}
          onSubmit={submit.handleSubmit} onClose={requestCloseAndClear}
          onPromoteEditing={() => { formState.setShowForm(false); rows.setAdminTarget(formState.editing) }}
          onChurchCleared={() => rows.setAdminTarget(null)}
          onDialogFocus={handleDialogFocus} t={t}
        />
      )}

      <MemberConfirmDialogs
        discardOpen={formState.discardOpen}
        discardTitle={t('members.discardTitle')}
        discardMessage={t('members.discardMessage')}
        discardConfirm={t('members.discardConfirm')}
        discardCancel={t('members.discardCancel')}
        deleteTarget={rows.deleteTarget}
        deleteTitle={t('members.confirmDelete')}
        deleteMessage={t('members.deleteWarning')}
        deletePending={rows.deletePending}
        adminTarget={rows.adminTarget}
        adminPending={rows.adminPending}
        churchHasAdmin={(churchId) => !!directory.churchHasAdmin.get(churchId)}
        onConfirmDiscard={discardAndCloseCleared}
        onCancelDiscard={() => formState.setDiscardOpen(false)}
        onConfirmDelete={rows.handleDelete}
        onCancelDelete={() => rows.setDeleteTarget(null)}
        onConfirmAdmin={rows.handleMakeAdmin}
        onCancelAdmin={() => rows.setAdminTarget(null)}
      />
    </div>
  )
}
