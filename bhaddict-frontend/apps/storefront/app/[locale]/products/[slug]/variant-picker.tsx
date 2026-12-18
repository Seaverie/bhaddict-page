'use client'

import { formError, type Schemas } from '@bhaddict/api-client'
import { Price } from '@bhaddict/ui'
import { useLocale, useTranslations } from 'next-intl'
import Link from 'next/link'
import { useState, useTransition } from 'react'
import { addToCart, saveWishlist } from '../../../catalog-actions'

export function VariantPicker({ productId, variants, sizes, colors }: {
  productId: string
  variants: Schemas['VariantResponse'][]
  sizes: Schemas['TermResponse'][]
  colors: Schemas['TermResponse'][]
}) {
  const locale = useLocale()
  const t = useTranslations()
  const active = variants.filter(variant => variant.active)
  const first = active.find(variant => variant.availableStock > 0) ?? active[0]
  const [color, setColor] = useState(first?.colorId ?? '')
  const [size, setSize] = useState(first?.sizeId ?? '')
  const [status, setStatus] = useState('')
  const [error, setError] = useState('')
  const [pending, startTransition] = useTransition()
  const selected = active.find(variant => variant.sizeId === size && variant.colorId === color)
  function label(term: Schemas['TermResponse']) { return locale === 'km' ? term.nameKm : term.nameEn }
  return <div className="stack">
    {active.length ? <>
      <label>{t('color')}<select value={color} onChange={event => setColor(event.target.value)}>
        {colors.filter(term => active.some(variant => variant.colorId === term.id)).map(term =>
          <option key={term.id} value={term.id}>{label(term)}</option>)}
      </select></label>
      <label>{t('size')}<select value={size} onChange={event => setSize(event.target.value)}>
        {sizes.filter(term => active.some(variant => variant.sizeId === term.id)).map(term =>
          <option key={term.id} value={term.id}>{label(term)}</option>)}
      </select></label>
    </> : null}
    {selected && <p className="row"><Price amount={selected.priceUsd} locale={locale} />
      <Price amount={selected.priceKhr} currency="KHR" locale={locale} /></p>}
    <p role="status">{selected && selected.availableStock > 0
      ? t('stock', { count: selected.availableStock }) : t('soldOut')}</p>
    <div className="row">
      <button className="primary" disabled={pending || !selected || selected.availableStock <= 0}
        onClick={() => selected && startTransition(async () => {
          const result = await addToCart(selected.id)
          setError(result.ok ? '' : formError(result, locale))
          setStatus(result.ok ? 'added' : '')
        })}>{t('add')}</button>
      <button disabled={pending} onClick={() => startTransition(async () => {
        const result = await saveWishlist(productId)
        setError(typeof result !== 'string' && !result.ok ? formError(result, locale) : '')
        setStatus(typeof result === 'string' ? result : result.ok ? 'saved' : '')
      })}>{t('wishlist')}</button>
    </div>
    {error && <p role="alert">{error}</p>}
    {status === 'sign-in' ? <Link href={`/${locale}/login`}>{t('signInToSave')}</Link>
      : status && <p role="status">{t(status)}</p>}
  </div>
}
