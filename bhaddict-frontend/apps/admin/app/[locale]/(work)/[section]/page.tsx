import Link from 'next/link'
import { notFound } from 'next/navigation'
import { z } from 'zod'
import { backend } from '../../../../lib/backend'
import { canAct, canView, sectionLabel, sections, type Action, type Section } from '../../../../lib/access'
import { actionForm } from '../../../../lib/admin-schema'
import { requireAdminSession } from '../../../../lib/session'
import { businessDate } from '../../../../lib/filters'
import { MutationForm } from '../../../mutation-form'
import { SalesExport } from '../../../sales-export'
import { RecordDetails, defaults } from '../../../record-details'
import { BrowseTable } from '../../../browse-table'

const terms = ['categories', 'brands', 'collections', 'sizes', 'colors', 'size-guides']
const create: Partial<Record<Section, [Action, string]>> = {
  products: ['createProduct', 'Create product'], inventory: ['adjust', 'Adjust stock'],
  promotions: ['createPromotion', 'Create promotion'],
  coupons: ['createCoupon', 'Create coupon'], 'exchange-rates': ['changeRate', 'Set exchange rate'],
}
const controls: Partial<Record<Section, [Action, string][]>> = {
  promotions: [['updatePromotion', 'Edit promotion'], ['archivePromotion', 'Archive promotion']],
  coupons: [['updateCoupon', 'Edit coupon'], ['archiveCoupon', 'Archive coupon']],
  'payment-reviews': [['resolve', 'Resolve payment review']],
  users: [['updateProfile_1', 'Edit user'], ['changeRole', 'Change role']],
  notifications: [['retry', 'Retry notification']],
  inventory: [['threshold', 'Set stock threshold']],
  returns: [['decide', 'Update return']],
  reviews: [['moderate', 'Moderate review']],
  'shipping-rates': [['changeDelivery', 'Set delivery rate']],
}

export default async function AdminSection({ params, searchParams }: {
  params: Promise<{ locale: string; section: string }>; searchParams: Promise<Record<string, string | undefined>>
}) {
  const { locale, section: key } = await params
  const { headers, role } = await requireAdminSession(locale)
  if (!Object.hasOwn(sections, key) || !canView(role, key as Section)) notFound()
  const section = key as Section
  const raw = await searchParams
  const page = /^\d{1,5}$/.test(raw.page ?? '') ? Number(raw.page) : 0
  const query = { page }
  const from = z.iso.date().catch(businessDate()).parse(raw.from)
  const to = z.iso.date().catch(businessDate()).parse(raw.to)
  const currency = z.enum(['USD', 'KHR']).optional().catch(undefined).parse(raw.currency)
  const after = z.uuid().optional().catch(undefined).parse(raw.after)
  const variantId = z.uuid().optional().catch(undefined).parse(raw.variantId)
  const state = z.enum(['PENDING', 'PUBLISHED', 'REJECTED', 'REMOVED']).optional().catch(undefined).parse(raw.state)
  const isTerm = terms.includes(section)
  const request = async () => {
    if (isTerm) return (await backend.request('adminTerms', { path: { kind: section } }, { headers })).data
    switch (section) {
      case 'products': return (await backend.request('adminProducts', { query }, { headers })).data
      case 'inventory': return raw.tab === 'movements'
        ? variantId ? (await backend.request('movements', { query: { variantId, limit: 50 } }, { headers })).data : []
        : (await backend.request('balances', { query: { after, limit: 50 } }, { headers })).data
      case 'returns': return (await backend.request('staffList', { query }, { headers })).data
      case 'reviews': return (await backend.request('moderation', { query: { page, state } }, { headers })).data
      case 'shipping-rates': return (await backend.request('ratesByZone', {}, { headers })).data
      case 'exchange-rates': return (await backend.request('rates', {}, { headers })).data
      case 'payment-reviews': return (await backend.request('reviews', {}, { headers })).data
      case 'promotions': return (await backend.request('promotions', { query }, { headers })).data
      case 'coupons': return (await backend.request('coupons', { query }, { headers })).data
      case 'users': return (await backend.request('users', { query }, { headers })).data
      case 'notifications': return (await backend.request('list_2', {}, { headers })).data
      case 'audit': return (await backend.request('audit', { query: { before: /^\d+$/.test(raw.before ?? '') ? Number(raw.before) : undefined } }, { headers })).data
      case 'sales': return (await backend.request('sales', { query: { from, to, groupBy: 'DAY' } }, { headers })).data
      default: return []
    }
  }
  const result = await request().catch(() => null)
  const records = (Array.isArray(result) ? result : result?.items ?? []) as Record<string, unknown>[]
  const rows = section === 'sales' && currency ? records.filter(row => row.currency === currency) : records
  const add = isTerm ? ['createTerm', 'Create entry'] as const : create[section]
  const edits = isTerm ? [['updateTerm', 'Edit entry'], ['removeTerm', 'Delete entry']] as [Action, string][] : controls[section] ?? []
  const pagination = (p: number) => `?${new URLSearchParams(Object.entries({ ...raw, page: String(p) }).filter((entry): entry is [string, string] => !!entry[1]))}`
  const last = rows.at(-1)
  return <>
    <h1>{sectionLabel(section, locale)}</h1>
    {section === 'returns' && role === 'ADMIN' && <Link className="button" href={`/${locale}/refunds`}>View refunds</Link>}
    {section === 'products' && <div className="row">{terms.map(kind =>
      <Link className="button" key={kind} href={`/${locale}/${kind}`}>{sectionLabel(kind as Section, locale)}</Link>)}</div>}
    {section === 'sales' && <form className="panel row items-end" method="get">
      <label>From<input type="date" name="from" defaultValue={from} required /></label>
      <label>Through<input type="date" name="to" defaultValue={to} required /></label>
      <label>Currency<select name="currency" defaultValue={currency ?? ''}><option value="">All</option><option>USD</option><option>KHR</option></select></label>
      <button className="primary">Run report</button>
    </form>}
    {section === 'sales' && !!rows.length && <SalesExport rows={rows.map(row => [row.period, row.currency, row.orders, row.gross, row.refunds, row.net].map(String))} />}
    {section === 'inventory' && <div className="row"><Link className="button" href="?tab=balances">Balances</Link>
      <Link className="button" href="?tab=movements">Movements</Link>
      {raw.tab === 'movements' && <form className="row" method="get">
        <input type="hidden" name="tab" value="movements" />
        <label>Variant ID<input name="variantId" defaultValue={variantId} /></label><button>Filter</button>
      </form>}</div>}
    {section === 'reviews' && <form className="row" method="get"><label>Status<select name="state" defaultValue={state ?? ''}>
      <option value="">All</option>{['PENDING', 'PUBLISHED', 'REJECTED', 'REMOVED'].map(item => <option key={item}>{item}</option>)}</select></label>
      <button>Filter</button></form>}
    {add && canAct(role, add[0]) && <MutationForm spec={actionForm(add[0], isTerm ? { kind: section } : {})} label={add[1]} />}
    {!result ? <p role="alert">Could not load {sections[section].toLowerCase()}. Refresh to try again.</p>
      : <BrowseTable columns={section === 'products' ? ['Product', 'Status', 'Actions'] : ['Name or reference', 'Details', 'Actions']} rows={rows.map((row, index) => {
        const review = section === 'reviews' ? row.review as Record<string, unknown> | undefined : undefined
        const values = { ...row, ...review }
        const id = String(values.id ?? values.variantId ?? values.zone ?? index)
        const label = String(values.nameEn ?? values.name ?? values.code ?? values.period ?? values.variantId ?? id)
        const allowed = edits.filter(([action]) => canAct(role, action) &&
          !(action === 'threshold' && raw.tab === 'movements'))
        const path: Record<string, string> = isTerm ? { id, kind: section } : { id, zone: id, variantId: id }
        const group = String(values.status ?? values.state ?? values.role ?? values.currency ?? (values.active === true ? 'Active' : values.active === false ? 'Archived' : ''))
        if (section === 'products') {
          const productLabel = locale === 'km' ? String(values.nameKm ?? label) : label
          return { id, search: [label, values.nameKm, values.slug].filter(Boolean).join(' '), group,
            cells: [productLabel, <span className="status-badge">{group}</span>,
              <Link className="button" href={`/${locale}/products/${id}`}>{role === 'ADMIN' ? 'Edit product' : 'View product'}</Link>] }
        }
        return { id: `${id}-${index}`, search: [label, id, values.nameKm, values.code, values.variantId, group].filter(Boolean).join(' '), group,
          cells: [label,
            <RecordDetails row={values} />,
            allowed.length ? <div className="stack">{allowed.map(([action, title]) => {
              const spec = actionForm(action, path)
              const existing = defaults(values)
              return <MutationForm key={action} label={title} spec={spec}
                values={Object.fromEntries(spec.fields.map(field => [field.name, existing[field.name]]))} />
            })}</div> : 'View only'] }
      })} />}
    <div className="row">
      {page > 0 && <Link className="button" href={pagination(page - 1)}>Previous</Link>}
      {result && !Array.isArray(result) && (page + 1) * result.pageSize < result.total && <Link className="button" href={pagination(page + 1)}>Next</Link>}
      {section === 'inventory' && raw.tab !== 'movements' && rows.length === 50 && last && <Link className="button" href={`?after=${last.variantId}`}>Next balances</Link>}
      {section === 'audit' && rows.length > 0 && last && <Link className="button" href={`?before=${last.id}`}>Older audit events</Link>}
    </div>
  </>
}

