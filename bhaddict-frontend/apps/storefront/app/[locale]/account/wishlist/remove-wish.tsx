'use client'

import { formError } from '@bhaddict/api-client'
import { useRouter } from 'next/navigation'
import { useState, useTransition } from 'react'
import { removeWish } from '../../../account-actions'

export function RemoveWish({ productId, locale }: { productId: string; locale: string }) {
  const router = useRouter()
  const [pending, start] = useTransition()
  const [error, setError] = useState('')
  return <div><button disabled={pending} onClick={() => start(async () => {
    const result = await removeWish(productId)
    if (result.ok) { setError(''); router.refresh() }
    else setError(formError(result, locale))
  })}>{locale === 'km' ? 'លុប' : 'Remove'}</button>{error && <p role="alert">{error}</p>}</div>
}
