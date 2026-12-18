import { notFound } from 'next/navigation'

const titles: Record<string, [string, string]> = {
  delivery: ['Delivery policy', 'គោលការណ៍ដឹកជញ្ជូន'],
  returns: ['Return policy', 'គោលការណ៍ត្រឡប់ទំនិញ'],
  privacy: ['Privacy policy', 'គោលការណ៍ឯកជនភាព'],
  terms: ['Terms of sale', 'លក្ខខណ្ឌលក់'],
}

export default async function Policy({ params }: { params: Promise<{ locale: string; slug: string }> }) {
  const { locale, slug } = await params
  if (!Object.hasOwn(titles, slug)) notFound()
  return <section className="stack">
    <h1>{titles[slug][locale === 'km' ? 1 : 0]}</h1>
    <p>{locale === 'km' ? 'គោលការណ៍នេះនឹងត្រូវបានផ្សព្វផ្សាយមុនពេលបើកហាង។' : 'The approved policy will be published before the shop launches.'}</p>
  </section>
}
