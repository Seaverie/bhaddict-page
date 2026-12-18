import { createApiClient, type Schemas } from '@bhaddict/api-client'

export const api = createApiClient({ baseUrl: process.env.BHADDICT_API_ORIGIN ?? 'http://localhost:8080' })

export function name(item: { nameEn: string; nameKm: string }, locale: string) {
  return locale === 'km' ? item.nameKm : item.nameEn
}

export async function terms(kind: 'categories' | 'sizes' | 'colors' | 'collections') {
  return (await api.request('terms', { path: { kind } })).data
}

export type ProductSummary = Schemas['ProductSummary']

const covers: Readonly<Record<string, string>> = {
  'black-cotton-t-shirt': '/products/black-cotton-t-shirt',
  'straight-leg-trousers': '/products/straight-leg-trousers',
}

export function coverFor(slug: string, card = false) {
  return Object.hasOwn(covers, slug) ? `${covers[slug]}${card ? '-card' : ''}.webp` : undefined
}
