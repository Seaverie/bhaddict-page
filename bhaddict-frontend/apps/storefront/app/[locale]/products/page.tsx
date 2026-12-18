import Link from 'next/link'
import { z } from 'zod'
import { name } from '../../../lib/catalog'
import { browseCatalog, catalogTerms } from '../../../lib/catalog-data'
import { ProductCards } from '../../../lib/catalog-ui'
import { messages } from '../../../lib/messages'

const filters = z.object({
  q: z.string().trim().max(100).catch('').default(''),
  category: z.uuid().optional().catch(undefined),
  size: z.uuid().optional().catch(undefined),
  color: z.uuid().optional().catch(undefined),
  minPrice: z.coerce.number().nonnegative().optional().catch(undefined),
  maxPrice: z.coerce.number().nonnegative().optional().catch(undefined),
  page: z.coerce.number().int().min(0).max(10000).catch(0).default(0),
  sort: z.enum(['relevance', 'newest', 'price-asc', 'price-desc']).catch('relevance').default('relevance'),
})

export const metadata = { title: 'Shop clothing | Bhaddict', description: 'Search and filter the Bhaddict clothing catalog.' }

export default async function Products({ params, searchParams }: {
  params: Promise<{ locale: string }>
  searchParams: Promise<Record<string, string | string[] | undefined>>
}) {
  const [{ locale }, raw] = await Promise.all([params, searchParams])
  const t = messages(locale)
  const query = filters.parse(Object.fromEntries(Object.entries(raw).filter(([, value]) => typeof value === 'string' && value !== '')))
  const [products, categories, sizes, colors] = await Promise.allSettled([
    browseCatalog({ ...query, sizePerPage: 12 }),
    catalogTerms('categories'), catalogTerms('sizes'), catalogTerms('colors'),
  ])
  function pageUrl(page: number) {
    const search = new URLSearchParams()
    for (const [key, value] of Object.entries({ ...query, page })) {
      if (value !== undefined && value !== '') search.set(key, String(value))
    }
    return `?${search}`
  }
  const data = products.status === 'fulfilled' ? products.value : null
  const groups = [
    { key: 'category', label: t.category, items: categories },
    { key: 'size', label: t.size, items: sizes },
    { key: 'color', label: t.color, items: colors },
  ] as const
  return <div className="stack"><h1>{t.productList}</h1>
    <form method="get" className="panel stack">
      <label>{t.search}<input name="q" type="search" defaultValue={query.q} /></label>
      <div className="row items-end">
        {groups.map(group => <label key={group.key}>{group.label}
          <select name={group.key} defaultValue={query[group.key] ?? ''}>
            <option value="">{t.any}</option>
            {group.items.status === 'fulfilled' && group.items.value.map(item =>
              <option value={item.id} key={item.id}>{name(item, locale)}</option>)}
          </select>
        </label>)}
        <label>{t.min}<input name="minPrice" type="number" min="0" step=".01" defaultValue={query.minPrice} /></label>
        <label>{t.max}<input name="maxPrice" type="number" min="0" step=".01" defaultValue={query.maxPrice} /></label>
        <label>{t.sort}<select name="sort" defaultValue={query.sort}>
          <option value="relevance">{t.relevance}</option><option value="newest">{t.newest}</option>
          <option value="price-asc">{t.priceAsc}</option><option value="price-desc">{t.priceDesc}</option>
        </select></label>
      </div>
      <div className="row"><button className="primary">{t.searchAction}</button>
        <Link href={`/${locale}/products`} className="button">{t.clear}</Link></div>
    </form>
    {groups.some(group => group.items.status === 'rejected') && data && <p role="alert">{t.unavailable}</p>}
    {!data ? <p role="alert">{t.unavailable}</p> : data.items.length
      ? <ProductCards items={data.items} locale={locale} /> : <p>{t.noProducts}</p>}
    {data && (query.page > 0 || data.total > data.pageSize) && <nav className="row" aria-label={t.productList}>
      {query.page > 0 && <Link className="button" href={pageUrl(query.page - 1)}>{t.prev}</Link>}
      <span>{t.page.replace('{page}', String(query.page + 1))}</span>
      {(query.page + 1) * data.pageSize < data.total && <Link className="button" href={pageUrl(query.page + 1)}>{t.next}</Link>}
    </nav>}
  </div>
}
