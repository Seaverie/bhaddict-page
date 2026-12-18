'use server'

import { ApiError, failed } from '@bhaddict/api-client'
import { revalidatePath } from 'next/cache'
import { z } from 'zod'
import { api } from '../lib/catalog'
import { cartCookie, secureCookie, storefrontSession } from '../lib/session'

const isStaleCart = (error: unknown) => error instanceof ApiError && error.status === 404 && error.code === 'CART_NOT_FOUND'

export async function changeCart(variantId: string, quantity: number) {
  if (!z.uuid().safeParse(variantId).success || !z.number().int().min(0).max(99).safeParse(quantity).success) {
    return failed(undefined, { status: 400, code: 'QUANTITY_LIMIT' })
  }
  const { store, guestCart, headers } = await storefrontSession()
  try {
    const update = (cart: string | undefined) => quantity === 0
      ? api.request('remove', { path: { variantId }, header: { 'X-Guest-Cart': cart } }, { headers })
      : api.request('put', { path: { variantId }, header: { 'X-Guest-Cart': cart }, body: { quantity } }, { headers })
    const result = await update(guestCart).catch(error => {
      if (!guestCart || !isStaleCart(error)) throw error
      store.delete(cartCookie)
      return update(undefined)
    })
    if (result.data.guestCartToken) {
      store.set(cartCookie, result.data.guestCartToken, { ...secureCookie, maxAge: 60 * 60 * 24 * 30 })
    }
    revalidatePath('/[locale]/cart', 'page')
    return { ok: true as const }
  } catch (error) {
    return failed(error)
  }
}

export async function addToCart(variantId: string) {
  if (!z.uuid().safeParse(variantId).success) return failed(undefined, { status: 400 })
  const { store, guestCart, headers, access } = await storefrontSession()
  try {
    const cart = access || guestCart ? await api.request('cart', { header: { 'X-Guest-Cart': guestCart } }, { headers })
      .then(response => response.data)
      .catch(error => {
        if (access || !guestCart || !isStaleCart(error)) throw error
        store.delete(cartCookie)
        return null
      }) : null
    const current = cart?.items.find(item => item.variantId === variantId)?.quantity ?? 0
    return await changeCart(variantId, current + 1)
  } catch (error) {
    return failed(error)
  }
}

export async function saveWishlist(productId: string) {
  if (!z.uuid().safeParse(productId).success) return failed(undefined, { status: 400 })
  const { access, headers } = await storefrontSession()
  if (!access) return 'sign-in' as const
  try {
    await api.request('addWish', { path: { productId } }, { headers })
    revalidatePath('/[locale]/account/wishlist', 'page')
    return { ok: true as const }
  } catch (error) {
    return error instanceof ApiError && error.status === 401 ? 'sign-in' as const : failed(error)
  }
}
