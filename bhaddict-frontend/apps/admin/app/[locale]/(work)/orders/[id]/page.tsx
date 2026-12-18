import Link from 'next/link'
import { notFound } from 'next/navigation'
import { Price } from '@bhaddict/ui'
import { z } from 'zod'
import { backend } from '../../../../../lib/backend'
import { canAct, type Action } from '../../../../../lib/access'
import { actionForm } from '../../../../../lib/admin-schema'
import { requireAdminSession } from '../../../../../lib/session'
import { MutationForm } from '../../../../mutation-form'
import { QuickOrderAction } from '../../../../order-tools'
import { shipmentForOrder } from '../../../../../lib/order-shipment'
import { orderLabels } from '../../../../../lib/order-labels'

const refundLabels = {
  REFUND_PENDING: ['Refund pending', 'កំពុងរង់ចាំការសងប្រាក់'],
  PARTIALLY_REFUNDED: ['Partially refunded', 'បានសងប្រាក់មួយផ្នែក'],
  REFUNDED: ['Refunded', 'បានសងប្រាក់'],
}

export default async function AdminOrder({ params }: {
  params: Promise<{ locale: string; id: string }>
}) {
  const { locale, id } = await params
  if (!z.uuid().safeParse(id).success) notFound()
  const { headers, role } = await requireAdminSession(locale)
  const result = await backend.request('adminOrder', { path: { id } }, { headers }).catch(() => null)
  if (!result) return <p role="alert">Could not load this order.</p>
  const order = result.data
  const refundStatus = Object.hasOwn(refundLabels, order.paymentState)
    ? refundLabels[order.paymentState as keyof typeof refundLabels][locale === 'km' ? 1 : 0] : undefined
  const current = await shipmentForOrder(id, headers).catch(() => undefined)
  const controls: { action: Action; label: string; visible: boolean }[] = [
    { action: 'ship', label: 'Ship', visible: order.status === 'PREPARING' },
    { action: 'adminCancel', label: 'Cancel', visible: order.status === 'PREPARING' },
    { action: 'collect', label: 'Record cash', visible: order.paymentMethod === 'COD' && order.paymentState === 'COD_DUE' && ['OUT_FOR_DELIVERY', 'DELIVERED', 'DELIVERY_FAILED'].includes(order.status) },
    { action: 'reconcile', label: 'Reconcile KHQR payment', visible: order.paymentMethod === 'KHQR' && order.paymentState !== 'PAID' },
  ]
  return <>
    <Link href={`/${locale}/orders`}>Orders</Link>
    <h1>{order.number}</h1>
    <p><span className="status-badge">{orderLabels[order.status]}</span> · {order.paymentMethod === 'COD' ? 'Cash on delivery' : 'KHQR'}</p>
    {refundStatus && <p><span className="status-badge">{refundStatus}</span> {role === 'ADMIN' &&
      <Link href={`/${locale}/refunds`}>{locale === 'km' ? 'មើលការសងប្រាក់' : 'View refunds'}</Link>}</p>}
    <section className="panel stack"><h2>Items and totals</h2>
      <ul>{order.items.map(item => <li key={item.id}>{item.nameEn} · {item.sku} × {item.quantity} <Price amount={item.totalUsd} locale={locale} /></li>)}</ul>
      <p>Payable <Price amount={order.totals.payable} currency={order.totals.currency} locale={locale} /></p>
      {order.shippingAddress && <p>{order.shippingAddress.recipientName} · {order.shippingAddress.addressLine} · •••• {order.shippingAddress.recipientPhone.slice(-4)}</p>}
    </section>
    <div id="delivery" className="row">{order.status === 'CONFIRMED' && <QuickOrderAction id={id} action="prepare" />}
    {current && ['SHIPPED', 'OUT_FOR_DELIVERY'].includes(current.status) && <QuickOrderAction id={id} action="deliver" />}</div>
    {controls.filter(control => control.visible && canAct(role, control.action)).map(control =>
      <div key={control.action} id={control.action}><MutationForm open spec={actionForm(control.action, { id })} label={control.label} /></div>)}
    <section className="panel stack"><h2>Shipment</h2>
      {current ? <>
        <p>{current.carrier} · {current.trackingNumber} · {current.status.replaceAll('_', ' ')}</p>
        <ul>{current.events.map((event, index) => <li key={index}>{event.status.replaceAll('_', ' ')}</li>)}</ul>
        <MutationForm spec={actionForm('event', { id: current.id })} label="Add tracking event" />
        <MutationForm spec={actionForm('inspect', { id: current.id })} label="Record return inspection" />
        {canAct(role, 'updateShipment') && <MutationForm spec={actionForm('updateShipment', { id: current.id })} label="Update shipment"
          values={{ carrier: current.carrier, trackingNumber: current.trackingNumber }} />}
      </> : current === undefined ? <p role="alert">Could not load shipping details. Refresh to try again.</p>
        : order.history.some(event => event.status === 'SHIPPED')
          ? <p>Shipping details for this earlier order are unavailable here. See its progress below.</p>
          : <p>This order has not shipped yet.</p>}
    </section>
    <section className="panel stack"><h2>Order timeline</h2>
      <ol className="order-timeline">{order.history.map((event, index) => <li key={index}>{orderLabels[event.status]} ·
        <time dateTime={event.createdAt}>{new Date(event.createdAt).toLocaleString(locale, { timeZone: 'Asia/Phnom_Penh' })}</time>
      </li>)}</ol>
    </section>
  </>
}
