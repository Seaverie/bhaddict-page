'use client'

import { useRouter } from 'next/navigation'
import { useLocale } from 'next-intl'
import { formError } from '@bhaddict/api-client'
import { useState, useTransition } from 'react'
import { markDelivered } from './admin-actions'
import { performAdminAction } from '../lib/mutation-client'

export function QuickOrderAction({ id, action }: { id: string; action: 'prepare' | 'deliver' }) {
  const router = useRouter()
  const locale = useLocale()
  const [busy, start] = useTransition()
  const [error, setError] = useState('')
  return <div><button disabled={busy} onClick={() => start(async () => {
    const form = new FormData()
    form.set('reason', 'Preparing order')
    const result = action === 'deliver' ? await markDelivered(id) : await performAdminAction('prepare', { id }, form, crypto.randomUUID())
    setError(result.ok ? '' : formError(result, locale))
    router.refresh()
  })}>{action === 'deliver' ? 'Mark delivered' : 'Prepare'}</button>
  {error && <p role="alert">{error}</p>}</div>
}
