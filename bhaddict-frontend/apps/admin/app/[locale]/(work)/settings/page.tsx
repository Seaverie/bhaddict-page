import Link from 'next/link'
import { canView, sections, type Section } from '../../../../lib/access'
import { requireAdminSession } from '../../../../lib/session'
import { backend } from '../../../../lib/backend'

const settings: Section[] = ['shipping-rates', 'exchange-rates', 'promotions', 'coupons', 'reviews', 'notifications', 'audit']

export default async function Settings({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params
  const { role, headers } = await requireAdminSession(locale)
  const budget = role === 'ADMIN' ? await backend.request('bakongBudget', {}, { headers }).catch(() => null) : null
  return <><h1>Settings</h1><div className="owner-cards">{settings.filter(section => canView(role, section)).map(section =>
    <Link className="panel" key={section} href={`/${locale}/${section}`}>{sections[section]}</Link>)}</div>
    {role === 'ADMIN' && <details className="panel"><summary>Payment service details</summary>
      {budget ? <p>Bakong checks remaining today: {budget.data.budgetRemaining} of {budget.data.dailyBudget}.</p>
        : <p role="alert">Could not load payment service details.</p>}
    </details>}</>
}
