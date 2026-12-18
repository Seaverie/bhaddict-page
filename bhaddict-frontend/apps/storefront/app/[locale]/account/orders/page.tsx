import Link from 'next/link'
import { Price } from '@bhaddict/ui'
import { api } from '../../../../lib/catalog'
import { storefrontSession } from '../../../../lib/session'

export default async function History({ params, searchParams }: { params: Promise<{ locale: string }>; searchParams: Promise<{ page?: string }> }) {
  const { locale } = await params
  const { page: raw } = await searchParams
  const page = /^\d{1,5}$/.test(raw ?? '') ? Number(raw) : 0
  const { headers } = await storefrontSession()
  const orders = await api.request('list', { query: { page } }, { headers }).catch(() => null)
  const km = locale === 'km'
  return <section className="stack"><h1>{km ? 'ការបញ្ជាទិញ' : 'Order history'}</h1>
    {orders === null ? <p role="alert">{km ? 'មិនអាចផ្ទុកបាន។' : 'Could not load orders.'}</p>
      : orders.data.items.length === 0 ? <p>{km ? 'មិនទាន់មានការបញ្ជាទិញទេ។' : 'No orders yet.'}</p>
        : <ul className="stack">{orders.data.items.map(order => <li className="panel row" key={order.id}>
          <Link href={`/${locale}/orders/${order.id}`}>{order.number}</Link>
          <span>{order.status.replaceAll('_', ' ')}</span>
          <Price amount={order.totals.payable} currency={order.totals.currency} locale={locale} />
        </li>)}</ul>}
    <div className="row">
      {page > 0 && <Link className="button" href={`?page=${page - 1}`}>{km ? 'មុន' : 'Previous'}</Link>}
      {orders && (page + 1) * orders.data.pageSize < orders.data.total && <Link className="button" href={`?page=${page + 1}`}>{km ? 'បន្ទាប់' : 'Next'}</Link>}
    </div>
  </section>
}
