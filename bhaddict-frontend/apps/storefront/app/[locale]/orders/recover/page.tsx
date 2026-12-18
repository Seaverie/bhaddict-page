import { RecoverForm } from './recover-form'

export default async function Recover({ params, searchParams }: {
  params: Promise<{ locale: string }>; searchParams: Promise<{ id?: string }>
}) {
  const { locale } = await params
  const { id } = await searchParams
  return <div className="stack"><h1>{locale === 'km' ? 'សង្គ្រោះការបញ្ជាទិញ' : 'Recover my order'}</h1>
    <RecoverForm locale={locale} id={id ?? ''} />
  </div>
}
