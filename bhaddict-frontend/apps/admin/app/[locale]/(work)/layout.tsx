import type { ReactNode } from 'react'
import { AdminNav } from '../../admin-nav'
import { requireAdminSession } from '../../../lib/session'

export default async function WorkLayout({ children, params }: { children: ReactNode; params: Promise<{ locale: string }> }) {
  const { locale } = await params
  const { role } = await requireAdminSession(locale)
  return <div className="admin-shell stack">
    <AdminNav role={role} locale={locale} />
    <section className="stack min-w-0">{children}</section>
  </div>
}
