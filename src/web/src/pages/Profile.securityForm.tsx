import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { showSuccessToast, showErrorToast } from '../shared/utils/swal'
import { authApi } from '../services/api'
import { useChangePassword } from '../hooks/useAuth'
import { LockIcon, ShieldIcon } from '../components/icons'
import { InputWrap } from './Profile.fields'

type PasswordForm = { currentPassword: string; newPassword: string; confirmPassword: string; stepUpPassword: string }

// One labeled password row with an aligned icon.
function PasswordField({ id, name, label, value, icon, placeholder, optional, onChange }: {
  id: string; name: string; label: string; value: string;
  icon: React.ReactNode; placeholder?: string; optional?: boolean; onChange: (value: string) => void;
}) {
  return (
    <div className="flex flex-col gap-1.5">
      <label htmlFor={id}>{label}</label>
      <InputWrap icon={icon}>
        <input id={id} name={name} type="password" value={value} onChange={(e) => onChange(e.target.value)} required={!optional} minLength={optional ? undefined : 8} className="pl-9 w-full" placeholder={placeholder} />
      </InputWrap>
    </div>
  )
}

// Confirms step-up when a step-up password is present. Throws on failure.
async function resolveStepUpToken(stepUpPassword: string): Promise<string | undefined> {
  if (!stepUpPassword) return undefined
  const stepUp = await authApi.stepUp(stepUpPassword)
  if (stepUp.error || !stepUp.data?.stepUpToken) throw new Error(stepUp.error || 'Step-up confirmation failed')
  return stepUp.data.stepUpToken
}

// Security tab form. Validates locally, then rotates the credential.
export default function SecurityForm() {
  const { t } = useTranslation()
  const changePwMut = useChangePassword()
  const [pwForm, setPwForm] = useState<PasswordForm>({ currentPassword: '', newPassword: '', confirmPassword: '', stepUpPassword: '' })
  const setField = (name: keyof PasswordForm) => (value: string) => setPwForm({ ...pwForm, [name]: value })
  async function handleChangePassword(e: React.FormEvent) {
    e.preventDefault()
    const { currentPassword, newPassword, confirmPassword, stepUpPassword } = pwForm
    if (newPassword !== confirmPassword) { showErrorToast(t('validation.passwordMismatch')); return }
    if (newPassword.length < 8) { showErrorToast(t('validation.passwordMinLength')); return }
    try {
      const stepUpToken = await resolveStepUpToken(stepUpPassword)
      await changePwMut.mutateAsync({ currentPassword, newPassword, stepUpToken })
      showSuccessToast(t('profile.passwordChanged'))
      setPwForm({ currentPassword: '', newPassword: '', confirmPassword: '', stepUpPassword: '' })
    } catch (err) {
      showErrorToast(err instanceof Error ? err.message : 'Password change failed')
    }
  }
  return (
    <form onSubmit={handleChangePassword}>
      <div className="password-grid grid grid-cols-1 gap-x-4 gap-y-5 md:grid-cols-2">
        <PasswordField id="profile-current-password" name="currentPassword" label={t('profile.currentPassword')} value={pwForm.currentPassword} icon={<LockIcon size={16} />} onChange={setField('currentPassword')} />
        <PasswordField id="profile-new-password" name="newPassword" label={t('profile.newPassword')} value={pwForm.newPassword} icon={<LockIcon size={16} />} onChange={setField('newPassword')} />
        <PasswordField id="profile-confirm-password" name="confirmPassword" label={t('profile.confirmPassword')} value={pwForm.confirmPassword} icon={<LockIcon size={16} />} onChange={setField('confirmPassword')} />
        <PasswordField id="profile-step-up-password" name="stepUpPassword" label={t('profile.stepUpPassword')} value={pwForm.stepUpPassword} icon={<ShieldIcon size={16} />} placeholder={t('profile.stepUpPlaceholder')} optional onChange={setField('stepUpPassword')} />
      </div>
      <div className="mt-5">
        <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" disabled={changePwMut.isPending}>
          {changePwMut.isPending ? t('common.saving') : t('profile.updatePassword')}
        </button>
      </div>
    </form>
  )
}
