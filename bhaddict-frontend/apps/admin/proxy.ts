import type { NextRequest } from 'next/server'
import { securePage, unsupportedLocale } from '@bhaddict/ui/security'
import type { Schemas } from '@bhaddict/api-client'
import { backend } from './lib/backend'
import { adminAccess, adminCookie, adminIdle, adminRefresh, idleSeconds } from './lib/cookies'

const refreshing = new Map<string, Promise<Schemas['SessionResponse'] | undefined>>()

export async function proxy(request: NextRequest) {
  const unsupported = unsupportedLocale(request)
  if (unsupported) return unsupported
  const idle = Number(request.cookies.get(adminIdle)?.value ?? 0)
  const refresh = request.cookies.get(adminRefresh)?.value
  if (request.method !== 'GET' || !refresh || Date.now() - idle >= idleSeconds * 1000
    || request.cookies.has(adminAccess) || request.headers.get('sec-fetch-site') === 'cross-site') return securePage(request)
  let pending = refreshing.get(refresh)
  if (!pending) {
    pending = backend.request('refresh', { body: { refreshToken: refresh } }).then(result => result.data, () => undefined)
    refreshing.set(refresh, pending)
    void pending.finally(() => { setTimeout(() => refreshing.delete(refresh), 1000) })
  }
  const session = await pending
  if (!session) return securePage(request)
  request.cookies.set(adminAccess, session.accessToken)
  const response = securePage(request)
  response.cookies.set(adminAccess, session.accessToken, { ...adminCookie, maxAge: session.expiresIn })
  response.cookies.set(adminRefresh, session.refreshToken, { ...adminCookie, maxAge: 60 * 60 * 24 * 30 })
  return response
}

export const config = { matcher: ['/((?!_next/).*)'] }
