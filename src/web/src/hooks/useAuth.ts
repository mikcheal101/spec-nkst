import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  authApi,
  profileApi,
  type LoginRequest,
  type RegisterRequest,
  type PasswordResetRequest,
  type PasswordResetConfirmRequest,
  type ProfileUpdateRequest,
  type ProfileResponse,
  type ChangePasswordRequest,
  type ManagedUser,
} from '../services/api'
import { unwrap } from './useApi'

export function useLogin() {
  return useMutation({
    mutationFn: (data: LoginRequest) => unwrap(authApi.login(data)),
  })
}

export function useLogout() {
  return useMutation({
    mutationFn: (data: { accessToken: string; refreshToken: string }) => unwrap(authApi.logout(data)),
  })
}

/**
 * Administratively provision an account. The server generates the temporary credential and
 * returns it exactly once; no caller-supplied password is sent on the new path.
 * This mutation never writes tokens. The creator session stays untouched.
 */
export function useRegister() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (data: RegisterRequest) => unwrap(authApi.provisionUser({
      username: data.username,
      roles: data.roles,
      status: data.status,
    })),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['users'] }),
  })
}

export function useRequestPasswordReset() {
  return useMutation({
    mutationFn: (data: PasswordResetRequest) => unwrap(authApi.requestPasswordReset(data)),
  })
}

export function useConfirmPasswordReset() {
  return useMutation({
    mutationFn: (data: PasswordResetConfirmRequest) => unwrap(authApi.confirmPasswordReset(data)),
  })
}

export function useUsers(options?: { enabled?: boolean }) {
  return useQuery<ManagedUser[]>({
    queryKey: ['users'],
    queryFn: () => unwrap(authApi.listUsers()),
    enabled: options?.enabled ?? true,
  })
}

export function useAssignRole() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ userId, roleId, stepUpToken }: { userId: string; roleId: string; stepUpToken?: string }) => unwrap(authApi.assignRole(userId, roleId, stepUpToken)),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['users'] }),
  })
}

export function useRevokeRole() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ userId, roleId, stepUpToken }: { userId: string; roleId: string; stepUpToken?: string }) => unwrap(authApi.revokeRole(userId, roleId, stepUpToken)),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['users'] }),
  })
}

export function useSetUserStatus() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ userId, status, stepUpToken }: { userId: string; status: string; stepUpToken?: string }) => unwrap(authApi.setUserStatus(userId, status, stepUpToken)),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['users'] }),
  })
}

export function useProfile() {
  return useQuery<ProfileResponse>({
    queryKey: ['profile'],
    queryFn: () => unwrap(profileApi.getProfile()),
  })
}

export interface ProfileSaveResult {
  profile: ProfileResponse
  confirmed: boolean
  refreshFailed: boolean
  refreshError?: string
}

export function useUpdateProfile() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async (data: ProfileUpdateRequest): Promise<ProfileSaveResult> => {
      const saved = await unwrap(profileApi.updateProfile(data))
      try {
        const refreshed = await unwrap(profileApi.getProfile())
        queryClient.setQueryData(['profile'], refreshed)
        return { profile: refreshed, confirmed: true, refreshFailed: false }
      } catch (err) {
        // Preserve confirmed save state; report refresh failure separately.
        queryClient.setQueryData(['profile'], saved)
        return {
          profile: saved,
          confirmed: true,
          refreshFailed: true,
          refreshError: err instanceof Error ? err.message : 'Failed to refresh profile after save',
        }
      }
    },
  })
}

export function useChangePassword() {
  return useMutation({
    mutationFn: (data: ChangePasswordRequest) => unwrap(authApi.changePassword(data)),
  })
}

export interface CreatorSessionSnapshot {
  accessToken: string | null
  refreshToken: string | null
}

/**
 * Snapshot the creator session before member work. Compare after copy and
 * close to prove the new member credential never replaced creator tokens.
 */
export function readCreatorSession(): CreatorSessionSnapshot {
  return {
    accessToken: localStorage.getItem('accessToken'),
    refreshToken: localStorage.getItem('refreshToken'),
  }
}

/**
 * Return true when the creator tokens still match the snapshot. Member
 * create, copy, and close must keep this true at all times.
 */
export function isCreatorSessionIntact(before: CreatorSessionSnapshot): boolean {
  const current = readCreatorSession()
  return current.accessToken === before.accessToken
    && current.refreshToken === before.refreshToken
}
