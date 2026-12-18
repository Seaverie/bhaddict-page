'use client'

import { useRouter } from 'next/navigation'
import { useState, useTransition } from 'react'
import { changeCart } from '../../catalog-actions'
import { formError } from '@bhaddict/api-client'

export function Quantity({ id, value, km }: { id: string; value: number; km: boolean }) {
  const router = useRouter()
  const [pending, start] = useTransition()
  const [error, setError] = useState('')
  function change(quantity: number) {
    start(async () => {
      const result = await changeCart(id, quantity)
      setError(result.ok ? '' : formError(result, km ? 'km' : 'en'))
      if (result.ok) router.refresh()
    })
  }
  return <div className="row">
    <button aria-label={km ? 'បន្ថយចំនួន' : 'Decrease quantity'} disabled={pending || value <= 1} onClick={() => change(value - 1)}>−</button>
    <output>{value}</output>
    <button aria-label={km ? 'បន្ថែមចំនួន' : 'Increase quantity'} disabled={pending || value >= 99} onClick={() => change(value + 1)}>+</button>
    <button disabled={pending} onClick={() => change(0)}>{km ? 'លុប' : 'Remove'}</button>
    {error && <p role="alert">{error}</p>}
  </div>
}
