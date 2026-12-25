const API_ROOT = (
  import.meta.env.VITE_API_URL || 'http://localhost:8080/api'
).replace(/\/+$/, '')

export async function apiRequest(
  path,
  { token, method = 'GET', body, headers = {}, onUnauthorized, signal } = {},
) {
  const requestHeaders = new Headers(headers)

  if (body !== undefined) {
    requestHeaders.set('Content-Type', 'application/json')
  }

  if (token) {
    requestHeaders.set('Authorization', `Bearer ${token}`)
  }

  const response = await fetch(`${API_ROOT}${path}`, {
    method,
    headers: requestHeaders,
    body: body === undefined ? undefined : JSON.stringify(body),
    signal,
  })

  const contentType = response.headers.get('content-type') || ''
  const result = contentType.includes('application/json')
    ? await response.json()
    : (await response.text()) || null

  if (response.status === 401 && token) {
    onUnauthorized?.()
  }

  if (!response.ok) {
    const fieldMessages =
      result && typeof result === 'object' && result.fieldErrors
        ? Object.entries(result.fieldErrors)
            .map(([field, message]) => `${field}: ${message}`)
            .join('; ')
        : ''
    const message =
      fieldMessages ||
      (result && typeof result === 'object'
        ? result.message || result.error || result.detail
        : result)

    throw new Error(
      message || `The request failed with status ${response.status}.`,
    )
  }

  return result
}

export function createIdempotencyKey(operation, paymentId) {
  const uniquePart =
    globalThis.crypto?.randomUUID?.() ??
    `${Date.now().toString(36)}-${Math.random().toString(36).slice(2)}`

  return `${operation}-${paymentId}-${uniquePart}`
}
