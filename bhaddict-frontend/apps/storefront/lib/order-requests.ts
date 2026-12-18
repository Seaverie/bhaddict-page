import { z } from 'zod'
import { failed } from '@bhaddict/api-client'
import { api } from './catalog'
import { orderSession, storeGuestOrder } from './order-session'

const orderAction = z.discriminatedUnion('kind', [
  z.object({ kind: z.literal('address') }),
  z.object({ kind: z.literal('invoice') }),
  z.object({ kind: z.literal('cancel'), reason: z.string().trim().min(1).max(250) }),
  z.object({ kind: z.literal('return'), item: z.uuid(), quantity: z.number().int().min(1).max(99), reason: z.string().trim().min(1).max(250), replacement: z.uuid().optional() }),
  z.object({ kind: z.literal('review'), item: z.uuid(), rating: z.number().int().min(1).max(5), body: z.string().trim().min(1).max(1000) }),
])

export async function actOnOrder(id: string, input: unknown) {
  const action = orderAction.safeParse(input)
  if (!z.uuid().safeParse(id).success || !action.success) return failed(undefined, { status: 400 })
  const { headers, header } = await orderSession(id)
  const path = { id }
  try {
    const value = action.data
    const result = await (async () => {
      switch (value.kind) {
        case 'address': {
          const result = await api.request('deliveryAddress', { path, header }, { headers })
          return { ...result, view: { kind: 'address' as const, data: result.data } }
        }
        case 'invoice': {
          const result = await api.request('invoice', { path, header }, { headers })
          return { ...result, view: { kind: 'invoice' as const, data: result.data } }
        }
        case 'cancel': return api.request('cancel', { path, header, body: { reason: value.reason } }, { headers })
        case 'return': return api.request('request', { path, header, body: {
          orderItemId: value.item, quantity: value.quantity, reason: value.reason, replacementVariantId: value.replacement,
        } }, { headers })
        case 'review': return api.request('submit', { path: { id, itemId: value.item }, header, body: { rating: value.rating, body: value.body } }, { headers })
      }
    })()
    const replacement = result.headers.get('X-Guest-Order')
    if (replacement) await storeGuestOrder(id, replacement)
    return { ok: true as const, view: 'view' in result ? result.view : undefined }
  } catch (error) {
    return failed(error)
  }
}

export async function exchangeOptions(id: string, itemId: string, locale: string) {
  if (!z.uuid().safeParse(id).success || !z.uuid().safeParse(itemId).success) return null
  const { headers, header } = await orderSession(id)
  try {
    const { data: order } = await api.request('get_1', { path: { id }, header }, { headers })
    const item = order.items.find(line => line.id === itemId)
    if (!item || order.status !== 'DELIVERED') return null
    const { data: matches } = await api.request('browse', { query: { q: item.nameEn, sizePerPage: 10 } })
    const selected = await Promise.all(matches.items.map(match => api.request('product', { path: { slug: match.slug } })))
    const product = selected.find(match => match.data.variants.some(variant => variant.id === item.variantId))?.data
    if (!product) return []
    const [sizes, colors] = await Promise.all([
      api.request('terms', { path: { kind: 'sizes' } }), api.request('terms', { path: { kind: 'colors' } }),
    ])
    return product.variants.filter(variant => variant.active && variant.id !== item.variantId && variant.availableStock > 0).map(variant => {
      const names = [sizes.data.find(term => term.id === variant.sizeId), colors.data.find(term => term.id === variant.colorId)]
      return { id: variant.id, label: names.map(term => term ? locale === 'km' ? term.nameKm : term.nameEn : '').filter(Boolean).join(' · ') || variant.sku }
    })
  } catch { return null }
}
