import type { NextRequest } from 'next/server'
import { securePage, unsupportedLocale } from '@bhaddict/ui/security'
import { createApiClient, type Schemas } from '@bhaddict/api-client'
import { accessCookie, refreshCookie, secureCookie } from './lib/session-cookies'

const backend = createApiClient({ baseUrl: process.env.BHADDICT_API_ORIGIN ?? 'http://localhost:8080' })
const refreshing = new Map<string, Promise<Schemas['SessionResponse'] | null>>()

export async function proxy(request: NextRequest) {
  const unsupported = unsupportedLocale(request)
  if (unsupported) return unsupported
  const refreshToken = request.cookies.get(refreshCookie)?.value
  if (!refreshToken || request.cookies.has(accessCookie) || request.method !== 'GET'
    || request.headers.get('sec-fetch-site') === 'cross-site') return securePage(request)
  let refresh = refreshing.get(refreshToken)
  if (!refresh) {
    refresh = backend.request('refresh', { body: { refreshToken } }).then(result => result.data, () => null)
    refreshing.set(refreshToken, refresh)
    void refresh.finally(() => { setTimeout(() => refreshing.delete(refreshToken), 1000) })
  }
  const session = await refresh
  if (!session) return securePage(request)
  request.cookies.set(accessCookie, session.accessToken)
  const response = securePage(request)
  response.cookies.set(accessCookie, session.accessToken, { ...secureCookie, maxAge: session.expiresIn })
  response.cookies.set(refreshCookie, session.refreshToken, { ...secureCookie, maxAge: 60 * 60 * 24 * 30 })
  return response
}

export const config = { matcher: ['/((?!_next/).*)'] }
