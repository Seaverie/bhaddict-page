import Link from 'next/link'
import { name } from '../../lib/catalog'
import { arrivals as loadArrivals, catalogTerms } from '../../lib/catalog-data'
import { ProductCards } from '../../lib/catalog-ui'
import { messages } from '../../lib/messages'

export const metadata = { title: 'Bhaddict | Everyday clothing', description: 'Browse Bhaddict clothing and new arrivals.' }

export default async function StoreHome({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params
  const t = messages(locale)
  const [arrivals, collections] = await Promise.allSettled([
    loadArrivals(), catalogTerms('collections'),
  ])
  return <div className="stack">
    <section className="hero stack justify-items-start">
      <h1>{t.headline}</h1><p>{t.intro}</p>
      <Link className="button primary" href={`/${locale}/products`}>{t.allProducts}</Link>
    </section>
    <section className="stack"><h2>{t.collections}</h2>
      {collections.status === 'fulfilled' ? collections.value.length
        ? <div className="row">{collections.value.map(item => <Link className="button" key={item.id}
          href={`/${locale}/collections#${item.slug}`}>{name(item, locale)}</Link>)}</div>
        : <p>{t.noCollections}</p> : <p role="alert">{t.unavailable}</p>}
    </section>
    <section className="stack"><h2>{t.arrivals}</h2>
      {arrivals.status === 'fulfilled' ? arrivals.value.items.length
        ? <ProductCards items={arrivals.value.items} locale={locale} eagerFirst />
        : <p>{t.noProducts}</p> : <p role="alert">{t.unavailable}</p>}
    </section>
  </div>
}
