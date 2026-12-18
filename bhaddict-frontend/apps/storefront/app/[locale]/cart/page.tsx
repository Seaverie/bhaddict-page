import Link from 'next/link'
import { Price } from '@bhaddict/ui'
import { api } from '../../../lib/catalog'
import { storefrontSession } from '../../../lib/session'
import { Quantity } from './quantity'

export default async function Cart({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params
  const km = locale === 'km'
  const { access, guestCart, headers } = await storefrontSession()
  const result = access || guestCart
    ? await api.request('cart', { header: { 'X-Guest-Cart': guestCart } }, { headers }).catch(() => null)
    : { data: { items: [] } }
  return <div className="stack">
    <h1>{km ? 'កន្ត្រក' : 'Cart'}</h1>
    {!result ? <p role="alert">{km ? 'កន្ត្រកមិនអាចប្រើបាន។' : 'Cart is temporarily unavailable.'}</p>
      : result.data.items.length === 0 ? <p>{km ? 'កន្ត្រករបស់អ្នកទទេ។' : 'Your cart is empty.'}</p>
        : <>
          {result.data.items.map(line => <article className="panel stack" key={line.variantId}>
            <h2>{line.sku}</h2>
            <Price amount={line.priceUsd} locale={locale} />
            {!line.available && <p role="alert">{km ? 'ទំនិញនេះអស់ពីស្តុក។' : 'This item is unavailable.'}</p>}
            <Quantity id={line.variantId} value={line.quantity} km={km} />
          </article>)}
          <Link className="button primary" href={`/${locale}/checkout`}>{km ? 'ទូទាត់' : 'Checkout'}</Link>
        </>}
    <Link href={`/${locale}/products`}>{km ? 'បន្តទិញទំនិញ' : 'Continue shopping'}</Link>
  </div>
}
