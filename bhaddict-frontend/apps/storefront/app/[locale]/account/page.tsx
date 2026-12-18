import { api } from '../../../lib/catalog'
import { storefrontSession } from '../../../lib/session'
import { ProfileForm } from './profile-form'

export default async function AccountPage({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params
  const { headers } = await storefrontSession()
  const profile = await api.request('profile', {}, { headers }).catch(() => null)
  return <div className="stack">
    <h1>{locale === 'km' ? 'ប្រវត្តិរូប' : 'Profile'}</h1>
    {profile && <ProfileForm profile={{
      displayName: profile.data.displayName ?? '', language: profile.data.language,
      phoneEnding: profile.data.verifiedPhone?.slice(-4),
    }} locale={locale} />}
    {!profile && <p role="alert">{locale === 'km' ? 'មិនអាចផ្ទុកគណនីបាន។' : 'Could not load the profile.'}</p>}
  </div>
}
