import { ApiError, type ApiErrorDetails } from '../shared/utils/error'

interface UnwrappableResponse<T> {
  data?: T
  error?: string
  errorMeta?: ApiErrorDetails
}

export async function unwrap<T>(promise: Promise<UnwrappableResponse<T>>): Promise<T> {
  const res = await promise
  if (res.error) throw new ApiError(res.error, res.errorMeta)
  return res.data as T
}
