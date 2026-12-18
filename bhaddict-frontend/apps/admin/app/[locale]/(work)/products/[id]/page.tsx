import Link from 'next/link'
import { notFound } from 'next/navigation'
import { z } from 'zod'
import { backend } from '../../../../../lib/backend'
import { actionForm } from '../../../../../lib/admin-schema'
import { requireAdminSession } from '../../../../../lib/session'
import { MutationForm } from '../../../../mutation-form'
import { defaults } from '../../../../record-details'
import { BrowseTable } from '../../../../browse-table'
import { Price } from '@bhaddict/ui'

export default async function CatalogProduct({ params }: { params: Promise<{ locale: string; id: string }> }) {
  const { locale, id } = await params
  if (!z.uuid().safeParse(id).success) notFound()
  const { headers, role } = await requireAdminSession(locale)
  const product = await backend.request('adminProduct', { path: { id } }, { headers }).catch(() => null)
  if (!product) return <p role="alert">Could not load product.</p>
  const editable = role === 'ADMIN'
  const data = product.data
  const [sizes, colors] = await Promise.all(['sizes', 'colors'].map(kind =>
    backend.request('adminTerms', { path: { kind } }, { headers }).then(result => result.data, () => [])))
  const choices = (terms: typeof sizes) => terms.map(term => ({ id: term.id, label: locale === 'km' ? term.nameKm : term.nameEn }))
  const options = { sizeId: choices(sizes), colorId: choices(colors) }
  return <>
    <Link href={`/${locale}/products`}>Products</Link>
    <h1>{locale === 'km' ? data.nameKm : data.nameEn}</h1>
    {!editable && <p>{locale === 'km' ? data.descriptionKm : data.descriptionEn}</p>}
    {editable && <>
      <MutationForm open label="Edit product" spec={actionForm('updateProduct', { id })} values={defaults(data)} />
      <MutationForm label="Archive product" spec={actionForm('removeProduct', { id })} />
    </>}
    <h2>Variants</h2>
    {editable && <MutationForm label="Add variant" spec={actionForm('createVariant', { id })} options={options} />}
    <BrowseTable columns={['Size', 'Color', 'Price', 'In stock', 'Status', 'Actions']} rows={data.variants.map(variant => {
      const size = options.sizeId.find(item => item.id === variant.sizeId)?.label ?? 'Unavailable'
      const color = options.colorId.find(item => item.id === variant.colorId)?.label ?? 'Unavailable'
      const status = variant.active ? 'Active' : 'Archived'
      return { id: variant.id, search: `${size} ${color} ${variant.sku}`, group: status, cells: [
        size, color, <Price amount={variant.priceUsd} locale={locale} />, variant.availableStock, status,
        editable ? <div className="stack">
          <MutationForm label="Edit variant" spec={actionForm('updateVariant', { id, variantId: variant.id })} values={defaults(variant)} options={options} />
          <MutationForm label="Archive variant" spec={actionForm('removeVariant', { id, variantId: variant.id })} />
        </div> : 'View only',
      ] }
    })} />
    <h2>Images</h2>
    {editable && <MutationForm label="Upload image" spec={actionForm('addImage', { id })} />}
    {!data.images.length && <p>No uploaded images.</p>}
    {data.images.map(image => <article className="panel stack" key={image.id}>
      <p>{image.altEn} · {image.altKm}</p>
      {editable && <>
        <MutationForm label="Edit image descriptions" spec={actionForm('updateImage', { id, imageId: image.id })} values={defaults(image)} />
        <MutationForm label="Delete image" spec={actionForm('removeImage', { id, imageId: image.id })} />
      </>}
    </article>)}
  </>
}
