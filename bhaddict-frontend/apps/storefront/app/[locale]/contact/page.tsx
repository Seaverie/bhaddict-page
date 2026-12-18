export default async function Contact({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params
  return <section className="stack">
    <h1>{locale === 'km' ? 'ទំនាក់ទំនង' : 'Contact'}</h1>
    <p>{locale === 'km' ? 'ព័ត៌មានទំនាក់ទំនងនឹងមាននៅពេលបើកហាង។' : 'Support contact details will be available when the shop launches.'}</p>
  </section>
}
