import { cookies } from 'next/headers'
import { secureCookie, storefrontSession } from './session'

export const guestOrderCookie = (id: string) => `__Host-bh-order-${id}`
export const guestSessionCookie = '__Host-bh-guest-session'
export const phoneProofCookie = '__Host-bh-phone-proof'

export async function storeGuestOrder(id: string, token: string) {
  ;(await cookies()).set(guestOrderCookie(id), token, { ...secureCookie, maxAge: 60 * 60 * 24 * 30 })
}

export async function orderSession(id: string) {
  const session = await storefrontSession()
  const guest = session.store.get(guestOrderCookie(id))?.value
  return { headers: guest ? {} : session.headers, header: { 'X-Guest-Order': guest } }
}
