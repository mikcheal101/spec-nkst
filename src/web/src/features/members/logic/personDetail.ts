export function formatDate(dateStr?: string) {
  if (!dateStr) return null
  try {
    return new Intl.DateTimeFormat('en-US', {
      year: 'numeric', month: 'long', day: 'numeric',
    }).format(new Date(dateStr))
  } catch {
    return dateStr
  }
}

export interface PersonReadonlyModel {
  loading: boolean
  unavailable: boolean
  displayName: string
  username?: string
  churchName?: string
  email?: string
  phone?: string
  gender?: string
  address?: string
  heading: string
}

interface ReadonlyDirectoryInput {
  firstName?: string
  middleName?: string
  lastName?: string
  church?: { name?: string } | null
  emailAddress?: string
  tel?: string
  gender?: string
  address?: string
}

interface ReadonlyAccountInput {
  fullName?: string
  username?: string
  church?: { name?: string } | null
  email?: string
  phoneNumber?: string
}

/** Read-only directory projection for viewers without member authority. */
export function buildReadonlyModel(args: {
  isAccountDirectory: boolean
  directoryLoading: boolean
  unavailable: boolean
  member?: ReadonlyDirectoryInput | null
  account?: ReadonlyAccountInput | null
  profileHeading: string
  memberHeading: string
}): PersonReadonlyModel {
  const { member, account } = args
  const displayName = account
    ? (account.fullName || account.username || '')
    : [member?.firstName, member?.middleName, member?.lastName].filter(Boolean).join(' ')
  return {
    loading: args.directoryLoading,
    unavailable: args.unavailable || (!member && !account),
    displayName,
    username: account?.username,
    churchName: (account?.church ?? member?.church)?.name,
    email: account?.email ?? member?.emailAddress,
    phone: account?.phoneNumber ?? member?.tel,
    gender: member?.gender,
    address: member?.address,
    heading: args.isAccountDirectory ? args.profileHeading : args.memberHeading,
  }
}

export function computeAge(dateStr?: string): number | null {
  if (!dateStr) return null
  const birth = new Date(dateStr)
  const today = new Date()
  let age = today.getFullYear() - birth.getFullYear()
  const m = today.getMonth() - birth.getMonth()
  if (m < 0 || (m === 0 && today.getDate() < birth.getDate())) age--
  return age
}
