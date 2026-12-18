import Link from 'next/link'
import { notFound } from 'next/navigation'
import { z } from 'zod'
import { Price } from '@bhaddict/ui'
import { api, name } from '../../../../lib/catalog'
import { orderSession } from '../../../../lib/order-session'
import { paymentMessage } from '../../../../lib/payment-message'
import { OrderControls } from './order-controls'

export default async function OrderPage({ params }: { params: Promise<{ locale: string; id: string }> }) {
  const { locale, id } = await params
  const km = locale === 'km'
  if (!z.uuid().safeParse(id).success) notFound()
  const { header, headers } = await orderSession(id)
  const [order, shipment] = await Promise.allSettled([
    api.request('get_1', { path: { id }, header }, { headers }),
    api.request('tracking', { path: { id }, header }, { headers }),
  ])
  if (order.status === 'rejected') return <div className="stack">
    <h1>{km ? 'ការបញ្ជាទិញ' : 'Order'}</h1>
    <p role="alert">{km ? 'មិនអាចបើកការបញ្ជាទិញបាន។' : 'Could not open this order.'}</p>
    <Link href={`/${locale}/orders/recover?id=${id}`}>{km ? 'សង្គ្រោះការបញ្ជាទិញ' : 'Recover my order'}</Link>
  </div>
  const data = order.value.data
  return <div className="stack">
    <h1>{data.number}</h1>
    <p>{data.status.replaceAll('_', ' ')} · {paymentMessage(data.paymentState, locale)}</p>
    <Price amount={data.totals.payable} currency={data.totals.currency} locale={locale} />
    {data.paymentMethod === 'KHQR' && <Link className="button" href={`/${locale}/orders/${id}/payment`}>{km ? 'ការទូទាត់' : 'Payment'}</Link>}
    <ul>{data.items.map(item => <li key={item.id}>{name(item, locale)} × {item.quantity}</li>)}</ul>
    <h2>{km ? 'តាមដានការដឹកជញ្ជូន' : 'Delivery tracking'}</h2>
    {shipment.status === 'fulfilled' && shipment.value.data && <p>{shipment.value.data.carrier} · {shipment.value.data.trackingNumber}</p>}
    <ol className="stack">{data.history.map((event, index) => <li key={`${event.createdAt}-${index}`}>
      {event.status.replaceAll('_', ' ')} · <time dateTime={event.createdAt}>{new Date(event.createdAt).toLocaleString(locale, { timeZone: 'Asia/Phnom_Penh' })}</time>
    </li>)}</ol>
    <OrderControls order={{ ...data, shippingAddress: undefined }} locale={locale} />
  </div>
}
