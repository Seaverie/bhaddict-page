import { z } from 'zod'
import { failed } from '@bhaddict/api-client'
import { api } from './catalog'
import { addressSchema } from './checkout-schema'
import { accessCookie, cartCookie, refreshCookie, secureCookie, storefrontSession } from './session'

const credentials = z.object({ email: z.email().max(254), password: z.string().min(12).max(72) })

export async function signIn(input: unknown, register = false) {
  const parsed = credentials.safeParse(input)
  if (!parsed.success) return failed(undefined, { status: 400 })
  const { store } = await storefrontSession()
  try {
    if (register) await api.request('register', { body: parsed.data })
    const { data } = await api.request('login', { body: { ...parsed.data, guestCartToken: store.get(cartCookie)?.value } })
    store.set(accessCookie, data.accessToken, { ...secureCookie, maxAge: data.expiresIn })
    store.set(refreshCookie, data.refreshToken, { ...secureCookie, maxAge: 60 * 60 * 24 * 30 })
    store.delete(cartCookie)
    return { ok: true as const, mergeIssues: data.cartMergeIssues.map(issue => ({ code: issue.code, skuQuantity: issue.requestedQuantity, savedQuantity: issue.savedQuantity })) }
  } catch (error) {
    return failed(error)
  }
}

export async function signOut() {
  const { store, headers } = await storefrontSession()
  const refreshToken = store.get(refreshCookie)?.value
  if (refreshToken) await api.request('logout', { body: { refreshToken } }, { headers }).catch(() => undefined)
  store.delete(accessCookie)
  store.delete(refreshCookie)
}

export async function beginReset(email: string) {
  if (!z.email().max(254).safeParse(email).success) return failed(undefined, { status: 400 })
  try {
    return { ok: true as const, challenge: (await api.request('requestReset', { body: { email } })).data.challengeId }
  } catch (error) {
    return failed(error)
  }
}

export async function finishReset(challengeId: string, token: string, password: string, code: string) {
  const parsed = z.object({ challengeId: z.uuid(), token: z.string().min(1).max(160), password: credentials.shape.password, code: z.string().regex(/^\d{6}$/) })
    .safeParse({ challengeId, token, password, code })
  if (!parsed.success) return failed(undefined, { status: 400 })
  return api.request('reset', { body: parsed.data }).then(() => ({ ok: true as const }), error => failed(error))
}

export async function saveProfile(displayName: string, language: string) {
  const parsed = z.object({ displayName: z.string().trim().max(120), language: z.enum(['en', 'km']) }).safeParse({ displayName, language })
  const { access, headers } = await storefrontSession()
  if (!parsed.success || !access) return failed(undefined, { status: access ? 400 : 401 })
  return api.request('updateProfile', { body: parsed.data }, { headers }).then(() => ({ ok: true as const }), error => failed(error))
}

export async function saveAddress(input: unknown, id?: string) {
  const parsed = addressSchema.safeParse(input)
  const { access, headers } = await storefrontSession()
  if (!access) return failed(undefined, { status: 401 })
  if (!parsed.success) return failed(undefined, { status: 400, fields: parsed.error.issues.map(issue => issue.path.join('.')) })
  if (id && !z.uuid().safeParse(id).success) return failed(undefined, { status: 400 })
  const action = id ? api.request('updateAddress', { path: { id }, body: parsed.data }, { headers })
    : api.request('createAddress', { body: parsed.data }, { headers })
  return action.then(() => ({ ok: true as const }), error => failed(error))
}

export async function deleteAddress(id: string) {
  const { access, headers } = await storefrontSession()
  if (!access || !z.uuid().safeParse(id).success) return failed(undefined, { status: access ? 400 : 401 })
  return api.request('deleteAddress', { path: { id } }, { headers }).then(() => ({ ok: true as const }), error => failed(error))
}

export async function removeWish(productId: string) {
  const { access, headers } = await storefrontSession()
  if (!access || !z.uuid().safeParse(productId).success) return failed(undefined, { status: access ? 400 : 401 })
  return api.request('removeWish', { path: { productId } }, { headers }).then(() => ({ ok: true as const }), error => failed(error))
}
