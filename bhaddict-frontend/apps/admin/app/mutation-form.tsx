'use client'

import { useRouter } from 'next/navigation'
import { useLocale } from 'next-intl'
import { formError } from '@bhaddict/api-client'
import { useRef, useState, useTransition } from 'react'
import type { actionForm } from '../lib/admin-schema'
import { performAdminAction } from '../lib/mutation-client'

type Spec = ReturnType<typeof actionForm>
type Values = Record<string, string | number | boolean | string[] | undefined>

export function MutationForm({ spec, label, values = {}, open = false, options = {} }: {
  spec: Spec; label: string; values?: Values; open?: boolean; options?: Record<string, { id: string; label: string }[]>
}) {
  const router = useRouter()
  const locale = useLocale()
  const idempotency = useRef('')
  const [pending, start] = useTransition()
  const [status, setStatus] = useState<{ ok: boolean; text: string }>()
  return <details className="panel" open={open || undefined}>
    <summary className="cursor-pointer font-bold">{label}</summary>
    <form className="stack mt-3" onChange={() => { if (!pending) idempotency.current = '' }} onSubmit={event => {
      event.preventDefault()
      if (pending) return
      const form = new FormData(event.currentTarget)
      if (!idempotency.current) idempotency.current = crypto.randomUUID()
      start(async () => {
        const result = await performAdminAction(spec.action, spec.path, form, idempotency.current)
        setStatus({ ok: result.ok, text: result.ok ? (locale === 'km' ? 'បានរក្សាទុក។' : 'Saved.') : formError(result, locale) })
        if (result.ok) {
          idempotency.current = ''
          router.refresh()
        }
      })
    }}>
      {spec.fields.map(field => {
        const value = values[field.name]
        const initial = Array.isArray(value) ? value.join(', ') : value === undefined ? '' : String(value)
        const choices = options[field.name]
        const plain = { sizeId: 'Size', colorId: 'Color', priceUsd: 'Price in USD', altEn: 'Image description in English',
          altKm: 'Image description in Khmer', nameEn: 'Name in English', nameKm: 'Name in Khmer', file: 'Image file',
          descriptionEn: 'Description in English', descriptionKm: 'Description in Khmer' } as Record<string, string>
        return <label key={field.name}>{plain[field.name] ?? field.label}
          {choices?.length ? <select name={field.name} defaultValue={initial} required={field.required}>
            <option value="">Select</option>{choices.map(choice => <option value={choice.id} key={choice.id}>{choice.label}</option>)}
          </select> : field.input === 'select' || field.input === 'boolean' ? <select name={field.name} defaultValue={initial} required={field.required}>
            <option value="">Select</option>{(field.choices ?? ['true', 'false']).map(option => <option key={option}>{option}</option>)}
          </select> : field.input === 'long' ? <textarea name={field.name} defaultValue={initial} required={field.required} />
            : <input name={field.name} type={field.input === 'date' ? 'datetime-local' : field.input}
              defaultValue={field.input === 'file' ? undefined : initial} step={field.input === 'number' ? 'any' : undefined}
              accept={field.input === 'file' ? 'image/*' : undefined} required={field.required} />}
        </label>
      })}
      {spec.password && <label>Confirm your password<input name="__password" type="password" required autoComplete="current-password" /></label>}
      {spec.confirmation && <label className="row"><input name="__confirm" type="checkbox" value="yes" required />Confirm this action</label>}
      <button className="primary" disabled={pending}>{label}</button>
      {status && <p role={status.ok ? 'status' : 'alert'}>{status.text}</p>}
    </form>
  </details>
}
