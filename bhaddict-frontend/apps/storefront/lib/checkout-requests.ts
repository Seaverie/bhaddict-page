import { randomBytes } from 'node:crypto'
import { failed } from '@bhaddict/api-client'
import { z } from 'zod'
import { api } from './catalog'
import { quoteSchema } from './checkout-schema'
import { cartCookie, secureCookie, storefrontSession } from './session'
import { guestSessionCookie, phoneProofCookie, storeGuestOrder } from './order-session'
import { normalizePhone } from './phone'

const phoneTrustCookie = 'bh-verified-phone'
const phoneCredential = /^[A-Za-z0-9_-]{43}\.[A-Za-z0-9_-]{43}$/

function checkoutHeaders(session: Awaited<ReturnType<typeof storefrontSession>>) {
  const headers = new Headers(session.headers)
  const credential = session.store.get(phoneTrustCookie)?.value
  if (!session.access && credential && phoneCredential.test(credential)) {
    headers.set('Cookie', `${phoneTrustCookie}=${credential}`)
  }
  return headers
}

export async function requestPhone(phone: string, recovery = false) {
  const normalized = normalizePhone(phone)
  if (!normalized) return failed(undefined, { status: 400, code: 'INVALID_PHONE' })
  const session = await storefrontSession()
  const guest = recovery || !session.access
  const guestSession = recovery
    ? session.store.get(guestSessionCookie)?.value ?? randomBytes(32).toString('base64url')
    : session.guestCart
  if (guest && !guestSession) return failed(undefined, { status: 400, code: 'EMPTY_CART' })
  try {
    const { data } = await api.request('requestPhone', { body: { phone: normalized, guestSession } }, { headers: guest ? {} : session.headers })
    if (recovery && guestSession) session.store.set(guestSessionCookie, guestSession, { ...secureCookie, maxAge: 3600 })
    session.store.delete(phoneProofCookie)
    return { ok: true as const, challenge: data.challengeId }
  } catch (error) {
    return failed(error)
  }
}

export async function verifyPhone(challengeId: string, code: string, recoveryId?: string) {
  if (!z.uuid().safeParse(challengeId).success || !z.string().regex(/^\d{6}$/).safeParse(code).success
    || (recoveryId && !z.uuid().safeParse(recoveryId).success)) return failed(undefined, { status: 400, code: 'INVALID_CHALLENGE' })
  const session = await storefrontSession()
  const guest = recoveryId || !session.access
  const guestSession = recoveryId ? session.store.get(guestSessionCookie)?.value : session.guestCart
  if (guest && !guestSession) return failed(undefined, { status: 400, code: 'EMPTY_CART' })
  try {
    const { data, headers } = await api.request('verifyPhone', { body: { challengeId, code, guestSession } }, { headers: guest ? {} : session.headers })
    if (recoveryId) {
      if (!guestSession || !data.checkoutProof) return failed(undefined, { status: 400, code: 'INVALID_CHALLENGE' })
      const recovery = await api.request('recoverGuestOrder', { path: { id: recoveryId }, body: { guestSession, phoneProof: data.checkoutProof } })
      await storeGuestOrder(recoveryId, recovery.data.guestOrderToken)
      session.store.delete(phoneTrustCookie)
    } else if (data.checkoutProof) {
      session.store.set(phoneProofCookie, data.checkoutProof, { ...secureCookie, maxAge: 600 })
      const cookie = headers?.get('set-cookie')
      const value = cookie?.match(/^bh-verified-phone=([^;]+)/i)?.[1]
      const maxAge = cookie?.match(/;\s*Max-Age=(\d+)/i)?.[1]
      if (guest && value && phoneCredential.test(value) && maxAge) {
        session.store.set(phoneTrustCookie, value, { ...secureCookie, maxAge: Number(maxAge) })
      }
    }
    return { ok: true as const }
  } catch (error) {
    return failed(error)
  }
}

export async function quoteOrder(input: unknown) {
  const quote = quoteSchema.safeParse(input)
  if (!quote.success) return { ok: false as const, status: 400 }
  const session = await storefrontSession()
  try {
    const result = await api.request('quote', { header: { 'X-Guest-Cart': session.guestCart }, body: quote.data }, { headers: checkoutHeaders(session) })
    return { ok: true as const, totals: result.data }
  } catch (error) {
    return failed(error)
  }
}

export async function placeOrder(input: unknown, method: 'COD' | 'KHQR', key: string) {
  const quote = quoteSchema.safeParse(input)
  if (!quote.success || !z.uuid().safeParse(key).success || !z.enum(['COD', 'KHQR']).safeParse(method).success) {
    return { ok: false as const, status: 400 }
  }
  const session = await storefrontSession()
  const { guestCart, store } = session
  try {
    const { data } = await api.request('place', {
      header: { 'X-Guest-Cart': guestCart, 'Idempotency-Key': key },
      body: { quote: quote.data, paymentMethod: method, phoneProof: store.get(phoneProofCookie)?.value },
    }, { headers: checkoutHeaders(session) })
    if (data.guestOrderToken) await storeGuestOrder(data.order.id, data.guestOrderToken)
    store.delete(cartCookie)
    store.delete(phoneProofCookie)
    return { ok: true as const, id: data.order.id, method: data.order.paymentMethod }
  } catch (error) {
    return failed(error)
  }
}
