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
  const formatted = new Intl.NumberFormat('en-US', { style: 'currency', currency }).format(amount)
  return <span lang={locale}>{formatted}</span>
}
