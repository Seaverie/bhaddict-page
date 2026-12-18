import { privateJson, sameOriginPost } from '@bhaddict/ui/security'
import { signIn, signOut, beginReset, finishReset, saveProfile, saveAddress, deleteAddress, removeWish } from '../../../lib/account-requests'

const operations = { signIn, signOut, beginReset, finishReset, saveProfile, saveAddress, deleteAddress, removeWish }

export async function POST(request: Request) {
  if (!sameOriginPost(request)) return privateJson(null, 403)
  try {
    const [name, ...args] = await request.json()
    if (typeof name !== 'string' || !Object.hasOwn(operations, name)) return privateJson(null, 400)
    const operation = operations[name as keyof typeof operations] as (...input: unknown[]) => Promise<unknown>
    return privateJson(await operation(...args) ?? null)
  } catch { return privateJson(null, 400) }
}
