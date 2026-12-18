'use client'

import { useLocale } from 'next-intl'
import { messages } from '../../lib/messages'

export default function ErrorPage({ reset }: { reset: () => void }) {
  const t = messages(useLocale())
  return <div className="stack"><p role="alert">{t.error}</p><button onClick={reset}>{t.retry}</button></div>
}
