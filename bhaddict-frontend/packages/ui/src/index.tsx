import type { ReactNode } from 'react'

export function Wordmark({ admin = false }: { admin?: boolean }) {
  return <span className="wordmark">Bhaddict{admin && <small> Admin</small>}</span>
}

export function Panel({ children }: { children: ReactNode }) {
  return <section className="panel">{children}</section>
}

export function Price({ amount, currency = 'USD', locale = 'en' }: {
  amount: number; currency?: 'USD' | 'KHR'; locale?: string
}) {
  let formatter: Intl.NumberFormat
  try { formatter = new Intl.NumberFormat(locale, { style: 'currency', currency }) }
  catch { formatter = new Intl.NumberFormat('en', { style: 'currency', currency }) }
  return <span>{formatter.format(amount)}</span>
}
