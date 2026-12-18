import Link from 'next/link'
import { Price } from '@bhaddict/ui'
import { backend } from '../../../../lib/backend'
import { orderFilters, statuses } from '../../../../lib/filters'
import { requireAdminSession } from '../../../../lib/session'
import { orderLabels } from '../../../../lib/order-labels'
import { QuickOrderAction } from '../../../order-tools'
import { MutationForm } from '../../../mutation-form'
import { actionForm } from '../../../../lib/admin-schema'
import { hasShipment } from '../../../../lib/order-shipment'

export default async function Orders({ params, searchParams }: {
  params: Promise<{ locale: string }>; searchParams: Promise<Record<string, unknown>>
}) {
  const { locale } = await params
  const { headers, role } = await requireAdminSession(locale)
  const { value, query } = orderFilters(await searchParams)
  const result = await backend.request('adminOrders', { query }, { headers }).catch(() => null)
  const delivery = new Set(await Promise.all((result?.data.items ?? [])
    .filter(order => ['SHIPPED', 'OUT_FOR_DELIVERY'].includes(order.status))
    .map(async order => await hasShipment(order.id) ? order.id : '')))
  function pageUrl(page: number) {
    const filters = new URLSearchParams({ page: String(page) })
    for (const key of ['status', 'from', 'to', 'search'] as const) {
      const item = value[key]
      if (item) filters.set(key, item)
    }
    return `?${filters}`
  }
  return <><h1>Orders</h1>
    <form method="get" className="panel stack">
      <div className="row items-end">
        <label>Order number or ID<input name="search" defaultValue={value.search} maxLength={80} pattern="[A-Za-z0-9_\-]+" /></label>
        <label>Status<select name="status" defaultValue={value.status ?? ''}>
          <option value="">All statuses</option>{statuses.map(status => <option key={status} value={status}>{orderLabels[status]}</option>)}
        </select></label>
        <label>From<input type="date" name="from" defaultValue={value.from} /></label>
        <label>Through<input type="date" name="to" defaultValue={value.to} /></label>
      </div>
      <div className="row"><button className="primary">Apply filters</button><Link href={`/${locale}/orders`}>Clear</Link></div>
    </form>
    {!result ? <p role="alert">Could not load orders. Refresh to try again.</p> : result.data.items.length ? <div className="owner-table"><table>
      <thead><tr><th>Order</th><th>Status</th><th>Total</th><th>Next steps</th></tr></thead><tbody>
      {result.data.items.map(order => {
        const url = `/${locale}/orders/${order.id}`
        return <tr key={order.id}><td><Link href={url}>{order.number}</Link></td>
          <td><span className="status-badge">{orderLabels[order.status]}</span></td>
          <td><Price amount={order.totals.payable} currency={order.totals.currency} locale={locale} /></td>
          <td><div className="row">
            {order.status === 'CONFIRMED' && <QuickOrderAction id={order.id} action="prepare" />}
            {order.status === 'PREPARING' && <MutationForm label="Ship" spec={actionForm('ship', { id: order.id })} />}
            {order.status === 'PREPARING' && role === 'ADMIN' && <MutationForm label="Cancel" spec={actionForm('adminCancel', { id: order.id })} />}
            {delivery.has(order.id) && <QuickOrderAction id={order.id} action="deliver" />}
            {order.paymentState === 'COD_DUE' && ['OUT_FOR_DELIVERY', 'DELIVERED', 'DELIVERY_FAILED'].includes(order.status) &&
              <MutationForm label="Record cash" spec={actionForm('collect', { id: order.id })} />}
          </div></td></tr>
      })}</tbody>
    </table></div> : <p>No matching orders.</p>}
    <div className="row">
      {value.page > 0 && <Link className="button" href={pageUrl(value.page - 1)}>Previous</Link>}
      {result && (value.page + 1) * result.data.pageSize < result.data.total && <Link className="button" href={pageUrl(value.page + 1)}>Next</Link>}
    </div>
  </>
}
