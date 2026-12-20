import { peopleApi, type Person } from '../../../services/api'
import { canonicalDigits } from '../logic/memberUtils'

/** Phone-keyed lookup reconciles a lost create before any retry. Scoped to one church. */
export async function findExistingMemberByPhone(tel: string, churchId?: string): Promise<Person | null> {
  const digits = canonicalDigits(tel)
  if (!digits) return null
  try {
    const res = await peopleApi.list({ search: digits, size: 5 })
    if (res.error) return null
    const matches = (res.data?.content ?? []).filter((candidate) => canonicalDigits(candidate.tel) === digits)
    if (churchId !== undefined && churchId !== '') {
      return matches.find((candidate) => String(candidate.church?.id ?? '') === String(churchId)) ?? null
    }
    return matches[0] ?? null
  } catch {
    return null
  }
}
