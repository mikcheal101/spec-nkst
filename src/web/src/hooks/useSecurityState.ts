import { useMutation, useQueryClient } from '@tanstack/react-query'
import {
  authApi,
  type CredentialResetResponse,
  type FirstLoginChangePasswordRequest,
  type ManagedUser,
} from '../services/api'
import { unwrap } from './useApi'
import {
  parseAccessTokenSecurityState,
  parseSecurityState,
  parseSignInSecurityState,
  type ParsedSecurityState,
  type SecurityState,
} from '../shared/utils/securityState'

export {
  parseAccessTokenSecurityState,
  parseSecurityState,
  parseSignInSecurityState,
  type ParsedSecurityState,
  type SecurityState,
}

/** Parse the current session token's canonical security claims (fails closed). */
export function useSecurityState(): ParsedSecurityState {
  const token = typeof localStorage === 'undefined' ? null : localStorage.getItem('accessToken')
  return parseAccessTokenSecurityState(token)
}

/** Complete mandatory first-login rotation without a step-up token. */
export function useFirstLoginChangePassword() {
  return useMutation({
    mutationFn: (data: FirstLoginChangePasswordRequest) =>
      unwrap(authApi.firstLoginChangePassword(data)),
  })
}

/** Administrator credential reset; returns a fresh one-time credential exactly once. */
export function useResetUserCredential() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ userId, stepUpToken }: { userId: string | number; stepUpToken?: string }) =>
      unwrap(authApi.resetUserCredential(userId, stepUpToken)) as Promise<CredentialResetResponse>,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['users'] }),
  })
}

/** Narrow a provisioning response to its one-time credential when one was issued. */
export function oneTimeCredentialFrom(user: ManagedUser | null | undefined): {
  username: string
  temporaryPassword: string
  expiresAt: string
} | null {
  if (!user?.oneTimePassword) return null
  return {
    username: user.username,
    temporaryPassword: user.oneTimePassword,
    expiresAt: user.credentialExpiresAt || '',
  }
}
