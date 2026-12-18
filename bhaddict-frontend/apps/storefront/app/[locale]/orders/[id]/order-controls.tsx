'use client'

import { formError, type Schemas } from '@bhaddict/api-client'
import { Price } from '@bhaddict/ui'
import { useRouter } from 'next/navigation'
import { useState, useTransition } from 'react'
import { actOnOrder, exchangeOptions } from '../../../order-actions'

type Result = Extract<Awaited<ReturnType<typeof actOnOrder>>, { ok: true }>
type View = Result['view']

export function OrderControls({ order, locale }: { order: Schemas['OrderResponse']; locale: string }) {
  const l = (en: string, km: string) => locale === 'km' ? km : en
  const router = useRouter()
  const [pending, start] = useTransition()
  const [view, setView] = useState<View>()
  const [message, setMessage] = useState<'saved' | 'error'>()
  const [error, setError] = useState('')
  const [mode, setMode] = useState<'cancel' | 'return' | 'review'>()
  const [item, setItem] = useState(order.items[0]?.id ?? '')
  const [replacements, setReplacements] = useState<{ id: string; label: string }[] | null>(null)
  const selected = order.items.find(line => line.id === item)
  function run(input: unknown) {
    start(async () => {
      const result = await actOnOrder(order.id, input)
      if (result.ok) {
        setView(result.view)
        setMessage(result.view ? undefined : 'saved')
        setMode(undefined)
        if (!result.view) router.refresh()
      } else { setError(formError(result, locale)); setMessage('error') }
    })
  }
  const address = view?.kind === 'invoice' ? view.data.recipient : view?.data
  return <section className="stack">
    <div className="row">
      <button disabled={pending} onClick={() => run({ kind: 'address' })}>{l('Delivery address', 'អាសយដ្ឋានដឹកជញ្ជូន')}</button>
      {order.invoiceNumber && <button disabled={pending} onClick={() => run({ kind: 'invoice' })}>{l('Invoice', 'វិក្កយបត្រ')}</button>}
      {['AWAITING_PAYMENT', 'CONFIRMED', 'PREPARING'].includes(order.status) && !order.cancellationRequested &&
        <button disabled={pending} onClick={() => setMode('cancel')}>{l('Cancel order', 'បោះបង់ការបញ្ជាទិញ')}</button>}
      {order.status === 'DELIVERED' && <>
        <button disabled={pending} onClick={() => {
          setMode('return')
          start(async () => setReplacements(await exchangeOptions(order.id, item, locale)))
        }}>{l('Request return or exchange', 'ស្នើសុំត្រឡប់ ឬប្តូរ')}</button>
        <button disabled={pending} onClick={() => setMode('review')}>{l('Leave a review', 'សរសេរការវាយតម្លៃ')}</button>
      </>}
    </div>
    {view && address && <div className="panel stack">
      {view.kind === 'invoice' && <>
        <h2>{l('Invoice', 'វិក្កយបត្រ')} {view.data.invoiceNumber}</h2>
        <p>{view.data.storeName} · {view.data.orderNumber}</p>
        <ul>{view.data.items.map(item => <li key={item.id}>{locale === 'km' ? item.nameKm : item.nameEn} × {item.quantity} <Price amount={item.totalUsd} locale={locale} /></li>)}</ul>
        <Price amount={view.data.totals.payable} currency={view.data.totals.currency} locale={locale} />
        <button onClick={() => window.print()}>{l('Print invoice', 'បោះពុម្ពវិក្កយបត្រ')}</button>
      </>}
      <p>{address.recipientName} · {address.addressLine}</p>
      <p>{[address.commune, address.district, address.province].map(place => locale === 'km' ? place.nameKm : place.nameEn).join(', ')}</p>
      <p>•••• {address.recipientPhone.slice(-4)}</p>
    </div>}
    {mode && <form className="panel stack" onSubmit={event => {
      event.preventDefault()
      const form = new FormData(event.currentTarget)
      const item = String(form.get('item') ?? '')
      const reason = String(form.get('reason') ?? '')
      if (mode === 'cancel') run({ kind: mode, reason })
      if (mode === 'return') run({ kind: mode, item, reason, quantity: Number(form.get('quantity')), replacement: form.get('replacement') || undefined })
      if (mode === 'review') run({ kind: mode, item, rating: Number(form.get('rating')), body: reason })
    }}>
      {mode !== 'cancel' && <label>{l('Item', 'ទំនិញ')}<select name="item" required value={item} onChange={event => {
        const value = event.target.value
        setItem(value)
        setReplacements(null)
        if (mode === 'return') start(async () => setReplacements(await exchangeOptions(order.id, value, locale)))
      }}>{order.items.map(item =>
        <option key={item.id} value={item.id}>{locale === 'km' ? item.nameKm : item.nameEn}</option>)}</select></label>}
      {mode === 'return' && <>
        <label>{l('Quantity', 'ចំនួន')}<input name="quantity" type="number" min="1" max={selected?.quantity ?? 1} defaultValue="1" required /></label>
        <label>{l('Replacement', 'ជម្រើសប្តូរ')}<select name="replacement" key={item} disabled={pending}>
          <option value="">{l('Return without exchange', 'ត្រឡប់ដោយមិនប្តូរ')}</option>
          {replacements?.map(replacement => <option key={replacement.id} value={replacement.id}>{replacement.label}</option>)}
        </select></label>
      </>}
      {mode === 'review' && <label>{l('Rating', 'ពិន្ទុ')}<input name="rating" type="number" min="1" max="5" defaultValue="5" required /></label>}
      <label>{mode === 'review' ? l('Review', 'ការវាយតម្លៃ') : l('Reason', 'មូលហេតុ')}
        <textarea name="reason" required maxLength={mode === 'review' ? 1000 : 250} />
      </label>
      <div className="row"><button className="primary" disabled={pending}>{l('Confirm', 'បញ្ជាក់')}</button>
        <button type="button" onClick={() => setMode(undefined)}>{l('Back', 'ត្រឡប់')}</button></div>
    </form>}
    {message && <p role={message === 'error' ? 'alert' : 'status'}>{message === 'error' ?
      error : l('Request saved.', 'បានរក្សាទុកសំណើ។')}</p>}
  </section>
}
