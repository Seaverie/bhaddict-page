import type { MetadataRoute } from 'next'
import { connection } from 'next/server'
import { api } from '../lib/catalog'

export default async function sitemap(): Promise<MetadataRoute.Sitemap> {
  await connection()
  const origin = process.env.BHADDICT_STOREFRONT_ORIGIN ?? 'http://localhost:3000'
  const paths = ['', '/products', '/collections', '/contact', '/policies/delivery', '/policies/returns', '/policies/privacy', '/policies/terms']
  try {
    let page = 0
    for (;;) {
      const { data } = await api.request('browse', { query: { page, sizePerPage: 50 } })
      paths.push(...data.items.map(item => `/products/${item.slug}`))
      page++
      if (data.items.length === 0 || page * data.pageSize >= data.total) break
    }
  } catch {
    // Keep public entry points available when catalog data is temporarily offline.
  }
  return ['en', 'km'].flatMap(locale => paths.map(path => ({ url: new URL(`/${locale}${path}`, origin).href })))
}
