import Link from 'next/link'
import { Price } from '@bhaddict/ui'
import { backend } from '../../../lib/backend'
import { requireAdminSession } from '../../../lib/session'
import { businessDate, nextDate } from '../../../lib/filters'

async function lowStockCount(headers: HeadersInit) {
  let after: string | undefined
  let low = 0
  for (;;) {
    const batch = await backend.request('balances', { query: { after, limit: 100 } }, { headers })
    low += batch.data.filter(item => item.available <= item.lowThreshold).length
    if (batch.data.length < 100) return low
    const last = batch.data.at(-1)?.variantId
    if (!last || last === after) throw new Error('Inventory cursor did not advance')
    after = last
  }
}

export default async function Dashboard({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params
  const { headers, role } = await requireAdminSession(locale)
  const admin = role === 'ADMIN'
  const today = businessDate()
  const [orders, newOrders, inventory, sales, reviews] = await Promise.allSettled([
    backend.request('adminStatusCounts', {}, { headers }),
    backend.request('adminStatusCounts', { query: {
      status: 'CONFIRMED', createdFrom: today + 'T00:00:00+07:00', createdBefore: nextDate(today) + 'T00:00:00+07:00',
    } }, { headers }),
    lowStockCount(headers),
    admin ? backend.request('sales', { query: { from: today, to: today, groupBy: 'TOTAL' } }, { headers }) : null,
    admin ? backend.request('reviews', {}, { headers }) : null,
  ])
  const unavailable = <span role="alert">Could not load. Refresh to try again.</span>
  const cards = [
    ...(admin ? [{ label: 'Today’s sales', href: 'sales', value: sales.status === 'fulfilled' && sales.value
      ? sales.value.data.length ? sales.value.data.map(row => <div key={row.currency}><Price amount={row.net} currency={row.currency} locale={locale} /></div>) : 'No sales yet' : unavailable }] : []),
    { label: 'New orders today', href: 'orders?status=CONFIRMED&from=' + today + '&to=' + today, value: newOrders.status === 'fulfilled' ? newOrders.value.data.total : unavailable },
    { label: 'Orders to ship', href: 'orders?status=PREPARING', value: orders.status === 'fulfilled' ? orders.value.data.counts.PREPARING ?? 0 : unavailable },
    { label: 'Low stock', href: 'inventory', value: inventory.status === 'fulfilled' ? inventory.value : unavailable },
    ...(admin ? [{ label: 'Payments to review', href: 'payment-reviews', value: reviews.status === 'fulfilled' && reviews.value ? reviews.value.data.filter(review => !review.resolvedAt).length : unavailable }] : []),
  ]
  return <><h1>Dashboard</h1><div className="owner-cards">{cards.map(card =>
    <section className="panel stack" key={card.href}>
      <h2>{card.label}</h2><div className="owner-value">{card.value}</div>
      <Link href={'/' + locale + '/' + card.href}>View {card.label.toLowerCase()}</Link>
    </section>)}</div></>
}
