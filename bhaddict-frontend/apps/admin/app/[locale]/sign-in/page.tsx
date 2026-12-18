import { SignInForm } from './sign-in-form'

export default async function AdminSignIn({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params
  return <div className="stack max-w-lg"><h1>{locale === 'km' ? 'ចូលគណនីបុគ្គលិក' : 'Staff sign in'}</h1><SignInForm locale={locale} /></div>
}
