'use client'

import type { Schemas } from '@bhaddict/api-client'
import { useQuery } from '@tanstack/react-query'
import { useRouter } from 'next/navigation'
import { useState, useTransition } from 'react'
import { deleteAddress, saveAddress } from '../../../account-actions'
import { formError } from '@bhaddict/api-client'

type Address = Schemas['AddressResponse']
type Place = Schemas['LocationResponse']

function usePlaces(parent: string, enabled: boolean) {
  return useQuery({
    queryKey: ['locations', parent], enabled,
    queryFn: async ({ signal }): Promise<Place[]> => {
      const result = await fetch(`/api/locations?${new URLSearchParams(parent ? { parent } : {})}`, { signal })
      if (!result.ok) throw new Error('Locations unavailable')
      return result.json()
    },
  })
}

export function Addresses({ items, locale }: { items: Address[]; locale: string }) {
  const router = useRouter()
  const km = locale === 'km'
  const l = (en: string, kh: string) => km ? kh : en
  const [edit, setEdit] = useState<Address | null | undefined>()
  const [pending, start] = useTransition()
  const [error, setError] = useState('')
  return <div className="stack">
    {!items.length && <p>{l('No saved addresses.', 'មិនទាន់មានអាសយដ្ឋានទេ។')}</p>}
    {items.map(item => <article className="panel stack" key={item.id}>
      <p>{item.addressLine} · {km ? item.province.nameKm : item.province.nameEn} · •••• {item.recipientPhone.slice(-4)}</p>
      <div className="row"><button onClick={() => setEdit(item)}>{l('Edit', 'កែប្រែ')}</button>
        <button disabled={pending} onClick={() => {
          if (!window.confirm(l('Delete this address?', 'លុបអាសយដ្ឋាននេះ?'))) return
          start(async () => {
            setError('')
            const result = await deleteAddress(item.id)
            if (result.ok) { setEdit(undefined); router.refresh() }
            else setError(formError(result, locale))
          })
        }}>{l('Delete', 'លុប')}</button></div>
    </article>)}
    <button onClick={() => setEdit(null)}>{l('Add address', 'បន្ថែមអាសយដ្ឋាន')}</button>
    {edit !== undefined && <AddressEditor key={edit?.id ?? 'new'} address={edit} locale={locale}
      close={() => setEdit(undefined)} />}
    {error && <p role="alert">{error}</p>}
  </div>
}

function AddressEditor({ address, locale, close }: { address: Address | null; locale: string; close: () => void }) {
  const router = useRouter()
  const km = locale === 'km'
  const l = (en: string, kh: string) => km ? kh : en
  const [pending, start] = useTransition()
  const [error, setError] = useState('')
  const [province, setProvince] = useState(address?.province.id ?? '')
  const [district, setDistrict] = useState(address?.district.id ?? '')
  const [commune, setCommune] = useState(address?.commune.id ?? '')
  const provinces = usePlaces('', true)
  const districts = usePlaces(province, !!province)
  const communes = usePlaces(district, !!district)
  const options = (places: Place[] | undefined) => <>
    <option value="">{l('Select', 'ជ្រើសរើស')}</option>
    {places?.map(place => <option key={place.id} value={place.id}>{km ? place.nameKm : place.nameEn}</option>)}
  </>
  return <form className="panel stack" onSubmit={event => {
    event.preventDefault()
    const data = Object.fromEntries(new FormData(event.currentTarget))
    start(async () => {
      setError('')
      const result = await saveAddress(data, address?.id)
      if (result.ok) { close(); router.refresh() }
      else setError(formError(result, locale))
    })
  }}>
    <label>{l('Recipient name', 'ឈ្មោះអ្នកទទួល')}<input name="recipientName" defaultValue={address?.recipientName} required /></label>
    <label>{l('Phone', 'ទូរស័ព្ទ')}<input name="recipientPhone" type="tel" defaultValue={address?.recipientPhone} required /></label>
    <label>{l('Province', 'ខេត្ត')}<select name="provinceId" value={province} required onChange={event => {
      setProvince(event.target.value); setDistrict(''); setCommune('')
    }}>{options(provinces.data)}</select></label>
    <label>{l('District', 'ស្រុក')}<select name="districtId" value={district} required onChange={event => {
      setDistrict(event.target.value); setCommune('')
    }}>{options(districts.data)}</select></label>
    <label>{l('Commune', 'ឃុំ')}<select name="communeId" value={commune} required onChange={event => setCommune(event.target.value)}>{options(communes.data)}</select></label>
    <label>{l('Street address', 'អាសយដ្ឋានផ្លូវ')}<input name="addressLine" defaultValue={address?.addressLine} required /></label>
    {error && <p role="alert">{error}</p>}
    {(provinces.isError || districts.isError || communes.isError) && <p role="alert">{l('Could not load delivery areas.', 'មិនអាចផ្ទុកតំបន់ដឹកជញ្ជូនបានទេ។')}</p>}
    <div className="row"><button disabled={pending} className="primary">{l('Save', 'រក្សាទុក')}</button>
      <button type="button" onClick={close}>{l('Cancel', 'បោះបង់')}</button></div>
  </form>
}
