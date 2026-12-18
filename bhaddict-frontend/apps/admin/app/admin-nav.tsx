import Link from 'next/link'
import type { Role } from '../lib/access'
import { IdleGuard } from './idle-guard'

export function AdminNav({ locale, role }: { locale: string; role: Role }) {
  const links = [
    ['','Dashboard'], ['orders','Orders'], ['products','Products'], ['inventory','Inventory'],
    ['returns','Returns & Refunds'], ['payment-reviews','Payments to review'],
    ['users','Customers'], ['sales','Reports'], ['settings','Settings'],
  ]
  return <aside className="stack admin-nav">
    <nav aria-label="Admin navigation" className="row">{links.filter(([path]) =>
      role === 'ADMIN' || !['payment-reviews', 'users', 'sales'].includes(path))
      .map(([path, label]) => <Link key={path} href={path ? `/${locale}/${path}` : `/${locale}`}>{label}</Link>)}</nav>
    <Link href={`/${locale}/try-it`}>Try it</Link>
    <IdleGuard locale={locale} />
  </aside>
}
