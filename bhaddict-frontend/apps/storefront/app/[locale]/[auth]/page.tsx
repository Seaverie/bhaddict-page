import Link from 'next/link'
import { notFound } from 'next/navigation'
import { AuthForm } from './auth-form'

export default async function AuthPage({ params, searchParams }: {
  params: Promise<{ auth: string; locale: string }>; searchParams: Promise<{ next?: string }>
}) {
  const { auth, locale } = await params
  if (auth !== 'login' && auth !== 'register' && auth !== 'password-reset') notFound()
  const km = locale === 'km'
  const labels = km ? ['ចូលគណនី', 'បង្កើតគណនី', 'កំណត់ពាក្យសម្ងាត់ឡើងវិញ'] : ['Sign in', 'Register', 'Reset password']
  const routes = ['login', 'register', 'password-reset'] as const
  const checkout = (await searchParams).next === 'checkout'
  return <section className="stack max-w-lg">
    <h1>{labels[routes.indexOf(auth)]}</h1>
    <AuthForm locale={locale} mode={auth} checkout={checkout} />
    <nav className="row">{routes.map((route, index) => route !== auth &&
      <Link className="button" key={route} href={`/${locale}/${route}${checkout ? '?next=checkout' : ''}`}>{labels[index]}</Link>)}</nav>
  </section>
}
