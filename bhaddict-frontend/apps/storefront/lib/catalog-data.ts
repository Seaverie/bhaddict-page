import { unstable_cache } from 'next/cache'
import type { Operations } from '@bhaddict/api-client'
import { api, terms } from './catalog'

const origin = process.env.BHADDICT_API_ORIGIN ?? 'http://localhost:8080'

export const catalogTerms = unstable_cache(terms, ['catalog-terms', origin], { revalidate: 300 })

export const arrivals = unstable_cache(
  async () => (await api.request('browse', { query: { sort: 'newest', sizePerPage: 4 } })).data,
  ['catalog-arrivals', origin],
  { revalidate: 30 },
)

type BrowseQuery = NonNullable<Operations['browse']['input']['query']>

async function browse(query: BrowseQuery) {
  return (await api.request('browse', { query })).data
}

const catalogFirstPage = unstable_cache(
  async () => browse({ sort: 'relevance', sizePerPage: 12 }),
  ['catalog-first-page', origin],
  { revalidate: 30 },
)

export function browseCatalog(query: BrowseQuery) {
  const { q, category, size, color, minPrice, maxPrice, sort, page, sizePerPage } = query
  const isDefault = !q && !category && !size && !color && minPrice == null && maxPrice == null
    && sort === 'relevance' && !page && sizePerPage === 12
  return isDefault ? catalogFirstPage() : browse(query)
}

export const catalogProduct = unstable_cache(
  async (slug: string) => {
    const { id, nameEn, nameKm, descriptionEn, descriptionKm, variants, sizeGuideId } =
      (await api.request('product', { path: { slug } })).data
    return { id, nameEn, nameKm, descriptionEn, descriptionKm, variants, sizeGuideId }
  },
  ['catalog-product', origin],
  { revalidate: 30 },
)

export const catalogSizeGuide = unstable_cache(
  async (id: string) => (await api.request('term', { path: { kind: 'size-guides', id } })).data,
  ['catalog-size-guide', origin],
  { revalidate: 300 },
)
