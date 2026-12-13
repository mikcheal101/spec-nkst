import ChurchCombobox from '../../components/ChurchCombobox'
import { FacebookBrandIcon, ShieldIcon } from '../../components/icons'
import type { Church, MemberFormData, Person } from './memberTypes'
import { MEMBER_CHURCH_INPUT_ID } from './memberTypes'

export interface ChurchFieldsProps {
  form: MemberFormData
  churchError: string | null
  selectedChurch: Church | null
  editing: Person | null
  canMakeAdmin: boolean
  setForm: React.Dispatch<React.SetStateAction<MemberFormData>>
  setSelectedChurch: (c: Church | null) => void
  setChurchError: (v: string | null) => void
  onPromoteEditing: () => void
  onChurchCleared: () => void
}

/** Church selection plus the edit-mode make-admin affordance. */
export function MemberChurchFields(props: ChurchFieldsProps) {
  const { form, churchError, selectedChurch, editing, canMakeAdmin } = props
  return (
    <div className="space-y-4 rounded-card border border-line bg-surface p-5 shadow-card">
      <h4 className="text-base font-semibold text-ink"><FacebookBrandIcon size={14} /> Church</h4>
      <div className="grid gap-4 sm:grid-cols-2">
        <div className="flex flex-col gap-1.5 mf-field sm:col-span-2">
          <ChurchCombobox
            id={MEMBER_CHURCH_INPUT_ID}
            value={form.churchId ? Number(form.churchId) : null}
            selectedChurch={selectedChurch}
            required
            error={churchError}
            onChange={(church) => {
              props.setForm((current) => ({ ...current, churchId: church ? String(church.id) : '' }))
              props.setSelectedChurch(church)
              props.setChurchError(null)
              if (!church) props.onChurchCleared()
            }}
          />
        </div>
        {editing && canMakeAdmin && form.churchId && (
          <div className="flex flex-col gap-1.5 mf-field sm:col-span-2">
            {editing.admin ? (
              <div className="flex items-center justify-center gap-2 px-4 py-2.5 rounded-control w-full bg-tint-success-8 border border-edge-success-20 text-success text-caption font-semibold">
                <ShieldIcon filled size={13} />
                Church Admin
              </div>
            ) : (
              <button
                type="button"
                className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted px-3 py-1.5 text-xs w-full! justify-center! gap-2!"
                onClick={props.onPromoteEditing}
              >
                <ShieldIcon size={13} />
                Make Church Admin
              </button>
            )}
          </div>
        )}
      </div>
    </div>
  )
}
