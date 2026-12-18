import Link from 'next/link'
import { name, terms } from '../../../lib/catalog'
import { messages } from '../../../lib/messages'

export default async function Collections({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params
  const t = messages(locale)
  const items = await terms('collections').catch(() => null)
  return <div className="stack"><h1>{t.collections}</h1>
    {items === null ? <p role="alert">{t.unavailable}</p> : items.length === 0 ? <p>{t.noCollections}</p> :
      items.map(item => <section className="panel stack" id={item.slug} key={item.id}>
        <h2>{name(item, locale)}</h2><p>{locale === 'km' ? item.detailsKm : item.detailsEn}</p>
      </section>)}
    <p>{t.collectionGap}</p>
    <Link className="button" href={`/${locale}/products`}>{t.allProducts}</Link>
  </div>
}
