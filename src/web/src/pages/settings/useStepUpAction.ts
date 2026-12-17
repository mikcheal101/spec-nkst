import { useState } from 'react'
import { showErrorToast } from '../../shared/utils/swal'
import { authApi } from '../../services/api'
import { useAuth } from '../../context/AuthContext'

interface StepUpAction {
  run: (stepUpToken: string) => Promise<void>
  required: string
}

export function useStepUpAction() {
  const { hasPermission } = useAuth()
  const [stepUpOpen, setStepUpOpen] = useState(false)
  const [stepUpLoading, setStepUpLoading] = useState(false)
  const [pendingAction, setPendingAction] = useState<StepUpAction | null>(null)

  async function runStepUpConfirm(password: string) {
    if (!pendingAction) return
    if (!hasPermission([pendingAction.required])) {
      setStepUpOpen(false)
      setPendingAction(null)
      showErrorToast('Not authorized')
      return
    }
    setStepUpLoading(true)
    try {
      const res = await authApi.stepUp(password)
      if (!res.data?.stepUpToken) throw new Error(res.error || 'Step-up failed')
      if (!hasPermission([pendingAction.required])) {
        setStepUpOpen(false)
        setPendingAction(null)
        showErrorToast('Not authorized')
        return
      }
      await pendingAction.run(res.data.stepUpToken)
      setStepUpOpen(false)
      setPendingAction(null)
    } catch (err) {
      showErrorToast(err instanceof Error ? err.message : 'Step-up failed')
    } finally {
      setStepUpLoading(false)
    }
  }

  function queueStepUp(action: (stepUpToken: string) => Promise<void>, required: string) {
    setPendingAction({ run: action, required })
    setStepUpOpen(true)
  }

  function closeStepUp() {
    setStepUpOpen(false)
    setPendingAction(null)
  }

  return { stepUpOpen, stepUpLoading, runStepUpConfirm, queueStepUp, closeStepUp }
}
