import { Price } from '@bhaddict/ui'
import Image from 'next/image'
import Link from 'next/link'
import { coverFor, name, type ProductSummary } from './catalog'
import { messages } from './messages'

export function ProductCover({ slug, label, eager = false }: { slug: string; label: string; eager?: boolean }) {
  const src = coverFor(slug, true)
  return src ? <Image unoptimized className="cover" src={src} alt={label} width={256} height={320}
    loading={eager ? 'eager' : 'lazy'} /> : <div className="cover grid place-content-center p-4 text-center">{label}</div>
}

export function ProductCards({ items, locale, eagerFirst = false }: { items: ProductSummary[]; locale: string; eagerFirst?: boolean }) {
  return <div className="cards">{items.map((item, index) => <article key={item.id}>
    <Link href={`/${locale}/products/${item.slug}`} className="grid gap-2">
      <ProductCover slug={item.slug} label={name(item, locale)} eager={eagerFirst && index === 0} />
      <span className="font-bold">{name(item, locale)}</span>
      {item.minPriceUsd == null ? <span className="muted">{messages(locale).soldOut}</span>
        : <span className="row"><Price amount={item.minPriceUsd} locale={locale} />
          {item.minPriceKhr != null && <Price amount={item.minPriceKhr} currency="KHR" locale={locale} />}</span>}
    </Link>
  </article>)}</div>
}
