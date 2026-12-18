import Link from 'next/link'
import { api, name } from '../../../../lib/catalog'
import { storefrontSession } from '../../../../lib/session'
import { RemoveWish } from './remove-wish'

export default async function Wishlist({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params
  const { headers } = await storefrontSession()
  const wishes = await api.request('wishlist', {}, { headers }).catch(() => null)
  const km = locale === 'km'
  return <section className="stack"><h1>{km ? 'បញ្ជីចំណូលចិត្ត' : 'Wishlist'}</h1>
    {wishes === null ? <p role="alert">{km ? 'មិនអាចផ្ទុកបាន។' : 'Could not load your wishlist.'}</p>
      : wishes.data.length === 0 ? <p>{km ? 'បញ្ជីរបស់អ្នកទទេ។' : 'Your wishlist is empty.'}</p>
        : <ul className="stack">{wishes.data.map(item => <li className="panel row" key={item.productId}>
          <Link href={`/${locale}/products/${item.slug}`}>{name(item, locale)}</Link>
          <RemoveWish productId={item.productId} locale={locale} />
        </li>)}</ul>}
  </section>
}
