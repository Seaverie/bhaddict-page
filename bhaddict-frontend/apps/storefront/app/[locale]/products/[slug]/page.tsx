import { ApiError } from '@bhaddict/api-client'
import type { Metadata } from 'next'
import { headers } from 'next/headers'
import { notFound } from 'next/navigation'
import { cache } from 'react'
import { api, coverFor, name } from '../../../../lib/catalog'
import { catalogProduct, catalogSizeGuide, catalogTerms } from '../../../../lib/catalog-data'
import { messages } from '../../../../lib/messages'
import { VariantPicker } from './variant-picker'
import { Gallery } from './gallery'

type Props = { params: Promise<{ locale: string; slug: string }> }

const productBySlug = cache(async (slug: string) => {
  try {
    return await catalogProduct(slug)
  } catch (error) {
    if (error instanceof ApiError && error.status === 404) notFound()
    throw error
  }
})

export async function generateMetadata({ params }: Props): Promise<Metadata> {
  const { locale, slug } = await params
  const product = await productBySlug(slug)
  return { title: `${name(product, locale)} | Bhaddict`, description: locale === 'km' ? product.descriptionKm : product.descriptionEn }
}

export default async function ProductPage({ params }: Props) {
  const { locale, slug } = await params
  const t = messages(locale)
  const productRequest = productBySlug(slug)
  const [product, options, secondary, requestHeaders] = await Promise.all([
    productRequest,
    Promise.allSettled([catalogTerms('sizes'), catalogTerms('colors')]),
    productRequest.then(item => Promise.allSettled([
      api.request('publicReviews', { path: { id: item.id } }),
      item.sizeGuideId ? catalogSizeGuide(item.sizeGuideId) : null,
    ])),
    headers(),
  ])
  const [sizes, colors] = options
  const [reviews, guide] = secondary
  const label = name(product, locale)
  const cover = coverFor(slug)
  const description = locale === 'km' ? product.descriptionKm : product.descriptionEn
  const variants = product.variants.filter(variant => variant.active)
  const offers = variants.map(variant => ({
    '@type': 'Offer', price: variant.priceUsd, priceCurrency: 'USD', sku: variant.sku,
    availability: variant.availableStock > 0 ? 'https://schema.org/InStock' : 'https://schema.org/OutOfStock',
  }))
  const jsonLd = JSON.stringify({ '@context': 'https://schema.org', '@type': 'Product', name: label, description, offers })
    .replaceAll('<', '\\u003c')
  const nonce = requestHeaders.get('x-bhaddict-nonce') ?? undefined
  return <article className="stack">
    <script nonce={nonce} type="application/ld+json" dangerouslySetInnerHTML={{ __html: jsonLd }} />
    <div className="split stack">
      <Gallery images={cover ? [cover, cover.replace(/\.webp$/, '-detail.webp')] : []} label={label} locale={locale} />
      <div className="stack"><h1>{label}</h1><p>{description}</p>
        <VariantPicker productId={product.id} variants={variants}
          sizes={sizes.status === 'fulfilled' ? sizes.value.filter(size => variants.some(variant => variant.sizeId === size.id)) : []}
          colors={colors.status === 'fulfilled' ? colors.value.filter(color => variants.some(variant => variant.colorId === color.id)) : []} />
        {guide.status === 'fulfilled' && guide.value && <details>
          <summary>{t.guide}</summary>
          <p className="whitespace-pre-wrap">{locale === 'km' ? guide.value.detailsKm : guide.value.detailsEn}</p>
        </details>}
      </div>
    </div>
    <section className="stack"><h2>{t.reviews}</h2>
      {reviews.status === 'rejected' ? <p role="alert">{t.unavailable}</p>
        : reviews.value.data.items.length ? reviews.value.data.items.map(review =>
          <article className="panel" key={review.id}><p>{review.rating} / 5</p><p>{review.body}</p></article>)
          : <p>{t.noReviews}</p>}
    </section>
  </article>
}
